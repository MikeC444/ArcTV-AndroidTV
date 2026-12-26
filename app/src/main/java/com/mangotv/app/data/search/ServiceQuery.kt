package com.mangotv.app.data.search

import com.mangotv.app.data.model.ContentType
import com.mangotv.app.data.provider.STREAMING_SERVICES
import com.mangotv.app.data.provider.StreamingService
import com.mangotv.app.data.provider.streamingServiceById
import java.text.Normalizer
import java.util.Locale

/** What someone means by a search that names a streaming service: "netflix" alone, or a title with it ("stranger things netflix"). Same rules as the web app's `serviceQuery.ts`. */
data class ServiceQuery(
    val service: String,
    val name: String,
    /** What to look for on the service; empty when the service is all that was typed. */
    val rest: String,
    /** "netflix movies" and "netflix shows" ask for one kind only. */
    val type: ContentType?,
    /** The word used is an ordinary one too ("Mad Max", "Star Trek Discovery"): see first whether the whole search is a title. */
    val unsure: Boolean
)

/** Other ways people write a service, next to its own name (which also counts without its plus, and run together). */
private val ALSO = mapOf(
    "prime" to listOf("amazon prime video", "amazon prime", "amazon video", "prime", "amazon"),
    "apple" to listOf("apple tv", "apple"),
    "max" to listOf("hbo", "max"),
    "iplayer" to listOf("iplayer"),
    "channel4" to listOf("all 4"),
    "jiohotstar" to listOf("hotstar"),
    "criterion" to listOf("criterion"),
    "curiosity" to listOf("curiosity"),
    "acorn" to listOf("acorn"),
    "claro" to listOf("claro"),
    "sky" to listOf("sky go")
)

/** Words that are just as likely part of a title. */
private val ORDINARY = setOf("prime", "amazon", "apple", "max", "disney", "paramount", "peacock", "shudder", "discovery", "sky", "acorn", "canal", "claro", "criterion", "curiosity", "all 4", "channel 4")

/** Words in the longest name. */
private const val LONGEST = 3

private val ACCENTS = Regex("[\\u0300-\\u036f]")
private val APOSTROPHES = Regex("['\u2019]")
private val NOT_A_WORD = Regex("[^\\p{L}\\p{N}]+")
private val SPACES = Regex("\\s+")
private val LINKING = Regex("on|from|in|at", RegexOption.IGNORE_CASE)

private fun String.withoutAccents() = ACCENTS.replace(Normalizer.normalize(this, Normalizer.Form.NFD), "")

internal fun plainWords(text: String): String =
    NOT_A_WORD.replace(APOSTROPHES.replace(text.withoutAccents(), "").lowercase(Locale.ROOT).replace("&", " and ").replace("+", " plus "), " ").trim()

/** A title or a search with everything left out that people type differently: accents, capitals and punctuation. */
internal fun plain(text: String): String = NOT_A_WORD.replace(text.withoutAccents().lowercase(Locale.ROOT).replace("&", "and"), " ").trim()

private fun phrases(service: StreamingService): List<String> {
    val own = plainWords(service.name)
    return (listOf(own, own.removeSuffix(" plus"), own.replace(" ", "")) + ALSO[service.id].orEmpty()).distinct()
}

private val BY_PHRASE: Map<String, StreamingService> by lazy { STREAMING_SERVICES.flatMap { s -> phrases(s).map { it to s } }.toMap() }

/** The names a service goes by, for recognising it in a list of where a title can be watched. */
fun serviceNames(id: String): List<String> = streamingServiceById(id)?.let(::phrases).orEmpty()

private val KINDS = listOf(
    Regex("movies?|films?") to ContentType.MOVIE,
    Regex("(tv )?(shows?|series)|tv") to ContentType.TV_SHOW,
    Regex("originals?|titles?|content") to null
)

/** The service named at the start or the end of a search, or null when none is. The longest name wins ("amazon prime" over "prime"). */
fun parseServiceQuery(query: String): ServiceQuery? {
    val words = query.trim().split(SPACES).filter { it.isNotEmpty() }
    for (count in minOf(LONGEST, words.size) downTo 1) {
        for (atEnd in listOf(true, false)) {
            val phrase = plainWords((if (atEnd) words.takeLast(count) else words.take(count)).joinToString(" "))
            val service = BY_PHRASE[phrase] ?: continue
            // (what is only punctuation goes: "stranger things - netflix")
            var left = (if (atEnd) words.dropLast(count) else words.drop(count)).dropLastWhile { plainWords(it).isEmpty() }.dropWhile { plainWords(it).isEmpty() }
            if (atEnd && left.size > 1 && LINKING.matches(left.last())) left = left.dropLast(1)
            val rest = left.joinToString(" ")
            val kind = KINDS.find { (pattern, _) -> pattern.matches(plainWords(rest)) }
            return ServiceQuery(service.id, service.name, if (kind != null) "" else rest, kind?.second, phrase in ORDINARY)
        }
    }
    return null
}
