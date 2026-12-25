package app.argus.tv.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class JellyfinConfig(
    val serverUrl: String,
    val apiKey: String,
    val userId: String,
    val userName: String = ""
) {
    val isConfigured: Boolean get() = serverUrl.isNotBlank() && apiKey.isNotBlank()
}

/**
 * Lightweight LAN Jellyfin / Emby client using HttpURLConnection + org.json.
 * Zero hardcoded credentials; user configures server URL + API key or login via Phone Remote.
 */
object JellyfinRepo {
    private const val FILE = "argus_tv_jellyfin_prefs"
    private const val KEY_URL = "server_url"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_USER_NAME = "user_name"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getConfig(context: Context): JellyfinConfig {
        val p = prefs(context)
        return JellyfinConfig(
            serverUrl = p.getString(KEY_URL, "").orEmpty().trimEnd('/'),
            apiKey = p.getString(KEY_API_KEY, "").orEmpty(),
            userId = p.getString(KEY_USER_ID, "").orEmpty(),
            userName = p.getString(KEY_USER_NAME, "").orEmpty()
        )
    }

    fun saveConfig(context: Context, serverUrl: String, apiKey: String, userId: String, userName: String = "") {
        val cleanUrl = serverUrl.trim().trimEnd('/').let {
            if (it.isNotBlank() && !it.startsWith("http://") && !it.startsWith("https://")) "http://$it" else it
        }
        prefs(context).edit()
            .putString(KEY_URL, cleanUrl)
            .putString(KEY_API_KEY, apiKey.trim())
            .putString(KEY_USER_ID, userId.trim())
            .putString(KEY_USER_NAME, userName.trim())
            .apply()
    }

    fun clearConfig(context: Context) {
        prefs(context).edit().clear().apply()
    }

    suspend fun login(context: Context, serverUrl: String, username: String, password: String): Result<JellyfinConfig> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = serverUrl.trim().trimEnd('/').let {
                    if (!it.startsWith("http://") && !it.startsWith("https://")) "http://$it" else it
                }
                val body = JSONObject()
                    .put("Username", username.trim())
                    .put("Pw", password)
                    .toString()
                val headers = mapOf(
                    "Content-Type" to "application/json",
                    "X-Emby-Authorization" to """MediaBrowser Client="ArgusTV", Device="Beem470", DeviceId="argus-tv-1", Version="1.5.0""""
                )
                val resp = httpPost("$base/Users/AuthenticateByName", body, headers)
                val root = JSONObject(resp)
                val token = root.getString("AccessToken")
                val userObj = root.getJSONObject("User")
                val uid = userObj.getString("Id")
                val uname = userObj.optString("Name", username)
                saveConfig(context, base, token, uid, uname)
                getConfig(context)
            }
        }

    suspend fun fetchLibraryItems(context: Context, limit: Int = 24): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val cfg = getConfig(context)
            if (!cfg.isConfigured) return@withContext emptyList()
            val path = if (cfg.userId.isNotBlank()) {
                "/Users/${cfg.userId}/Items?IncludeItemTypes=Movie,Episode&Recursive=true&SortBy=DateCreated&SortOrder=Descending&Limit=$limit&Fields=Overview,Genres,ProductionYear"
            } else {
                "/Items?IncludeItemTypes=Movie&Recursive=true&SortBy=DateCreated&SortOrder=Descending&Limit=$limit&Fields=Overview,Genres,ProductionYear"
            }
            val raw = runCatching {
                httpGet("${cfg.serverUrl}$path", mapOf("X-Emby-Token" to cfg.apiKey))
            }.getOrNull() ?: return@withContext emptyList()

            val arr = runCatching { JSONObject(raw).optJSONArray("Items") }.getOrNull() ?: return@withContext emptyList()
            val out = mutableListOf<MediaItem>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val itemId = o.optString("Id")
                val name = o.optString("Name")
                if (itemId.isBlank() || name.isBlank()) continue
                val overview = o.optString("Overview")
                val genres = mutableListOf<String>()
                o.optJSONArray("Genres")?.let { ga ->
                    for (g in 0 until ga.length()) ga.optString(g).takeIf { it.isNotBlank() }?.let { genres.add(it) }
                }
                if (AdultContentFilter.isAdultMedia(name, overview, genres)) continue
                val rating = o.optDouble("CommunityRating", 0.0).let {
                    if (it > 0.0) String.format(java.util.Locale.US, "%.1f", it) else ""
                }
                val poster = "${cfg.serverUrl}/Items/$itemId/Images/Primary?maxWidth=320&api_key=${cfg.apiKey}"
                val backdrop = "${cfg.serverUrl}/Items/$itemId/Images/Backdrop/0?maxWidth=960&api_key=${cfg.apiKey}"
                out.add(
                    MediaItem(
                        id = "jf:$itemId",
                        type = if (o.optString("Type").equals("Episode", ignoreCase = true)) "series" else "movie",
                        name = name,
                        year = o.optInt("ProductionYear", 0).takeIf { it > 0 }?.toString().orEmpty(),
                        imdbRating = rating,
                        runtime = "",
                        genres = genres,
                        description = overview,
                        poster = poster,
                        background = backdrop,
                        logo = ""
                    )
                )
            }
            out
        }

    fun getDirectStreamUrl(context: Context, mediaId: String): String {
        val cfg = getConfig(context)
        val rawId = mediaId.removePrefix("jf:")
        return "${cfg.serverUrl}/Videos/$rawId/stream?static=true&api_key=${cfg.apiKey}"
    }

    private fun httpGet(urlStr: String, headers: Map<String, String>): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 8000
            requestMethod = "GET"
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPost(urlStr: String, body: String, headers: Map<String, String>): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 8000
            requestMethod = "POST"
            doOutput = true
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            OutputStreamWriter(conn.outputStream).use { it.write(body) }
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
