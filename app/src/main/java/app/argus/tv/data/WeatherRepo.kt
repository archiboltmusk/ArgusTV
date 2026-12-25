package app.argus.tv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class WeatherInfo(
    val city: String,
    val tempC: Int,
    val condition: String,
    val icon: String,
    val isDay: Boolean,
    val windKmh: Int,
    val sunrise: String,
    val sunset: String
) {
    val compactBadge: String get() = "$icon ${tempC}°C"
}

/**
 * Lightweight, zero-API-key weather engine powered by Open-Meteo.
 * Cached for 30 minutes in memory with silent offline fallback.
 */
object WeatherRepo {
    private const val CACHE_TTL_MS = 30L * 60L * 1000L
    @Volatile private var cached: WeatherInfo? = null
    @Volatile private var cachedAtMs: Long = 0L

    suspend fun getWeather(
        city: String = "Purulia",
        lat: Double = 23.33,
        lon: Double = 86.37,
        forceRefresh: Boolean = false
    ): WeatherInfo? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cached != null && (now - cachedAtMs) < CACHE_TTL_MS && cached?.city == city) {
            return@withContext cached
        }
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,weather_code,is_day,wind_speed_10m" +
            "&daily=sunrise,sunset&timezone=auto&forecast_days=1"
        val raw = runCatching { httpGet(url) }.getOrNull() ?: return@withContext cached
        val info = runCatching {
            val root = JSONObject(raw)
            val cur = root.getJSONObject("current")
            val code = cur.optInt("weather_code", 0)
            val isDay = cur.optInt("is_day", 1) == 1
            val (cond, icon) = decodeWmo(code, isDay)
            val daily = root.optJSONObject("daily")
            val sr = daily?.optJSONArray("sunrise")?.optString(0).orEmpty().substringAfter("T").take(5)
            val ss = daily?.optJSONArray("sunset")?.optString(0).orEmpty().substringAfter("T").take(5)
            WeatherInfo(
                city = city,
                tempC = Math.round(cur.optDouble("temperature_2m", 0.0)).toInt(),
                condition = cond,
                icon = icon,
                isDay = isDay,
                windKmh = Math.round(cur.optDouble("wind_speed_10m", 0.0)).toInt(),
                sunrise = sr,
                sunset = ss
            )
        }.getOrNull() ?: return@withContext cached
        cached = info
        cachedAtMs = now
        info
    }

    private fun decodeWmo(code: Int, isDay: Boolean): Pair<String, String> = when (code) {
        0 -> "Clear" to if (isDay) "☀" else "☾"
        1, 2 -> "Partly Cloudy" to if (isDay) "⛅" else "☾"
        3 -> "Cloudy" to "☁"
        45, 48 -> "Foggy" to "〰"
        51, 53, 55, 56, 57 -> "Drizzle" to "☂"
        61, 63, 65, 66, 67, 80, 81, 82 -> "Rain" to "☂"
        71, 73, 75, 77, 85, 86 -> "Snow" to "❄"
        95, 96, 99 -> "Thunderstorm" to "⚡"
        else -> "Fair" to if (isDay) "☀" else "☾"
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 5000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "ArgusTV/1.4.0")
        }
        return try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
