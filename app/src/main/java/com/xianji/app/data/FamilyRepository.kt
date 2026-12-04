package com.xianji.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.xianji.app.sync.FamilyInfo
import com.xianji.app.sync.HouseholdDto
import com.xianji.app.sync.SyncJson
import com.xianji.app.sync.SyncMerge
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * 没设置称呼时，物品的添加人／处理人存成「我」。这是存进数据库和同步给家人的值，
 * 不随界面语言变；显示时换成当前语言的说法。
 */
const val ME_PLACEHOLDER = "我"

/** 本机在家庭里的身份；没加入家庭时 [family] 为空。 */
data class FamilyPrefs(
    val myId: String = "",
    val myName: String = "",
    val myJoinedAt: Long = 0,
    val family: FamilyInfo? = null,
    /** 家庭群读到哪个时间点，之后别人发的算未读。 */
    val chatReadAt: Long = 0,
    /** 自己的头像照片文件名（在 PhotoStore 里），没换过为空。没加入家庭时也能设置。 */
    val myAvatar: String? = null,
    /** 手动设置的家庭人数（全家同步），0 表示按已加入的成员数；[householdAt] 是设置的时间。 */
    val householdSize: Int = 0,
    val householdAt: Long = 0,
) {
    /** 自己的称呼，没设置时是「我」（存储用；界面上显示用 ui 包里的 shownName）。 */
    val displayName: String get() = myName.ifBlank { ME_PLACEHOLDER }

    /** 月度汇报按几个人算：手动设置的优先，否则按已加入的成员数（没加入家庭时是 1）。 */
    fun people(memberCount: Int): Int = if (householdSize > 0) householdSize else memberCount.coerceAtLeast(1)

    /** 物品的添加人是不是自己。 */
    fun isMe(addedBy: String): Boolean = addedBy == ME_PLACEHOLDER || addedBy == myName
}

private val Context.familyStore by preferencesDataStore(name = "family")

class FamilyRepository internal constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.familyStore)
    private object Keys {
        val myId = stringPreferencesKey("my_id")
        val myName = stringPreferencesKey("my_name")
        val myJoinedAt = longPreferencesKey("my_joined_at")
        val family = stringPreferencesKey("family")
        val chatReadAt = longPreferencesKey("chat_read_at")
        val myAvatar = stringPreferencesKey("my_avatar")
        val householdSize = intPreferencesKey("household_size")
        val householdAt = longPreferencesKey("household_at")
    }

    val prefs: Flow<FamilyPrefs> = store.data.map { p ->
        FamilyPrefs(
            myId = p[Keys.myId] ?: "",
            myName = p[Keys.myName] ?: "",
            myJoinedAt = p[Keys.myJoinedAt] ?: 0,
            family = p[Keys.family]?.let { runCatching { SyncJson.decodeFromString(FamilyInfo.serializer(), it) }.getOrNull() },
            chatReadAt = p[Keys.chatReadAt] ?: 0,
            myAvatar = p[Keys.myAvatar],
            householdSize = p[Keys.householdSize] ?: 0,
            householdAt = p[Keys.householdAt] ?: 0,
        )
    }

    /** 设置家庭人数（0 = 按成员数）。 */
    suspend fun setHousehold(size: Int, at: Long) {
        store.edit {
            it[Keys.householdSize] = size.coerceIn(0, MAX_HOUSEHOLD)
            it[Keys.householdAt] = at
        }
    }

    /** 同步用：从没设置过时为空。 */
    suspend fun household(): HouseholdDto? = prefs.first().takeIf { it.householdAt > 0 }?.let { HouseholdDto(it.householdSize, it.householdAt) }

    suspend fun mergeHousehold(remote: HouseholdDto) {
        store.edit { p ->
            val at = p[Keys.householdAt] ?: 0L
            val local = if (at > 0) HouseholdDto(p[Keys.householdSize] ?: 0, at) else null
            if (SyncMerge.remoteWins(local, remote)) {
                p[Keys.householdSize] = remote.size.coerceIn(0, MAX_HOUSEHOLD)
                p[Keys.householdAt] = remote.updatedAt
            }
        }
    }

    suspend fun setChatReadAt(at: Long) {
        store.edit { it[Keys.chatReadAt] = at }
    }

    /** 第一次调用时生成本机的成员 id。 */
    suspend fun current(): FamilyPrefs {
        val p = prefs.first()
        if (p.myId.isNotEmpty()) return p
        store.edit {
            if (it[Keys.myId].isNullOrEmpty()) it[Keys.myId] = java.util.UUID.randomUUID().toString()
        }
        return prefs.first()
    }

    suspend fun setMyName(name: String) {
        store.edit { it[Keys.myName] = name }
    }

    suspend fun setMyAvatar(name: String?) {
        store.edit { if (name == null) it.remove(Keys.myAvatar) else it[Keys.myAvatar] = name }
    }

    suspend fun setFamily(family: FamilyInfo, myName: String, joinedAt: Long) {
        store.edit {
            it[Keys.family] = SyncJson.encodeToString(FamilyInfo.serializer(), family)
            it[Keys.myName] = myName
            it[Keys.myJoinedAt] = joinedAt
        }
    }

    suspend fun leave() {
        store.edit {
            it.remove(Keys.family)
            it.remove(Keys.myJoinedAt)
            it.remove(Keys.householdSize)
            it.remove(Keys.householdAt)
        }
    }

    companion object {
        const val MAX_HOUSEHOLD = 20
    }
}
