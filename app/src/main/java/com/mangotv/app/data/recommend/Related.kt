package com.mangotv.app.data.recommend

import com.mangotv.app.data.recommend.RecommendConfig.RELATED_CLOSEST_COUNTS
import com.mangotv.app.data.recommend.RecommendConfig.RELATED_DISLIKED
import com.mangotv.app.data.recommend.RecommendConfig.RELATED_LAST_PLACE
import com.mangotv.app.data.recommend.RecommendConfig.RELATED_LIKED
import kotlin.math.abs
import kotlin.math.pow

/** For some of the profile's own titles: the ids of what is most like it ("More like this" on its page), the closest first. */
typealias Related = Map<String, List<String>>

/**
 * The profile's own titles whose "More like this" is asked for. With more than are asked for they are drawn, stronger signals likelier, so
 * that every launch looks at another part of a long list; the draw is fixed by the seed. Ported from the web app's `domain/recommend/related.ts`.
 */
fun relatedSeeds(interactions: List<Interaction>, seed: Int = 0): List<Interaction> {
    val random = seededRandom(seed)
    fun draw(list: List<Interaction>, count: Int): List<Interaction> =
        if (list.size <= count) list
        else list.map { it to random().pow(1 / abs(it.weight)) }.sortedByDescending { it.second }.take(count).map { it.first }
    return draw(interactions.filter { it.weight > 0 }, RELATED_LIKED) + draw(interactions.filter { it.weight < 0 }, RELATED_DISLIKED)
}

class Closeness(
    /** -1 to 1: how close the title is to what the profile likes (or, below zero, to what is not for it). */
    val score: Double,
    /** The profile's own titles it is like, the one that says most first. Disliked ones are never in it. */
    val sources: List<Interaction>
)

/** How close every title in the lists is to the profile's own. Being like several of them counts for more than being like one, but each next one adds half as much. */
fun closenessOf(related: Related, interactions: List<Interaction>): Map<String, Closeness> {
    class Part(val from: Interaction, val amount: Double)

    val parts = LinkedHashMap<String, MutableList<Part>>()
    val strongest = maxOf(interactions.maxOfOrNull { abs(it.weight) } ?: 1.0, 1.0)
    for (from in interactions) {
        val list = related[from.id].orEmpty()
        list.forEachIndexed { place, id ->
            val near = 1 - (1 - RELATED_LAST_PLACE) * place / maxOf(1, list.size - 1)
            parts.getOrPut(id) { ArrayList() } += Part(from, from.weight / strongest * near)
        }
    }
    fun add(amounts: List<Double>): Double =
        minOf(1.0, amounts.sortedDescending().foldIndexed(0.0) { i, sum, amount -> sum + amount / 2.0.pow(i) } * RELATED_CLOSEST_COUNTS)
    return parts.mapValues { (_, list) ->
        val liked = list.filter { it.amount > 0 }.sortedWith(compareByDescending<Part> { it.amount }.thenBy { it.from.id })
        Closeness(add(liked.map { it.amount }) - add(list.filter { it.amount < 0 }.map { -it.amount }), liked.map { it.from })
    }
}
