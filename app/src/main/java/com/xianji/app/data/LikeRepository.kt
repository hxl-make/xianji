package com.xianji.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/** 给家人的「吃完了」点赞。点赞记录全家同步，见 [com.xianji.app.sync.LikeDto]。 */
class LikeRepository(private val dao: LikeDao, private val family: FamilyRepository, private val clock: SyncClock) {
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** 本机点了或取消了赞（同步模块据此通知家人的手机）。 */
    val localChanges: Flow<Unit> = changes

    /** 所有还算数的赞（取消的不算）。 */
    fun observe(): Flow<List<Like>> = dao.observeLiked()

    /** 点赞／取消点赞。时间戳至少比上一次大 1，连点两下也不会被当成同一次。 */
    suspend fun toggle(itemUid: String) {
        val me = family.current()
        val old = dao.get(itemUid, me.myId)
        val at = maxOf(clock.next(), (old?.updatedAt ?: 0) + 1)
        dao.upsert(Like(itemUid, me.myId, me.displayName, liked = old?.liked != true, updatedAt = at))
        changes.tryEmit(Unit)
    }
}
