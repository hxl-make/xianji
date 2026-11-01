package com.xianji.app.ui.family

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.xianji.app.data.Member
import com.xianji.app.sync.FamilySync
import com.xianji.app.ui.appViewModel
import com.xianji.app.ui.components.BackHeader
import com.xianji.app.ui.components.IconBadge
import com.xianji.app.ui.components.SecondaryButton
import com.xianji.app.ui.components.XSwitch
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons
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
    var bluetoothVisible by remember { mutableStateOf(false) }
    var bluetoothName by remember { mutableStateOf(sync.bluetoothName()) }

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
        BackHeader("邀请家人", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AvatarStack(state.members.map { Triple(it.name, it.id, it.id == state.myId) }, size = 52.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("邀请家人加入「${state.familyName}」", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = c.text, textAlign = TextAlign.Center)
                Text(
                    "家人加入后，大家看到同一份物品清单，\n快过期时每个人都会收到提醒",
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
                    Text("摇一摇加入", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
                    Text(
                        if (shakeOpen) "家人摇一摇手机就会来申请，你点「同意」即可" else "打开后，同一个 Wi-Fi 下的家人摇一摇就能申请加入",
                        fontSize = 13.sp,
                        color = c.textMuted,
                    )
                }
                XSwitch(shakeOpen, vm::setShake, Modifier.semantics { contentDescription = "摇一摇加入" })
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("或者用邀请码", fontSize = 13.sp, color = c.textMuted)
                CodeBoxes(state.code.orEmpty())
                Text("这个页面开着时有效", fontSize = 13.sp, color = c.textMuted)
            }

            if (state.newcomers.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = c.accent)
                    Text("等待家人加入…", fontSize = 14.sp, color = c.textMuted)
                }
            } else {
                state.newcomers.forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconBadge(XjIcons.Check, background = c.freshBg, tint = c.freshFg, size = 28.dp)
                        Text("${m.name} 已加入", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.freshFg)
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.ground).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("家人怎么加入", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.text)
                Step(1, "家人打开鲜记 → 家庭 → 加入家人的家庭")
                Step(2, "连着同一个 Wi-Fi：会自动找到「${state.familyName}」，输入上面的邀请码")
                Step(3, if (bluetoothVisible && bluetoothName != null) "没有 Wi-Fi：家人用蓝牙搜索，选「$bluetoothName」" else "没有 Wi-Fi：先开启蓝牙邀请，家人用蓝牙搜索这台手机")
                if (!bluetoothVisible && sync.hasBluetooth) {
                    SecondaryButton("开启蓝牙邀请", startBluetooth, Modifier.fillMaxWidth(), icon = XjIcons.Share)
                } else if (bluetoothVisible) {
                    Text("蓝牙已开启，5 分钟内家人可以搜到这台手机", fontSize = 13.sp, color = c.freshFg)
                }
                val addresses = sync.localAddresses()
                if (addresses.isNotEmpty()) {
                    val suffix = if (state.port == FamilySync.DEFAULT_PORT || state.port == 0) "" else ":${state.port}"
                    Text("自动找不到时，让家人手动输入：${addresses.joinToString("、") { it + suffix }}", fontSize = 12.sp, color = c.textMuted)
                }
            }
        }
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
