package com.xianji.app.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.xianji.app.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.Locale

data class Settings(
    val hour: Int = 9,
    val minute: Int = 0,
    val dayOfReminder: Boolean = true,
    val remindDays: Map<Category, Int> = Category.entries.associateWith { it.defaultRemindDays },
    val lastSummaryMonth: String = "",
    val askedNotification: Boolean = false,
    val language: AppLanguage = AppLanguage.SYSTEM,
    /** 已同意的隐私政策版本，0 表示还没同意过。 */
    val privacyAccepted: Int = 0,
) {
    val timeLabel: String get() = String.format(Locale.ROOT, "%d:%02d", hour, minute)
    fun remindDaysFor(category: Category): Int = remindDays[category] ?: category.defaultRemindDays
}

/** 隐私政策的版本；改了政策内容就加一，用户下次打开 App 时要重新同意。 */
const val PRIVACY_POLICY_VERSION = 1

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val hour = intPreferencesKey("hour")
        val minute = intPreferencesKey("minute")
        val dayOf = booleanPreferencesKey("day_of_reminder")
        val lastSummary = stringPreferencesKey("last_summary_month")
        val askedNotification = booleanPreferencesKey("asked_notification")
        val language = stringPreferencesKey("language")
        val privacyAccepted = intPreferencesKey("privacy_accepted")
        fun remind(category: Category) = intPreferencesKey("remind_${category.name}")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): Settings = settings.first()

    suspend fun setTime(hour: Int, minute: Int) = edit {
        it[Keys.hour] = hour
        it[Keys.minute] = minute
    }

    suspend fun setDayOfReminder(enabled: Boolean) = edit { it[Keys.dayOf] = enabled }
    suspend fun setRemindDays(category: Category, days: Int) = edit { it[Keys.remind(category)] = days }
    suspend fun setLastSummaryMonth(month: String) = edit { it[Keys.lastSummary] = month }
    suspend fun setAskedNotification() = edit { it[Keys.askedNotification] = true }
    suspend fun setLanguage(language: AppLanguage) = edit { it[Keys.language] = language.name }
    suspend fun setPrivacyAccepted(version: Int) = edit { it[Keys.privacyAccepted] = version }

    /** 从备份恢复提醒设置，语言和隐私政策同意状态保持本机不变。 */
    suspend fun restoreBackup(hour: Int, minute: Int, dayOf: Boolean, remindDays: Map<Category, Int>) = edit {
        it[Keys.hour] = hour.coerceIn(0, 23)
        it[Keys.minute] = minute.coerceIn(0, 59)
        it[Keys.dayOf] = dayOf
        remindDays.forEach { (cat, days) -> it[Keys.remind(cat)] = days.coerceIn(0, 365) }
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit(block)
    }

    private fun Preferences.toSettings() = Settings(
        hour = this[Keys.hour] ?: 9,
        minute = this[Keys.minute] ?: 0,
        dayOfReminder = this[Keys.dayOf] ?: true,
        remindDays = Category.entries.associateWith { this[Keys.remind(it)] ?: it.defaultRemindDays },
        lastSummaryMonth = this[Keys.lastSummary] ?: "",
        askedNotification = this[Keys.askedNotification] ?: false,
        language = AppLanguage.entries.firstOrNull { it.name == this[Keys.language] } ?: AppLanguage.SYSTEM,
        privacyAccepted = this[Keys.privacyAccepted] ?: 0,
    )
}
