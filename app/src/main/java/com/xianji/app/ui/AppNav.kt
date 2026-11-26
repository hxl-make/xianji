package com.xianji.app.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.xianji.app.R
import com.xianji.app.XianjiApp
import com.xianji.app.domain.RetakeOutcome
import com.xianji.app.ui.alerts.AlertsScreen
import com.xianji.app.ui.components.BottomBar
import com.xianji.app.ui.components.Tab
import com.xianji.app.ui.detail.DetailScreen
import com.xianji.app.ui.edit.EditScreen
import com.xianji.app.ui.family.ChatScreen
import com.xianji.app.ui.family.FamilyScreen
import com.xianji.app.ui.family.InviteScreen
import com.xianji.app.ui.family.JoinScreen
import com.xianji.app.ui.home.HomeScreen
import com.xianji.app.ui.me.AboutScreen
import com.xianji.app.ui.privacy.PrivacyPolicyScreen
import com.xianji.app.ui.me.AvatarCropScreen
import com.xianji.app.ui.me.HistoryScreen
import com.xianji.app.ui.me.MeScreen
import com.xianji.app.ui.scan.ScanMode
import com.xianji.app.ui.scan.ScanScreen
import com.xianji.app.ui.theme.Xj
import com.xianji.app.ui.theme.XjIcons

private object Routes {
    const val HOME = "home"
    const val ALERTS = "alerts"
    const val FAMILY = "family"
    const val ME = "me"
    const val HISTORY = "history"
    const val ABOUT = "about"
    const val PRIVACY = "privacy"
    const val AVATAR = "avatar"
    const val INVITE = "invite"
    const val JOIN = "join"
    const val CHAT = "chat"
    const val SCAN = "scan?mode={mode}"
    const val EDIT = "edit?itemId={itemId}"
    const val DETAIL = "detail/{itemId}"

    fun scan(mode: ScanMode) = "scan?mode=${mode.name.lowercase()}"
    fun edit(id: Long? = null) = if (id == null) "edit" else "edit?itemId=$id"
    fun detail(id: Long) = "detail/$id"
}

private const val RETAKE_TOKEN = "retake_token"
private const val QR_TOKEN = "qr_token"

private val TABS = listOf(
    Tab(Routes.HOME, R.string.tab_home, XjIcons.Home),
    Tab(Routes.ALERTS, R.string.tab_alerts, XjIcons.Bell),
    Tab(Routes.FAMILY, R.string.tab_family, XjIcons.Users),
    Tab(Routes.ME, R.string.tab_me, XjIcons.User),
)

@Composable
fun AppNav(startTab: String? = null) {
    val nav = rememberNavController()
    val container = (LocalContext.current.applicationContext as XianjiApp).container
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    fun openTab(target: String) = nav.navigate(target) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    // 切换语言重开界面后回到原来那一页（只跳一次，转屏不再跳）
    var startTabOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!startTabOpened && startTab != null && TABS.any { it.route == startTab }) openTab(startTab)
        startTabOpened = true
    }

    val unreadChat by container.chat.observeUnread().collectAsStateWithLifecycle(0)
    val pendingJoin by container.familyManager.pendingJoin.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = Xj.colors.ground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (TABS.any { it.route == route }) {
                BottomBar(
                    TABS, route,
                    onTab = ::openTab,
                    onScan = { nav.navigate(Routes.scan(ScanMode.DATE)) },
                    badges = mapOf(Routes.FAMILY to unreadChat),
                )
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(padding),
            enterTransition = { fadeIn(tween(160)) },
            exitTransition = { fadeOut(tween(120)) },
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenItem = { nav.navigate(Routes.detail(it)) },
                    onOpenAlerts = { openTab(Routes.ALERTS) },
                    onScan = { nav.navigate(Routes.scan(ScanMode.DATE)) },
                )
            }
            composable(Routes.ALERTS) {
                AlertsScreen(
                    onOpenSettings = { openTab(Routes.ME) },
                    onOpenHome = { openTab(Routes.HOME) },
                    onOpenItem = { nav.navigate(Routes.detail(it)) },
                )
            }
            composable(Routes.FAMILY) {
                FamilyScreen(
                    onInvite = { nav.navigate(Routes.INVITE) },
                    onJoin = { nav.navigate(Routes.JOIN) },
                    onChat = { nav.navigate(Routes.CHAT) },
                )
            }
            composable(Routes.CHAT) { ChatScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.INVITE) { InviteScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.JOIN) { e ->
                val qrToken by e.savedStateHandle.getStateFlow<Long?>(QR_TOKEN, null).collectAsStateWithLifecycle()
                JoinScreen(
                    qrToken = qrToken,
                    onQrConsumed = { e.savedStateHandle[QR_TOKEN] = null },
                    onScanQr = { nav.navigate(Routes.scan(ScanMode.QR)) },
                    onBack = { nav.popBackStack() },
                    onDone = { nav.popBackStack() },
                )
            }
            composable(Routes.ME) {
                MeScreen(
                    tab = Routes.ME,
                    onOpenHistory = { nav.navigate(Routes.HISTORY) },
                    onOpenAbout = { nav.navigate(Routes.ABOUT) },
                    onCropAvatar = { nav.navigate(Routes.AVATAR) },
                )
            }
            composable(Routes.AVATAR) { AvatarCropScreen(onDone = { nav.popBackStack() }) }
            composable(Routes.HISTORY) { HistoryScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.ABOUT) { AboutScreen(onBack = { nav.popBackStack() }, onOpenPrivacy = { nav.navigate(Routes.PRIVACY) }) }
            composable(Routes.PRIVACY) { PrivacyPolicyScreen(onBack = { nav.popBackStack() }) }

            composable(Routes.SCAN, arguments = listOf(navArgument("mode") { type = NavType.StringType; defaultValue = "date" })) { e ->
                val mode = when (e.arguments?.getString("mode")) {
                    "photo" -> ScanMode.PHOTO
                    "rescan" -> ScanMode.RESCAN
                    "qr" -> ScanMode.QR
                    else -> ScanMode.DATE
                }
                ScanScreen(
                    mode = mode,
                    onClose = { nav.popBackStack() },
                    onResult = { outcome ->
                        if (mode == ScanMode.DATE) {
                            container.pendingScan = outcome
                            nav.navigate(Routes.edit()) { popUpTo(Routes.SCAN) { inclusive = true } }
                        } else {
                            container.pendingRetake = RetakeOutcome(outcome, rescanDate = mode == ScanMode.RESCAN)
                            nav.previousBackStackEntry?.savedStateHandle?.set(RETAKE_TOKEN, System.nanoTime())
                            nav.popBackStack()
                        }
                    },
                    onManual = {
                        container.pendingScan = null
                        nav.navigate(Routes.edit()) { popUpTo(Routes.SCAN) { inclusive = true } }
                    },
                    onQrResult = { payload ->
                        container.pendingQrInvite = payload
                        nav.previousBackStackEntry?.savedStateHandle?.set(QR_TOKEN, System.nanoTime())
                        nav.popBackStack()
                    },
                )
            }

            composable(Routes.EDIT, arguments = listOf(navArgument("itemId") { type = NavType.LongType; defaultValue = -1L })) { e ->
                val retakeToken by e.savedStateHandle.getStateFlow<Long?>(RETAKE_TOKEN, null).collectAsStateWithLifecycle()
                EditScreen(
                    itemId = e.arguments?.getLong("itemId")?.takeIf { it > 0 },
                    retakeToken = retakeToken,
                    onRetakeConsumed = { e.savedStateHandle[RETAKE_TOKEN] = null },
                    onBack = { nav.popBackStack() },
                    onTakePhoto = { nav.navigate(Routes.scan(ScanMode.PHOTO)) },
                    onRescanDate = { nav.navigate(Routes.scan(ScanMode.RESCAN)) },
                )
            }

            composable(Routes.DETAIL, arguments = listOf(navArgument("itemId") { type = NavType.LongType })) { e ->
                DetailScreen(
                    itemId = e.arguments?.getLong("itemId") ?: 0L,
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate(Routes.edit(it)) },
                )
            }
        }
    }

    // 有人摇一摇申请加入：在任何页面都弹出来让主人确认
    pendingJoin?.let { request ->
        AlertDialog(
            onDismissRequest = { },
            icon = { Icon(XjIcons.Shake, null, tint = Xj.colors.accent) },
            title = { Text(stringResource(R.string.join_request_title, request.member.name, request.familyName)) },
            text = { Text(stringResource(R.string.join_request_text)) },
            confirmButton = { TextButton(onClick = { request.approve() }) { Text(stringResource(R.string.join_request_allow)) } },
            dismissButton = { TextButton(onClick = { request.decline() }) { Text(stringResource(R.string.join_request_decline)) } },
        )
    }
}
