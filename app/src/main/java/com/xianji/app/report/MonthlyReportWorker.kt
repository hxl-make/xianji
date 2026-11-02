package com.xianji.app.report

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.xianji.app.AppContainer
import com.xianji.app.XianjiApp
import com.xianji.app.localized
import com.xianji.app.reminder.Notifier
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** 每隔半天看一次：到了新的月份、上个月的汇报还没发，就发到家庭群。所以每月 1 号就会发出来。 */
class MonthlyReportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as XianjiApp).container
        val texts = ReportTexts(applicationContext.localized().resources)
        val posted = runCatching { container.monthlyReporter(texts).postPreviousMonth(LocalDate.now()) }
            .getOrElse { return Result.retry() }
        if (posted != null) Notifier.post(applicationContext, Notifier.ID_CHAT, texts.title(posted), texts.usedLine(posted) + "\n" + texts.wastedLine(posted))
        return Result.success()
    }
}

object MonthlyReportScheduler {
    private const val PERIODIC = "monthly-report"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<MonthlyReportWorker>(12, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}

/** 用本机数据生成月度汇报：家庭人数手动设置的优先，否则按已加入的成员数。 */
fun AppContainer.monthlyReporter(writer: ReportWriter) = MonthlyReporter(
    handledBetween = items::handledBetween,
    household = {
        val p = family.prefs.first()
        MonthlyReporter.Household(p.family?.id, p.people(members.all().size))
    },
    has = chat::has,
    post = chat::post,
    writer = writer,
)
