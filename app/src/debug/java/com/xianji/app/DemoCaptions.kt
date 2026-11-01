package com.xianji.app

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat

/**
 * 只在调试版里有：录演示视频时，在界面上方显示功能标题和步骤说明，由电脑通过 adb 广播控制：
 *   adb shell am broadcast -a com.xianji.app.DEMO --es title <base64> --es text <base64>
 *   adb shell am broadcast -a com.xianji.app.DEMO --ez clear true
 * 文字用 base64（UTF-8）传，避免命令行编码问题。正式版里这里是空壳，见 src/release。
 */
@Composable
fun DemoCaptionHost(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var title by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.getBooleanExtra("clear", false)) {
                    title = null
                    return
                }
                intent.getStringExtra("title")?.let { title = decode(it) }
                intent.getStringExtra("text")?.let { text = decode(it) }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(ACTION), ContextCompat.RECEIVER_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }

    val current = title
    // 字幕条是蓝底，状态栏图标改成白色；去掉字幕后恢复
    val view = LocalView.current
    val dark = isSystemInDarkTheme()
    LaunchedEffect(current != null, dark) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = current == null && !dark
    }
    if (current == null) {
        content()
        return
    }
    Column(Modifier.fillMaxSize().background(Color.White)) {
        Column(
            Modifier.fillMaxWidth().background(Color(0xFF0866FF)).statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(current, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (text.isNotBlank()) Text(text, color = Color(0xFFE7F0FF), fontSize = 17.sp, textAlign = TextAlign.Center)
        }
        Box(Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.statusBars)) { content() }
    }
}

private const val ACTION = "com.xianji.app.DEMO"

private fun decode(value: String): String = runCatching { String(Base64.decode(value, Base64.DEFAULT), Charsets.UTF_8) }.getOrDefault(value)
