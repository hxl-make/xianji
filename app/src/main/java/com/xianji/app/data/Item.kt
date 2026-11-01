package com.xianji.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate

enum class Location(val label: String) {
    FRIDGE("冰箱"),
    FREEZER("冷冻"),
    PANTRY("常温"),
    MEDICINE_BOX("药箱"),
    VANITY("化妆台"),
}

enum class Category(
    val label: String,
    val defaultRemindDays: Int,
    val defaultLocation: Location,
    private val edible: Boolean,
) {
    FOOD("食品", 3, Location.FRIDGE, true),
    DRINK("饮品", 3, Location.FRIDGE, true),
    MEDICINE("药品", 30, Location.MEDICINE_BOX, false),
    COSMETIC("化妆品", 30, Location.VANITY, false),
    OTHER("其他", 7, Location.PANTRY, false);

    /** 「吃完了」还是「用完了」。 */
    val useLabel: String get() = if (edible) "吃完了" else "用完了"
}

enum class ItemStatus { ACTIVE, USED, DISCARDED }

@Entity(tableName = "items", indices = [Index(value = ["uid"], unique = true)])
data class Item(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 在全家手机之间同步用的 id；本机的 [id] 每台手机不一样。 */
    @ColumnInfo(defaultValue = "''") val uid: String = "",
    val name: String,
    val category: Category,
    val location: Location,
    val quantity: Int = 1,
    val expiryDate: LocalDate,
    val productionDate: LocalDate? = null,
    /** 例如「9 个月」，见 [com.xianji.app.domain.ShelfLife.label]。 */
    val shelfLife: String? = null,
    val remindDays: Int,
    /** 开封后多少天内用完；为空表示不另算。 */
    val openedShelfDays: Int? = null,
    val openedDate: LocalDate? = null,
    val photoPath: String? = null,
    /** 添加人的称呼。 */
    val addedBy: String = "我",
    val createdAt: Long = System.currentTimeMillis(),
    val status: ItemStatus = ItemStatus.ACTIVE,
    val handledAt: Long? = null,
    /** 谁吃完／扔掉的（称呼），家人看记录时知道是谁处理的。 */
    val handledBy: String? = null,
    /** 本机已经提醒到哪一步（不同步），见 [com.xianji.app.domain.reminderStage]。 */
    val notifiedStage: Int = 0,
    /** 最后修改时间；同步时两边都改过，以后改的为准。 */
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
    /** 删除后保留一条记录，删除操作才能同步给家人。 */
    @ColumnInfo(defaultValue = "0") val deleted: Boolean = false,
) {
    val displayName: String get() = if (quantity > 1) "$name × $quantity" else name
}

/** 家庭成员（全家同步）。 */
@Entity(tableName = "members")
data class Member(
    @PrimaryKey val id: String,
    val name: String,
    val joinedAt: Long,
    val updatedAt: Long,
)

/** 家庭群的一条消息。mentions 是被 @ 的成员 id，用逗号分隔，"*" 表示 @所有人。 */
@Entity(tableName = "chat_messages", indices = [Index(value = ["uid"], unique = true)])
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val authorId: String,
    val authorName: String,
    val text: String,
    val mentions: String,
    val createdAt: Long,
) {
    val mentionIds: List<String> get() = mentions.split(",").filter { it.isNotBlank() }
    fun mentionsMe(myId: String): Boolean = mentionIds.any { it == myId || it == ALL }

    companion object {
        const val ALL = "*"
    }
}

/** 家人手机的蓝牙地址，只存在本机，下次直接连过去同步。 */
@Entity(tableName = "bt_peers")
data class BtPeer(
    @PrimaryKey val memberId: String,
    val address: String,
    val seenAt: Long,
)
