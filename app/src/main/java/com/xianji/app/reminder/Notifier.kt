package com.xianji.app.reminder

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.xianji.app.MainActivity
import com.xianji.app.R
import com.xianji.app.localized

object Notifier {
    private const val CHANNEL_ID = "expiry"
    const val ID_ITEMS = 1001
    const val ID_FAMILY = 2000
    const val ID_CHAT = 3001
    const val ID_SHAKE = 3002
    const val ID_LIKE = 3003
    /** 每种药用独立 tag，与固定编号共同标识通知。 */
    const val ID_DOSE = 4000
    /** 吃药提醒单独一个类别，重要程度高（会弹出横幅），用户也能在系统设置里单独关掉。 */
    private const val DOSE_CHANNEL_ID = "medicine"

    fun cancel(context: Context, id: Int, tag: String? = null) = NotificationManagerCompat.from(context).cancel(tag, id)

    /** 切换语言后再调一次，系统设置里的通知类别名称也跟着换。 */
    fun createChannel(context: Context) {
        val res = context.localized().resources
        val channel = NotificationChannel(CHANNEL_ID, res.getString(R.string.channel_name), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = res.getString(R.string.channel_description)
        }
        val dose = NotificationChannel(DOSE_CHANNEL_ID, res.getString(R.string.channel_dose_name), NotificationManager.IMPORTANCE_HIGH).apply {
            description = res.getString(R.string.channel_dose_description)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(channel, dose))
    }

    /** 吃药提醒，带「吃过了」按钮，点了就收起这条通知。 */
    @SuppressLint("MissingPermission") // canPost 已检查
    fun postDose(context: Context, tag: String, title: String, body: String) {
        if (!canPost(context)) return
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val taken = PendingIntent.getBroadcast(
            context, ID_DOSE,
            Intent(context, MedicineReceiver::class.java).setAction(MedicineAlarm.ACTION_TAKEN)
                .setData(Uri.fromParts("xianji-dose", tag, null))
                .putExtra(MedicineAlarm.EXTRA_NOTIFICATION, ID_DOSE)
                .putExtra(MedicineAlarm.EXTRA_NOTIFICATION_TAG, tag),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, DOSE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setColor(ContextCompat.getColor(context, R.color.brand_green))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .addAction(0, context.localized().resources.getString(R.string.dose_taken), taken)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(tag, ID_DOSE, notification)
    }

    fun canPost(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    @SuppressLint("MissingPermission") // canPost 已检查
    fun post(context: Context, id: Int, title: String, body: String) {
        if (!canPost(context)) return
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setColor(ContextCompat.getColor(context, R.color.brand_green))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}
