package com.mangotv.app.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/** A title of a service's group (see `server/src/serviceGroups.ts` in ArcTV-Web). [seasons] is only there where the row is about that. */
@Serializable
data class GroupTitleDto(
    val imdbId: String,
    val type: String,
    val title: String,
    val year: Int? = null,
    val rating: Double? = null,
    val overview: String = "",
    val poster: String? = null,
    val backdrop: String? = null,
    val genres: List<String> = emptyList(),
    val seasons: Int? = null
)

/** What GET /api/service-titles answers: about 20 titles a page. `available` false: the server cannot list this group. */
@Serializable
data class GroupTitlesResponse(val available: Boolean = false, val items: List<GroupTitleDto> = emptyList(), val page: Int = 1, val totalPages: Int = 0)

/** A new episode of a show; [airs] is its moment in UTC ("2026-12-20T01:00:00.000Z") and [weight] how well known the show is. */
@Serializable
data class NewEpisodeDto(
    val imdbId: String,
    val show: String,
    val year: Int? = null,
    val overview: String = "",
    val poster: String? = null,
    val genres: List<String> = emptyList(),
    val season: Int,
    val number: Int? = null,
    val airs: String,
    val weight: Int = 0
)

@Serializable
data class NewEpisodesResponse(val available: Boolean = false, val episodes: List<NewEpisodeDto> = emptyList())

/** Talks to the web app's own server about what only one service has: the titles of its groups (Disney+'s Pixar) and its new episodes. Open to everyone, so there is no sign-in. */
class ServiceGroupsApiClient(private val baseUrl: String = "https://web.arctv.org/api") {
    private val httpClient = AccountApiHttpClient.client
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun titles(service: String, group: String, isTvShow: Boolean, page: Int, region: String): GroupTitlesResponse = ask(
        "service-titles", GroupTitlesResponse.serializer(),
        "service" to service, "group" to group, "type" to (if (isTvShow) "TV_SHOW" else "MOVIE"), "page" to page.toString(), "region" to region
    )

    /** The week from [from] ("2026-12-21"). */
    suspend fun episodes(service: String, from: String, region: String): NewEpisodesResponse =
        ask("service-episodes", NewEpisodesResponse.serializer(), "service" to service, "from" to from, "region" to region)

    private suspend fun <T> ask(path: String, answer: KSerializer<T>, vararg query: Pair<String, String>): T = withContext(Dispatchers.IO) {
        val url = "$baseUrl/$path".toHttpUrl().newBuilder().apply { query.forEach { (name, value) -> addQueryParameter(name, value) } }.build()
        httpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw ApiException(response.code, "Request failed with HTTP ${response.code}")
            json.decodeFromString(answer, response.body?.string().orEmpty())
        }
    }
}
