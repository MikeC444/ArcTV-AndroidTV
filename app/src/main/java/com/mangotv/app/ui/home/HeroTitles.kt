package com.mangotv.app.ui.home

import com.mangotv.app.data.model.Content
import kotlin.random.Random

/** How many titles with a real wide picture the featured card needs before it is shown: it doesn't wait for the slowest addon. */
const val HERO_READY_WIDE = 3

/** A real, wide picture, not the poster that stands in for one when an addon has none. */
private fun Content.hasWidePicture() = !backdropUrl.isNullOrBlank() && backdropUrl != posterUrl

/** [size] random titles for the featured card: those with a wide picture first, then those with any picture, then the rest. */
fun pickHeroTitles(pool: List<Content>, size: Int, random: Random = Random.Default): List<Content> {
    val (wide, others) = pool.partition { it.hasWidePicture() }
    val (pictured, blank) = others.partition { !it.backdropUrl.isNullOrBlank() || !it.posterUrl.isNullOrBlank() }
    return (wide.shuffled(random) + pictured.shuffled(random) + blank.shuffled(random)).take(size)
}

/**
 * The featured card's titles as Home's rows arrive (the web app's `growHeroTitles`). [current] is what it already shows: kept, in order, so the title on the
 * screen never changes under the viewer; new ones are added at the end, up to [size].
 *  - Nothing shown yet: it starts once [pool] holds [HERO_READY_WIDE] titles with a wide picture, or [size] titles of any kind.
 *  - Shown, while addons are still answering: titles with a wide picture are added as they arrive.
 *  - Every addon has answered ([complete]): it is filled up with whatever there is.
 * Returns [current] itself when nothing is added.
 */
fun growHeroTitles(current: List<Content>, pool: List<Content>, size: Int, complete: Boolean, random: Random = Random.Default): List<Content> {
    if (current.size >= size) return current
    val shown = current.mapTo(HashSet()) { it.id }
    val fresh = pool.filter { it.id !in shown }
    val wide = fresh.filter { it.hasWidePicture() }
    val more = when {
        complete -> pickHeroTitles(fresh, size - current.size, random)
        current.isNotEmpty() -> wide.shuffled(random).take(size - current.size)
        wide.size >= HERO_READY_WIDE -> wide.shuffled(random).take(size)
        fresh.size >= size -> pickHeroTitles(fresh, size, random)
        else -> emptyList()
    }
    return if (more.isEmpty()) current else current + more
}
