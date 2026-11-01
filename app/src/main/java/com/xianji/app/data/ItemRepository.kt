package com.xianji.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import java.util.UUID

/**
 * 物品数据的唯一入口。数据存在本机；加入家庭后，由 [com.xianji.app.sync] 在
 * 同一 Wi-Fi 或蓝牙下和家人的手机互相同步。
 */
interface ItemRepository {
    fun observeActive(): Flow<List<Item>>
    fun observeHandled(): Flow<List<Item>>
    fun observeHandledTotal(): Flow<Int>
    fun observeHandledCount(status: ItemStatus, from: Long, to: Long): Flow<Int>
    fun observe(id: Long): Flow<Item?>

    /** 本机改动了物品（同步模块据此通知家人的手机）。 */
    val localChanges: Flow<Unit>

    suspend fun get(id: Long): Item?
    suspend fun activeItems(): List<Item>
    suspend fun countHandled(status: ItemStatus, from: Long, to: Long): Int

    /** 新物品（id 为 0）插入，已有物品更新；返回物品 id。 */
    suspend fun save(item: Item): Long
    suspend fun setStatus(id: Long, status: ItemStatus)
    suspend fun setNotifiedStage(id: Long, stage: Int)
    suspend fun delete(item: Item)
}

/** [myName] 返回自己的称呼，记在「谁吃完／扔掉的」上。 */
class LocalItemRepository(private val dao: ItemDao, private val myName: suspend () -> String) : ItemRepository {
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val localChanges: Flow<Unit> = changes

    override fun observeActive() = dao.observeActive()
    override fun observeHandled() = dao.observeHandled()
    override fun observeHandledTotal() = dao.observeHandledTotal()
    override fun observeHandledCount(status: ItemStatus, from: Long, to: Long) = dao.observeHandledCount(status, from, to)
    override fun observe(id: Long) = dao.observe(id)

    override suspend fun get(id: Long) = dao.get(id)?.takeIf { !it.deleted }
    override suspend fun activeItems() = dao.active()
    override suspend fun countHandled(status: ItemStatus, from: Long, to: Long) = dao.countHandled(status, from, to)

    override suspend fun save(item: Item): Long {
        val stamped = item.copy(uid = item.uid.ifBlank { UUID.randomUUID().toString() }, updatedAt = System.currentTimeMillis())
        val id = if (stamped.id == 0L) dao.insert(stamped) else stamped.id.also { dao.update(stamped) }
        changes.tryEmit(Unit)
        return id
    }

    override suspend fun setStatus(id: Long, status: ItemStatus) {
        val now = System.currentTimeMillis()
        if (status == ItemStatus.ACTIVE) dao.setStatus(id, status, null, null, now)
        else dao.setStatus(id, status, now, myName(), now)
        changes.tryEmit(Unit)
    }

    override suspend fun setNotifiedStage(id: Long, stage: Int) = dao.setNotifiedStage(id, stage)

    override suspend fun delete(item: Item) {
        dao.markDeleted(item.id, System.currentTimeMillis())
        changes.tryEmit(Unit)
    }
}
