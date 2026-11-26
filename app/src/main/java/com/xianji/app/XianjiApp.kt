package com.xianji.app

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.room.Room
import com.xianji.app.data.AppDatabase
import com.xianji.app.data.BackupManager
import com.xianji.app.data.Category
import com.xianji.app.data.ChatRepository
import com.xianji.app.data.FamilyRepository
import com.xianji.app.data.ItemRepository
import com.xianji.app.data.LikeRepository
import com.xianji.app.data.LocalItemRepository
import com.xianji.app.data.MemberDao
import com.xianji.app.data.PRIVACY_POLICY_VERSION
import com.xianji.app.data.PhotoStore
import com.xianji.app.data.ReminderDao
import com.xianji.app.data.SettingsRepository
import com.xianji.app.data.SyncClock
import com.xianji.app.domain.RetakeOutcome
import com.xianji.app.domain.ScanOutcome
import com.xianji.app.reminder.MedicineAlarm
import com.xianji.app.reminder.Notifier
import com.xianji.app.reminder.ReminderScheduler
import com.xianji.app.report.MonthlyReportScheduler
import com.xianji.app.sync.FamilyManager
import com.xianji.app.sync.FamilySync
import com.xianji.app.sync.InvitePayload
import com.xianji.app.sync.RoomSyncStore
import com.xianji.app.sync.SyncPeer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

class XianjiApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Activity 的 attachBaseContext 要同步拿到语言，进程启动时先读一次放在内存里
        AppLocale.set(runBlocking { container.settings.current().language })
        Notifier.createChannel(this)
        container.scope.launch {
            val s = container.settings.current()
            ReminderScheduler.schedule(this@XianjiApp, s.hour, s.minute, replace = false)
        }
        MonthlyReportScheduler.schedule(this)
        // 药的提醒时间变了（自己改的或家人同步过来的）就重新排闹钟；App 刚启动时也排一次
        container.scope.launch {
            container.items.observeActive()
                .map { list -> list.filter { it.doseTimes != null }.map { listOf(it.uid, it.doseTimes, it.doseFor, it.status) } }
                .distinctUntilChanged()
                .collect { runCatching { MedicineAlarm.refresh(this@XianjiApp) } }
        }
        // 只在 App 打开时和家人同步，退到后台就停，不额外耗电
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                // 同意隐私政策之前不和家人同步；同意时由 PrivacyGate 启动
                container.scope.launch(Dispatchers.Main) {
                    val accepted = container.settings.current().privacyAccepted >= PRIVACY_POLICY_VERSION
                    if (accepted && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) container.sync.start()
                }
            }
            override fun onStop(owner: LifecycleOwner) = container.sync.stop()
        })
    }
}

/** 手动依赖注入：整个应用共用的对象都在这里。 */
class AppContainer(val context: Context) {
    private val db = Room.databaseBuilder(context, AppDatabase::class.java, "xianji.db")
        .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7)
        .build()

    /** 同步比较用的修改时间，从本机已有数据里最大的修改时间接着往上走，见 [SyncClock]。 */
    private val syncClock = SyncClock(seed = {
        maxOf(db.itemDao().maxUpdatedAt() ?: 0L, db.memberDao().maxUpdatedAt() ?: 0L, db.likeDao().maxUpdatedAt() ?: 0L)
    })

    val family = FamilyRepository(context)
    val items: ItemRepository = LocalItemRepository(db.itemDao(), syncClock) { family.current() }
    val reminderLogs: ReminderDao = db.reminderDao()
    val members: MemberDao = db.memberDao()
    val settings = SettingsRepository(context)
    val photos = PhotoStore(context)
    val chat = ChatRepository(db.chatDao(), family)
    val likes = LikeRepository(db.likeDao(), family, syncClock)
    private val syncStore = RoomSyncStore(db, photos, family, syncClock)
    val familyManager = FamilyManager(context, db, family, photos, syncClock)
    val sync = FamilySync(
        context, family, members,
        SyncPeer(syncStore, familyManager),
        merge(items.localChanges, chat.localChanges, familyManager.localChanges, likes.localChanges),
    )
    val backup = BackupManager(
        store = syncStore,
        getSettings = { settings.current() },
        restoreSettings = { s ->
            val days = s.remindDays.mapNotNull { (k, v) -> runCatching { Category.valueOf(k) to v }.getOrNull() }.toMap()
            settings.restoreBackup(s.hour, s.minute, s.dayOfReminder, days)
            val current = settings.current()
            ReminderScheduler.schedule(context, current.hour, current.minute, replace = true)
        },
        onImported = {
            runCatching { MedicineAlarm.refresh(context) }
            sync.syncNow()
        },
    )
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * 清空本机数据：物品、照片、提醒记录、家庭群都删掉，设置、称呼和头像保留。
     * 已加入家庭的先退出，不然下次同步又会从家人手机上拉回来。
     */
    suspend fun clearLocalData() {
        if (family.prefs.first().family != null) familyManager.leave()
        withContext(Dispatchers.IO) { db.clearAllTables() }
        photos.deleteAllExcept(setOfNotNull(family.prefs.first().myAvatar))
        NotificationManagerCompat.from(context).cancelAll()
    }

    /** 拍照页 → 录入页的一次性交接。 */
    var pendingScan: ScanOutcome? = null

    /** 编辑页重拍/换图 → 录入页的一次性交接。 */
    var pendingRetake: RetakeOutcome? = null

    /** 「我的」页选的照片 → 裁剪头像页的一次性交接。 */
    var pendingAvatar: Bitmap? = null

    /** 扫二维码页 → 加入家庭页的一次性交接。 */
    var pendingQrInvite: InvitePayload? = null
}
