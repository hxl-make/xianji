package com.xianji.app.ui.family

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.xianji.app.AppContainer
import com.xianji.app.R
import com.xianji.app.sync.FamilyInfo
import com.xianji.app.sync.FamilySync
import com.xianji.app.sync.InvitePayload
import com.xianji.app.sync.JoinResult
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.BackHeader
import com.xianji.app.ui.components.BottomActionBar
import com.xianji.app.ui.components.FieldError
import com.xianji.app.ui.components.FieldLabel
import com.xianji.app.ui.components.IconBadge
import com.xianji.app.ui.components.PrimaryButton
import com.xianji.app.ui.components.SecondaryButton
import com.xianji.app.ui.components.XCard
import com.xianji.app.ui.components.XDivider
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import java.net.InetSocketAddress
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** 要连的那台手机：同一 Wi-Fi 下自动找到的、蓝牙搜到的，或者手动输入的地址。 */
sealed interface JoinTarget {
    data class Wifi(val key: String) : JoinTarget
    data class Bluetooth(val address: String) : JoinTarget
    data object Manual : JoinTarget
}

data class JoinForm(
    val name: String = "",
    val code: String = "",
    val target: JoinTarget? = null,
    val manualAddress: String = "",
    val bluetooth: List<FamilySync.BtDevice> = emptyList(),
    val searchingBluetooth: Boolean = false,
    val busy: Boolean = false,
    @StringRes val error: Int? = null,
    val joined: FamilyInfo? = null,
    val sharedCount: Int = 0,
    /** 摇一摇后发现好几个家庭开着摇一摇，让用户选。 */
    val shakeChoices: List<FamilySync.Nearby> = emptyList(),
    /** 摇一摇申请已发出，正在等谁同意。 */
    val waitingFor: FamilySync.Nearby? = null,
    @StringRes val shakeError: Int? = null,
)

data class JoinUi(val form: JoinForm = JoinForm(), val inviting: List<FamilySync.Nearby> = emptyList()) {
    val canJoin: Boolean
        get() = !form.busy && form.name.isNotBlank() && form.code.length == 6 && when (form.target) {
            null -> false
            JoinTarget.Manual -> form.manualAddress.isNotBlank()
            else -> true
        }
}

class JoinViewModel(private val c: AppContainer) : ViewModel() {
    private val form = MutableStateFlow(JoinForm())
    private var bluetoothJob: Job? = null

    init {
        // 已经设过称呼的直接填好
        viewModelScope.launch {
            val name = c.family.current().myName
            form.update { if (it.name.isEmpty()) it.copy(name = name.take(8)) else it }
        }
    }

    val state: StateFlow<JoinUi> = combine(form, c.sync.nearby, c.family.prefs) { f, near, p ->
        JoinUi(f, near.values.filter { it.inviting && it.familyId != p.family?.id }.sortedBy { it.familyName })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), JoinUi())

    val sync: FamilySync get() = c.sync

    fun setName(value: String) = form.update { it.copy(name = value.take(8), error = null, shakeError = null) }
    fun setCode(value: String) = form.update { it.copy(code = value.filter(Char::isDigit).take(6), error = null) }
    fun select(target: JoinTarget) = form.update { it.copy(target = target, error = null) }
    /** 中文输入法容易打出全角的「。」「：」，这里统一换成半角。 */
    fun setManual(value: String) = form.update {
        val address = value.map { ch -> when (ch) { '。', '．', '，', ',' -> '.'; '：' -> ':'; else -> ch } }
            .filter { ch -> ch.isLetterOrDigit() || ch == '.' || ch == ':' || ch == '-' }
            .joinToString("")
        it.copy(manualAddress = address, target = JoinTarget.Manual, error = null)
    }

    /** 扫完家庭二维码后回来：自动填好邀请码和手机地址，已经填过称呼的直接发起加入。 */
    fun consumePendingQr(): Boolean {
        val payload = c.pendingQrInvite ?: return false
        c.pendingQrInvite = null
        applyQr(payload)
        return form.value.name.isBlank()
    }

    fun applyQr(payload: InvitePayload) {
        val currentNear = c.sync.nearby.value.values.filter { it.inviting }
        val matchedWifi = currentNear.firstOrNull { near ->
            payload.addresses.any { addr -> addr.substringBefore(':') == near.address.address?.hostAddress }
        } ?: currentNear.firstOrNull { payload.familyName.isNotEmpty() && it.familyName == payload.familyName }
            ?: currentNear.singleOrNull()
        val manual = payload.addresses.firstOrNull().orEmpty()
        val nextTarget = when {
            matchedWifi != null -> JoinTarget.Wifi(matchedWifi.key)
            manual.isNotEmpty() -> JoinTarget.Manual
            else -> form.value.target
        }
        val needName = form.value.name.isBlank()
        form.update {
            it.copy(
                code = payload.code,
                target = nextTarget,
                manualAddress = if (matchedWifi == null && manual.isNotEmpty()) manual else it.manualAddress,
                error = if (needName) R.string.join_qr_filled else null,
            )
        }
        val updated = form.value
        val targetReady = when (updated.target) {
            null -> false
            JoinTarget.Manual -> updated.manualAddress.isNotBlank()
            else -> true
        }
        if (!updated.busy && updated.name.isNotBlank() && updated.code.length == 6 && targetReady) {
            join()
        }
    }

    /** 搜 30 秒蓝牙设备。 */
    fun searchBluetooth() {
        bluetoothJob?.cancel()
        bluetoothJob = viewModelScope.launch {
            form.update { it.copy(searchingBluetooth = true) }
            withTimeoutOrNull(30_000) {
                c.sync.discoverBluetooth().collect { list -> form.update { it.copy(bluetooth = list) } }
            }
            form.update { it.copy(searchingBluetooth = false) }
        }
    }

    /** 摇了一下手机：找附近开着摇一摇的家庭，只有一个就直接申请。 */
    fun shake() {
        val f = form.value
        if (f.busy || f.joined != null) return
        if (f.name.isBlank()) {
            form.update { it.copy(shakeError = R.string.join_shake_need_name) }
            return
        }
        val open = c.sync.nearby.value.values.filter { it.shaking }.distinctBy { it.familyId }
        when (open.size) {
            0 -> form.update { it.copy(shakeError = R.string.join_shake_none) }
            1 -> knock(open.first())
            else -> form.update { it.copy(shakeChoices = open, shakeError = null) }
        }
    }

    fun knock(target: FamilySync.Nearby) {
        val name = form.value.name.trim()
        viewModelScope.launch {
            form.update { it.copy(busy = true, shakeError = null, shakeChoices = emptyList(), waitingFor = target) }
            val shared = c.items.activeItems().size
            val result = c.sync.knock(target, name)
            form.update { it.copy(waitingFor = null) }
            finish(result, shared, bluetooth = false, viaShake = true)
        }
    }

    fun join() {
        val f = form.value
        val target = f.target ?: return
        viewModelScope.launch {
            form.update { it.copy(busy = true, error = null) }
            val shared = c.items.activeItems().size
            val result = when (target) {
                is JoinTarget.Wifi -> {
                    val near = c.sync.nearby.value[target.key]
                    if (near == null) JoinResult.Failed(IllegalStateException("gone")) else c.sync.joinWifi(near.address, f.code, f.name.trim())
                }
                is JoinTarget.Bluetooth -> {
                    bluetoothJob?.cancel()
                    c.sync.joinBluetooth(target.address, f.code, f.name.trim())
                }
                JoinTarget.Manual -> {
                    val address = parseAddress(f.manualAddress)
                    if (address == null) JoinResult.Failed(IllegalArgumentException("address")) else c.sync.joinWifi(address, f.code, f.name.trim())
                }
            }
            finish(result, shared, bluetooth = target is JoinTarget.Bluetooth)
        }
    }

    private fun finish(result: JoinResult, shared: Int, bluetooth: Boolean, viaShake: Boolean = false) = form.update {
        if (result is JoinResult.Joined) return@update it.copy(busy = false, joined = result.family, sharedCount = shared)
        val message = when (result) {
            JoinResult.WrongCode -> R.string.join_error_wrong_code
            JoinResult.NoInvite -> if (viaShake) R.string.join_error_shake_closed else R.string.join_error_no_invite
            JoinResult.Declined -> R.string.join_error_declined
            JoinResult.NeedsUpgrade -> R.string.join_error_upgrade
            else -> if (bluetooth) R.string.join_error_bluetooth else R.string.join_error_wifi
        }
        if (viaShake) it.copy(busy = false, shakeError = message) else it.copy(busy = false, error = message)
    }

    private fun parseAddress(text: String): InetSocketAddress? {
        val parts = text.split(":")
        val host = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return null
        val port = parts.getOrNull(1)?.toIntOrNull() ?: FamilySync.DEFAULT_PORT
        return runCatching { InetSocketAddress(host, port) }.getOrNull()
    }

    override fun onCleared() {
        bluetoothJob?.cancel()
    }
}

@Composable
fun JoinScreen(
    qrToken: Long? = null,
    onQrConsumed: () -> Unit = {},
    onScanQr: () -> Unit = {},
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val vm = appViewModel { c, _ -> JoinViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val f = state.form
    val c = Xj.colors

    val enableBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (vm.sync.bluetoothOn) vm.searchBluetooth()
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.all { it }) {
            if (vm.sync.bluetoothOn) vm.searchBluetooth() else enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }
    }
    val startBluetooth = {
        when {
            !vm.sync.hasBluetoothPermissions() -> permissions.launch(vm.sync.bluetoothPermissions())
            !vm.sync.bluetoothOn -> enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            else -> vm.searchBluetooth()
        }
    }

    Column(Modifier.fillMaxSize().background(c.ground).imePadding()) {
        BackHeader(stringResource(R.string.join_title), onBack)
        val joined = f.joined
        if (joined != null) {
            Joined(joined, f.sharedCount, onDone)
            return@Column
        }
        val scrollState = rememberScrollState()
        val scope = rememberCoroutineScope()
        var showErrors by rememberSaveable { mutableStateOf(false) }
        var phoneCardY by remember { mutableStateOf(0) }
        var codeCardY by remember { mutableStateOf(0) }

        LaunchedEffect(qrToken) {
            if (qrToken != null) {
                val needName = vm.consumePendingQr()
                onQrConsumed()
                if (needName) scrollState.animateScrollTo(0)
            }
        }

        val missingName = f.name.isBlank()
        val missingPhone = f.target == null
        val missingAddress = f.target == JoinTarget.Manual && f.manualAddress.isBlank()
        val missingCode = f.code.length != 6
        val missingLabels = buildList {
            if (missingName) add(stringResource(R.string.my_name))
            if (missingPhone) add(stringResource(R.string.join_pick_phone))
            else if (missingAddress) add(stringResource(R.string.join_address))
            if (missingCode) add(stringResource(R.string.join_code))
        }
        val bottomHint = if (showErrors && missingLabels.isNotEmpty()) {
            stringResource(R.string.missing_summary, missingLabels.joinToString(stringResource(R.string.name_separator)))
        } else {
            null
        }

        Column(
            Modifier.weight(1f).verticalScroll(scrollState).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            XCard(spacing = 6.dp) {
                FieldLabel(stringResource(R.string.my_name_label), required = true)
                TextInput(f.name, vm::setName, stringResource(R.string.my_name_hint), stringResource(R.string.my_name), isError = showErrors && missingName)
                if (showErrors && missingName) FieldError(stringResource(R.string.error_need_my_name))
            }

            ShakeEffect(enabled = !f.busy) { vm.shake() }
            ShakeCard(f, onTap = vm::shake, onChoose = vm::knock)
            QrCard(enabled = !f.busy, onScanQr = onScanQr)

            XCard(Modifier.onGloballyPositioned { phoneCardY = it.positionInParent().y.toInt() }, spacing = 8.dp) {
                FieldLabel(stringResource(R.string.join_pick_phone), required = true)
                Text(stringResource(R.string.join_pick_phone_hint), fontSize = 13.sp, color = c.textMuted)

                Text(stringResource(R.string.join_same_wifi), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.textSoft, modifier = Modifier.padding(top = 4.dp))
                if (state.inviting.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = c.accent)
                        Text(stringResource(R.string.join_looking), fontSize = 14.sp, color = c.textMuted)
                    }
                } else {
                    state.inviting.forEach { n ->
                        Choice(stringResource(R.string.join_phone_of, n.familyName, n.memberName), f.target == JoinTarget.Wifi(n.key)) { vm.select(JoinTarget.Wifi(n.key)) }
                    }
                }

                XDivider(Modifier.padding(vertical = 4.dp))
                Text(stringResource(R.string.bluetooth), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.textSoft)
                if (f.bluetooth.isEmpty() && !f.searchingBluetooth) {
                    SecondaryButton(stringResource(R.string.join_search_bt), startBluetooth, Modifier.fillMaxWidth(), enabled = vm.sync.hasBluetooth, icon = XjIcons.Search)
                } else {
                    Text(stringResource(R.string.join_pick_bt_hint), fontSize = 13.sp, color = c.textMuted)
                    f.bluetooth.forEach { d ->
                        Choice(if (d.paired) stringResource(R.string.join_bt_paired, d.name) else d.name, f.target == JoinTarget.Bluetooth(d.address)) { vm.select(JoinTarget.Bluetooth(d.address)) }
                    }
                    if (f.searchingBluetooth) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = c.accent)
                            Text(stringResource(R.string.join_searching_bt), fontSize = 14.sp, color = c.textMuted)
                        }
                    } else {
                        Text(
                            stringResource(R.string.join_search_again),
                            Modifier.clickable(role = Role.Button, onClick = startBluetooth).padding(vertical = 10.dp),
                            color = c.link,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                XDivider(Modifier.padding(vertical = 4.dp))
                Choice(stringResource(R.string.join_manual), f.target == JoinTarget.Manual) { vm.select(JoinTarget.Manual) }
                if (f.target == JoinTarget.Manual) {
                    // 手动选中时直接把光标放进地址框；扫码自动填好地址时不抢焦点
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { if (f.manualAddress.isEmpty()) focus.requestFocus() }
                    TextInput(
                        f.manualAddress,
                        vm::setManual,
                        stringResource(R.string.join_address_hint),
                        stringResource(R.string.join_address),
                        KeyboardType.Decimal,
                        Modifier.focusRequester(focus),
                        isError = showErrors && missingAddress,
                    )
                    if (showErrors && missingAddress) FieldError(stringResource(R.string.join_error_address))
                }
                if (showErrors && missingPhone) FieldError(stringResource(R.string.join_error_pick_phone))
            }

            XCard(Modifier.onGloballyPositioned { codeCardY = it.positionInParent().y.toInt() }, spacing = 6.dp) {
                val codeLabel = stringResource(R.string.join_code)
                FieldLabel(codeLabel, required = true)
                BasicTextField(
                    value = f.code,
                    onValueChange = vm::setCode,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    textStyle = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, color = c.text, textAlign = TextAlign.Center, letterSpacing = 12.sp),
                    cursorBrush = SolidColor(c.primary),
                    modifier = Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(12.dp)).background(c.field)
                        .then(if (showErrors && missingCode) Modifier.border(1.5.dp, c.danger, RoundedCornerShape(12.dp)) else Modifier)
                        .semantics { contentDescription = codeLabel },
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (f.code.isEmpty()) Text(stringResource(R.string.join_code_hint), color = c.textMuted, fontSize = 18.sp)
                            inner()
                        }
                    },
                )
                if (showErrors && missingCode) FieldError(stringResource(R.string.join_error_code_length))
                f.error?.let { Text(stringResource(it), fontSize = 14.sp, color = c.expiredFg) }
            }
        }
        BottomActionBar(hint = bottomHint) {
            PrimaryButton(
                stringResource(if (f.busy) R.string.join_joining else R.string.join_button),
                onClick = {
                    if (state.canJoin) {
                        vm.join()
                    } else if (!f.busy) {
                        showErrors = true
                        scope.launch {
                            scrollState.animateScrollTo(
                                when {
                                    missingName -> 0
                                    missingPhone || missingAddress -> phoneCardY
                                    else -> codeCardY
                                }
                            )
                        }
                    }
                },
                Modifier.weight(1f),
                enabled = !f.busy,
            )
        }
    }
}

/** 摇一摇加入：主人打开摇一摇后，在同一个 Wi-Fi 下摇手机就能申请。 */
@Composable
private fun ShakeCard(f: JoinForm, onTap: () -> Unit, onChoose: (FamilySync.Nearby) -> Unit) {
    val c = Xj.colors
    XCard(spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(XjIcons.Shake, background = c.tint, tint = c.accent, size = 52.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.invite_shake), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.text)
                Text(stringResource(R.string.join_shake_text), fontSize = 13.sp, color = c.textMuted)
            }
        }
        when {
            f.waitingFor != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = c.accent)
                Text(stringResource(R.string.join_shake_waiting, f.waitingFor.familyName, f.waitingFor.memberName), fontSize = 14.sp, color = c.textSoft)
            }
            f.shakeChoices.isNotEmpty() -> {
                Text(stringResource(R.string.join_shake_choose), fontSize = 13.sp, color = c.textMuted)
                f.shakeChoices.forEach { n -> Choice(stringResource(R.string.join_phone_of, n.familyName, n.memberName), false) { onChoose(n) } }
            }
            else -> Text(
                stringResource(R.string.join_shake_tap),
                Modifier.clickable(role = Role.Button, onClick = onTap).padding(vertical = 6.dp),
                color = c.link,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        f.shakeError?.let { Text(stringResource(it), fontSize = 14.sp, color = c.expiredFg) }
    }
}

/** 扫码加入：扫家人邀请页上的二维码，一次填好地址和 6 位邀请码。 */
@Composable
private fun QrCard(enabled: Boolean, onScanQr: () -> Unit) {
    val c = Xj.colors
    XCard(spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(XjIcons.QrCode, background = c.tint, tint = c.accent, size = 52.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.join_qr_title), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.text)
                Text(stringResource(R.string.join_qr_text), fontSize = 13.sp, color = c.textMuted)
            }
        }
        SecondaryButton(stringResource(R.string.join_scan_qr), onScanQr, Modifier.fillMaxWidth(), enabled = enabled, icon = XjIcons.QrCode)
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = Xj.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .background(if (selected) c.tint else c.surface).padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = c.primary), modifier = Modifier.padding(12.dp))
        Text(label, fontSize = 15.sp, color = c.text)
    }
}

@Composable
private fun TextInput(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    description: String,
    keyboard: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
) {
    val c = Xj.colors
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        textStyle = TextStyle(fontSize = 16.sp, color = c.text),
        cursorBrush = SolidColor(c.primary),
        modifier = modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(c.field)
            .then(if (isError) Modifier.border(1.5.dp, c.danger, RoundedCornerShape(10.dp)) else Modifier)
            .semantics { contentDescription = description },
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(placeholder, color = c.textMuted, fontSize = 15.sp)
                inner()
            }
        },
    )
}

@Composable
private fun Joined(family: FamilyInfo, sharedCount: Int, onDone: () -> Unit) {
    val c = Xj.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBadge(XjIcons.Check, background = c.primary, tint = c.onPrimary, size = 80.dp)
        Text(stringResource(R.string.join_done_title, family.name), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = c.text, textAlign = TextAlign.Center)
        Text(stringResource(R.string.join_done_text), fontSize = 15.sp, color = c.textMuted, textAlign = TextAlign.Center)
        if (sharedCount > 0) {
            Text(pluralStringResource(R.plurals.join_done_shared, sharedCount, sharedCount), fontSize = 15.sp, color = c.textMuted, textAlign = TextAlign.Center)
        }
        PrimaryButton(stringResource(R.string.join_done_button), onDone, Modifier.fillMaxWidth().padding(top = 12.dp))
    }
}
