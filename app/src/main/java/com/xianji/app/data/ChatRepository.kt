package com.xianji.app.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flatMapLatest
import java.util.UUID

/** 家庭群：消息存在本机，和物品一样在家人手机之间同步。 */
class ChatRepository(private val dao: ChatDao, private val family: FamilyRepository) {
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val localChanges: Flow<Unit> = changes

    fun observeRecent(): Flow<List<ChatMessage>> = dao.observeRecent()
    fun observeLatest(): Flow<ChatMessage?> = dao.observeLatest()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeUnread(): Flow<Int> = family.prefs.flatMapLatest { dao.observeUnread(it.myId, it.chatReadAt) }

    suspend fun send(text: String, mentions: Collection<String>) {
        val me = family.current()
        dao.insert(
            ChatMessage(
                uid = UUID.randomUUID().toString(),
                authorId = me.myId,
                authorName = me.displayName,
                text = text.trim(),
                mentions = mentions.joinToString(","),
                createdAt = System.currentTimeMillis(),
            )
        )
        changes.tryEmit(Unit)
    }

    suspend fun markRead() = family.setChatReadAt(System.currentTimeMillis())
}
