package com.xianji.app.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.os.Build
import com.xianji.app.R
import com.xianji.app.XianjiApp
import com.xianji.app.data.Item
import com.xianji.app.domain.Dose
import com.xianji.app.domain.DoseUnit
import com.xianji.app.domain.effectiveExpiry
import com.xianji.app.localized
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 吃药提醒用系统闹钟：只排最近的一次，响了以后给这个时间点要吃的药发通知，再排下一次。
 * 没有精确闹钟的权限时（只有 Android 12 用户能关掉）用不精确的闹钟，系统可能推迟最多一小时。
 */
object MedicineAlarm {
    const val ACTION_DOSE = "com.xianji.app.action.DOSE"
    const val ACTION_TAKEN = "com.xianji.app.action.DOSE_TAKEN"
    const val EXTRA_AT = "at"
    const val EXTRA_NOTIFICATION = "notification"
    const val EXTRA_NOTIFICATION_TAG = "notification_tag"
    private const val REQUEST_ALARM = 1

    /** 闹钟晚了这么久（比如关机、长时间省电）就不补发，免得一下子弹出一堆过时的提醒。 */
    private val STALE = Duration.ofHours(1)

    fun canBeExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** 按数据库里的药重新排下一次提醒：改了药、同步之后、开机或改了系统时间都调用。 */
    suspend fun refresh(context: Context) {
        val container = (context.applicationContext as XianjiApp).container
        val next = Dose.next(container.items.activeItems(), container.family.current().myId, LocalDateTime.now())
        schedule(context, next?.at)
    }

    /** 闹钟响了：[planned] 是这次排的时间点。 */
    suspend fun fire(context: Context, planned: LocalDateTime) {
        val container = (context.applicationContext as XianjiApp).container
        val myId = container.family.current().myId
        val items = container.items.activeItems()
        val now = LocalDateTime.now()
        val stale = Duration.between(planned, now) > STALE
        if (!stale) {
            val res = context.localized().resources
            for (item in Dose.due(items, myId, planned)) {
                Notifier.postDose(context, notificationTag(item), title(res, planned), body(res, item, now.toLocalDate()))
            }
        }
        schedule(context, Dose.next(items, myId, if (stale) now else planned)?.at)
    }

    fun notificationTag(item: Item): String = "dose:${item.uid}"

    fun title(res: Resources, at: LocalDateTime): String = res.getString(R.string.dose_notify_title, Dose.label(at.toLocalTime()))

    fun body(res: Resources, item: Item, today: LocalDate): String {
        val line = res.getString(R.string.dose_notify_body, item.name, amountText(res, item.doseAmount, DoseUnit.of(item.doseUnit)))
        return if (item.effectiveExpiry().isBefore(today)) line + res.getString(R.string.dose_notify_expired) else line
    }

    /** 「1 片」「0.5 片」「2 tablets」；没填剂量时只写单位前面的数字为 1。 */
    fun amountText(res: Resources, amount: String?, unit: DoseUnit): String {
        val shown = amount?.trimEnd('.')?.takeIf { it.isNotEmpty() && it.toDoubleOrNull()?.let { n -> n > 0 } == true } ?: "1"
        val count = if (shown.toDoubleOrNull() == 1.0) 1 else 2
        return res.getString(R.string.dose_amount, shown, res.getQuantityString(unit.label, count))
    }

    private fun schedule(context: Context, at: LocalDateTime?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, MedicineReceiver::class.java).setAction(ACTION_DOSE)
        if (at == null) {
            PendingIntent.getBroadcast(context, REQUEST_ALARM, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
                ?.let(alarms::cancel)
            return
        }
        intent.putExtra(EXTRA_AT, at.toString())
        val pending = PendingIntent.getBroadcast(context, REQUEST_ALARM, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (canBeExact(context)) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
        }
    }
}

/** 吃药闹钟响了、点了「吃过了」，以及开机、改时间、App 升级后重新排闹钟（系统重启会清掉闹钟）。 */
class MedicineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == MedicineAlarm.ACTION_TAKEN) {
            Notifier.cancel(
                context, intent.getIntExtra(MedicineAlarm.EXTRA_NOTIFICATION, 0),
                intent.getStringExtra(MedicineAlarm.EXTRA_NOTIFICATION_TAG),
            )
            return
        }
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val planned = intent.getStringExtra(MedicineAlarm.EXTRA_AT)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
                if (intent.action == MedicineAlarm.ACTION_DOSE && planned != null) {
                    MedicineAlarm.fire(context, planned)
                } else {
                    MedicineAlarm.refresh(context)
                    if (intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED) {
                        val settings = (context.applicationContext as XianjiApp).container.settings.current()
                        ReminderScheduler.schedule(context, settings.hour, settings.minute, replace = true)
                    }
                }
            } finally {
                result.finish()
            }
        }
    }
}
