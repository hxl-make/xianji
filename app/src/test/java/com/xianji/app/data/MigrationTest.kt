package com.xianji.app.data

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager

/**
 * 数据库升级 5 → 6 → 7：在电脑上的 SQLite 里建一个版本 5 的库，跑一遍迁移，
 * 再和 Room 为最新版本生成的建表语句建出来的表逐列比较（Room 打开数据库时就是这么校验的）。
 */
class MigrationTest {
    private val opened = mutableListOf<Connection>()

    @After fun close() = opened.forEach { it.close() }

    private fun memoryDb(): Connection = DriverManager.getConnection("jdbc:sqlite::memory:").also { opened += it }

    /** 迁移只用到 execSQL，其余方法用不到。 */
    private fun Connection.asSupport(): SupportSQLiteDatabase = Proxy.newProxyInstance(
        SupportSQLiteDatabase::class.java.classLoader, arrayOf(SupportSQLiteDatabase::class.java),
    ) { _, method, args ->
        when (method.name) {
            "execSQL" -> createStatement().use { it.execute(args!![0] as String) }.let { null }
            else -> throw UnsupportedOperationException(method.name)
        }
    } as SupportSQLiteDatabase

    private fun Connection.exec(sql: String) = createStatement().use { it.execute(sql) }

    /** PRAGMA table_info：列名 → (类型, 非空, 默认值, 主键)。 */
    private fun Connection.columns(table: String): Map<String, List<Any?>> = createStatement().use { st ->
        st.executeQuery("PRAGMA table_info(`$table`)").use { rs ->
            buildMap {
                while (rs.next()) put(rs.getString("name"), listOf(rs.getString("type"), rs.getInt("notnull"), rs.getString("dflt_value"), rs.getInt("pk")))
            }
        }
    }

    /** Room 按当前实体生成的代码（构建时 ksp 生成在构建目录里），从测试类所在的构建目录往上找。 */
    private val generated: String by lazy {
        var dir: File? = File(javaClass.protectionDomain!!.codeSource.location.toURI())
        while (dir != null) {
            val f = File(dir, "generated/ksp/debug/java/com/xianji/app/data/AppDatabase_Impl.java")
            if (f.isFile) return@lazy f.readText()
            dir = dir.parentFile
        }
        error("找不到 Room 生成的 AppDatabase_Impl.java")
    }

    private fun roomCreateSql(table: String): String =
        Regex("""execSQL\("(CREATE TABLE IF NOT EXISTS `$table` [^"]*)"\)""").find(generated)?.groupValues?.get(1)
            ?: error("生成的代码里没有 $table 的建表语句")

    @Test fun roomExpectsTheLatestVersion() {
        val version = Regex("""RoomOpenHelper\.Delegate\((\d+)\)""").find(generated)!!.groupValues[1].toInt()
        assertEquals(AppDatabase.MIGRATION_6_7.endVersion, version)
    }

    @Test fun migrationsFormAChainToTheCurrentVersion() {
        val chain = listOf(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7)
        chain.zipWithNext().forEach { (a, b) -> assertEquals(a.endVersion, b.startVersion) }
        assertEquals(1, chain.first().startVersion)
        assertEquals(7, chain.last().endVersion)
    }

    @Test fun migrates5To7LikeAFreshInstall() {
        val old = memoryDb()
        old.exec(V5_ITEMS)
        old.exec("CREATE UNIQUE INDEX IF NOT EXISTS `index_items_uid` ON `items` (`uid`)")
        old.exec(V5_CHAT)
        old.exec(
            "INSERT INTO items (uid, name, category, location, quantity, expiryDate, remindDays, addedBy, createdAt, status, handledAt, handledBy, notifiedStage, updatedAt, deleted) " +
                "VALUES ('u1', '纯牛奶', 'FOOD', 'FRIDGE', 2, 20400, 3, '妈妈', 1, 'USED', 5, '爸爸', 0, 5, 0)"
        )
        old.exec("INSERT INTO chat_messages (uid, authorId, authorName, text, mentions, createdAt) VALUES ('m1', 'a', '妈妈', '吃饭啦', '', 1)")

        AppDatabase.MIGRATION_5_6.migrate(old.asSupport())
        AppDatabase.MIGRATION_6_7.migrate(old.asSupport())

        val fresh = memoryDb()
        fresh.exec(roomCreateSql("items"))
        fresh.exec(roomCreateSql("chat_messages"))
        fresh.exec(roomCreateSql("likes"))
        assertEquals(fresh.columns("items"), old.columns("items"))
        assertEquals(fresh.columns("chat_messages"), old.columns("chat_messages"))
        assertEquals(fresh.columns("likes"), old.columns("likes"))
        assertTrue("items 应该有吃药提醒列", "doseTimes" in old.columns("items"))
        assertTrue("items 应该有价格列", "priceCents" in old.columns("items"))

        // 原来的数据还在，新加的列是空的（没填价格）
        old.createStatement().use { st ->
            st.executeQuery("SELECT name, quantity, handledBy, priceCents, food, grams, doseTimes, handledById FROM items WHERE uid = 'u1'").use { rs ->
                assertTrue(rs.next())
                assertEquals("纯牛奶", rs.getString("name"))
                assertEquals(2, rs.getInt("quantity"))
                assertEquals("爸爸", rs.getString("handledBy"))
                assertNull(rs.getObject("priceCents"))
                assertNull(rs.getObject("food"))
                assertNull(rs.getObject("grams"))
                assertNull(rs.getObject("doseTimes"))
                assertNull(rs.getObject("handledById"))
            }
            st.executeQuery("SELECT text, content FROM chat_messages WHERE uid = 'm1'").use { rs ->
                assertTrue(rs.next())
                assertEquals("吃饭啦", rs.getString("text"))
                assertNull(rs.getObject("content"))
            }
        }
        // 升级后能存价格
        old.exec("UPDATE items SET priceCents = 1250, food = 'MILK', grams = 250 WHERE uid = 'u1'")
        // 能存吃药提醒和点赞
        old.exec("UPDATE items SET doseTimes = '08:00,20:00', doseAmount = '1', doseUnit = 'TABLET', doseFor = 'm1' WHERE uid = 'u1'")
        old.exec("INSERT INTO likes (itemUid, memberId, memberName, liked, updatedAt) VALUES ('u1', 'm2', '妈妈', 1, 9)")
    }

    private companion object {
        /** 版本 5 的建表语句（Room 为版本 5 生成的，1.2 之后的版本）。 */
        const val V5_ITEMS = "CREATE TABLE IF NOT EXISTS `items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uid` TEXT NOT NULL DEFAULT '', " +
            "`name` TEXT NOT NULL, `category` TEXT NOT NULL, `location` TEXT NOT NULL, `quantity` INTEGER NOT NULL, `expiryDate` INTEGER NOT NULL, " +
            "`productionDate` INTEGER, `shelfLife` TEXT, `remindDays` INTEGER NOT NULL, `openedShelfDays` INTEGER, `openedDate` INTEGER, " +
            "`photoPath` TEXT, `addedBy` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `status` TEXT NOT NULL, `handledAt` INTEGER, `handledBy` TEXT, " +
            "`notifiedStage` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL DEFAULT 0, `deleted` INTEGER NOT NULL DEFAULT 0)"
        const val V5_CHAT = "CREATE TABLE IF NOT EXISTS `chat_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uid` TEXT NOT NULL, " +
            "`authorId` TEXT NOT NULL, `authorName` TEXT NOT NULL, `text` TEXT NOT NULL, `mentions` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
    }
}
