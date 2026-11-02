package com.xianji.app.data

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 同步比较用的「修改时间」（混合逻辑时钟）。
 *
 * 两台手机改了同一样东西时以修改时间大的为准。只用系统时间的话，一台手机时间调快了，
 * 它的修改会一直压过家人，删掉的东西也恢复不了。这里每次本机修改取
 * 「系统时间」和「见过的最大修改时间 + 1」中大的那个，同步收到家人的修改时也记下它的时间：
 * 家人在看到那台手机的修改之后再改，时间戳一定更大。各台手机算法一样，合并结果仍然一致。
 *
 * 只用于同步比较（updatedAt）；显示给人看的时间（处理时间、加入时间）仍用系统时间。
 * [seed] 返回本机数据里已有的最大修改时间，第一次用时读一次，App 重启后接着往上走。
 */
class SyncClock(
    private val wall: () -> Long = System::currentTimeMillis,
    private val seed: suspend () -> Long = { 0L },
) {
    private val last = AtomicLong(UNSET)
    private val loading = Mutex()

    /** 本机这一次修改的时间戳。 */
    suspend fun next(): Long {
        ready()
        return last.updateAndGet { maxOf(wall(), it + 1) }
    }

    /** 收到家人的修改时间。 */
    suspend fun observe(time: Long) {
        ready()
        last.accumulateAndGet(time) { a, b -> maxOf(a, b) }
    }

    private suspend fun ready() {
        if (last.get() != UNSET) return
        loading.withLock {
            if (last.get() == UNSET) last.compareAndSet(UNSET, seed())
        }
    }

    private companion object {
        const val UNSET = Long.MIN_VALUE
    }
}
