package com.xianji.app.sync

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.xianji.app.data.BtPeer
import com.xianji.app.data.FamilyPrefs
import com.xianji.app.data.FamilyRepository
import com.xianji.app.data.MemberDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * 家人之间的两种同步通道，App 在前台时运行：
 * - 同一个 Wi-Fi：用系统的局域网服务发现（NSD）找到家人的手机，再用 TCP 同步；
 * - 蓝牙：邀请时在蓝牙列表里选家人的手机，之后记住地址，打开 App 时直接连过去同步。
 */
class FamilySync(
    private val context: Context,
    private val family: FamilyRepository,
    private val members: MemberDao,
    val peer: SyncPeer,
    private val localChanges: Flow<Unit>,
) {
    /** 同一个 Wi-Fi 下发现的一台家人（或邀请中的）手机。 */
    data class Nearby(
        val key: String,
        val familyId: String,
        val familyName: String,
        val memberId: String,
        val memberName: String,
        val inviting: Boolean,
        val address: InetSocketAddress,
        /** 主人打开了摇一摇加入。 */
        val shaking: Boolean = false,
    )

    /** peerName 为空：对方还不在成员表里，界面上显示「家人」。 */
    data class LastSync(val at: Long, val peerName: String?, val bluetooth: Boolean)
    data class BtDevice(val address: String, val name: String, val paired: Boolean)

    private val nsd: NsdManager? = context.getSystemService(NsdManager::class.java)
    private val bluetooth: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter

    private var scope: CoroutineScope? = null
    private var server: ServerSocket? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private val inviting = MutableStateFlow(false)
    private val bluetoothTick = MutableStateFlow(0)
    private val lastTry = ConcurrentHashMap<String, Long>()

    private val _nearby = MutableStateFlow<Map<String, Nearby>>(emptyMap())
    val nearby: StateFlow<Map<String, Nearby>> = _nearby.asStateFlow()
    private val _lastSync = MutableStateFlow<LastSync?>(null)
    val lastSync: StateFlow<LastSync?> = _lastSync.asStateFlow()
    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()
    private val _wifiPort = MutableStateFlow(0)
    val wifiPort: StateFlow<Int> = _wifiPort.asStateFlow()

    val hasBluetooth: Boolean get() = bluetooth != null
    val bluetoothOn: Boolean get() = bluetooth?.isEnabled == true

    @OptIn(FlowPreview::class)
    fun start() {
        if (scope != null) return
        val s = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = s
        val resolveQueue = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        s.launch { runWifiServer() }
        s.launch {
            combine(family.prefs, inviting, peer.shakeOpen, _wifiPort) { p, inv, shake, port -> Advert(p, inv, shake, port) }
                .collectLatest { a -> if (a.port > 0) register(a) }
        }
        s.launch { for (info in resolveQueue) resolve(info)?.let { onResolved(it) } }
        startDiscovery(resolveQueue)
        s.launch {
            combine(family.prefs.map { it.family != null }.distinctUntilChanged(), bluetoothTick) { inFamily, _ -> inFamily }
                .collectLatest { inFamily -> if (inFamily) runBluetoothServer() }
        }
        s.launch { localChanges.debounce(1_500).collect { syncAll(force = true) } }
        s.launch {
            delay(2_000)
            syncAll(force = false)
        }
    }

    fun stop() {
        scope?.cancel()
        scope = null
        runCatching { server?.close() }
        server = null
        unregister()
        runCatching { discovery?.let { nsd?.stopServiceDiscovery(it) } }
        discovery = null
        _nearby.value = emptyMap()
        _wifiPort.value = 0
    }

    /** 邀请页打开期间：生成邀请码，并在局域网里广播「正在邀请」。 */
    fun startInvite(): String {
        inviting.value = true
        return peer.startInvite()
    }

    fun stopInvite() {
        inviting.value = false
        peer.stopInvite()
        peer.setShakeOpen(false)
    }

    /** 主人打开 / 关闭摇一摇加入（只在局域网里广播）。 */
    fun setShakeOpen(open: Boolean) = peer.setShakeOpen(open)

    /** 摇一摇后，向附近开着摇一摇的家庭发出加入申请，等主人同意。 */
    suspend fun knock(target: Nearby, myName: String): JoinResult {
        val result = peer.knock({ tcp(target.address) }, myName)
        if (result is JoinResult.Joined) record(result.peerId, bluetooth = false)
        return result
    }

    fun syncNow() {
        scope?.launch { syncAll(force = true) }
    }

    /** 刚打开蓝牙或刚给了权限：重新开始监听蓝牙连接。 */
    fun refreshBluetooth() {
        bluetoothTick.update { it + 1 }
    }

    /** 和所有能连上的家人同步：先 Wi-Fi，Wi-Fi 下找不到的再试蓝牙。 */
    suspend fun syncAll(force: Boolean) {
        val fam = family.current().family ?: return
        _syncing.value = true
        try {
            val onWifi = _nearby.value.values.filter { it.familyId == fam.id }
            onWifi.forEach { syncWifi(it, force) }
            if (canUseBluetooth()) {
                val wifiIds = onWifi.map { it.memberId }.toSet()
                members.btPeers().filter { it.memberId !in wifiIds }.forEach { syncBluetooth(it.address, it.memberId, force) }
            }
        } finally {
            _syncing.value = false
        }
    }

    suspend fun joinWifi(address: InetSocketAddress, code: String, myName: String): JoinResult {
        val result = peer.join({ tcp(address) }, code, myName)
        if (result is JoinResult.Joined) record(result.peerId, bluetooth = false)
        return result
    }

    suspend fun joinBluetooth(address: String, code: String, myName: String): JoinResult {
        val result = peer.join({ rfcomm(address) }, code, myName)
        if (result is JoinResult.Joined) {
            members.upsertBtPeer(BtPeer(result.peerId, address, System.currentTimeMillis()))
            record(result.peerId, bluetooth = true)
        }
        return result
    }

    /** 本机在局域网里的地址，自动发现失败时让家人手动输入。 */
    fun localAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { it.isSiteLocalAddress }
            .mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())

    // ---------- 蓝牙 ----------

    fun bluetoothPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    fun hasBluetoothPermissions(): Boolean = bluetoothPermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun canUseBluetooth(): Boolean {
        val connectOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        return bluetoothOn && connectOk
    }

    /** 本机的蓝牙名字，家人在列表里按这个名字选。 */
    @SuppressLint("MissingPermission")
    fun bluetoothName(): String? = if (canUseBluetooth()) runCatching { bluetooth?.name }.getOrNull() else null

    /** 搜索附近的蓝牙设备（已配对的排在前面）。 */
    @SuppressLint("MissingPermission")
    fun discoverBluetooth(): Flow<List<BtDevice>> = callbackFlow {
        val adapter = bluetooth
        if (adapter == null || !hasBluetoothPermissions()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val found = linkedMapOf<String, BtDevice>()
        runCatching { adapter.bondedDevices }.getOrNull()?.forEach { found[it.address] = BtDevice(it.address, it.name ?: it.address, paired = true) }
        trySend(found.values.toList())
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action != BluetoothDevice.ACTION_FOUND) return
                val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
                val name = runCatching { device.name }.getOrNull() ?: return
                if (device.address !in found) {
                    found[device.address] = BtDevice(device.address, name, paired = false)
                    trySend(found.values.toList())
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(BluetoothDevice.ACTION_FOUND), ContextCompat.RECEIVER_EXPORTED)
        runCatching {
            adapter.cancelDiscovery()
            adapter.startDiscovery()
        }
        awaitClose {
            runCatching { adapter.cancelDiscovery() }
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun runBluetoothServer() {
        val adapter = bluetooth ?: return
        if (!canUseBluetooth()) return
        val serverSocket: BluetoothServerSocket = runCatching {
            adapter.listenUsingInsecureRfcommWithServiceRecord("鲜记", BT_SERVICE)
        }.getOrNull() ?: return
        coroutineScope {
            launch(Dispatchers.IO) {
                while (true) {
                    val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                    launch {
                        val address = socket.remoteDevice.address
                        val peerId = peer.serve(BluetoothLink(socket))
                        if (peerId != null) {
                            members.upsertBtPeer(BtPeer(peerId, address, System.currentTimeMillis()))
                            record(peerId, bluetooth = true)
                        }
                    }
                }
            }
            try {
                awaitCancellation()
            } finally {
                runCatching { serverSocket.close() }
            }
        }
    }

    private suspend fun syncBluetooth(address: String, memberId: String, force: Boolean) {
        if (!shouldTry(memberId, force)) return
        val peerId = peer.sync { rfcomm(address) } ?: return
        members.upsertBtPeer(BtPeer(peerId, address, System.currentTimeMillis()))
        record(peerId, bluetooth = true)
    }

    @SuppressLint("MissingPermission")
    private fun rfcomm(address: String): Link {
        val adapter = bluetooth ?: error("no bluetooth")
        runCatching { adapter.cancelDiscovery() }
        val socket = adapter.getRemoteDevice(address).createInsecureRfcommSocketToServiceRecord(BT_SERVICE)
        socket.connect()
        return BluetoothLink(socket)
    }

    // ---------- Wi-Fi ----------

    private suspend fun runWifiServer() {
        val socket = runCatching {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(DEFAULT_PORT))
            }
        }.getOrElse { ServerSocket(0) }
        server = socket
        _wifiPort.value = socket.localPort
        coroutineScope {
            while (true) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                launch {
                    val peerId = peer.serve(SocketLink(client))
                    if (peerId != null) record(peerId, bluetooth = false)
                }
            }
        }
    }

    private fun tcp(address: InetSocketAddress): Link = SocketLink(Socket().apply { connect(address, 5_000) })

    private suspend fun syncWifi(n: Nearby, force: Boolean) {
        if (!shouldTry(n.memberId, force)) return
        val peerId = peer.sync { tcp(n.address) } ?: return
        record(peerId, bluetooth = false)
    }

    private data class Advert(val prefs: FamilyPrefs, val inviting: Boolean, val shaking: Boolean, val port: Int)

    private fun register(a: Advert) {
        unregister()
        val p = a.prefs
        val fam = p.family ?: return
        val manager = nsd ?: return
        val info = NsdServiceInfo().apply {
            serviceName = "xianji-" + p.myId.take(8)
            serviceType = SERVICE_TYPE
            this.port = a.port
            setAttribute("mid", p.myId)
            setAttribute("mn", p.displayName)
            setAttribute("fid", fam.id)
            setAttribute("fn", fam.name)
            setAttribute("inv", if (a.inviting) "1" else "0")
            setAttribute("sk", if (a.shaking) "1" else "0")
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) = Unit
        }
        registration = listener
        runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun unregister() {
        val listener = registration ?: return
        registration = null
        runCatching { nsd?.unregisterService(listener) }
    }

    private fun startDiscovery(queue: Channel<NsdServiceInfo>) {
        val manager = nsd ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                queue.trySend(info)
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                _nearby.update { it - info.serviceName }
            }
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, code: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, code: Int) = Unit
        }
        discovery = listener
        runCatching { manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(info: NsdServiceInfo): NsdServiceInfo? {
        val manager = nsd ?: return null
        return withTimeoutOrNull(6_000) {
            suspendCancellableCoroutine { cont ->
                runCatching {
                    manager.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, code: Int) {
                            if (cont.isActive) cont.resume(null)
                        }
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            if (cont.isActive) cont.resume(info)
                        }
                    })
                }.onFailure { if (cont.isActive) cont.resume(null) }
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun onResolved(info: NsdServiceInfo) {
        val attrs = info.attributes.mapValues { (_, v) -> v?.let { String(it) } ?: "" }
        val host = info.host ?: return
        val me = family.current()
        val memberId = attrs["mid"].orEmpty()
        if (memberId.isEmpty() || memberId == me.myId) return
        val n = Nearby(
            key = info.serviceName,
            familyId = attrs["fid"].orEmpty(),
            familyName = attrs["fn"].orEmpty(),
            memberId = memberId,
            memberName = attrs["mn"].orEmpty(),
            inviting = attrs["inv"] == "1",
            address = InetSocketAddress(host, info.port),
            shaking = attrs["sk"] == "1",
        )
        _nearby.update { it + (n.key to n) }
        if (me.family != null && n.familyId == me.family.id) syncWifi(n, force = false)
    }

    private fun shouldTry(memberId: String, force: Boolean): Boolean {
        val now = System.currentTimeMillis()
        val last = lastTry[memberId] ?: 0
        if (!force && now - last < 15_000) return false
        lastTry[memberId] = now
        return true
    }

    private suspend fun record(peerId: String, bluetooth: Boolean) {
        val name = members.get(peerId)?.name
        _lastSync.value = LastSync(System.currentTimeMillis(), name, bluetooth)
    }

    private class BluetoothLink(private val socket: BluetoothSocket) : Link {
        override val input: InputStream get() = socket.inputStream
        override val output: OutputStream get() = socket.outputStream
        override fun close() = socket.close()
    }

    companion object {
        const val DEFAULT_PORT = 47391
        private const val SERVICE_TYPE = "_xianji._tcp."
        private val BT_SERVICE: UUID = UUID.fromString("6f6b3a2e-5c1d-4e8a-9b7f-2d4c8e1a0b35")
    }
}
