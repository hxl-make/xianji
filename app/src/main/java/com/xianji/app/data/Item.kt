package com.xianji.app.data

import androidx.annotation.StringRes
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.xianji.app.R
import java.time.LocalDate

enum class Location(@StringRes val label: Int) {
    FRIDGE(R.string.location_fridge),
    FREEZER(R.string.location_freezer),
    PANTRY(R.string.location_pantry),
    MEDICINE_BOX(R.string.location_medicine_box),
    VANITY(R.string.location_vanity),
}

enum class Category(
    @StringRes val label: Int,
    val defaultRemindDays: Int,
    val defaultLocation: Location,
    private val edible: Boolean,
) {
    FOOD(R.string.category_food, 3, Location.FRIDGE, true),
    DRINK(R.string.category_drink, 3, Location.FRIDGE, true),
    MEDICINE(R.string.category_medicine, 30, Location.MEDICINE_BOX, false),
    COSMETIC(R.string.category_cosmetic, 30, Location.VANITY, false),
    OTHER(R.string.category_other, 7, Location.PANTRY, false);

    /** 「吃完了」还是「用完了」。 */
    @get:StringRes val useLabel: Int get() = if (edible) R.string.action_finished_eating else R.string.action_used_up

    /** 已处理记录里的状态：「吃完了」「用完了」。 */
    @get:StringRes val usedState: Int get() = if (edible) R.string.state_eaten else R.string.state_used_up

    /** 标记用完后底部提示的那句话。 */
    @get:StringRes val usedMessage: Int get() = if (edible) R.string.marked_finished_eating else R.string.marked_used_up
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
    val addedBy: String = ME_PLACEHOLDER,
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
    /** 价格（分），这一条一共多少钱；没填为空。吃完／扔掉后保留，用来统计金额。 */
    val priceCents: Long? = null,
    /** 营养按哪种食物算（[com.xianji.app.domain.FoodKind] 的名字）；为空按名称猜，"none" 表示不计。 */
    val food: String? = null,
    /** 每件的净含量（克或毫升）；为空按这种食物的常见包装算。 */
    val grams: Int? = null,
    /** 吃药提醒：每天几点吃，如 "08:00,12:00,18:00"；为空表示不提醒。见 [com.xianji.app.domain.Dose]。 */
    val doseTimes: String? = null,
    /** 每次吃多少，用户填的数，如 "1"、"0.5"。 */
    val doseAmount: String? = null,
    /** 剂量单位，[com.xianji.app.domain.DoseUnit] 的名字。 */
    val doseUnit: String? = null,
    /** 谁吃这个药（成员 id），只有这个人的手机到点提醒。 */
    val doseFor: String? = null,
    /** 谁吃完／扔掉的（成员 id），记录旁边显示这个人的头像；1.3 之前的记录为空，按 [handledBy] 的称呼找。 */
    val handledById: String? = null,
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
    /** 头像照片的文件名（在 PhotoStore 里），没换过头像为空。 */
    val avatar: String? = null,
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
    /** 月度汇报的内容（JSON，见 [com.xianji.app.report.MonthlyReport]），按当前语言显示；普通消息为空。 */
    val content: String? = null,
) {
    val mentionIds: List<String> get() = mentions.split(",").filter { it.isNotBlank() }
    fun mentionsMe(myId: String): Boolean = mentionIds.any { it == myId || it == ALL }

    companion object {
        const val ALL = "*"
        /** 月度汇报这类系统消息的发送人 id。 */
        const val SYSTEM = "xianji"
    }
}

/**
 * 家人给「吃完了」点的赞（全家同步）。每人对每件物品一条，以后改的为准；
 * 取消点赞也留着这条记录（[liked] 为 false），取消才能同步给家人。
 */
@Entity(tableName = "likes", primaryKeys = ["itemUid", "memberId"])
data class Like(
    val itemUid: String,
    val memberId: String,
    /** 点赞人的称呼，通知里用。 */
    val memberName: String,
    val liked: Boolean,
    val updatedAt: Long,
)

/** 家人手机的蓝牙地址，只存在本机，下次直接连过去同步。 */
@Entity(tableName = "bt_peers")
data class BtPeer(
    @PrimaryKey val memberId: String,
    val address: String,
    val seenAt: Long,
)
