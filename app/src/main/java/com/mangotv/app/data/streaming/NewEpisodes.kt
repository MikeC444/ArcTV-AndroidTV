package com.mangotv.app.data.streaming

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** How many of the last few days' episodes are shown. */
private const val LATEST = 12

/** The first day whose episodes are asked for. */
fun firstDay(week: Boolean, today: LocalDate): LocalDate = if (week) today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) else today.minusDays(6)

/** The best-known shows first, each once, with its newest episode. */
fun oncePerShow(episodes: List<NewEpisode>): List<NewEpisode> {
    val newest = LinkedHashMap<String, NewEpisode>()
    for (e in episodes) {
        val had = newest[e.content.id]
        if (had == null || e.airs > had.airs) newest[e.content.id] = e
    }
    return newest.values.sortedByDescending { it.weight }
}

/** Monday to Sunday, each with its shows, the best known first. */
fun weekOf(episodes: List<NewEpisode>, now: ZonedDateTime): List<Pair<LocalDate, List<NewEpisode>>> {
    val byDay = episodes.groupBy { it.airs.atZone(now.zone).toLocalDate() }
    val monday = firstDay(week = true, now.toLocalDate())
    return List(7) { monday.plusDays(it.toLong()) }.map { it to oncePerShow(byDay[it].orEmpty()) }
}

/** The newest episode of each show that came out in the last few days, with how many days ago that was: the most recent day first. */
fun latestEpisodes(episodes: List<NewEpisode>, now: ZonedDateTime): List<Pair<NewEpisode, Int>> {
    val first = now.toLocalDate().minusDays(6).atStartOfDay(now.zone).toInstant()
    return oncePerShow(episodes.filter { it.airs <= now.toInstant() && it.airs > first })
        .take(LATEST)
        .map { it to ChronoUnit.DAYS.between(it.airs.atZone(now.zone).toLocalDate(), now.toLocalDate()).toInt() }
        .sortedWith(compareBy<Pair<NewEpisode, Int>> { it.second }.thenByDescending { it.first.weight })
}

/** "S1 E9"; some shows count their seasons in years, and then it is "Episode 9". */
val NewEpisode.label: String get() = if (season > 999) "Episode ${number ?: ""}".trim() else "S$season" + (number?.let { " E$it" } ?: "")
