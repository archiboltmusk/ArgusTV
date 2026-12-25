package app.argus.tv.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class IptvChannel(
    val name: String,
    val url: String,
    val group: String = "General",
    val logo: String = ""
)

/**
 * Lightweight zero-dependency IPTV (.m3u / .m3u8) parser & favorites store.
 * Configured via the Magic Phone Remote with either a playlist URL or raw pasted M3U text.
 */
object IptvRepo {
    private const val FILE = "argus_tv_iptv_prefs"
    private const val KEY_PLAYLIST_URL = "playlist_url"
    private const val KEY_RAW_M3U = "raw_m3u"
    private const val KEY_FAVS = "favorite_urls"
    private val LOGO_RX = Regex("""tvg-logo="([^"]*)"""")
    private val GROUP_RX = Regex("""group-title="([^"]*)"""")

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getPlaylistUrl(context: Context): String = prefs(context).getString(KEY_PLAYLIST_URL, "").orEmpty()

    fun savePlaylistUrl(context: Context, url: String) {
        prefs(context).edit().putString(KEY_PLAYLIST_URL, url.trim()).remove(KEY_RAW_M3U).apply()
    }

    fun saveRawM3u(context: Context, raw: String) {
        prefs(context).edit().putString(KEY_RAW_M3U, raw).apply()
    }

    fun clearAll(context: Context) {
        prefs(context).edit().remove(KEY_PLAYLIST_URL).remove(KEY_RAW_M3U).apply()
    }

    fun getFavorites(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_FAVS, emptySet())?.toSet().orEmpty()

    fun toggleFavorite(context: Context, url: String): Boolean {
        val set = getFavorites(context).toMutableSet()
        val added = if (url in set) { set.remove(url); false } else { set.add(url); true }
        prefs(context).edit().putStringSet(KEY_FAVS, set).apply()
        return added
    }

    suspend fun loadChannels(context: Context, limit: Int = 200): List<IptvChannel> =
        withContext(Dispatchers.IO) {
            val raw = prefs(context).getString(KEY_RAW_M3U, "").orEmpty().ifBlank {
                val u = getPlaylistUrl(context)
                if (u.isBlank()) return@withContext emptyList()
                runCatching { httpGet(u) }.getOrNull().orEmpty()
            }
            if (raw.isBlank()) return@withContext emptyList()
            parseM3u(raw, limit)
        }

    fun parseM3u(content: String, limit: Int = 200): List<IptvChannel> {
        val lines = content.lineSequence()
        val out = ArrayList<IptvChannel>()
        var pendingName = ""
        var pendingGroup = "General"
        var pendingLogo = ""

        for (rawLine in lines) {
            if (out.size >= limit) break
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                pendingLogo = LOGO_RX.find(line)?.groupValues?.getOrNull(1).orEmpty()
                pendingGroup = GROUP_RX.find(line)?.groupValues?.getOrNull(1).orEmpty().ifBlank { "General" }
                pendingName = line.substringAfterLast(",").trim().ifBlank { "Channel" }
            } else if (!line.startsWith("#") && (line.startsWith("http://") || line.startsWith("https://"))) {
                val name = pendingName.ifBlank { "Channel ${out.size + 1}" }
                if (!AdultContentFilter.isAdultText(name, pendingGroup, line)) {
                    out.add(IptvChannel(name = name, url = line, group = pendingGroup, logo = pendingLogo))
                }
                pendingName = ""
                pendingGroup = "General"
                pendingLogo = ""
            }
        }
        return out
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 7000
            readTimeout = 10000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "ArgusTV/1.6.0")
        }
        return try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
