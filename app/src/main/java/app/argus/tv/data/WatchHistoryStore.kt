package app.argus.tv.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.watchHistoryDataStore by preferencesDataStore(name = "argus_tv_history")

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
 * Persists Continue Watching and recent searches locally on the projector so family
 * members can resume movies or repeat searches with zero Mac dependency.
 */
class WatchHistoryStore(private val context: Context) {
    private object Keys {
        val TITLE = stringPreferencesKey("last_title")
        val URL = stringPreferencesKey("last_url")
        val POSITION = longPreferencesKey("last_position_ms")
        val DURATION = longPreferencesKey("last_duration_ms")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
    }

    val lastWatchedFlow: Flow<LastWatched?> = context.watchHistoryDataStore.data.map { prefs ->
        val url = prefs[Keys.URL] ?: return@map null
        val title = prefs[Keys.TITLE] ?: "Continue Watching"
        val pos = prefs[Keys.POSITION] ?: 0L
        val dur = prefs[Keys.DURATION] ?: 0L
        LastWatched(title = title, url = url, positionMs = pos, durationMs = dur)
    }

    val recentSearchesFlow: Flow<List<String>> = context.watchHistoryDataStore.data.map { prefs ->
        val raw = prefs[Keys.RECENT_SEARCHES].orEmpty()
        if (raw.isBlank()) emptyList() else raw.split("\u001F").filter { it.isNotBlank() }
    }

    suspend fun saveProgress(title: String, url: String, positionMs: Long, durationMs: Long) {
        if (url.isBlank()) return
        // Ignore accidental opens/dead links under 10s so we never wipe a real in-progress movie
        if (positionMs < 10_000L) return
        context.watchHistoryDataStore.edit { prefs ->
            // Clear Continue Watching automatically if the movie is finished (>= 95%)
            if (durationMs > 0L && positionMs >= (durationMs * 0.95).toLong()) {
                prefs.remove(Keys.TITLE)
                prefs.remove(Keys.URL)
                prefs.remove(Keys.POSITION)
                prefs.remove(Keys.DURATION)
            } else {
                prefs[Keys.TITLE] = title
                prefs[Keys.URL] = url
                prefs[Keys.POSITION] = positionMs.coerceAtLeast(0L)
                prefs[Keys.DURATION] = durationMs.coerceAtLeast(0L)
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
}
