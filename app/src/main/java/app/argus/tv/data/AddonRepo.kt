package app.argus.tv.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

private val Context.addonDataStore by preferencesDataStore(name = "argus_tv_addons")

data class InstalledAddon(
    val id: String,
    val name: String,
    val manifestUrl: String,
    val description: String = "",
    val enabled: Boolean = true,
    val avgLatencyMs: Long = 0L,
    val successCount: Int = 0,
    val failStreak: Int = 0,
    val directCount: Int = 0,
    val cooldownUntilMs: Long = 0L
) {
    val baseUrl: String
        get() = manifestUrl
            .trim()
            .removeSuffix("/manifest.json")
            .removeSuffix("/")

    val isInCooldown: Boolean
        get() = cooldownUntilMs > System.currentTimeMillis()
}

data class ResolvedStream(
    val addonName: String,
    val title: String,
    val description: String,
    val url: String?,
    val infoHash: String?,
    val fileIdx: Int? = null,
    val quality: String,
    val isDirect: Boolean,
    val sizeMb: Double? = null,
    val sizeLabel: String = "",
    val codecTag: String = "",
    val playabilityScore: Int = 0,
    val isSmartClean: Boolean = true
) {
    val dedupeKey: String
        get() = (url?.substringBefore("?") ?: infoHash).orEmpty().lowercase()
}

sealed class SyncResult {
    data class Success(val count: Int, val email: String) : SyncResult()
    data class Error(val message: String) : SyncResult()
}

private data class CachedStreams(
    val timestampMs: Long,
    val streams: List<ResolvedStream>
)

/**
 * High-speed Stremio-compatible addon manager engineered for 100+ addons on 938 MB RAM projectors:
 * - Smart import filtering (stream + movie/series only, host dedup, auto-standby beyond 8)
 * - Progressive streaming resolution with Semaphore(6) concurrency cap & 3s per-addon timeout
 * - Per-addon latency/reliability tracking + 6-hour circuit breaker for dead/slow addons
 * - 20-minute stream cache & URL/infoHash deduplication
 */
class AddonRepo(private val context: Context) {
    private object Keys {
        val ADDONS_JSON = stringPreferencesKey("addons_json")
        val STREMIO_EMAIL = stringPreferencesKey("stremio_email")
        val DIRECT_ONLY = booleanPreferencesKey("direct_only")
        val STREAM_REP_JSON = stringPreferencesKey("stream_reputation_json")
    }

    companion object {
        private const val MAX_CONCURRENT = 6
        private const val DEFAULT_ADDON_TIMEOUT_MS = 5500
        private const val PROBE_TIMEOUT_MS = 2000
        private const val MAX_FAIL_STREAK = 3
        private const val COOLDOWN_MS = 6L * 60L * 60L * 1000L // 6 hours
        private const val CACHE_TTL_MS = 20L * 60L * 1000L // 20 minutes
        private const val AUTO_ENABLE_CAP = 8
        private const val BONUS_VERIFIED_HOST = 150
        private const val PENALTY_DEAD_URL = -200
        private val ZERO_SEEDER_RX = Regex("""(?:👤|\bseeds?:?|\bs:?)\s*0\b""", RegexOption.IGNORE_CASE)
    }

    private val streamCache = ConcurrentHashMap<String, CachedStreams>()
    private val statsMutex = Mutex()
    private val reputationCache = ConcurrentHashMap<String, Int>()
    @Volatile private var reputationLoaded = false

    val addonsFlow: Flow<List<InstalledAddon>> = context.addonDataStore.data.map { prefs ->
        decodeAddons(prefs[Keys.ADDONS_JSON].orEmpty())
    }

    val stremioEmailFlow: Flow<String> = context.addonDataStore.data.map { prefs ->
        prefs[Keys.STREMIO_EMAIL].orEmpty()
    }

    val directOnlyFlow: Flow<Boolean> = context.addonDataStore.data.map { prefs ->
        prefs[Keys.DIRECT_ONLY] ?: false
    }

    suspend fun setDirectOnly(enabled: Boolean) {
        context.addonDataStore.edit { it[Keys.DIRECT_ONLY] = enabled }
    }

    suspend fun addAddonByUrl(rawUrl: String): SyncResult = withContext(Dispatchers.IO) {
        val normalized = normalizeManifestUrl(rawUrl)
            ?: return@withContext SyncResult.Error("Enter a valid http(s) manifest.json URL")

        if (AdultContentFilter.isAdultText(normalized)) {
            return@withContext SyncResult.Error("Blocked by family-safe filter")
        }

        val manifestJson = runCatching { httpGet(normalized, 6000) }.getOrNull()
            ?: return@withContext SyncResult.Error("Couldn't reach addon manifest")

        val obj = runCatching { JSONObject(manifestJson) }.getOrNull()
            ?: return@withContext SyncResult.Error("Invalid manifest JSON")

        val addonName = obj.optString("name").ifBlank { "Custom Addon" }
        val addonDesc = obj.optString("description")
        val addonId = obj.optString("id").ifBlank { normalized }
        val isFlaggedAdult = obj.optBoolean("adult", false) ||
            obj.optBoolean("nsfw", false) ||
            obj.optJSONObject("behaviorHints")?.optBoolean("adult", false) == true ||
            AdultContentFilter.isAdultText(addonId, addonName, addonDesc)
        if (isFlaggedAdult) {
            return@withContext SyncResult.Error("Blocked by family-safe filter")
        }

        val addon = InstalledAddon(
            id = addonId,
            name = addonName,
            manifestUrl = normalized,
            description = addonDesc,
            enabled = true
        )

        val current = addonsFlow.first().filterNot {
            it.manifestUrl.equals(addon.manifestUrl, ignoreCase = true)
        }
        saveAddons(listOf(addon) + current)
        SyncResult.Success(count = 1, email = addon.name)
    }

    suspend fun recordStreamOutcome(url: String, addonName: String, success: Boolean) {
        ensureReputationLoaded()
        val host = runCatching { URL(url).host.lowercase() }.getOrDefault("")
        val urlKey = "u:${url.substringBefore("?").lowercase()}"
        val hostKey = if (host.isNotBlank()) "h:$host" else ""
        if (success) {
            if (hostKey.isNotBlank()) reputationCache[hostKey] = BONUS_VERIFIED_HOST
            if (addonName.isNotBlank()) reputationCache["a:${addonName.lowercase()}"] = BONUS_VERIFIED_HOST / 2
            reputationCache.remove(urlKey)
        } else {
            reputationCache[urlKey] = PENALTY_DEAD_URL
        }
        persistReputation()
    }

    private suspend fun ensureReputationLoaded() {
        if (reputationLoaded) return
        val raw = context.addonDataStore.data.first()[Keys.STREAM_REP_JSON].orEmpty()
        if (raw.isNotBlank()) {
            runCatching {
                val obj = JSONObject(raw)
                obj.keys().forEach { k ->
                    reputationCache[k] = obj.optInt(k, 0)
                }
            }
        }
        reputationLoaded = true
    }

    private suspend fun persistReputation() {
        val trimmed = reputationCache.entries
            .sortedByDescending { (k, v) -> (if (v > 0) 10_000 else 0) + kotlin.math.abs(v) + (if (k.startsWith("h:")) 500 else 0) }
            .take(120)
        val obj = JSONObject()
        for ((k, v) in trimmed) obj.put(k, v)
        context.addonDataStore.edit { it[Keys.STREAM_REP_JSON] = obj.toString() }
    }

    suspend fun toggleAddon(manifestUrl: String) {
        val updated = addonsFlow.first().map {
            if (it.manifestUrl == manifestUrl) it.copy(enabled = !it.enabled, cooldownUntilMs = 0L) else it
        }
        saveAddons(updated)
    }

    suspend fun setAddonEnabled(manifestUrl: String, enabled: Boolean) {
        val updated = addonsFlow.first().map {
            if (it.manifestUrl == manifestUrl) it.copy(enabled = enabled, cooldownUntilMs = if (enabled) 0L else it.cooldownUntilMs) else it
        }
        saveAddons(updated)
    }

    suspend fun removeAddon(manifestUrl: String) {
        val updated = addonsFlow.first().filterNot { it.manifestUrl == manifestUrl }
        saveAddons(updated)
    }

    suspend fun enableTopFast(limit: Int = 6) {
        val current = addonsFlow.first()
        val ranked = current.sortedWith(addonPriorityComparator())
        val keepUrls = ranked.take(limit).map { it.manifestUrl }.toSet()
        saveAddons(current.map { it.copy(enabled = it.manifestUrl in keepUrls, cooldownUntilMs = 0L) })
    }

    suspend fun setAllEnabled(enabled: Boolean) {
        val current = addonsFlow.first()
        saveAddons(current.map { it.copy(enabled = enabled, cooldownUntilMs = if (enabled) 0L else it.cooldownUntilMs) })
    }

    suspend fun resetCooldowns() {
        val current = addonsFlow.first()
        saveAddons(current.map { it.copy(failStreak = 0, cooldownUntilMs = 0L) })
    }

    suspend fun syncWithStremioLogin(email: String, password: String): SyncResult =
        withContext(Dispatchers.IO) {
            val cleanEmail = email.trim()
            if (cleanEmail.isBlank() || password.isBlank()) {
                return@withContext SyncResult.Error("Email and password are required")
            }
            val body = JSONObject()
                .put("email", cleanEmail)
                .put("password", password)
                .put("type", "Login")
                .toString()

            val resp = runCatching { httpPost("https://api.strem.io/api/login", body) }.getOrNull()
                ?: return@withContext SyncResult.Error("Could not reach Stremio login API")

            val root = runCatching { JSONObject(resp) }.getOrNull()
                ?: return@withContext SyncResult.Error("Unexpected response from Stremio")

            val err = root.optJSONObject("error")?.optString("message")
            if (!err.isNullOrBlank()) {
                return@withContext SyncResult.Error(err)
            }
            val authKey = root.optJSONObject("result")?.optString("authKey").orEmpty()
            if (authKey.isBlank()) {
                return@withContext SyncResult.Error("Stremio did not return an authKey")
            }

            syncWithAuthKey(authKey, cleanEmail)
        }

    suspend fun syncWithAuthKey(authKey: String, emailLabel: String = "Stremio Account"): SyncResult =
        withContext(Dispatchers.IO) {
            val cleanKey = authKey.trim()
            if (cleanKey.isBlank()) {
                return@withContext SyncResult.Error("authKey is empty")
            }
            val body = JSONObject()
                .put("type", "AddonCollectionGet")
                .put("authKey", cleanKey)
                .put("update", true)
                .toString()

            val resp = runCatching { httpPost("https://api.strem.io/api/addonCollectionGet", body) }.getOrNull()
                ?: return@withContext SyncResult.Error("Could not fetch Stremio addons")

            val root = runCatching { JSONObject(resp) }.getOrNull()
                ?: return@withContext SyncResult.Error("Invalid addonCollectionGet JSON")

            val err = root.optJSONObject("error")?.optString("message")
            if (!err.isNullOrBlank()) {
                return@withContext SyncResult.Error(err)
            }

            val addonsArr = root.optJSONObject("result")?.optJSONArray("addons")
                ?: return@withContext SyncResult.Error("No addons found on this account")

            val existingMap = addonsFlow.first().associateBy { it.manifestUrl.lowercase() }
            val synced = mutableListOf<InstalledAddon>()
            val seenKeys = mutableSetOf<String>()
            var newlyEnabled = existingMap.values.count { it.enabled }

            for (i in 0 until addonsArr.length()) {
                val entry = addonsArr.optJSONObject(i) ?: continue
                val transport = normalizeManifestUrl(entry.optString("transportUrl")) ?: continue
                val dedupeKey = transport.lowercase()
                if (!seenKeys.add(dedupeKey)) continue

                val manifest = entry.optJSONObject("manifest")
                val resources = manifest?.optJSONArray("resources")
                if (resources != null && !hasStreamResource(resources)) continue

                val types = manifest?.optJSONArray("types")
                if (types != null && types.length() > 0 && !supportsMovieOrSeries(types)) continue

                val addonId = manifest?.optString("id").orEmpty().ifBlank { transport }
                val addonName = manifest?.optString("name").orEmpty().ifBlank { "Addon" }
                val addonDesc = manifest?.optString("description").orEmpty()
                val isFlaggedAdult = manifest?.optBoolean("adult", false) == true ||
                    manifest?.optBoolean("nsfw", false) == true ||
                    manifest?.optJSONObject("behaviorHints")?.optBoolean("adult", false) == true ||
                    AdultContentFilter.isAdultText(transport, addonId, addonName, addonDesc)
                if (isFlaggedAdult) continue

                val prior = existingMap[dedupeKey]
                val shouldEnable = when {
                    prior != null -> prior.enabled
                    newlyEnabled < AUTO_ENABLE_CAP -> {
                        newlyEnabled++
                        true
                    }
                    else -> false // Park excess addons in Standby so first launch stays instant
                }

                synced.add(
                    InstalledAddon(
                        id = manifest?.optString("id").orEmpty().ifBlank { transport },
                        name = manifest?.optString("name").orEmpty().ifBlank { "Addon" },
                        manifestUrl = transport,
                        description = manifest?.optString("description").orEmpty(),
                        enabled = shouldEnable,
                        avgLatencyMs = prior?.avgLatencyMs ?: 0L,
                        successCount = prior?.successCount ?: 0,
                        failStreak = prior?.failStreak ?: 0,
                        directCount = prior?.directCount ?: 0,
                        cooldownUntilMs = prior?.cooldownUntilMs ?: 0L
                    )
                )
            }

            val customOnly = existingMap.values.filterNot { it.manifestUrl.lowercase() in seenKeys }
            val merged = (synced + customOnly).sortedWith(addonPriorityComparator())
            saveAddons(merged)
            context.addonDataStore.edit { prefs ->
                prefs[Keys.STREMIO_EMAIL] = emailLabel
            }
            SyncResult.Success(count = synced.size, email = emailLabel)
        }

    /**
     * Progressive, concurrency-capped stream resolver.
     * Emits sorted, deduplicated streams live as each addon completes instead of
     * stalling for the slowest dead addon.
     */
    fun resolveStreamsFlow(
        type: String,
        id: String,
        directOnly: Boolean
    ): Flow<List<ResolvedStream>> = channelFlow {
        val cacheKey = "$type:$id:$directOnly"
        val now = System.currentTimeMillis()
        streamCache[cacheKey]?.takeIf { now - it.timestampMs < CACHE_TTL_MS }?.let { cached ->
            send(cached.streams)
            return@channelFlow
        }

        val candidates = addonsFlow.first()
            .filter { it.enabled && !it.isInCooldown }
            .sortedWith(addonPriorityComparator())

        if (candidates.isEmpty()) {
            send(emptyList())
            return@channelFlow
        }

        ensureReputationLoaded()

        val semaphore = Semaphore(MAX_CONCURRENT)
        val collected = LinkedHashMap<String, ResolvedStream>()
        val collectMutex = Mutex()
        val updatedStats = ConcurrentHashMap<String, InstalledAddon>()
        val startedAtMs = System.currentTimeMillis()
        // Keep progressive display instant while letting smooth slower hosts (PixelDrain/HubCloud) finish

        coroutineScope {
            val jobs = candidates.map { addon ->
                launch(Dispatchers.IO) {
                    semaphore.withPermit {
                        val t0 = System.currentTimeMillis()
                        val fetched = runCatching { fetchAddonStreams(addon, type, id) }.getOrNull()
                        val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(1L)

                        if (fetched != null) {
                            val directHits = fetched.count { it.isDirect }
                            val newAvg = if (addon.successCount == 0) elapsed
                            else ((addon.avgLatencyMs * 3) + elapsed) / 4
                            updatedStats[addon.manifestUrl] = addon.copy(
                                avgLatencyMs = newAvg,
                                successCount = addon.successCount + 1,
                                failStreak = 0,
                                directCount = addon.directCount + directHits,
                                cooldownUntilMs = 0L
                            )

                            val filtered = if (directOnly) fetched.filter { it.isDirect } else fetched
                            if (filtered.isNotEmpty()) {
                                val snapshot = collectMutex.withLock {
                                    for (s in filtered) {
                                        val k = s.dedupeKey
                                        if (k.isNotBlank() && !collected.containsKey(k)) {
                                            collected[k] = s
                                        }
                                    }
                                    finalizeStreams(collected.values)
                                }
                                send(snapshot)
                            }
                        } else {
                            val streak = addon.failStreak + 1
                            updatedStats[addon.manifestUrl] = addon.copy(
                                failStreak = streak,
                                cooldownUntilMs = if (streak >= MAX_FAIL_STREAK) {
                                    System.currentTimeMillis() + COOLDOWN_MS
                                } else addon.cooldownUntilMs
                            )
                        }
                    }
                }
            }
            jobs.forEach { it.join() }
        }

        val finalList = finalizeStreams(collected.values)
        if (finalList.isNotEmpty()) {
            streamCache[cacheKey] = CachedStreams(System.currentTimeMillis(), finalList)
        }
        send(finalList)

        if (updatedStats.isNotEmpty()) {
            statsMutex.withLock {
                val merged = addonsFlow.first().map { updatedStats[it.manifestUrl] ?: it }
                saveAddons(merged)
            }
        }
    }

    /**
     * Smart Mode: hides oversized (>12 GB), REMUX, CAM/TS, and Dolby Vision links
     * whenever at least 1 clean playable link exists, so family nights stay effortless.
     * Falls back cleanly to all links if a title only has heavy/non-direct results.
     */
    private fun finalizeStreams(raw: Collection<ResolvedStream>): List<ResolvedStream> {
        val sorted = raw.sortedWith(streamComparator())
        val clean = sorted.filter { it.isSmartClean }
        return (if (clean.isNotEmpty()) clean else sorted).take(45)
    }

    private fun addonPriorityComparator(): Comparator<InstalledAddon> =
        compareByDescending<InstalledAddon> { it.enabled && !it.isInCooldown }
            .thenByDescending { it.directCount > 0 }
            .thenByDescending { it.successCount > 0 }
            .thenBy { if (it.avgLatencyMs > 0L) it.avgLatencyMs else Long.MAX_VALUE }
            .thenBy { it.name.lowercase() }

    private fun streamComparator(): Comparator<ResolvedStream> =
        compareByDescending<ResolvedStream> { it.playabilityScore }
            .thenByDescending { it.isDirect }
            .thenBy { it.sizeMb ?: Double.MAX_VALUE }
            .thenBy { it.addonName.lowercase() }

    private fun fetchAddonStreams(addon: InstalledAddon, type: String, id: String): List<ResolvedStream> {
        val url = "${addon.baseUrl}/stream/$type/$id.json"
        val timeoutMs = PlayerPrefs.getAddonTimeoutMs(context)
        val boostTrusted = PlayerPrefs.getBoostTrustedHosts(context)
        val prefAudio = PlayerPrefs.getPreferredAudio(context)
        val raw = httpGet(url, timeoutMs = timeoutMs)
        val arr = JSONObject(raw).optJSONArray("streams") ?: return emptyList()
        val list = ArrayList<ResolvedStream>(minOf(arr.length(), 12))
        val isSeries = type.equals("series", ignoreCase = true)
        for (i in 0 until minOf(arr.length(), 12)) {
            val s = arr.optJSONObject(i) ?: continue
            val directUrl = s.optString("url").takeIf { it.startsWith("http", ignoreCase = true) }
            val infoHash = s.optString("infoHash").takeIf { it.isNotBlank() }
            if (directUrl == null && infoHash == null) continue

            val name = s.optString("name").ifBlank { addon.name }.replace("\n", " ").trim()
            val desc = s.optString("description").ifBlank { s.optString("title") }.replace("\n", " ").trim()
            val combined = "$name $desc"
            val hints = s.optJSONObject("behaviorHints")
            val isAdultStream = hints?.optBoolean("adult", false) == true ||
                AdultContentFilter.isAdultText(addon.name, name, desc, directUrl)
            if (isAdultStream) continue

            // Auto-purge dead 0-seeder torrent links (mirrors Argus Mac README)
            if (directUrl == null && ZERO_SEEDER_RX.containsMatchIn(combined)) continue

            val quality = extractQuality(combined)
            val fileIdx = if (s.has("fileIdx")) s.optInt("fileIdx") else null
            val isDirect = directUrl != null

            val videoSizeBytes = hints?.optLong("videoSize", 0L) ?: 0L
            val sizeMb = when {
                videoSizeBytes > 0L -> videoSizeBytes / (1024.0 * 1024.0)
                else -> parseSizeMb(combined)
            }
            val sizeLabel = formatSize(sizeMb)
            val lower = combined.lowercase()
            val isRemux = "remux" in lower
            val isCam = Regex("""\b(cam|hdcam|ts|hdts|telesync|scr|dvdscr)\b""").containsMatchIn(lower)
            val isDv = Regex("""\b(dv|dovi|dolby[\s._-]?vision)\b""").containsMatchIn(lower)
            val isHdr = Regex("""\b(hdr10\+|hdr10|hdr|hlg|10[\s._-]?bit|hi10p)\b""").containsMatchIn(lower)
            val isHeavyAudio = Regex("""\b(truehd|dts[\s._-]?hd|dts-x|dts)\b""").containsMatchIn(lower)
            val isSurroundAudio = Regex("""\b(ddp|eac3|e-ac-3|ac3|dd5\.1)\b""").containsMatchIn(lower)
            val isNativeSafeAudio = Regex("""\b(aac|mp3|opus|flac|vorbis)\b""").containsMatchIn(lower)
            val isAv1 = Regex("""\bav1\b""").containsMatchIn(lower)
            val isX264 = Regex("""\b(x264|h\.?264|avc)\b""").containsMatchIn(lower)
            val isHevc = Regex("""\b(x265|h\.?265|hevc)\b""").containsMatchIn(lower)
            val isWebSource = Regex("""\b(web[\s._-]?dl|webrip)\b""").containsMatchIn(lower)
            val isBluRay = Regex("""\b(bluray|blu-ray|bdrip|brrip)\b""").containsMatchIn(lower)
            val isHindi = Regex("""\b(hindi|hin|dual[\s._-]?audio|multi[\s._-]?audio)\b""").containsMatchIn(lower)
            val urlLower = directUrl.orEmpty().lowercase()
            val isTrustedHost = boostTrusted && (
                "pixeldrain" in urlLower || "hubcloud" in urlLower || "gofile" in urlLower ||
                "gdflix" in urlLower || "workers.dev" in urlLower || "r2.dev" in urlLower ||
                "pixeldrain" in lower || "hubcloud" in lower || "gofile" in lower
            )

            val codecTag = when {
                isRemux -> "REMUX"
                isCam -> "CAM"
                isDv -> "DV"
                isHdr -> "HDR"
                isAv1 -> "AV1"
                isX264 -> "x264"
                isHevc -> "HEVC"
                else -> ""
            }

            // Beem 470 Playability Score + Learned Reputation (+150 verified / -200 dead)
            var score = 0
            score += if (isDirect) 40 else -25
            score += when (quality) {
                "1080p" -> 24
                "720p" -> 14
                "4K" -> if (sizeMb == null || sizeMb <= 6144.0) 8 else -8
                "HD" -> 11
                else -> 5
            }
            if (sizeMb != null) {
                val maxSweetMb = if (isSeries) 1300.0 else 4096.0
                val minSweetMb = if (isSeries) 350.0 else 1536.0
                val floorMb = if (isSeries) 140.0 else 550.0
                score += when {
                    sizeMb in minSweetMb..maxSweetMb -> 22
                    sizeMb in (maxSweetMb + 0.1)..6144.0 -> 12
                    sizeMb >= floorMb && sizeMb < minSweetMb -> 8
                    sizeMb < floorMb -> -10
                    sizeMb in 6144.1..12288.0 -> -18
                    else -> -45
                }
            } else {
                score += 6
            }
            if (isBluRay) score += 10
            else if (isWebSource) score += 8
            if (isX264) score += 6
            else if (isHevc && !isDv && !isHdr) score += 4
            if (isNativeSafeAudio && !isHeavyAudio) score += 10
            else if (isSurroundAudio && !isHeavyAudio) score -= 6
            if (isRemux) score -= 45
            if (isHdr) score -= 20
            if (isDv || isAv1) score -= 18
            if (isHeavyAudio) score -= 20
            if (isCam) score -= 35
            if (isTrustedHost) score += 18
            if (prefAudio == "hi" && isHindi) score += 16
            if (addon.avgLatencyMs in 1L..600L) score += 6

            // Apply learned working/dead reputation
            if (directUrl != null) {
                val urlKey = "u:${directUrl.substringBefore("?").lowercase()}"
                val host = runCatching { URL(directUrl).host.lowercase() }.getOrDefault("")
                score += (reputationCache[urlKey] ?: 0)
                if (host.isNotBlank()) score += (reputationCache["h:$host"] ?: 0)
            }
            score += (reputationCache["a:${addon.name.lowercase()}"] ?: 0)

            val isOversized = sizeMb != null && sizeMb > 12288.0
            val isSmartClean = !isOversized && !isRemux && !isCam && !isDv

            list.add(
                ResolvedStream(
                    addonName = addon.name,
                    title = name.take(48),
                    description = desc.take(120),
                    url = directUrl,
                    infoHash = infoHash,
                    fileIdx = fileIdx,
                    quality = quality,
                    isDirect = isDirect,
                    sizeMb = sizeMb,
                    sizeLabel = sizeLabel,
                    codecTag = codecTag,
                    playabilityScore = score.coerceIn(-200, 300),
                    isSmartClean = isSmartClean
                )
            )
        }
        return list
    }

    private fun parseSizeMb(text: String): Double? {
        val m = Regex("""(\d+(?:\.\d+)?)\s*(gb|gib|mb|mib)\b""", RegexOption.IGNORE_CASE).find(text)
            ?: return null
        val value = m.groupValues[1].toDoubleOrNull() ?: return null
        val unit = m.groupValues[2].lowercase()
        val mb = if (unit.startsWith("g")) value * 1024.0 else value
        return if (mb in 30.0..200_000.0) mb else null
    }

    private fun formatSize(sizeMb: Double?): String {
        if (sizeMb == null) return ""
        return if (sizeMb >= 1024.0) {
            String.format(java.util.Locale.US, "%.1f GB", sizeMb / 1024.0)
        } else {
            "${sizeMb.toInt()} MB"
        }
    }

    private fun hasStreamResource(resources: JSONArray): Boolean {
        for (i in 0 until resources.length()) {
            val item = resources.opt(i)
            val name = when (item) {
                is String -> item
                is JSONObject -> item.optString("name")
                else -> ""
            }
            if (name.equals("stream", ignoreCase = true)) return true
        }
        return false
    }

    private fun supportsMovieOrSeries(types: JSONArray): Boolean {
        for (i in 0 until types.length()) {
            val t = types.optString(i).lowercase()
            if (t == "movie" || t == "series") return true
        }
        return false
    }

    private fun normalizeManifestUrl(raw: String): String? {
        val trimmed = raw.trim().replace("stremio://", "https://")
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return null
        return if (trimmed.endsWith(".json")) trimmed else "${trimmed.removeSuffix("/")}/manifest.json"
    }

    private fun extractQuality(text: String): String {
        val lower = text.lowercase()
        return when {
            "2160p" in lower || "4k" in lower -> "4K"
            "1080p" in lower -> "1080p"
            "720p" in lower -> "720p"
            "480p" in lower -> "480p"
            else -> "HD"
        }
    }

    private fun qualityRank(q: String): Int = when (q) {
        "4K" -> 4
        "1080p" -> 3
        "720p" -> 2
        "HD" -> 1
        else -> 0
    }

    private suspend fun saveAddons(list: List<InstalledAddon>) {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("name", a.name)
                    .put("manifestUrl", a.manifestUrl)
                    .put("description", a.description)
                    .put("enabled", a.enabled)
                    .put("avgLatencyMs", a.avgLatencyMs)
                    .put("successCount", a.successCount)
                    .put("failStreak", a.failStreak)
                    .put("directCount", a.directCount)
                    .put("cooldownUntilMs", a.cooldownUntilMs)
            )
        }
        context.addonDataStore.edit { prefs ->
            prefs[Keys.ADDONS_JSON] = arr.toString()
        }
    }

    private fun decodeAddons(raw: String): List<InstalledAddon> {
        if (raw.isBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<InstalledAddon>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("manifestUrl")
            if (url.isBlank()) continue
            out.add(
                InstalledAddon(
                    id = o.optString("id").ifBlank { url },
                    name = o.optString("name").ifBlank { "Addon" },
                    manifestUrl = url,
                    description = o.optString("description"),
                    enabled = o.optBoolean("enabled", true),
                    avgLatencyMs = o.optLong("avgLatencyMs", 0L),
                    successCount = o.optInt("successCount", 0),
                    failStreak = o.optInt("failStreak", 0),
                    directCount = o.optInt("directCount", 0),
                    cooldownUntilMs = o.optLong("cooldownUntilMs", 0L)
                )
            )
        }
        return out
    }

    private fun httpGet(urlStr: String, timeoutMs: Int): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "ArgusTV/1.1.0")
        }
        return try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPost(urlStr: String, jsonBody: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000
            readTimeout = 10000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "ArgusTV/1.1.0")
        }
        return try {
            OutputStreamWriter(conn.outputStream).use { it.write(jsonBody) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            BufferedReader(InputStreamReader(stream)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
