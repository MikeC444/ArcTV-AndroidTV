package com.mangotv.app.data.recommend

import kotlin.math.ceil

/**
 * "Picked for you" -- every number that shapes the recommendation lives here, named, so tuning never means hunting
 * through logic. Ported from the web app's `domain/recommend/config.ts`, value for value, so both apps rank the same way.
 * The score is an internal ranking value only. It is not the IMDb rating, a star rating, or a probability that someone
 * will enjoy a film.
 */
object RecommendConfig {
    /** What one movie says about a profile's taste. The strongest applicable signal wins; explicit feedback always takes precedence. */
    const val WEIGHT_LIKE = 5.0
    const val WEIGHT_DISLIKE = -5.0
    /** Finished the movie (the app's own completion rule), with no explicit feedback. */
    const val WEIGHT_COMPLETED = 2.0
    /** On the watchlist, with no explicit feedback and not finished. */
    const val WEIGHT_WATCHLIST = 1.0

    /** How the three similarities combine. A category the profile has no preference in is left out and the rest are renormalised. */
    const val CATEGORY_WEIGHT_GENRE = 0.6
    const val CATEGORY_WEIGHT_DIRECTOR = 0.25
    const val CATEGORY_WEIGHT_CAST = 0.15

    /**
     * The ranking score: how close a title is to the profile's own ("More like this", Related.kt), its taste (the similarity above), and how
     * well it is rated. Without any "More like this" lists only taste and rating count.
     */
    const val SCORE_WEIGHT_RELATED = 0.6
    const val SCORE_WEIGHT_TASTE = 0.4
    const val SCORE_WEIGHT_QUALITY = 0.4

    /** How many of the profile's own titles are asked "what is like it", and how long the row waits for the answers. */
    const val RELATED_LIKED = 12
    const val RELATED_DISLIKED = 3
    const val RELATED_WAIT_MS = 4500L

    /** With this many of them kept from before it does not wait: the others are there next time. */
    const val RELATED_ENOUGH = 5

    /** The last of a list counts this much, the first 1. */
    const val RELATED_LAST_PLACE = 0.3

    /** Being the closest to one liked title is worth this much; being like more of them brings it to 1. */
    const val RELATED_CLOSEST_COUNTS = 0.7

    /** How many of the shortlist (see below) may come from those lists. */
    const val SHORTLIST_RELATED = 45

    /** Rated below this a title is not picked. */
    const val MIN_RATING = 5.5

    /** A series for someone who only likes films (or the other way round) counts this much, so it only fills up a row. */
    const val OTHER_TYPE_WEIGHT = 0.4

    const val MAX_RESULTS = 20

    /**
     * Composition step (Rotation.kt): the row follows the profile's own taste split across genres and a refresh swaps most of it. The
     * best ROTATION_ANCHORS picks always stay; the other places go to genres in proportion to the profile's taste, each drawn from that
     * genre's other genuinely scored candidates that score at least ROTATION_FLOOR of that genre's best. A candidate shown in the
     * previous row counts ROTATION_REPEAT_WEIGHT times as much in the draw, so most of the row is different next time.
     */
    const val ROTATION_ANCHORS = 5
    const val ROTATION_FLOOR = 0.6
    const val ROTATION_REPEAT_WEIGHT = 0.15

    /** Shortlist: so every genre the profile likes has candidates to score, each gets this many (at least) out of a budget shared by taste share. */
    const val SHORTLIST_GENRE_BUDGET = 36
    const val SHORTLIST_GENRE_MIN = 4

    /** Diversity step (applied after scoring, separate from it): one movie of the profile's can be the stated reason for at most this many picks (more when there are few titles to name, see [picksPerSource]). */
    const val MAX_PICKS_PER_SOURCE = 3

    /** With only a few titles of the profile's to name, each may explain more picks: otherwise the reason would often be one that fits less well. */
    fun picksPerSource(titles: Int): Int = maxOf(MAX_PICKS_PER_SOURCE, ceil(1.5 * MAX_RESULTS / maxOf(1, titles)).toInt())

    /** Shortlist: this many by overall genre match, the rest taken round-robin from the best matches of each of the profile's own movies. */
    const val SHORTLIST_BY_SCORE = 20
    /** How many of the profile's own movies take a turn in the round-robin (strongest signals first). */
    const val SHORTLIST_SOURCE_MOVIES = 12

    /** Fewer than this many interactions (with at least one positive) and the row is the labelled popular-movies fallback instead. */
    const val MIN_INTERACTIONS_FOR_PERSONALISATION = 3

    /** Billing-order cast beyond this adds noise, not taste. */
    const val CAST_FEATURE_LIMIT = 12

    /** Network budget: how many candidates get a detail lookup per refresh, how many of the profile's own movies are looked up, and how many run at once. */
    const val CANDIDATE_DETAIL_FETCH_LIMIT = 60
    const val INTERACTION_DETAIL_FETCH_LIMIT = 60
    const val DETAIL_FETCH_CONCURRENCY = 4

    /** Persistent cache of movie features (genres / directors / cast) so a refresh rarely touches the network. */
    const val FEATURE_CACHE_MAX_ENTRIES = 800
    const val FEATURE_CACHE_TTL_MS = 30L * 24 * 3600_000

    /** How long a title removed from "Picked for you" stays out of the row; after that the algorithm decides again whether it is still a good pick. */
    const val PICKED_DISMISS_DAYS = 5
    const val PICKED_ROW_ID = "picked_for_you"
    const val PICKED_ROW_TITLE = "Picked for you · ArcTV Plus"
    const val POPULAR_ROW_TITLE = "Popular movies, not personalised yet · ArcTV Plus"
}
