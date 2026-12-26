package com.mangotv.app.data.similar

import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.network.ListedTitleDto
import com.mangotv.app.data.network.SimilarTitlesResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class SimilarTitlesRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private val movie = ContentType.MOVIE
    private var now = 1_700_000_000_000L
    private val asked: MutableList<String> = Collections.synchronizedList(ArrayList())

    private fun answer(id: String) = SimilarTitlesResponse(true, listOf(ListedTitleDto("tt9$id".replace("tt9tt", "tt9"), "MOVIE", "Like $id", genres = listOf("Crime"))))
    private fun repository(ask: suspend (String) -> SimilarTitlesResponse = { answer(it) }) =
        SimilarTitlesRepository(folder.root, now = { now }) { id, _ -> asked += id; ask(id) }

    private fun <T> run(block: suspend () -> T): T = runBlocking { withTimeout(10_000) { block() } }

    @Test
    fun `asks once and keeps the answer for five days, also after a restart`() = run {
        assertEquals("Like tt1", repository().of("tt1", movie)!!.single().title)
        assertEquals("Like tt1", repository().of("tt1", movie)!!.single().title)
        assertEquals(listOf("tt1"), asked)
        now += 6L * 24 * 3600_000
        repository().of("tt1", movie)
        assertEquals(listOf("tt1", "tt1"), asked)
    }

    @Test
    fun `never throws, and does not keep a failure or an answer without the server's key`() = run {
        assertNull(repository { error("offline") }.of("tt1", movie))
        assertNull(repository { SimilarTitlesResponse(available = false) }.of("tt1", movie))
        assertNull(repository().of("kitsu:1", movie)) // not asked at all
        assertEquals(2, asked.size)
        assertEquals(1, repository().of("tt1", movie)!!.size)
        // half a file, or one of another kind, is asked for again
        folder.root.listFiles()!!.single().apply { writeText("[{"); setLastModified(now) }
        assertEquals(1, repository().of("tt1", movie)!!.size)
    }

    @Test
    fun `waits so long and no longer, and what comes late is there the next time`() = run {
        val slow = CompletableDeferred<Unit>()
        val repository = repository { if (it == "tt2") slow.await(); answer(it) }
        assertEquals(setOf("tt1"), repository.ofAll(listOf("tt1" to movie, "tt2" to movie, "tmdb:3" to movie), waitMs = 300, enough = 5).keys)
        slow.complete(Unit)
        while (repository.ofAll(listOf("tt2" to movie), waitMs = 0, enough = 5).isEmpty()) delay(10)
        assertEquals(1, asked.count { it == "tt2" })
    }

    @Test
    fun `is not asked twice when it comes in just as it is asked for again`() = run {
        repeat(200) { n ->
            now += 1000 // the newest eighty are kept: with one time for all, this one could be the one that goes
            val repository = repository()
            coroutineScope { repeat(4) { launch(Dispatchers.Default) { repository.of("tt$n", movie) } } }
        }
        assertEquals(200, asked.size)
    }

    @Test
    fun `does not wait with enough of them kept, but still asks for the others`() = run {
        val repository = repository { if (it == "tt9") delay(200); answer(it) }
        repository.ofAll(listOf("tt1" to movie, "tt2" to movie), waitMs = 5000, enough = 2)
        assertEquals(setOf("tt1", "tt2"), repository.ofAll(listOf("tt1" to movie, "tt2" to movie, "tt9" to movie), waitMs = 5000, enough = 2).keys)
        while ("tt9" !in asked) delay(10)
    }

    @Test
    fun `asks for three at once at most and keeps the newest eighty`() = run {
        val running = AtomicInteger()
        val most = AtomicInteger()
        val repository = repository { most.accumulateAndGet(running.incrementAndGet(), ::maxOf); delay(2); running.decrementAndGet(); answer(it) }
        assertEquals(100, repository.ofAll(List(100) { "tt$it" to movie }, waitMs = 8000, enough = 100).size)
        assertTrue(most.get() <= 3)
        assertTrue(folder.root.listFiles()!!.size <= 82) // a part or two of another that is being written may still be there
    }
}
