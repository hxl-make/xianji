package com.xianji.app.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 家庭信息。secret 是全家共享的密钥，只在加入时通过加密通道发一次。 */
@Serializable
data class FamilyInfo(val id: String, val name: String, val secret: String, val ownerId: String)

@Serializable
data class MemberDto(val id: String, val name: String, val joinedAt: Long, val updatedAt: Long)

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
)

/** 家庭群的一条消息。mentions 是被 @ 的成员 id，"*" 表示 @所有人。 */
@Serializable
data class MessageDto(
    val uid: String,
    val authorId: String,
    val authorName: String,
    val text: String,
    val mentions: List<String> = emptyList(),
    val createdAt: Long,
)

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
) : Msg

@Serializable @SerialName("join")
data class JoinRequest(val proof: String, val member: MemberDto) : Msg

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
) : Msg

@Serializable @SerialName("photos")
data class Photos(val files: Map<String, String> = emptyMap(), val want: List<String> = emptyList()) : Msg

val SyncJson = Json {
    classDiscriminator = "t"
    ignoreUnknownKeys = true
    encodeDefaults = true
}
