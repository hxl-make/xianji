package com.xianji.app

import android.app.Application
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.room.Room
import com.xianji.app.data.AppDatabase
import com.xianji.app.data.ChatRepository
import com.xianji.app.data.FamilyRepository
import com.xianji.app.data.ItemRepository
import com.xianji.app.data.LocalItemRepository
import com.xianji.app.data.MemberDao
import com.xianji.app.data.PhotoStore
import com.xianji.app.data.ReminderDao
import com.xianji.app.data.SettingsRepository
import com.xianji.app.domain.ScanOutcome
import com.xianji.app.reminder.Notifier
import com.xianji.app.reminder.ReminderScheduler
import com.xianji.app.sync.FamilyManager
import com.xianji.app.sync.FamilySync
import com.xianji.app.sync.RoomSyncStore
import com.xianji.app.sync.SyncPeer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

class XianjiApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifier.createChannel(this)
        container.scope.launch {
            val s = container.settings.current()
            ReminderScheduler.schedule(this@XianjiApp, s.hour, s.minute, replace = false)
        }
        // 只在 App 打开时和家人同步，退到后台就停，不额外耗电
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = container.sync.start()
            override fun onStop(owner: LifecycleOwner) = container.sync.stop()
        })
    }
}

/** 手动依赖注入：整个应用共用的对象都在这里。 */
class AppContainer(val context: Context) {
    private val db = Room.databaseBuilder(context, AppDatabase::class.java, "xianji.db")
        .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4)
        .build()

    val family = FamilyRepository(context)
    val items: ItemRepository = LocalItemRepository(db.itemDao()) { family.prefs.first().displayName }
    val reminderLogs: ReminderDao = db.reminderDao()
    val members: MemberDao = db.memberDao()
    val settings = SettingsRepository(context)
    val photos = PhotoStore(context)
    val chat = ChatRepository(db.chatDao(), family)
    val familyManager = FamilyManager(context, db, family)
    val sync = FamilySync(
        context, family, members,
        SyncPeer(RoomSyncStore(db, photos), familyManager),
        merge(items.localChanges, chat.localChanges),
    )
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 拍照页 → 录入页的一次性交接。 */
    var pendingScan: ScanOutcome? = null
}
