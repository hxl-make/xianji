package com.xianji.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import com.xianji.app.sync.HouseholdDto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FamilyRepositoryTest {
    @Test fun simultaneousFirstReadsReturnOnePersistedMemberId() = runBlocking {
        val store = MemoryStore()
        val bothRead = CompletableDeferred<Unit>()
        var reads = 0
        store.onRead = {
            if (++reads <= 2) {
                if (reads == 2) bothRead.complete(Unit)
                bothRead.await()
            }
        }
        val repository = FamilyRepository(store)
        val first = async { repository.current() }
        val second = async { repository.current() }
        val ids = listOf(first.await().myId, second.await().myId, repository.current().myId)
        assertTrue(ids.all { it.isNotBlank() })
        assertEquals(1, ids.distinct().size)
    }

    @Test fun householdMergeDoesNotOverwriteNewerWriteBeforeTransaction() = runBlocking {
        val store = MemoryStore()
        val repository = FamilyRepository(store)
        // Another ordinary local edit commits after the old snapshot was read, before this write begins.
        store.beforeUpdate = {
            store.value = preferencesOf(
                intPreferencesKey("household_size") to 4,
                longPreferencesKey("household_at") to 200L,
            )
        }
        repository.mergeHousehold(HouseholdDto(2, 100))
        assertEquals(HouseholdDto(4, 200), repository.household())
    }

    private class MemoryStore : DataStore<Preferences> {
        var value: Preferences = emptyPreferences()
        var onRead: suspend () -> Unit = {}
        var beforeUpdate: (() -> Unit)? = null
        private val mutex = Mutex()
        override val data: Flow<Preferences> = flow {
            val snapshot = value
            onRead()
            emit(snapshot)
        }

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences = mutex.withLock {
            beforeUpdate?.also { beforeUpdate = null; it() }
            transform(value).also { value = it }
        }
    }
}
