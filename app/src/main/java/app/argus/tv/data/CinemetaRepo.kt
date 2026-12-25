package app.argus.tv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class EpisodeItem(
    val id: String,
    val title: String,
    val season: Int,
    val episode: Int,
    val overview: String = "",
    val released: String = ""
) {
    val shortCode: String get() = "S${season}E${episode}"
}

data class MediaItem(
    val id: String,
    val type: String, // "movie" or "series"
    val name: String,
    val year: String,
    val imdbRating: String,
    val runtime: String,
    val genres: List<String>,
    val description: String,
    val poster: String,
    val background: String,
    val logo: String,
    val cast: List<String> = emptyList(),
    val director: List<String> = emptyList(),
    val trailerYoutubeId: String? = null,
    val isNew: Boolean = false,
    val episodes: List<EpisodeItem> = emptyList()
) {
    val genreLine: String get() = genres.take(3).joinToString(", ")
    val backdropUrl: String get() = background.ifBlank { poster }
    val logoUrl: String get() = logo
    val mediumPosterUrl: String
        get() = if (poster.contains("/poster/small/")) {
            poster.replace("/poster/small/", "/poster/medium/")
        } else {
            poster
        }
}

/**
 * Lightweight, zero-key metadata engine powered by Cinemeta (Stremio's public catalog,
 * referenced in Argus index-tv.html). Uses HttpURLConnection + org.json to keep the
 * APK tiny and RAM usage low on 938 MB–2 GB projectors.
 */
object CinemetaRepo {
    private const val BASE_CATALOG = "https://v3-cinemeta.strem.io/catalog"
    private const val BASE_META = "https://v3-cinemeta.strem.io/meta"
    private const val TIMEOUT_MS = 9000

    private val catalogCache = ConcurrentHashMap<String, List<MediaItem>>()
    private val metaCache = ConcurrentHashMap<String, MediaItem>()

    suspend fun getPopularMovies(forceRefresh: Boolean = false): List<MediaItem> =
        fetchCatalog("movie", "top", forceRefresh)

    suspend fun getTrendingSeries(forceRefresh: Boolean = false): List<MediaItem> =
        fetchCatalog("series", "top", forceRefresh)

    suspend fun getCatalogByGenre(type: String, genre: String): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val key = "$type:genre:$genre"
            catalogCache[key]?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
            val enc = URLEncoder.encode(genre, "UTF-8").replace("+", "%20")
            val raw = runCatching { fetchUrl("$BASE_CATALOG/$type/top/genre=$enc.json") }.getOrNull()
                ?: return@withContext emptyList()
            val items = parseMetas(raw, type).take(16)
            if (items.isNotEmpty()) catalogCache[key] = items
            items
        }

    suspend fun search(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty() || AdultContentFilter.isAdultText(clean)) return@withContext emptyList()
        val encoded = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
        val movies = runCatching {
            fetchUrl("$BASE_CATALOG/movie/top/search=$encoded.json")
        }.getOrNull()?.let { parseMetas(it, "movie") }.orEmpty()

        val series = runCatching {
            fetchUrl("$BASE_CATALOG/series/top/search=$encoded.json")
        }.getOrNull()?.let { parseMetas(it, "series") }.orEmpty()

        val merged = mutableListOf<MediaItem>()
        val maxLen = maxOf(movies.size, series.size)
        for (i in 0 until maxLen) {
            if (i < movies.size) merged += movies[i]
            if (i < series.size) merged += series[i]
        }
        merged.distinctBy { "${it.type}:${it.id}" }.take(24)
    }

    suspend fun getMeta(type: String, id: String): MediaItem? = withContext(Dispatchers.IO) {
        val key = "$type:$id"
        metaCache[key]?.let { return@withContext it }
        val raw = runCatching { fetchUrl("$BASE_META/$type/$id.json") }.getOrNull() ?: return@withContext null
        val obj = runCatching { JSONObject(raw).optJSONObject("meta") }.getOrNull() ?: return@withContext null
        val item = parseItem(obj, type)
        if (AdultContentFilter.isAdultMedia(item.name, item.description, item.genres)) {
            return@withContext null
        }
        metaCache[key] = item
        item
    }

    private suspend fun fetchCatalog(type: String, catalogId: String, forceRefresh: Boolean): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val key = "$type:$catalogId"
            if (!forceRefresh) {
                catalogCache[key]?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
            }
            val raw = runCatching { fetchUrl("$BASE_CATALOG/$type/$catalogId.json") }.getOrNull()
                ?: return@withContext catalogCache[key].orEmpty()
            val items = parseMetas(raw, type)
            if (items.isNotEmpty()) {
                catalogCache[key] = items
            }
            items
        }

    private fun parseMetas(rawJson: String, fallbackType: String): List<MediaItem> {
        val array = runCatching { JSONObject(rawJson).optJSONArray("metas") }.getOrNull() ?: return emptyList()
        val result = ArrayList<MediaItem>(minOf(array.length(), 40))
        val limit = minOf(array.length(), 40)
        for (i in 0 until limit) {
            val obj = array.optJSONObject(i) ?: continue
            val item = parseItem(obj, fallbackType)
            if (item.id.isBlank() || item.name.isBlank()) continue
            if (AdultContentFilter.isAdultMedia(item.name, item.description, item.genres)) continue
            result.add(item)
        }
        return result
    }

    private fun parseItem(obj: JSONObject, fallbackType: String): MediaItem {
        val id = obj.optString("imdb_id").ifBlank { obj.optString("id") }
        val type = obj.optString("type").ifBlank { fallbackType }
        val yearRaw = obj.optString("year").ifBlank { obj.optString("releaseInfo") }
        val year = Regex("\\d{4}").find(yearRaw)?.value ?: yearRaw.take(4)
        val released = obj.optString("released")
        val isNew = year == "2026" || year == "2025" || released.startsWith("2026")
        val trailers = obj.optJSONArray("trailers")
        val trailerId = if (trailers != null && trailers.length() > 0) {
            trailers.optJSONObject(0)?.optString("source")?.takeIf { it.isNotBlank() }
        } else null

        val episodesList = if (type.equals("series", ignoreCase = true)) {
            val videos = obj.optJSONArray("videos")
            if (videos != null && videos.length() > 0) {
                val eps = ArrayList<EpisodeItem>(minOf(videos.length(), 400))
                for (i in 0 until videos.length()) {
                    val v = videos.optJSONObject(i) ?: continue
                    val season = v.optInt("season", 0)
                    val epNum = v.optInt("episode", v.optInt("number", 0))
                    if (season <= 0 || epNum <= 0) continue
                    val epId = v.optString("id").ifBlank { "$id:$season:$epNum" }
                    val epTitle = v.optString("name").ifBlank { v.optString("title") }.ifBlank { "Episode $epNum" }
                    eps.add(
                        EpisodeItem(
                            id = epId,
                            title = epTitle,
                            season = season,
                            episode = epNum,
                            overview = v.optString("overview"),
                            released = v.optString("released")
                        )
                    )
                }
                eps.sortedWith(compareBy<EpisodeItem> { it.season }.thenBy { it.episode })
            } else emptyList()
        } else emptyList()

        return MediaItem(
            id = id,
            type = type,
            name = obj.optString("name"),
            year = year,
            imdbRating = obj.optString("imdbRating"),
            runtime = obj.optString("runtime"),
            genres = obj.optJSONArray("genre").toStringList().ifEmpty {
                obj.optJSONArray("genres").toStringList()
            },
            description = obj.optString("description"),
            poster = obj.optString("poster"),
            background = obj.optString("background"),
            logo = obj.optString("logo"),
            cast = obj.optJSONArray("cast").toStringList(),
            director = obj.optJSONArray("director").toStringList(),
            trailerYoutubeId = trailerId,
            isNew = isNew,
            episodes = episodesList
        )
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        val list = ArrayList<String>(length())
        for (i in 0 until length()) {
            val s = optString(i)
            if (s.isNotBlank()) list.add(s)
        }
        return list
    }

    private fun fetchUrl(initialUrl: String, maxRedirects: Int = 4): String {
        var current = initialUrl
        repeat(maxRedirects) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "ArgusTV/0.2.0 (Android TV)")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("Redirect missing Location header")
                    current = URL(URL(current), location).toString()
                    return@repeat
                }
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code for $current")
                }
                BufferedReader(InputStreamReader(conn.inputStream)).use { reader ->
                    return reader.readText()
                }
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("Too many redirects for $initialUrl")
    }
}
