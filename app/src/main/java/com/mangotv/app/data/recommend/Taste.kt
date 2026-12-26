package com.mangotv.app.data.recommend

import com.mangotv.app.data.model.ContentType

/**
 * The genre a movie "stands for" in this profile: of its own genres, the one the profile likes most overall (ties: alphabetical).
 * Null when none of its genres has a positive weight in the profile. Used on both the profile's own movies and on candidates, so the
 * two are bucketed the same way. Ported from the web app's `domain/recommend/taste.ts`.
 */
fun primaryGenre(genres: List<String>, prefs: Preferences): String? {
    var best: String? = null
    var bestWeight = 0.0
    for (genre in genres.toSet().sorted()) {
        val weight = prefs.genre[genre] ?: 0.0
        if (weight > bestWeight) {
            best = genre
            bestWeight = weight
        }
    }
    return best
}

/** A film or series genre of the profile's: "MOVIE|horror". */
fun tasteBucket(type: ContentType, genre: String): String = "${type.name}|$genre"

/**
 * How the profile's taste splits across genres: each of its own movies with a positive signal counts, by its signal weight, towards
 * that movie's primary genre. So a profile that is three quarters horror (by signal) gets a share of about 0.75 for horror and the
 * rest spread over what else it likes. With [typeOf] films and series are told apart ("MOVIE|horror"), so that the row has as many of
 * each as the profile likes. Shares sum to 1; empty when there is nothing positive to go on.
 */
fun tasteShares(
    signalled: List<Interaction>,
    ownFeatures: Map<String, Features?>,
    prefs: Preferences,
    typeOf: ((String) -> ContentType)? = null
): Map<String, Double> {
    val raw = LinkedHashMap<String, Double>()
    var total = 0.0
    for (interaction in signalled) {
        if (interaction.weight <= 0) continue
        val genre = primaryGenre(ownFeatures[interaction.id]?.genres ?: emptyList(), prefs) ?: continue
        val key = if (typeOf == null) genre else tasteBucket(typeOf(interaction.id), genre)
        raw[key] = (raw[key] ?: 0.0) + interaction.weight
        total += interaction.weight
    }
    val shares = LinkedHashMap<String, Double>()
    if (total <= 0) return shares
    for ((key, weight) in raw) shares[key] = weight / total
    return shares
}
