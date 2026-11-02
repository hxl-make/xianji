package com.xianji.app

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import java.util.Locale

/** 界面语言：跟随系统，或者固定用中文 / English。 */
enum class AppLanguage(val locale: Locale?) {
    SYSTEM(null),
    CHINESE(Locale.SIMPLIFIED_CHINESE),
    ENGLISH(Locale.ENGLISH),
}

/**
 * App 内切换语言。Activity 不是 AppCompat，用不了 AppCompatDelegate.setApplicationLocales，
 * 所以在 attachBaseContext 里换成带指定语言的 Context，切换后 recreate() 一下。
 * 通知、每天的提醒这些不在界面上的文字，用 [localized] 拿到同一种语言。
 */
object AppLocale {
    @Volatile var language: AppLanguage = AppLanguage.SYSTEM
        private set

    fun set(language: AppLanguage) {
        this.language = language
        Locale.setDefault(language.locale ?: Resources.getSystem().configuration.locales[0])
    }

    fun wrap(base: Context): Context {
        val locale = language.locale ?: return base
        val config = Configuration(base.resources.configuration).apply { setLocales(LocaleList(locale)) }
        return base.createConfigurationContext(config)
    }
}

/** 按 App 里选的语言取文字；跟随系统时就是自己。 */
fun Context.localized(): Context = AppLocale.wrap(this)
