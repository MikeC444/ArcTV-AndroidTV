package com.mangotv.app.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/** A title as the web app's server lists it (see `server/src/serviceRows.ts` in ArcTV-Web): TMDB's data, with the IMDb id the apps open titles by. */
@Serializable
data class ListedTitleDto(
    val imdbId: String,
    val type: String,
    val title: String,
    val year: Int? = null,
    val rating: Double? = null,
    val overview: String = "",
    val poster: String? = null,
    val backdrop: String? = null,
    val genres: List<String> = emptyList()
)

/** What GET /api/similar answers. `available` false means that the server has no TMDB key or could not ask TMDB. */
@Serializable
data class SimilarTitlesResponse(val available: Boolean = false, val items: List<ListedTitleDto> = emptyList())

/** Talks to GET /api/similar of the web app's own server: what is most like a title, the closest first (24 at most). Open to everyone, so there is no sign-in. */
class SimilarTitlesApiClient(private val baseUrl: String = "https://web.arctv.org/api") {
    private val httpClient = AccountApiHttpClient.client
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun similar(imdbId: String, isTvShow: Boolean): SimilarTitlesResponse = withContext(Dispatchers.IO) {
        val url = "$baseUrl/similar".toHttpUrl().newBuilder()
            .addQueryParameter("imdbId", imdbId)
            .addQueryParameter("type", if (isTvShow) "TV_SHOW" else "MOVIE")
            .build()
        httpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw ApiException(response.code, "Request failed with HTTP ${response.code}")
            json.decodeFromString(SimilarTitlesResponse.serializer(), response.body?.string().orEmpty())
        }
    }
}
