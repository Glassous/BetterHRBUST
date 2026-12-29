package com.glassous.betterhrbust.feature.ai

import com.glassous.betterhrbust.core.database.AiChatSessionDao
import com.glassous.betterhrbust.core.database.AiChatSessionEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AiHistoryIsolationTest {
    private class MemoryDao : AiChatSessionDao {
        private val rows = MutableStateFlow<List<AiChatSessionEntity>>(emptyList())
        override fun observeSessions(studentId: String) = rows.map { list -> list.filter { it.studentId == studentId } }
        override suspend fun getSessionsOnce(studentId: String) = rows.value.filter { it.studentId == studentId }
        override suspend fun getSession(id: String, studentId: String) = rows.value.firstOrNull { it.id == id && it.studentId == studentId }
        override suspend fun insertIfAbsent(entity: AiChatSessionEntity): Long {
            if (rows.value.any { it.id == entity.id }) return -1
            rows.value = rows.value + entity
            return 1
        }
        override suspend fun updateOwned(
            id: String, studentId: String, title: String, messagesJson: String,
            wireHistoryJson: String, turnCount: Int, updatedAt: Long
        ): Int {
            val current = getSession(id, studentId) ?: return 0
            if (current.updatedAt > updatedAt) return 0
            rows.value = rows.value.map {
                if (it.id == id && it.studentId == studentId) it.copy(
                    title = title, messagesJson = messagesJson, wireHistoryJson = wireHistoryJson,
                    turnCount = turnCount, updatedAt = updatedAt
                ) else it
            }
            return 1
        }
        override suspend fun deleteById(id: String, studentId: String) {
            rows.value = rows.value.filterNot { it.id == id && it.studentId == studentId }
        }
        override suspend fun clearForStudent(studentId: String) {
            rows.value = rows.value.filterNot { it.studentId == studentId }
        }
    }

    private class Fixture {
        val dao = MemoryDao()
        val store = AiChatHistoryStore(dao)
        suspend fun save(owner: String, title: String, id: String? = null, time: Long = 100L) =
            store.saveOrUpdateSession(id, owner, listOf(AiChatMessage.User(text = title),
                AiChatMessage.Assistant(markdown = "fixture response")), listOf(
                WireMessage("user", title, imageBase64Jpeg = "fixture-image"), WireMessage("assistant", "fixture response")
            ), updateTime = time)
    }

    @Test fun historyCannotBeReadFromAnotherAccount() = runBlocking {
        val f = Fixture()
        val a = checkNotNull(f.save("A", "private A"))
        assertNull(f.store.loadSession(a.id, "B"))
        val loaded = checkNotNull(f.store.loadSession(a.id, "A"))
        assertEquals("private A", loaded.title)
        assertNull(loaded.wireHistory.first().imageBase64Jpeg)
    }

    @Test fun providerReasoningIsNotSerializedWithChatHistory() = runBlocking {
        val f = Fixture()
        val saved = checkNotNull(f.store.saveOrUpdateSession(
            null, "A", listOf(AiChatMessage.User(text = "fixture question"), AiChatMessage.Assistant(markdown = "fixture response")),
            listOf(WireMessage("user", "fixture question"),
                WireMessage("assistant", "fixture response", providerReasoning = "protocol-fixture-private")),
            updateTime = 100L
        ))
        assertFalse(saved.wireHistoryJson.contains("protocol-fixture-private"))
        val loaded = checkNotNull(f.store.loadSession(saved.id, "A"))
        assertNull(loaded.wireHistory.last().providerReasoning)
    }

    @Test fun crossAccountDeleteLeavesOwnerHistoryIntact() = runBlocking {
        val f = Fixture()
        val a = checkNotNull(f.save("A", "private A"))
        val b = checkNotNull(f.save("B", "private B"))
        f.store.deleteSession(a.id, "B")
        assertNotNull(f.store.loadSession(a.id, "A"))
        f.store.deleteSession(a.id, "A")
        assertNull(f.store.loadSession(a.id, "A"))
        assertNotNull(f.store.loadSession(b.id, "B"))
    }

    @Test fun staleOrCrossOwnerUpdateCannotOverwriteSession() = runBlocking {
        val f = Fixture()
        val a = checkNotNull(f.save("A", "original"))
        assertNull(f.save("B", "foreign", a.id, 300L))
        assertNotNull(f.save("A", "latest", a.id, 250L))
        assertNull(f.save("A", "stale", a.id, 200L))
        assertEquals("latest", f.store.loadSession(a.id, "A")?.title)
        assertEquals(a.createdAt, f.dao.getSession(a.id, "A")?.createdAt)
        assertNull(f.store.loadSession(a.id, "B"))
    }

    @Test fun delayedSaveDoesNotResurrectDeletedRow() = runBlocking {
        val f = Fixture()
        val a = checkNotNull(f.save("A", "original"))
        f.store.deleteSession(a.id, "A")
        assertNull(f.save("A", "delayed", a.id, 300L))
        assertNull(f.store.loadSession(a.id, "A"))
    }

    @Test fun unsignedOwnerCannotPersistReadOrDeleteHistory() = runBlocking {
        val f = Fixture()
        val a = checkNotNull(f.save("A", "original"))
        assertNull(f.save("", "anonymous"))
        assertNull(f.store.loadSession(a.id, ""))
        f.store.deleteSession(a.id, "")
        assertNotNull(f.store.loadSession(a.id, "A"))
    }

    @Test fun slowLoadCannotReopenOtherAccountOrOlderSelection() {
        val gate = AiHistoryRequestGate()
        val a = checkNotNull(gate.begin("A"))
        val b = checkNotNull(gate.begin("B"))
        assertFalse(gate.accepts(a, "B"))
        assertFalse(gate.accepts(a, "A"))
        assertTrue(gate.accepts(b, "B"))
        val next = checkNotNull(gate.begin("B"))
        assertFalse(gate.accepts(b, "B"))
        assertTrue(gate.accepts(next, "B"))
    }

    @Test fun newChatOrStopInvalidatesLateHistoryImageAndGenerationTickets() {
        val history = AiHistoryRequestGate()
        val turn = AiHistoryRequestGate()
        val image = AiHistoryRequestGate()
        val load = checkNotNull(history.begin("A"))
        val oldTurn = checkNotNull(turn.begin("A"))
        val oldImage = checkNotNull(image.begin("A"))
        history.invalidate(); turn.invalidate(); image.invalidate()
        val newTurn = checkNotNull(turn.begin("A"))
        assertFalse(history.accepts(load, "A"))
        assertFalse(turn.accepts(oldTurn, "A"))
        assertFalse(image.accepts(oldImage, "A"))
        assertTrue(turn.accepts(newTurn, "A"))
        assertNull(turn.begin(""))
        assertFalse(turn.accepts(newTurn, "A"))
    }

    @Test fun persistenceOrderDoesNotDependOnClockGranularityOrRollback() {
        assertEquals(101L, nextAiHistoryTime(100L, 100L))
        assertEquals(102L, nextAiHistoryTime(101L, 50L))
        assertEquals(300L, nextAiHistoryTime(102L, 300L))
    }
}
