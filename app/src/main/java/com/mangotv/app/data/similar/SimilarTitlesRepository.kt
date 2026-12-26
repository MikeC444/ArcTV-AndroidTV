package com.mangotv.app.data.similar

import com.mangotv.app.data.model.Content
import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.model.Genre
import com.mangotv.app.data.network.ListedTitleDto
import com.mangotv.app.data.network.SimilarTitlesResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * "More like this" of a title, from the web app's server: for its own page and for the titles that shape "Picked for you" (the web app's
 * `state/related.ts`). The answers are kept on this device, one small file a title in [folder], so that only new ones are asked for and a
 * page opened before has its row at once. Never throws: a list that cannot be had is null, or left out.
 */
class SimilarTitlesRepository(
    private val folder: File,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val now: () -> Long = System::currentTimeMillis,
    private val ask: suspend (id: String, type: ContentType) -> SimilarTitlesResponse
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(ListedTitleDto.serializer())
    private val running = HashMap<String, Deferred<List<ListedTitleDto>?>>()
    private val permits = Semaphore(AT_ONCE)

    /** What is most like the title, the closest first, or null when it cannot be had. */
    suspend fun of(id: String, type: ContentType): List<ListedTitleDto>? {
        if (!IMDB_ID.matches(id)) return null
        return withContext(Dispatchers.IO) { kept(id, type) } ?: fetch(id, type).await()
    }

    /**
     * What is most like each of these titles. It answers at once with [enough] of them kept from before, and otherwise after [waitMs] at the
     * latest, with what is there by then: the others are still fetched, for the next time.
     */
    suspend fun ofAll(titles: List<Pair<String, ContentType>>, waitMs: Long, enough: Int): Map<String, List<ListedTitleDto>> {
        val out = LinkedHashMap<String, List<ListedTitleDto>>()
        withContext(Dispatchers.IO) { for ((id, type) in titles) kept(id, type)?.let { out[id] = it } }
        val missing = titles.filter { (id, _) -> id !in out && IMDB_ID.matches(id) }
        val asked = missing.map { (id, type) -> id to fetch(id, type, permits) }
        if (asked.isEmpty() || out.size >= enough) return out
        withTimeoutOrNull(waitMs) { asked.map { it.second }.awaitAll() }
        for ((id, answer) in asked) if (answer.isCompleted) answer.await()?.let { out[id] = it }
        return out
    }

    // In the repository's own scope, so that an answer on its way is kept even when whoever asked has stopped waiting for it.
    private fun fetch(id: String, type: ContentType, turns: Semaphore? = null): Deferred<List<ListedTitleDto>?> {
        val key = nameOf(id, type)
        val run = synchronized(running) {
            running.getOrPut(key) {
                scope.async {
                    // It may have come in between looking and asking.
                    kept(id, type)?.let { return@async it }
                    val answer = runCatching { if (turns == null) ask(id, type) else turns.withPermit { ask(id, type) } }.getOrNull()
                    answer?.takeIf { it.available }?.items?.also { items -> runCatching { keep(key, items) } }
                }
            }
        }
        run.invokeOnCompletion { synchronized(running) { if (running[key] === run) running.remove(key) } }
        return run
    }

    private fun kept(id: String, type: ContentType): List<ListedTitleDto>? = runCatching {
        File(folder, nameOf(id, type)).takeIf { it.exists() && now() - it.lastModified() < KEEP_MS }?.let { json.decodeFromString(serializer, it.readText()) }
    }.getOrNull()

    private fun keep(name: String, items: List<ListedTitleDto>) {
        folder.mkdirs()
        val file = File(folder, name)
        // Written beside it first: a TV switched off halfway never leaves half a list.
        val part = File(folder, "$name.part")
        part.writeText(json.encodeToString(serializer, items))
        part.renameTo(file)
        file.setLastModified(now())
        folder.listFiles()?.sortedByDescending { it.lastModified() }?.drop(MOST_KEPT)?.forEach { it.delete() }
    }

    private fun nameOf(id: String, type: ContentType) = "${type.name}-$id"

    private companion object {
        val IMDB_ID = Regex("^tt\\d+$")
        const val KEEP_MS = 5L * 24 * 3600_000

        /** About 15 KB each. Twice the web app's 40, as here the pages opened are kept too. */
        const val MOST_KEPT = 80
        const val AT_ONCE = 3
    }
}

/** The title as the app's own; [providerId] is the addon it opens through. Null for a type this app does not know. */
fun ListedTitleDto.toContent(providerId: String?): Content? {
    val contentType = ContentType.values().firstOrNull { it.name == type } ?: return null
    return Content(
        id = imdbId, type = contentType, title = title, description = overview, posterUrl = poster, backdropUrl = backdrop,
        year = year, rating = rating, genres = genres.map { Genre(it.lowercase(), it) }, providerId = providerId
    )
}
