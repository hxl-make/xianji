package com.xianji.app.ui.family

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.xianji.app.AppContainer
import com.xianji.app.R
import com.xianji.app.data.Member
import com.xianji.app.sync.FamilySync
import com.xianji.app.sync.InviteQr
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.BackHeader
import com.xianji.app.ui.components.IconBadge
import com.xianji.app.ui.components.PrimaryButton
import com.xianji.app.ui.components.SecondaryButton
import com.xianji.app.ui.components.XSwitch
import com.xianji.app.ui.res
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class InviteUi(
    val code: String? = null,
    val familyName: String = "",
    val members: List<Member> = emptyList(),
    val myId: String = "",
    val newcomers: List<Member> = emptyList(),
    val port: Int = 0,
)

/** 页面打开时开始邀请，离开时自动停止，邀请码只在这段时间有效。 */
class InviteViewModel(private val c: AppContainer) : ViewModel() {
    private val openedAt = System.currentTimeMillis()

    init {
        c.sync.startInvite()
    }

    val state: StateFlow<InviteUi> = combine(c.sync.peer.inviteCode, c.family.prefs, c.members.observeAll(), c.sync.wifiPort) { code, p, members, port ->
        InviteUi(code, p.family?.name.orEmpty(), members, p.myId, members.filter { it.joinedAt >= openedAt && it.id != p.myId }, port)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, InviteUi())

    val sync: FamilySync get() = c.sync
    val shakeOpen: StateFlow<Boolean> = c.sync.peer.shakeOpen

    fun setShake(open: Boolean) = c.sync.setShakeOpen(open)

    override fun onCleared() = c.sync.stopInvite()
}

@Composable
fun InviteScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, _ -> InviteViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val shakeOpen by vm.shakeOpen.collectAsStateWithLifecycle()
    val sync = vm.sync
    val c = Xj.colors
    val context = LocalContext.current
    val res = res()
    var bluetoothVisible by remember { mutableStateOf(false) }
    var bluetoothName by remember { mutableStateOf(sync.bluetoothName()) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2_500)
            copied = false
        }
    }

    val addresses = remember(state.port) { sync.localAddresses() }
    val formattedAddresses = remember(addresses, state.port) {
        val suffix = if (state.port == FamilySync.DEFAULT_PORT || state.port == 0) "" else ":${state.port}"
        addresses.map { it + suffix }
    }
    val code = state.code.orEmpty()
    val qrMatrix = remember(code, formattedAddresses, state.familyName) {
        if (code.length == 6) InviteQr.encodeMatrix(InviteQr.buildUri(code, formattedAddresses, state.familyName)) else null
    }

    val discoverable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        bluetoothVisible = result.resultCode != Activity.RESULT_CANCELED
        sync.refreshBluetooth()
        bluetoothName = sync.bluetoothName()
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.all { it }) {
            discoverable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300))
        }
    }
    val startBluetooth = {
        if (sync.hasBluetoothPermissions()) {
            discoverable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300))
        } else {
            permissions.launch(sync.bluetoothPermissions())
        }
    }

    Column(Modifier.fillMaxSize().background(c.surface)) {
        BackHeader(stringResource(R.string.family_invite), onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AvatarStack(state.members.map { it.toAvatarPerson(state.myId) }, size = 52.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.invite_title, state.familyName), fontSize = 21.sp, fontWeight = FontWeight.Bold, color = c.text, textAlign = TextAlign.Center)
                Text(
                    stringResource(R.string.invite_text),
                    fontSize = 14.sp,
                    color = c.textMuted,
                    textAlign = TextAlign.Center,
                )
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (shakeOpen) c.tint else c.ground).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconBadge(XjIcons.Shake, background = if (shakeOpen) c.primary else c.control, tint = if (shakeOpen) c.onPrimary else c.text, size = 44.dp)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.invite_shake), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
                    Text(
                        stringResource(if (shakeOpen) R.string.invite_shake_on else R.string.invite_shake_off),
                        fontSize = 13.sp,
                        color = c.textMuted,
                    )
                }
                val shakeLabel = stringResource(R.string.invite_shake)
                XSwitch(shakeOpen, vm::setShake, Modifier.semantics { contentDescription = shakeLabel })
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.invite_or_code), fontSize = 13.sp, color = c.textMuted)
                CodeBoxes(code)
                Text(stringResource(R.string.invite_code_valid), fontSize = 13.sp, color = c.textMuted)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    stringResource(if (copied) R.string.invite_copied else R.string.invite_copy_code),
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText(res.getString(R.string.join_code), code))
                        copied = true
                    },
                    Modifier.weight(1f),
                    enabled = code.length == 6,
                    icon = if (copied) XjIcons.Check else XjIcons.Copy,
                )
                PrimaryButton(
                    stringResource(R.string.invite_share),
                    onClick = {
                        val sep = res.getString(R.string.name_separator)
                        val addrLine = if (formattedAddresses.isNotEmpty()) {
                            res.getString(R.string.invite_share_address, formattedAddresses.joinToString(sep))
                        } else {
                            ""
                        }
                        val text = res.getString(R.string.invite_share_body, state.familyName, code) + addrLine
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        context.startActivity(Intent.createChooser(send, null))
                    },
                    Modifier.weight(1f),
                    enabled = code.length == 6,
                    icon = XjIcons.Share,
                )
            }

            if (qrMatrix != null) {
                InviteQrCard(qrMatrix)
            }

            if (state.newcomers.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = c.accent)
                    Text(stringResource(R.string.invite_waiting), fontSize = 14.sp, color = c.textMuted)
                }
            } else {
                state.newcomers.forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconBadge(XjIcons.Check, background = c.freshBg, tint = c.freshFg, size = 28.dp)
                        Text(stringResource(R.string.invite_joined, m.name), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.freshFg)
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.ground).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.invite_how), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.text)
                Step(1, stringResource(R.string.invite_step_open))
                Step(2, stringResource(R.string.invite_step_wifi, state.familyName))
                val btName = bluetoothName
                Step(3, if (bluetoothVisible && btName != null) stringResource(R.string.invite_step_bt_visible, btName) else stringResource(R.string.invite_step_bt))
                if (!bluetoothVisible && sync.hasBluetooth) {
                    SecondaryButton(stringResource(R.string.invite_bt_button), startBluetooth, Modifier.fillMaxWidth(), icon = XjIcons.Share)
                } else if (bluetoothVisible) {
                    Text(stringResource(R.string.invite_bt_on), fontSize = 13.sp, color = c.freshFg)
                }
                if (formattedAddresses.isNotEmpty()) {
                    val list = formattedAddresses.joinToString(stringResource(R.string.name_separator))
                    Text(stringResource(R.string.invite_manual_address, list), fontSize = 12.sp, color = c.textMuted)
                }
            }
        }
    }
}

@Composable
private fun InviteQrCard(matrix: Array<BooleanArray>) {
    val c = Xj.colors
    val qrDesc = stringResource(R.string.join_qr_title)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.ground).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(
            Modifier.size(176.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(10.dp)
                .semantics { contentDescription = qrDesc },
        ) {
            val rows = matrix.size
            val cols = matrix.firstOrNull()?.size ?: return@Canvas
            val cell = size.width / cols
            val dark = Color(0xFF1C1E21)
            for (y in 0 until rows) {
                val row = matrix[y]
                for (x in 0 until cols) {
                    if (row[x]) {
                        drawRect(
                            color = dark,
                            topLeft = Offset(x * cell, y * cell),
                            size = Size(cell + 0.5f, cell + 0.5f),
                        )
                    }
                }
            }
        }
        Text(stringResource(R.string.invite_qr_hint), fontSize = 13.sp, color = c.textMuted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Step(n: Int, text: String) {
    val c = Xj.colors
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("$n", Modifier.size(22.dp).clip(CircleShape).background(c.tint), color = c.link, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(text, Modifier.weight(1f), fontSize = 14.sp, color = c.textSoft)
    }
}
