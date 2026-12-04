package com.xianji.app.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.xianji.app.XianjiApp
import com.xianji.app.localized
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as XianjiApp).container
        val texts = ReminderTexts(applicationContext.localized())
        val engine = ReminderEngine(container.items, container.reminderLogs, container.settings, texts) { id, title, body ->
            Notifier.post(applicationContext, id, title, body)
        }
        val ok = runCatching { engine.run(LocalDate.now()) }.isSuccess
        if (!inputData.getBoolean(KEY_ONCE, false)) {
            // 无论这次成功与否，都排好明天的检查，提醒链不会断
            val s = container.settings.current()
            ReminderScheduler.schedule(applicationContext, s.hour, s.minute, replace = true)
        }
        return if (ok) Result.success() else Result.failure()
    }

    companion object {
        const val KEY_ONCE = "once"
    }
}

object ReminderScheduler {
    private const val DAILY = "daily-reminder"
    private const val NOW = "reminder-now"

    /** 排到下一个提醒时间点（今天的已过就排明天）。 */
    fun schedule(context: Context, hour: Int, minute: Int, replace: Boolean) {
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(nextReminderDelay(ZonedDateTime.now(), hour, minute))
            .build()
        val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        WorkManager.getInstance(context).enqueueUniqueWork(DAILY, policy, request)
    }

    /** 立即检查一次，不影响每天的定时。 */
    fun runNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInputData(workDataOf(ReminderWorker.KEY_ONCE to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }
}

internal fun nextReminderDelay(now: ZonedDateTime, hour: Int, minute: Int): Duration {
    val today = now.toLocalDate()
    var next = today.atTime(hour, minute).atZone(now.zone)
    if (!next.isAfter(now)) next = today.plusDays(1).atTime(hour, minute).atZone(now.zone)
    return Duration.between(now, next)
}
