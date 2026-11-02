package com.xianji.app.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 家庭信息。secret 是全家共享的密钥，只在加入时通过加密通道发一次。 */
@Serializable
data class FamilyInfo(val id: String, val name: String, val secret: String, val ownerId: String)

/**
 * avatar 是头像照片的文件名，照片内容和物品照片一样另外传。
 * 1.2 及以前的版本没有这一项：它们收到时会忽略，发来的成员记录里头像为空，见 [SyncMerge.remoteWins]。
 */
@Serializable
data class MemberDto(val id: String, val name: String, val joinedAt: Long, val updatedAt: Long, val avatar: String? = null)

@Serializable
data class ItemDto(
    val uid: String,
    val name: String,
    val category: String,
    val location: String,
    val quantity: Int,
    /** 日期都用 epochDay。 */
    val expiry: Long,
    val production: Long? = null,
    val shelfLife: String? = null,
    val remindDays: Int,
    val openedShelfDays: Int? = null,
    val opened: Long? = null,
    /** 照片文件名，内容另外传。 */
    val photo: String? = null,
    val addedBy: String,
    val createdAt: Long,
    val status: String,
    val handledAt: Long? = null,
    /** 谁吃完／扔掉的；旧版本发来的没有这一项。 */
    val handledBy: String? = null,
    val updatedAt: Long,
    val deleted: Boolean = false,
    /** 价格（分）、营养种类、每件净含量，见 [com.xianji.app.data.Item]。 */
    val priceCents: Long? = null,
    val food: String? = null,
    val grams: Int? = null,
    /** 吃药提醒（每天几点、每次多少、谁吃），见 [com.xianji.app.data.Item]。 */
    val doseTimes: String? = null,
    val doseAmount: String? = null,
    val doseUnit: String? = null,
    val doseFor: String? = null,
    /** 谁吃完／扔掉的成员 id。 */
    val handledById: String? = null,
    /**
     * 发送方认识的字段版本。1.2 及以前没有这一项（按 1 算），也不认识价格这几项：
     * 它们改过的物品发过来时价格为空，合并时要保留本机的，不能把价格冲掉。
     */
    val fields: Int = 1,
) {
    companion object {
        /** 本版本的字段版本：2 = 有价格、营养种类、净含量；3 = 有吃药提醒、处理人 id。 */
        const val FIELDS = 3
    }
}

/** 一条点赞，见 [com.xianji.app.data.Like]。 */
@Serializable
data class LikeDto(val itemUid: String, val memberId: String, val memberName: String, val liked: Boolean, val updatedAt: Long)

/** 家庭群的一条消息。mentions 是被 @ 的成员 id，"*" 表示 @所有人。content 是月度汇报的内容，旧版本没有，只显示 text。 */
@Serializable
data class MessageDto(
    val uid: String,
    val authorId: String,
    val authorName: String,
    val text: String,
    val mentions: List<String> = emptyList(),
    val createdAt: Long,
    val content: String? = null,
)

/** 手动设置的家庭人数（月度汇报按这个算推荐摄入量）；size 为 0 表示按成员数。以后改的为准。 */
@Serializable
data class HouseholdDto(val size: Int, val updatedAt: Long)

@Serializable
sealed interface Msg

@Serializable @SerialName("hello")
data class Hello(
    val v: Int,
    val purpose: String,
    /** 本次会话的临时公钥（ECDH）。 */
    val pub: String,
    val nonce: String,
    val member: String,
    val family: String? = null,
    /** 邀请码加入时的 SPAKE2 点（见 [Spake2]）。1.3 之前的版本没有这一项，用的是能被离线试码的旧做法，新版本不再接受。 */
    val pake: String? = null,
) : Msg

/** proof 是 1.3 之前的旧做法（邀请码的 HMAC），新版本不再发送也不再检查，留着只为能解析旧版本发来的消息。 */
@Serializable @SerialName("join")
data class JoinRequest(val proof: String = "", val member: MemberDto) : Msg

@Serializable @SerialName("welcome")
data class Welcome(val family: FamilyInfo) : Msg

@Serializable @SerialName("reject")
data class Reject(val reason: String) : Msg

@Serializable @SerialName("state")
data class State(
    val members: List<MemberDto>,
    val items: List<ItemDto>,
    val want: List<String> = emptyList(),
    val messages: List<MessageDto> = emptyList(),
    /** 旧版本没有这一项。 */
    val household: HouseholdDto? = null,
    /** 1.3 之前的版本没有这一项，收到时会忽略。 */
    val likes: List<LikeDto> = emptyList(),
) : Msg

@Serializable @SerialName("photos")
data class Photos(val files: Map<String, String> = emptyMap(), val want: List<String> = emptyList()) : Msg

val SyncJson = Json {
    classDiscriminator = "t"
    ignoreUnknownKeys = true
    encodeDefaults = true
}
