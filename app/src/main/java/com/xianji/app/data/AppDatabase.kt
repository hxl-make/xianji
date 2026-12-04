package com.xianji.app.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

class Converters {
    @TypeConverter fun fromDate(value: LocalDate?): Long? = value?.toEpochDay()
    @TypeConverter fun toDate(value: Long?): LocalDate? = value?.let(LocalDate::ofEpochDay)
    @TypeConverter fun fromCategory(value: Category): String = value.name
    @TypeConverter fun toCategory(value: String): Category = Category.valueOf(value)
    @TypeConverter fun fromLocation(value: Location): String = value.name
    @TypeConverter fun toLocation(value: String): Location = Location.valueOf(value)
    @TypeConverter fun fromStatus(value: ItemStatus): String = value.name
    @TypeConverter fun toStatus(value: String): ItemStatus = ItemStatus.valueOf(value)
    @TypeConverter fun fromKind(value: ReminderKind): String = value.name
    @TypeConverter fun toKind(value: String): ReminderKind = ReminderKind.valueOf(value)
}

@Dao
interface ItemDao {
    @Query("SELECT * FROM items WHERE status = 'ACTIVE' AND deleted = 0")
    fun observeActive(): Flow<List<Item>>

    /** 全部没删除的物品（含正在保存和已处理），供提醒页快捷处理和家庭动态使用。 */
    @Query("SELECT * FROM items WHERE deleted = 0")
    fun observeAllNonDeleted(): Flow<List<Item>>

    @Query("SELECT * FROM items WHERE status != 'ACTIVE' AND deleted = 0 ORDER BY handledAt DESC")
    fun observeHandled(): Flow<List<Item>>

    @Query("SELECT COUNT(*) FROM items WHERE status != 'ACTIVE' AND deleted = 0")
    fun observeHandledTotal(): Flow<Int>

    @Query("SELECT COUNT(*) FROM items WHERE status = :status AND deleted = 0 AND handledAt >= :from AND handledAt < :to")
    fun observeHandledCount(status: ItemStatus, from: Long, to: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM items WHERE status = :status AND deleted = 0 AND handledAt >= :from AND handledAt < :to")
    suspend fun countHandled(status: ItemStatus, from: Long, to: Long): Int

    /** 月度汇报用：这段时间里吃完／扔掉的物品。 */
    @Query("SELECT * FROM items WHERE status != 'ACTIVE' AND deleted = 0 AND handledAt >= :from AND handledAt < :to ORDER BY handledAt")
    suspend fun handledBetween(from: Long, to: Long): List<Item>

    @Query("SELECT * FROM items WHERE id = :id AND deleted = 0")
    fun observe(id: Long): Flow<Item?>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun get(id: Long): Item?

    @Query("SELECT * FROM items WHERE uid = :uid")
    suspend fun getByUid(uid: String): Item?

    @Query("SELECT * FROM items WHERE status = 'ACTIVE' AND deleted = 0")
    suspend fun active(): List<Item>

    @Query("SELECT COUNT(*) FROM items WHERE status = 'ACTIVE' AND deleted = 0")
    suspend fun activeCount(): Int

    /** 同步时把删除记录也发出去。 */
    @Query("SELECT * FROM items")
    suspend fun allForSync(): List<Item>

    @Query("SELECT DISTINCT photoPath FROM items WHERE deleted = 0 AND photoPath IS NOT NULL")
    suspend fun referencedPhotoPaths(): List<String>

    @Query("SELECT MAX(updatedAt) FROM items")
    suspend fun maxUpdatedAt(): Long?

    @Insert
    suspend fun insert(item: Item): Long

    @Update
    suspend fun update(item: Item)

    @Query("UPDATE items SET status = :status, handledAt = :at, handledBy = :by, handledById = :byId, updatedAt = :now WHERE id = :id")
    suspend fun setStatus(id: Long, status: ItemStatus, at: Long?, by: String?, byId: String?, now: Long)

    @Query("UPDATE items SET deleted = 1, photoPath = NULL, updatedAt = :now WHERE id = :id")
    suspend fun markDeleted(id: Long, now: Long)

    @Query("UPDATE items SET notifiedStage = :stage WHERE id = :id")
    suspend fun setNotifiedStage(id: Long, stage: Int)

    /** 加入家庭后，把单机时期的「我」（[com.xianji.app.data.ME_PLACEHOLDER]）改成自己的称呼，家人那边才看得出是谁添加、谁处理的。 */
    @Query(
        "UPDATE items SET addedBy = CASE WHEN addedBy = '我' THEN :name ELSE addedBy END, " +
            "handledBy = CASE WHEN handledBy = '我' THEN :name ELSE handledBy END, updatedAt = :now " +
            "WHERE addedBy = '我' OR handledBy = '我'"
    )
    suspend fun renameAdder(name: String, now: Long)

    /**
     * 改称呼后，把自己添加／处理过的物品上的旧称呼换成新的。updatedAt 只加 1：
     * 家人在这期间改过同一件物品时，以家人的改动为准，这件物品顶多还显示旧称呼。
     */
    @Query(
        "UPDATE items SET addedBy = CASE WHEN addedBy = :oldName THEN :newName ELSE addedBy END, " +
            "handledBy = CASE WHEN handledBy = :oldName THEN :newName ELSE handledBy END, updatedAt = updatedAt + 1 " +
            "WHERE addedBy = :oldName OR handledBy = :oldName"
    )
    suspend fun renamePerson(oldName: String, newName: String)
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY createdAt DESC LIMIT 200")
    fun observeAll(): Flow<List<ReminderLog>>

    @Query("SELECT COUNT(*) FROM reminders WHERE read = 0")
    fun observeUnread(): Flow<Int>

    @Query("SELECT * FROM reminders WHERE kind = 'FAMILY' AND read = 0 ORDER BY createdAt DESC LIMIT 1")
    fun observeFamilyBanner(): Flow<ReminderLog?>

    @Insert
    suspend fun insert(log: ReminderLog): Long

    @Query("UPDATE reminders SET read = 1 WHERE id = :id")
    suspend fun markRead(id: Long)

    @Query("UPDATE reminders SET read = 1")
    suspend fun markAllRead()

    /** 退出家庭后，之前那个家庭的「XX 加入了」横幅不再显示。 */
    @Query("UPDATE reminders SET read = 1 WHERE kind = 'FAMILY'")
    suspend fun markFamilyRead()
}

@Dao
interface MemberDao {
    @Query("SELECT * FROM members ORDER BY joinedAt")
    fun observeAll(): Flow<List<Member>>

    @Query("SELECT * FROM members ORDER BY joinedAt")
    suspend fun all(): List<Member>

    @Query("SELECT * FROM members WHERE id = :id")
    suspend fun get(id: String): Member?

    @Query("SELECT MAX(updatedAt) FROM members")
    suspend fun maxUpdatedAt(): Long?

    @Upsert
    suspend fun upsert(member: Member)

    @Query("DELETE FROM members")
    suspend fun clear()

    @Query("SELECT * FROM bt_peers")
    suspend fun btPeers(): List<BtPeer>

    @Upsert
    suspend fun upsertBtPeer(peer: BtPeer)

    @Query("DELETE FROM bt_peers")
    suspend fun clearBtPeers()
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM (SELECT * FROM chat_messages ORDER BY createdAt DESC LIMIT 500) ORDER BY createdAt")
    fun observeRecent(): Flow<List<ChatMessage>>

    @Query("SELECT * FROM chat_messages ORDER BY createdAt DESC LIMIT 1")
    fun observeLatest(): Flow<ChatMessage?>

    @Query("SELECT COUNT(*) FROM chat_messages WHERE authorId != :myId AND createdAt > :since")
    fun observeUnread(myId: String, since: Long): Flow<Int>

    @Query("SELECT * FROM chat_messages ORDER BY createdAt DESC LIMIT 1000")
    suspend fun recentForSync(): List<ChatMessage>

    @Query("SELECT * FROM chat_messages ORDER BY createdAt, id")
    suspend fun allForBackup(): List<ChatMessage>

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun insert(message: ChatMessage): Long

    @Query("SELECT * FROM chat_messages WHERE uid = :uid")
    suspend fun getByUid(uid: String): ChatMessage?

    @Update
    suspend fun update(message: ChatMessage)

    @Query("DELETE FROM chat_messages")
    suspend fun clear()
}

@Dao
interface LikeDao {
    @Query("SELECT * FROM likes WHERE liked = 1")
    fun observeLiked(): Flow<List<Like>>

    /** 同步时取消的也发出去。 */
    @Query("SELECT * FROM likes")
    suspend fun all(): List<Like>

    @Query("SELECT * FROM likes WHERE itemUid = :itemUid AND memberId = :memberId")
    suspend fun get(itemUid: String, memberId: String): Like?

    @Query("SELECT MAX(updatedAt) FROM likes")
    suspend fun maxUpdatedAt(): Long?

    @Upsert
    suspend fun upsert(like: Like)
}

@Database(entities = [Item::class, ReminderLog::class, Member::class, BtPeer::class, ChatMessage::class, Like::class], version = 7, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun itemDao(): ItemDao
    abstract fun reminderDao(): ReminderDao
    abstract fun memberDao(): MemberDao
    abstract fun chatDao(): ChatDao
    abstract fun likeDao(): LikeDao

    companion object {
        /** 药品加吃药提醒；记下谁吃完的成员 id；新增点赞表。 */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `items` ADD COLUMN `doseTimes` TEXT")
                db.execSQL("ALTER TABLE `items` ADD COLUMN `doseAmount` TEXT")
                db.execSQL("ALTER TABLE `items` ADD COLUMN `doseUnit` TEXT")
                db.execSQL("ALTER TABLE `items` ADD COLUMN `doseFor` TEXT")
                db.execSQL("ALTER TABLE `items` ADD COLUMN `handledById` TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `likes` (`itemUid` TEXT NOT NULL, `memberId` TEXT NOT NULL, `memberName` TEXT NOT NULL, " +
                        "`liked` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`itemUid`, `memberId`))"
                )
            }
        }

        /** 物品加价格、营养种类和净含量；家庭群消息加月度汇报内容。 */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `items` ADD COLUMN `priceCents` INTEGER")
                db.execSQL("ALTER TABLE `items` ADD COLUMN `food` TEXT")
                db.execSQL("ALTER TABLE `items` ADD COLUMN `grams` INTEGER")
                db.execSQL("ALTER TABLE `chat_messages` ADD COLUMN `content` TEXT")
            }
        }

        /** 提醒记录存内容，切换语言后按新语言显示；成员加头像。 */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reminders` ADD COLUMN `content` TEXT")
                db.execSQL("ALTER TABLE `members` ADD COLUMN `avatar` TEXT")
            }
        }

        /** 记下谁吃完／扔掉的。 */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `items` ADD COLUMN `handledBy` TEXT")
            }
        }

        /** 家庭群聊天。 */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `chat_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`uid` TEXT NOT NULL, `authorId` TEXT NOT NULL, `authorName` TEXT NOT NULL, `text` TEXT NOT NULL, " +
                        "`mentions` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_chat_messages_uid` ON `chat_messages` (`uid`)")
            }
        }

        /** 第一版 → 支持家人共享：物品加同步字段，新增成员表和蓝牙地址表。 */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `items` ADD COLUMN `uid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `items` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `items` ADD COLUMN `deleted` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `items` SET `uid` = lower(hex(randomblob(16))), `updatedAt` = `createdAt`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_items_uid` ON `items` (`uid`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `members` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                        "`joinedAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `bt_peers` (`memberId` TEXT NOT NULL, `address` TEXT NOT NULL, " +
                        "`seenAt` INTEGER NOT NULL, PRIMARY KEY(`memberId`))"
                )
            }
        }
    }
}
