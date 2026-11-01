package com.xianji.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.xianji.app.sync.FamilyInfo
import com.xianji.app.sync.SyncJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** 本机在家庭里的身份；没加入家庭时 [family] 为空。 */
data class FamilyPrefs(
    val myId: String = "",
    val myName: String = "",
    val myJoinedAt: Long = 0,
    val family: FamilyInfo? = null,
    /** 家庭群读到哪个时间点，之后别人发的算未读。 */
    val chatReadAt: Long = 0,
) {
    /** 自己的称呼，没设置时显示「我」。 */
    val displayName: String get() = myName.ifBlank { "我" }

    /** 物品的添加人是不是自己。 */
    fun isMe(addedBy: String): Boolean = addedBy == "我" || addedBy == myName
}

private val Context.familyStore by preferencesDataStore(name = "family")

class FamilyRepository(private val context: Context) {
    private object Keys {
        val myId = stringPreferencesKey("my_id")
        val myName = stringPreferencesKey("my_name")
        val myJoinedAt = longPreferencesKey("my_joined_at")
        val family = stringPreferencesKey("family")
        val chatReadAt = longPreferencesKey("chat_read_at")
    }

    val prefs: Flow<FamilyPrefs> = context.familyStore.data.map { p ->
        FamilyPrefs(
            myId = p[Keys.myId] ?: "",
            myName = p[Keys.myName] ?: "",
            myJoinedAt = p[Keys.myJoinedAt] ?: 0,
            family = p[Keys.family]?.let { runCatching { SyncJson.decodeFromString(FamilyInfo.serializer(), it) }.getOrNull() },
            chatReadAt = p[Keys.chatReadAt] ?: 0,
        )
    }

    suspend fun setChatReadAt(at: Long) {
        context.familyStore.edit { it[Keys.chatReadAt] = at }
    }

    /** 第一次调用时生成本机的成员 id。 */
    suspend fun current(): FamilyPrefs {
        val p = prefs.first()
        if (p.myId.isNotEmpty()) return p
        val id = java.util.UUID.randomUUID().toString()
        context.familyStore.edit { it[Keys.myId] = id }
        return p.copy(myId = id)
    }

    suspend fun setFamily(family: FamilyInfo, myName: String, joinedAt: Long) {
        context.familyStore.edit {
            it[Keys.family] = SyncJson.encodeToString(FamilyInfo.serializer(), family)
            it[Keys.myName] = myName
            it[Keys.myJoinedAt] = joinedAt
        }
    }

    suspend fun leave() {
        context.familyStore.edit {
            it.remove(Keys.family)
            it.remove(Keys.myJoinedAt)
        }
    }
}
