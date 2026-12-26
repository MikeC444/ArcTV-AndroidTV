package com.mangotv.app.data.similar

import com.mangotv.app.data.model.Content
import com.mangotv.app.data.provider.withoutBlocked
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

private const val MOST_SIMILAR = 15
private const val ENOUGH_SIMILAR = 6

/**
 * The titles of [pool] most like [title] by the genres they share, the closest first: for when the server has no recommendations. The same
 * kind only, and with two genres or more in common if the title has as many: nearly everything is a drama. Same as the web app's `domain/similar.ts`.
 */
fun closestByGenre(title: Content, pool: List<Content>): List<Content> {
    val own = title.genres.map { it.id }.toSet()
    if (own.isEmpty()) return emptyList()
    class Match(val content: Content, val both: Int, val share: Double)
    return pool
        .filter { it.id != title.id && it.type == title.type }
        .map { other ->
            val theirs = other.genres.map { it.id }.toSet()
            val both = theirs.count { it in own }
            Match(other, both, both.toDouble() / (own.size + theirs.size - both))
        }
        .filter { it.both >= minOf(2, own.size) }
        .sortedWith(compareByDescending<Match> { it.share }.thenByDescending { it.content.rating ?: 0.0 })
        .map { it.content }
}

/**
 * The "You May Also Like" row of [title]: what the server recommends ([recommended]) and, when that is too few, completed with the addon's own
 * titles that share the most genres ([addonTitles], a slow look at its whole catalogue, so only asked for then). It may emit twice: first what is
 * there already, then the completed row. Always emits at least once; an empty list means that there is nothing to show.
 */
fun moreLikeThis(
    title: Content,
    blockedGenres: Set<String>,
    recommended: suspend () -> List<Content>,
    addonTitles: suspend () -> List<Content>
): Flow<List<Content>> = flow {
    fun row(items: List<Content>) = items.distinctBy { it.id }.filter { it.id != title.id }.withoutBlocked(blockedGenres).take(MOST_SIMILAR)
    val first = row(orNone(recommended))
    if (first.isNotEmpty()) emit(first)
    if (first.size >= ENOUGH_SIMILAR) return@flow
    val completed = row(first + closestByGenre(title, orNone(addonTitles)))
    if (completed.isEmpty() || completed != first) emit(completed)
}

private suspend fun orNone(load: suspend () -> List<Content>): List<Content> =
    try {
        load()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }
