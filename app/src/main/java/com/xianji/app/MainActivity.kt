package com.xianji.app

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.xianji.app.ui.AppNav
import com.xianji.app.ui.privacy.PrivacyGate
import com.xianji.app.ui.theme.XianjiTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.localized())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val startTab = intent.getStringExtra(EXTRA_TAB)
        setContent {
            XianjiTheme { DemoCaptionHost { PrivacyGate { AppNav(startTab) } } }
        }
    }

    companion object {
        private const val EXTRA_TAB = "tab"

        /**
         * 切换语言后重开界面，回到 [tab] 这一页。不用 recreate()：重建后的窗口在 Android 15 上
         * 不再画到状态栏和导航栏下面（冷启动没问题），系统栏背后会露出底色。
         */
        fun restart(activity: Activity, tab: String) {
            val intent = Intent(activity, MainActivity::class.java)
                .putExtra(EXTRA_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            activity.startActivity(intent, ActivityOptions.makeCustomAnimation(activity, 0, 0).toBundle())
        }
    }
}
