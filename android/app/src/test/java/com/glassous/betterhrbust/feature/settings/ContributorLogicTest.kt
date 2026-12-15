package com.glassous.betterhrbust.feature.settings

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ContributorLogicTest {
    @Test fun normalizeFiltersBotsDeduplicatesAndSorts() {
        val raw = listOf(
            Contributor(login = " glassous ", contributions = 10, type = "User"),
            Contributor(login = "dependabot[bot]", contributions = 99, type = "User"),
            Contributor(login = "github-actions[bot]", contributions = 5, type = "Bot"),
            Contributor(login = "Alice", contributions = 30, type = "User"),
            Contributor(login = "alice", contributions = 40, type = "User"),
            Contributor(login = "bob", contributions = 30, type = "User"),
            Contributor(login = "   ", contributions = 100, type = "User")
        )
        val result = ContributorLogic.normalize(raw)
        assertEquals(listOf("Alice", "bob", "glassous"), result.map { it.login })
        assertTrue(result.none { it.isBot() })
    }

    @Test fun smallAvatarUrlAppendsQueryCorrectly() {
        val withQuery = Contributor(login = "alice", avatarUrl = "https://avatars.githubusercontent.com/u/1?v=4")
        assertEquals("https://avatars.githubusercontent.com/u/1?v=4&s=96", withQuery.smallAvatarUrl())
        val withoutQuery = Contributor(login = "alice", avatarUrl = "https://avatars.githubusercontent.com/u/1")
        assertEquals("https://avatars.githubusercontent.com/u/1?s=96", withoutQuery.smallAvatarUrl())
        val fallback = Contributor(login = "alice")
        assertEquals("https://github.com/alice.png?size=96", fallback.smallAvatarUrl())
        assertEquals("https://github.com/alice", withQuery.profileUrl())
    }

    @Test fun parsePageAndDecodeCacheHandleInvalidJson() {
        val page = ContributorLogic.parsePage(
            """[{"login":"a","avatar_url":"https://x/a","contributions":2,"type":"User","extra":"ok"}]"""
        )
        assertEquals(1, page.size)
        assertEquals("https://x/a", page.single().avatarUrl)
        assertNull(ContributorLogic.decodeCache("{broken"))
        assertNull(ContributorLogic.decodeCache("[]"))
        assertNull(ContributorLogic.decodeCache("""{"fetchedAt":0,"contributors":[]}"""))
        val cache = ContributorLogic.decodeCache(
            """{"fetchedAt":123,"contributors":[{"login":"bot[bot]","contributions":9,"type":"User"},{"login":"dev","contributions":1,"type":"User"}]}"""
        )
        assertNotNull(cache)
        assertEquals(listOf("dev"), cache!!.contributors.map { it.login })
    }

    @Test fun fetchAllPaginatesUntilShortPageAndSortsAcrossPages() = runBlocking {
        val requestedPages = mutableListOf<Int>()
        val result = ContributorLogic.fetchAll { page ->
            requestedPages += page
            when (page) {
                1 -> (0 until ContributorLogic.PER_PAGE).map { i ->
                    Contributor(login = "user$i", contributions = i, type = "User")
                }
                2 -> listOf(
                    Contributor(login = "owner", contributions = 500, type = "User"),
                    Contributor(login = "helper[bot]", contributions = 1000, type = "User")
                )
                else -> emptyList()
            }
        }
        assertEquals(listOf(1, 2), requestedPages)
        assertEquals(ContributorLogic.PER_PAGE + 1, result.size)
        assertEquals("owner", result.first().login)
        assertEquals(500, result.first().contributions)
        for (i in 1 until result.size) {
            assertTrue(result[i - 1].contributions >= result[i].contributions)
        }
    }

    @Test fun loadUsesFreshCacheWithoutFetching() = runBlocking {
        var fetchCalls = 0
        val now = 10_000_000L
        val cachedJson = ContributorLogic.encodeCache(
            ContributorCache(now - 60_000L, listOf(Contributor(login = "cached", contributions = 3)))
        )
        val result = ContributorLogic.load(
            now = now,
            readCache = { cachedJson },
            writeCache = { fail("不应写缓存") },
            fetch = {
                fetchCalls++
                listOf(Contributor(login = "network", contributions = 9))
            }
        )
        assertEquals(0, fetchCalls)
        assertTrue(result.fromCache)
        assertFalse(result.stale)
        assertEquals(listOf("cached"), result.contributors.map { it.login })
    }

    @Test fun loadRefreshesExpiredCacheAndFallsBackOnFailure() = runBlocking {
        val now = 100_000_000L
        val expired = ContributorLogic.encodeCache(
            ContributorCache(now - ContributorLogic.CACHE_TTL_MS - 1, listOf(Contributor(login = "old", contributions = 1)))
        )
        var written: String? = null
        val fresh = ContributorLogic.load(
            now = now,
            readCache = { expired },
            writeCache = { written = it },
            fetch = { listOf(Contributor(login = "new", contributions = 2), Contributor(login = "bot[bot]", contributions = 9)) }
        )
        assertFalse(fresh.fromCache)
        assertFalse(fresh.stale)
        assertEquals(listOf("new"), fresh.contributors.map { it.login })
        assertNotNull(written)
        assertEquals(now, ContributorLogic.decodeCache(written)?.fetchedAt)

        val stale = ContributorLogic.load(
            now = now,
            readCache = { expired },
            writeCache = { fail("失败时不应写缓存") },
            fetch = { throw RuntimeException("network down") }
        )
        assertTrue(stale.fromCache)
        assertTrue(stale.stale)
        assertEquals(listOf("old"), stale.contributors.map { it.login })

        var threw = false
        try {
            ContributorLogic.load(
                now = now,
                readCache = { null },
                writeCache = { },
                fetch = { throw RuntimeException("network down") }
            )
        } catch (_: RuntimeException) {
            threw = true
        }
        assertTrue(threw)
    }
}
