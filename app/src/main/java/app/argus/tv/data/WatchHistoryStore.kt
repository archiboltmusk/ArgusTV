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
 * Persists Continue Watching locally on the projector so family members can resume
 * movies with a single OK press and zero Mac dependency.
 */
class WatchHistoryStore(private val context: Context) {
    private object Keys {
        val TITLE = stringPreferencesKey("last_title")
        val URL = stringPreferencesKey("last_url")
        val POSITION = longPreferencesKey("last_position_ms")
        val DURATION = longPreferencesKey("last_duration_ms")
    }

    val lastWatchedFlow: Flow<LastWatched?> = context.watchHistoryDataStore.data.map { prefs ->
        val url = prefs[Keys.URL] ?: return@map null
        val title = prefs[Keys.TITLE] ?: "Continue Watching"
        val pos = prefs[Keys.POSITION] ?: 0L
        val dur = prefs[Keys.DURATION] ?: 0L
        LastWatched(title = title, url = url, positionMs = pos, durationMs = dur)
    }

    suspend fun saveProgress(title: String, url: String, positionMs: Long, durationMs: Long) {
        context.watchHistoryDataStore.edit { prefs ->
            prefs[Keys.TITLE] = title
            prefs[Keys.URL] = url
            prefs[Keys.POSITION] = positionMs.coerceAtLeast(0L)
            prefs[Keys.DURATION] = durationMs.coerceAtLeast(0L)
        }
    }
}
