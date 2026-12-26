package com.mangotv.app.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/** What GET /api/where-to-watch answers: "here", "elsewhere" or "no" for each title. `available` false means that the server cannot say. */
@Serializable
data class WhereToWatchResponse(val available: Boolean = false, val titles: Map<String, String> = emptyMap())

/**
 * Talks to GET /api/where-to-watch of the web app's own server: which of these titles are on a streaming service in a country (TMDB's watch providers, whose
 * data is JustWatch's and must be credited where it is shown). Open to everyone, so there is no sign-in.
 */
class WhereToWatchApiClient(private val baseUrl: String = "https://web.arctv.org/api") {
    private val httpClient = AccountApiHttpClient.client
    private val json = Json { ignoreUnknownKeys = true }

    /** [titles] as "MOVIE:tt0114709"; 30 at most. */
    suspend fun ask(names: List<String>, titles: List<String>, region: String): WhereToWatchResponse = withContext(Dispatchers.IO) {
        val url = "$baseUrl/where-to-watch".toHttpUrl().newBuilder()
            .addQueryParameter("region", region)
            .addQueryParameter("names", names.joinToString(","))
            .addQueryParameter("titles", titles.joinToString(","))
            .build()
        httpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw ApiException(response.code, "Request failed with HTTP ${response.code}")
            json.decodeFromString(WhereToWatchResponse.serializer(), response.body?.string().orEmpty())
        }
    }
}
