package app.argus.tv.data

import android.content.Context
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight 1-file JSON backup & restore for ArgusTV settings, addon list, and Watchlist.
 * Never exports secrets, passwords, or authKeys.
 */
object BackupStore {
    suspend fun exportJson(
        context: Context,
        addonRepo: AddonRepo,
        historyStore: WatchHistoryStore
    ): String {
        val prefs = JSONObject()
            .put("audioLang", PlayerPrefs.getPreferredAudio(context))
            .put("subSize", PlayerPrefs.getSubSizeIndex(context))
            .put("aspect", PlayerPrefs.getAspectIndex(context))
            .put("speed", PlayerPrefs.getSpeedIndex(context))
            .put("addonTimeoutMs", PlayerPrefs.getAddonTimeoutMs(context))
            .put("boostTrusted", PlayerPrefs.getBoostTrustedHosts(context))
            .put("ambientIdleMin", PlayerPrefs.getAmbientIdleMinutes(context))
            .put("dialogueBoost", PlayerPrefs.getDialogueBoostLevel(context))
            .put("autoPlayNext", PlayerPrefs.getAutoPlayNext(context))
            .put("eqPreset", PlayerPrefs.getEqPreset(context))
            .put("screenDim", PlayerPrefs.getScreenDimPercent(context))
            .put("profile", PlayerPrefs.getActiveProfile(context))
            .put("weatherCity", PlayerPrefs.getWeatherCity(context))
            .put("weatherEnabled", PlayerPrefs.getWeatherEnabled(context))

        val addonsArr = JSONArray()
        addonRepo.addonsFlow.first().forEach { a ->
            addonsArr.put(
                JSONObject()
                    .put("url", a.manifestUrl)
                    .put("name", a.name)
                    .put("enabled", a.enabled)
            )
        }

        val watchlistArr = JSONArray()
        historyStore.watchlistFlow.first().forEach { w ->
            watchlistArr.put(
                JSONObject()
                    .put("id", w.id)
                    .put("type", w.type)
                    .put("name", w.name)
                    .put("poster", w.poster)
                    .put("year", w.year)
                    .put("rating", w.imdbRating)
            )
        }

        return JSONObject()
            .put("version", "1.4.0")
            .put("prefs", prefs)
            .put("addons", addonsArr)
            .put("watchlist", watchlistArr)
            .toString(2)
    }

    suspend fun importJson(
        context: Context,
        rawJson: String,
        addonRepo: AddonRepo,
        historyStore: WatchHistoryStore
    ): Boolean {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return false
        root.optJSONObject("prefs")?.let { p ->
            if (p.has("audioLang")) PlayerPrefs.setPreferredAudio(context, p.optString("audioLang", "hi"))
            if (p.has("subSize")) PlayerPrefs.setSubSizeIndex(context, p.optInt("subSize", 1))
            if (p.has("aspect")) PlayerPrefs.setAspectIndex(context, p.optInt("aspect", 0))
            if (p.has("speed")) PlayerPrefs.setSpeedIndex(context, p.optInt("speed", 1))
            if (p.has("addonTimeoutMs")) PlayerPrefs.setAddonTimeoutMs(context, p.optInt("addonTimeoutMs", 5500))
            if (p.has("boostTrusted")) PlayerPrefs.setBoostTrustedHosts(context, p.optBoolean("boostTrusted", true))
            if (p.has("ambientIdleMin")) PlayerPrefs.setAmbientIdleMinutes(context, p.optInt("ambientIdleMin", 5))
            if (p.has("dialogueBoost")) PlayerPrefs.setDialogueBoostLevel(context, p.optInt("dialogueBoost", 0))
            if (p.has("autoPlayNext")) PlayerPrefs.setAutoPlayNext(context, p.optBoolean("autoPlayNext", true))
            if (p.has("eqPreset")) PlayerPrefs.setEqPreset(context, p.optInt("eqPreset", 1))
            if (p.has("screenDim")) PlayerPrefs.setScreenDimPercent(context, p.optInt("screenDim", 0))
            if (p.has("profile")) PlayerPrefs.setActiveProfile(context, p.optString("profile", "Personal"))
            if (p.has("weatherCity")) PlayerPrefs.setWeatherCity(context, p.optString("weatherCity", "Purulia"))
            if (p.has("weatherEnabled")) PlayerPrefs.setWeatherEnabled(context, p.optBoolean("weatherEnabled", true))
        }

        val existingUrls = addonRepo.addonsFlow.first().map { it.manifestUrl.lowercase() }.toSet()
        root.optJSONArray("addons")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (url.isNotBlank() && url.lowercase() !in existingUrls) {
                    addonRepo.addAddonByUrl(url)
                    if (!obj.optBoolean("enabled", true)) {
                        addonRepo.setAddonEnabled(url, false)
                    }
                }
            }
        }

        val existingWl = historyStore.watchlistFlow.first().map { "${it.type}:${it.id}" }.toSet()
        root.optJSONArray("watchlist")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val type = obj.optString("type").ifBlank { "movie" }
                val name = obj.optString("name")
                if (id.isBlank() || name.isBlank() || "$type:$id" in existingWl) continue
                if (AdultContentFilter.isAdultText(name)) continue
                historyStore.toggleWatchlist(
                    WatchlistEntry(
                        id = id,
                        type = type,
                        name = name,
                        poster = obj.optString("poster"),
                        year = obj.optString("year"),
                        imdbRating = obj.optString("rating")
                    )
                )
            }
        }
        return true
    }
}
