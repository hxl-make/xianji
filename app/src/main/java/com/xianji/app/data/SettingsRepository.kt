package com.xianji.app.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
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
) {
    val timeLabel: String get() = String.format(Locale.ROOT, "%d:%02d", hour, minute)
    fun remindDaysFor(category: Category): Int = remindDays[category] ?: category.defaultRemindDays
}

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val hour = intPreferencesKey("hour")
        val minute = intPreferencesKey("minute")
        val dayOf = booleanPreferencesKey("day_of_reminder")
        val lastSummary = stringPreferencesKey("last_summary_month")
        val askedNotification = booleanPreferencesKey("asked_notification")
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
    )
}
