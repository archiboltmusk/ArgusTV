package app.argus.tv.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.watchHistoryDataStore by preferencesDataStore(name = "argus_tv_history")

data class WatchlistEntry(
    val id: String,
    val type: String,
    val name: String,
    val poster: String,
    val year: String = "",
    val imdbRating: String = ""
)

data class LastWatched(
    val title: String,
    val url: String,
    val positionMs: Long,
    val durationMs: Long
) {
    val progress: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Persists a multi-item Continue Watching rail (up to 8 titles) and recent searches
 * locally on the projector with zero Mac dependency.
 */
class WatchHistoryStore(private val context: Context) {
    private object Keys {
        val TITLE = stringPreferencesKey("last_title")
        val URL = stringPreferencesKey("last_url")
        val POSITION = longPreferencesKey("last_position_ms")
        val DURATION = longPreferencesKey("last_duration_ms")
        val HISTORY_JSON = stringPreferencesKey("history_list_json")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        val WATCHLIST_JSON = stringPreferencesKey("watchlist_json")
    }

    val historyListFlow: Flow<List<LastWatched>> = context.watchHistoryDataStore.data.map { prefs ->
        val raw = prefs[Keys.HISTORY_JSON].orEmpty()
        val parsed = decodeHistory(raw)
        if (parsed.isNotEmpty()) {
            parsed
        } else {
            val url = prefs[Keys.URL] ?: return@map emptyList()
            val title = prefs[Keys.TITLE] ?: "Continue Watching"
            val pos = prefs[Keys.POSITION] ?: 0L
            val dur = prefs[Keys.DURATION] ?: 0L
            listOf(LastWatched(title = title, url = url, positionMs = pos, durationMs = dur))
        }
    }

    val lastWatchedFlow: Flow<LastWatched?> = historyListFlow.map { it.firstOrNull() }

    val watchlistFlow: Flow<List<WatchlistEntry>> = context.watchHistoryDataStore.data.map { prefs ->
        decodeWatchlist(prefs[Keys.WATCHLIST_JSON].orEmpty())
    }

    val recentSearchesFlow: Flow<List<String>> = context.watchHistoryDataStore.data.map { prefs ->
        val raw = prefs[Keys.RECENT_SEARCHES].orEmpty()
        if (raw.isBlank()) emptyList() else raw.split("\u001F").filter { it.isNotBlank() }
    }

    suspend fun saveProgress(title: String, url: String, positionMs: Long, durationMs: Long) {
        if (url.isBlank()) return
        // Ignore accidental opens/dead links under 10s so we never wipe a real in-progress movie
        if (positionMs < 10_000L) return
        val isFinished = durationMs > 0L && positionMs >= (durationMs * 0.95).toLong()
        context.watchHistoryDataStore.edit { prefs ->
            val current = decodeHistory(prefs[Keys.HISTORY_JSON].orEmpty())
                .filterNot { it.title.equals(title, ignoreCase = true) || it.url == url }
            val updated = if (isFinished) {
                current
            } else {
                (listOf(LastWatched(title, url, positionMs.coerceAtLeast(0L), durationMs.coerceAtLeast(0L))) + current).take(8)
            }
            prefs[Keys.HISTORY_JSON] = encodeHistory(updated)
            val top = updated.firstOrNull()
            if (top != null) {
                prefs[Keys.TITLE] = top.title
                prefs[Keys.URL] = top.url
                prefs[Keys.POSITION] = top.positionMs
                prefs[Keys.DURATION] = top.durationMs
            } else {
                prefs.remove(Keys.TITLE)
                prefs.remove(Keys.URL)
                prefs.remove(Keys.POSITION)
                prefs.remove(Keys.DURATION)
            }
        }
    }

    suspend fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        context.watchHistoryDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_SEARCHES]
                .orEmpty()
                .split("\u001F")
                .filter { it.isNotBlank() && !it.equals(clean, ignoreCase = true) }
            val updated = (listOf(clean) + current).take(8)
            prefs[Keys.RECENT_SEARCHES] = updated.joinToString("\u001F")
        }
    }

    suspend fun clearRecentSearches() {
        context.watchHistoryDataStore.edit { prefs ->
            prefs.remove(Keys.RECENT_SEARCHES)
        }
    }

    suspend fun removeHistoryItem(url: String) {
        context.watchHistoryDataStore.edit { prefs ->
            val updated = decodeHistory(prefs[Keys.HISTORY_JSON].orEmpty())
                .filterNot { it.url == url }
            prefs[Keys.HISTORY_JSON] = encodeHistory(updated)
            val top = updated.firstOrNull()
            if (top != null) {
                prefs[Keys.TITLE] = top.title
                prefs[Keys.URL] = top.url
                prefs[Keys.POSITION] = top.positionMs
                prefs[Keys.DURATION] = top.durationMs
            } else {
                prefs.remove(Keys.TITLE)
                prefs.remove(Keys.URL)
                prefs.remove(Keys.POSITION)
                prefs.remove(Keys.DURATION)
            }
        }
    }

    suspend fun toggleWatchlist(entry: WatchlistEntry): Boolean {
        var added = false
        context.watchHistoryDataStore.edit { prefs ->
            val current = decodeWatchlist(prefs[Keys.WATCHLIST_JSON].orEmpty())
            val exists = current.any { it.id == entry.id && it.type == entry.type }
            val updated = if (exists) {
                added = false
                current.filterNot { it.id == entry.id && it.type == entry.type }
            } else {
                added = true
                (listOf(entry) + current).take(40)
            }
            prefs[Keys.WATCHLIST_JSON] = encodeWatchlist(updated)
        }
        return added
    }

    private fun encodeWatchlist(items: List<WatchlistEntry>): String {
        val arr = JSONArray()
        items.forEach { w ->
            arr.put(
                JSONObject()
                    .put("id", w.id)
                    .put("type", w.type)
                    .put("name", w.name)
                    .put("poster", w.poster)
                    .put("year", w.year)
                    .put("rating", w.imdbRating)
            )
        }
        return arr.toString()
    }

    private fun decodeWatchlist(raw: String): List<WatchlistEntry> {
        if (raw.isBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<WatchlistEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (id.isBlank()) continue
            out.add(
                WatchlistEntry(
                    id = id,
                    type = o.optString("type").ifBlank { "movie" },
                    name = o.optString("name"),
                    poster = o.optString("poster"),
                    year = o.optString("year"),
                    imdbRating = o.optString("rating")
                )
            )
        }
        return out
    }

    private fun encodeHistory(items: List<LastWatched>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("title", item.title)
                    .put("url", item.url)
                    .put("pos", item.positionMs)
                    .put("dur", item.durationMs)
            )
        }
        return arr.toString()
    }

    private fun decodeHistory(raw: String): List<LastWatched> {
        if (raw.isBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<LastWatched>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url")
            if (url.isBlank()) continue
            out.add(
                LastWatched(
                    title = o.optString("title").ifBlank { "Continue Watching" },
                    url = url,
                    positionMs = o.optLong("pos", 0L),
                    durationMs = o.optLong("dur", 0L)
                )
            )
        }
        return out
    }
}
