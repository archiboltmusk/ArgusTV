package app.argus.tv.ui

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Text
import app.argus.tv.data.AddonRepo
import app.argus.tv.data.AppLauncherRepo
import app.argus.tv.data.BackupStore
import app.argus.tv.data.IptvChannel
import app.argus.tv.data.IptvRepo
import app.argus.tv.data.JellyfinRepo
import app.argus.tv.data.LocalMediaRepo
import app.argus.tv.data.LocalVideoItem
import app.argus.tv.data.WeatherInfo
import app.argus.tv.data.WeatherRepo
import kotlinx.coroutines.runBlocking
import app.argus.tv.data.CinemetaRepo
import app.argus.tv.data.InstalledAddon
import app.argus.tv.CrashLogHelper
import app.argus.tv.data.InstalledTvApp
import app.argus.tv.data.PlayerPrefs
import app.argus.tv.data.LastWatched
import app.argus.tv.data.MediaItem
import app.argus.tv.data.QrRemoteServer
import app.argus.tv.data.ResolvedStream
import app.argus.tv.data.SyncResult
import app.argus.tv.data.WatchHistoryStore
import app.argus.tv.data.WatchlistEntry
import coil.compose.AsyncImage
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AddonFilter(val label: String) {
    ACTIVE("Active"),
    STANDBY("Standby"),
    SLOW("Cooldown"),
    ALL("All")
}

@Composable
fun HomeScreen(historyStore: WatchHistoryStore, homeResetToken: Int = 0) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val addonRepo = remember { AddonRepo(context.applicationContext) }

    var activeTab by remember { mutableStateOf(ArgusTab.HOME) }
    var clockText by remember { mutableStateOf(formatClock()) }
    var isOnline by remember { mutableStateOf(checkOnline(context)) }

    var popularMovies by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var trendingSeries by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var actionMovies by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var sciFiMovies by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var thrillerMovies by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var familyMovies by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var movieMood by remember { mutableStateOf("Trending") }
    var seriesMood by remember { mutableStateOf("Trending") }
    var jellyfinItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var localVideos by remember { mutableStateOf<List<LocalVideoItem>>(emptyList()) }
    var iptvChannels by remember { mutableStateOf<List<IptvChannel>>(emptyList()) }
    var iptvFavorites by remember { mutableStateOf(IptvRepo.getFavorites(context)) }
    var bootAppPkg by remember { mutableStateOf(PlayerPrefs.getBootApp(context)) }
    var weatherInfo by remember { mutableStateOf<WeatherInfo?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var focusedHero by remember { mutableStateOf<MediaItem?>(null) }

    var selectedItem by remember { mutableStateOf<MediaItem?>(null) }
    var selectedEpisode by remember { mutableStateOf<app.argus.tv.data.EpisodeItem?>(null) }
    var isLoadingMeta by remember { mutableStateOf(false) }
    var resolvedStreams by remember { mutableStateOf<List<ResolvedStream>>(emptyList()) }
    var isLoadingStreams by remember { mutableStateOf(false) }
    var streamJob by remember { mutableStateOf<Job?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }

    var showQrModal by remember { mutableStateOf(false) }
    var showAmbient by remember { mutableStateOf(false) }
    var showCalibration by remember { mutableStateOf(false) }
    var showArgusSettings by remember { mutableStateOf(false) }
    var autoPlayPendingId by remember { mutableStateOf<String?>(null) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    val apps = remember { AppLauncherRepo.loadApps(context) }
    val historyList by historyStore.historyListFlow.collectAsState(initial = emptyList())
    val watchlist by historyStore.watchlistFlow.collectAsState(initial = emptyList())
    var ambientIdleMin by remember { mutableStateOf(PlayerPrefs.getAmbientIdleMinutes(context)) }
    var sleepTimerMin by remember { mutableStateOf(PlayerPrefs.getSleepTimerMinutes(context)) }
    var screenDimPct by remember { mutableStateOf(PlayerPrefs.getScreenDimPercent(context)) }
    var activeProfile by remember { mutableStateOf(PlayerPrefs.getActiveProfile(context)) }
    var guestLock by remember { mutableStateOf(PlayerPrefs.getGuestLock(context)) }
    var weatherEnabled by remember { mutableStateOf(PlayerPrefs.getWeatherEnabled(context)) }
    var lastInteractionMs by remember { mutableStateOf(System.currentTimeMillis()) }
    val recentSearches by historyStore.recentSearchesFlow.collectAsState(initial = emptyList())
    val addons by addonRepo.addonsFlow.collectAsState(initial = emptyList())
    val stremioEmail by addonRepo.stremioEmailFlow.collectAsState(initial = "")
    val directOnly by addonRepo.directOnlyFlow.collectAsState(initial = false)

    val showToast: (String) -> Unit = { msg ->
        statusBanner = msg
        scope.launch {
            delay(3200L)
            if (statusBanner == msg) statusBanner = null
        }
    }

    val performSearch: (String) -> Unit = { raw ->
        val clean = raw.trim()
        if (clean.length >= 2) {
            if (app.argus.tv.data.AdultContentFilter.isAdultText(clean)) {
                showToast("Blocked by family-safe filter")
            } else {
                searchQuery = clean
                activeTab = ArgusTab.SEARCH
                showQrModal = false
                isSearching = true
                scope.launch {
                    historyStore.addRecentSearch(clean)
                    searchResults = CinemetaRepo.search(clean)
                    isSearching = false
                }
            }
        }
    }

    val playResolvedStream: (MediaItem, ResolvedStream, List<ResolvedStream>, String) -> Unit = { modal, stream, allStreams, displayTitle ->
        if (stream.isDirect && !stream.url.isNullOrBlank()) {
            val fallbackItems = allStreams
                .filter { it.isDirect && !it.url.isNullOrBlank() && it.url != stream.url }
                .take(4)
            val qualityBadge = listOf(stream.quality, stream.sizeLabel)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            val fallbackLabels = fallbackItems.map { f ->
                listOf(f.quality, f.sizeLabel, f.addonName)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
            }
            launchPlayer(
                context = context,
                title = displayTitle,
                url = stream.url,
                startMs = 0L,
                fallbackUrls = fallbackItems.mapNotNull { it.url },
                addonName = stream.addonName,
                qualityLabel = qualityBadge,
                streamLabels = fallbackLabels,
                isSeries = (modal.type == "series"),
                mediaId = if (modal.type == "series") (selectedEpisode?.id ?: modal.id) else modal.id,
                mediaType = modal.type
            )
        } else if (!stream.infoHash.isNullOrBlank()) {
            launchExternalMagnet(context, stream.infoHash, modal)
        }
    }

    val startStreamResolution: (MediaItem, String?) -> Unit = { item, targetId ->
        val resolveId = targetId ?: item.id
        streamJob?.cancel()
        resolvedStreams = emptyList()
        if (addons.none { it.enabled && !it.isInCooldown }) {
            isLoadingStreams = false
            if (autoPlayPendingId == item.id) {
                autoPlayPendingId = null
                showToast("Enable addons in Phone Remote first")
            }
        } else {
            isLoadingStreams = true
            streamJob = scope.launch {
                addonRepo.resolveStreamsFlow(item.type, resolveId, directOnly).collect { partial ->
                    if (selectedItem?.id == item.id) {
                        resolvedStreams = partial
                        val firstDirect = partial.firstOrNull { it.isDirect && !it.url.isNullOrBlank() }
                        if (autoPlayPendingId == item.id && firstDirect != null) {
                            autoPlayPendingId = null
                            val displayTitle = selectedEpisode?.let { "${item.name} · ${it.shortCode}" } ?: item.name
                            playResolvedStream(item, firstDirect, partial, displayTitle)
                        }
                    }
                }
                isLoadingStreams = false
                if (autoPlayPendingId == item.id) {
                    autoPlayPendingId = null
                    val best = resolvedStreams.firstOrNull()
                    if (best != null) {
                        val displayTitle = selectedEpisode?.let { "${item.name} · ${it.shortCode}" } ?: item.name
                        playResolvedStream(item, best, resolvedStreams, displayTitle)
                    } else {
                        showToast("No playable streams found")
                    }
                }
            }
        }
    }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val qrServer = remember {
        QrRemoteServer(
            port = 8765,
            getAddons = { addons },
            onSearch = { q -> scope.launch { performSearch(q) } },
            onPlayTitle = { type, id, name ->
                scope.launch {
                    showQrModal = false
                    showAmbient = false
                    showCalibration = false
                    autoPlayPendingId = id
                    val stub = MediaItem(id = id, type = type, name = name.ifBlank { "Loading…" }, year = "", imdbRating = "", runtime = "", genres = emptyList(), description = "", poster = "", background = "", logo = "")
                    selectedItem = stub
                    selectedEpisode = null
                    isLoadingMeta = true
                    showToast("Starting $name…")
                    val full = CinemetaRepo.getMeta(type, id) ?: stub
                    selectedItem = full
                    isLoadingMeta = false
                    if (full.type == "series" && full.episodes.isNotEmpty()) {
                        val ep = full.episodes.first()
                        selectedEpisode = ep
                        startStreamResolution(full, ep.id)
                    } else {
                        startStreamResolution(full, full.id)
                    }
                }
            },
            onControl = { action ->
                scope.launch {
                    when (action) {
                        "vol_up" -> audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                        "vol_down" -> audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                        "mute" -> audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
                        "ambient" -> { showCalibration = false; showAmbient = !showAmbient }
                        "calibrate" -> { showAmbient = false; showCalibration = !showCalibration }
                        "playpause", "rw10", "ff10", "aspect" -> PlayerActivity.dispatchRemoteAction(action)
                        "back" -> {
                            if (!PlayerActivity.dispatchRemoteAction("back")) {
                                when {
                                    showCalibration -> showCalibration = false
                                    showAmbient -> showAmbient = false
                                    showQrModal -> showQrModal = false
                                    selectedItem != null -> { streamJob?.cancel(); isLoadingStreams = false; selectedItem = null }
                                    else -> activeTab = ArgusTab.HOME
                                }
                            }
                        }
                        "home" -> {
                            PlayerActivity.dispatchRemoteAction("home")
                            showCalibration = false
                            showAmbient = false
                            showQrModal = false
                            selectedItem = null
                            activeTab = ArgusTab.HOME
                        }
                    }
                }
            },
            getPlaybackStatus = { PlayerActivity.getPlaybackStatusJson() },
            onSeekTo = { posMs -> PlayerActivity.seekToRemote(posMs) },
            onSetSleepTimer = { min ->
                scope.launch {
                    sleepTimerMin = min
                    PlayerPrefs.setSleepTimerMinutes(context, min)
                    showToast(if (min > 0) "Sleep timer: ${min}m" else "Sleep timer Off")
                }
            },
            onPlayUrl = { url, title ->
                scope.launch {
                    showQrModal = false
                    showAmbient = false
                    showCalibration = false
                    showToast("Playing $title…")
                    launchPlayer(context = context, title = title, url = url, startMs = 0L)
                }
            },
            getBackupJson = { runBlocking { BackupStore.exportJson(context, addonRepo, historyStore) } },
            onRestoreBackup = { raw -> runBlocking { BackupStore.importJson(context, raw, addonRepo, historyStore) } },
            onConfigureJellyfin = { sUrl, apiKey, uid ->
                JellyfinRepo.saveConfig(context, sUrl, apiKey, uid)
                scope.launch {
                    jellyfinItems = JellyfinRepo.fetchLibraryItems(context)
                    showToast("Jellyfin synced: ${jellyfinItems.size} items")
                }
            },
            onLoginJellyfin = { sUrl, user, pw ->
                scope.launch {
                    val res = JellyfinRepo.login(context, sUrl, user, pw)
                    if (res.isSuccess) {
                        jellyfinItems = JellyfinRepo.fetchLibraryItems(context)
                        showToast("Jellyfin connected: ${jellyfinItems.size} items")
                    } else {
                        showToast("Jellyfin login failed")
                    }
                }
            },
            onClearJellyfin = {
                JellyfinRepo.clearConfig(context)
                jellyfinItems = emptyList()
                showToast("Jellyfin disconnected")
            },
            onSetIptvUrl = { url ->
                IptvRepo.savePlaylistUrl(context, url)
                scope.launch {
                    iptvChannels = IptvRepo.loadChannels(context)
                    activeTab = ArgusTab.LIVE
                    showToast("Loaded ${iptvChannels.size} Live TV channels")
                }
            },
            onSetIptvRaw = { raw ->
                IptvRepo.saveRawM3u(context, raw)
                scope.launch {
                    iptvChannels = IptvRepo.loadChannels(context)
                    activeTab = ArgusTab.LIVE
                    showToast("Loaded ${iptvChannels.size} Live TV channels")
                }
            },
            onClearIptv = {
                IptvRepo.clearAll(context)
                iptvChannels = emptyList()
                showToast("IPTV playlist cleared")
            },
            getLastCrash = { CrashLogHelper.readLastCrash(context) },
            onClearCrash = { CrashLogHelper.clearLastCrash(context) },
            onAddAddon = { url ->
                scope.launch {
                    when (val res = addonRepo.addAddonByUrl(url)) {
                        is SyncResult.Success -> showToast("Added addon: ${res.email}")
                        is SyncResult.Error -> showToast(res.message)
                    }
                }
            },
            onToggleAddon = { url, enabled ->
                scope.launch { addonRepo.setAddonEnabled(url, enabled) }
            },
            onBulkAction = { action ->
                scope.launch {
                    when (action) {
                        "top6" -> {
                            addonRepo.enableTopFast(6)
                            showToast("Enabled Top 6 fastest addons")
                        }
                        "disableAll" -> {
                            addonRepo.setAllEnabled(false)
                            showToast("Moved all addons to Standby")
                        }
                        "resetCooldowns" -> {
                            addonRepo.resetCooldowns()
                            showToast("Reset all cooldowns")
                        }
                    }
                }
            },
            onStremioLogin = { email, password ->
                scope.launch {
                    when (val res = addonRepo.syncWithStremioLogin(email, password)) {
                        is SyncResult.Success -> showToast("Synced ${res.count} stream addons (Top 8 active)")
                        is SyncResult.Error -> showToast(res.message)
                    }
                    showQrModal = false
                }
            },
            onStremioAuthKey = { key ->
                scope.launch {
                    when (val res = addonRepo.syncWithAuthKey(key)) {
                        is SyncResult.Success -> showToast("Synced ${res.count} stream addons (Top 8 active)")
                        is SyncResult.Error -> showToast(res.message)
                    }
                    showQrModal = false
                }
            }
        )
    }

    val qrUrl = remember { qrServer.getLocalUrl() }
    val qrBitmap = remember(showQrModal, qrUrl) {
        if (showQrModal) QrRemoteServer.generateQrBitmap(qrUrl) else null
    }

    // Always-on Phone Remote server so typing on the TV keyboard is never needed
    DisposableEffect(Unit) {
        qrServer.start()
        onDispose { qrServer.stop() }
    }

    LaunchedEffect(Unit) {
        val movies = CinemetaRepo.getPopularMovies()
        val series = CinemetaRepo.getTrendingSeries()
        popularMovies = movies
        trendingSeries = series
        focusedHero = movies.firstOrNull() ?: series.firstOrNull()
        isLoading = false
        launch { actionMovies = CinemetaRepo.getCatalogByGenre("movie", "Action") }
        launch { sciFiMovies = CinemetaRepo.getCatalogByGenre("movie", "Sci-Fi") }
        launch { thrillerMovies = CinemetaRepo.getCatalogByGenre("movie", "Thriller") }
        launch { familyMovies = CinemetaRepo.getCatalogByGenre("movie", "Animation") }
        launch { localVideos = LocalMediaRepo.scanVideos() }
        launch { if (JellyfinRepo.getConfig(context).isConfigured) jellyfinItems = JellyfinRepo.fetchLibraryItems(context) }
        launch { iptvChannels = IptvRepo.loadChannels(context) }
    }

    LaunchedEffect(weatherEnabled) {
        if (!weatherEnabled) {
            weatherInfo = null
            return@LaunchedEffect
        }
        while (weatherEnabled) {
            weatherInfo = WeatherRepo.getWeather(city = PlayerPrefs.getWeatherCity(context))
            delay(30L * 60L * 1000L)
        }
    }

    LaunchedEffect(sleepTimerMin) {
        if (sleepTimerMin <= 0) return@LaunchedEffect
        delay(sleepTimerMin * 60_000L)
        PlayerActivity.dispatchRemoteAction("home")
        sleepTimerMin = 0
        PlayerPrefs.setSleepTimerMinutes(context, 0)
        showAmbient = true
        showToast("Sleep timer ended — goodnight")
    }

    LaunchedEffect(activeTab, popularMovies.size, trendingSeries.size) {
        var idx = 0
        while (true) {
            delay(9_000L)
            val idleMs = System.currentTimeMillis() - lastInteractionMs
            val modalOpen = selectedItem != null || showQrModal || showArgusSettings || showAmbient || showCalibration
            if (idleMs > 12_000L && !modalOpen) {
                val pool = when (activeTab) {
                    ArgusTab.HOME -> (popularMovies.take(3) + trendingSeries.take(2))
                    ArgusTab.MOVIES -> popularMovies.take(5)
                    ArgusTab.SERIES -> trendingSeries.take(5)
                    else -> emptyList()
                }
                if (pool.size > 1) {
                    idx = (idx + 1) % pool.size
                    focusedHero = pool[idx]
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            clockText = formatClock()
            isOnline = checkOnline(context)
            val idleLimitMs = ambientIdleMin * 60_000L
            if (ambientIdleMin > 0 && !showAmbient && !showCalibration && !showQrModal && !showArgusSettings && selectedItem == null) {
                if (System.currentTimeMillis() - lastInteractionMs >= idleLimitMs) {
                    showAmbient = true
                }
            }
            delay(30_000L)
        }
    }

    val openDetail: (MediaItem) -> Unit = { item ->
        if (item.id.startsWith("jf:")) {
            val streamUrl = JellyfinRepo.getDirectStreamUrl(context, item.id)
            launchPlayer(context = context, title = item.name, url = streamUrl, startMs = 0L)
        } else {
            selectedItem = item
            selectedEpisode = null
            isLoadingMeta = true
            scope.launch {
                val full = CinemetaRepo.getMeta(item.type, item.id)
                if (full != null && selectedItem?.id == item.id) {
                    selectedItem = full
                    if (full.type == "series" && full.episodes.isNotEmpty()) {
                        val firstEp = full.episodes.first()
                        selectedEpisode = firstEp
                        startStreamResolution(full, firstEp.id)
                    }
                }
                isLoadingMeta = false
            }
            if (item.type != "series") {
                startStreamResolution(item, item.id)
            }
        }
    }

    LaunchedEffect(homeResetToken) {
        if (homeResetToken > 0) {
            showArgusSettings = false
            showCalibration = false
            showAmbient = false
            showQrModal = false
            streamJob?.cancel()
            isLoadingStreams = false
            selectedEpisode = null
            selectedItem = null
            activeTab = ArgusTab.HOME
        }
    }

    BackHandler(enabled = showArgusSettings || showCalibration || showAmbient || showQrModal || selectedItem != null || activeTab != ArgusTab.HOME) {
        when {
            showArgusSettings -> showArgusSettings = false
            showCalibration -> showCalibration = false
            showAmbient -> showAmbient = false
            showQrModal -> showQrModal = false
            selectedItem != null -> {
                streamJob?.cancel()
                isLoadingStreams = false
                selectedItem = null
            }
            else -> activeTab = ArgusTab.HOME
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ArgusColors.Canvas)
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown) {
                    lastInteractionMs = System.currentTimeMillis()
                    if (it.key == Key.Menu) {
                        when {
                            showQrModal -> showQrModal = false
                            showCalibration -> showCalibration = false
                            showAmbient -> showAmbient = false
                            else -> showArgusSettings = !showArgusSettings
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (it.key == Key.TvInput) {
                        AppLauncherRepo.launch(context, "com.htc.luminaos")
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
    ) {
        val heroItem = when (activeTab) {
            ArgusTab.MOVIES -> focusedHero?.takeIf { it.type == "movie" } ?: popularMovies.firstOrNull()
            ArgusTab.SERIES -> focusedHero?.takeIf { it.type == "series" } ?: trendingSeries.firstOrNull()
            ArgusTab.HOME -> focusedHero ?: popularMovies.firstOrNull() ?: trendingSeries.firstOrNull()
            else -> null
        }

        if (heroItem != null && activeTab in listOf(ArgusTab.HOME, ArgusTab.MOVIES, ArgusTab.SERIES)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(410.dp)
                    .align(Alignment.TopCenter)
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(heroItem.backdropUrl)
                        .size(960, 540)
                        .crossfade(280)
                        .build(),
                    contentDescription = heroItem.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color(0xF50A0B0D), Color(0xD00A0B0D), Color(0x380A0B0D), Color(0x140A0B0D))
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0x990A0B0D), Color.Transparent, Color(0xBF0A0B0D), ArgusColors.Canvas)
                            )
                        )
                )
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            ArgusTopBar(
                activeTab = activeTab,
                clockText = clockText,
                weatherText = if (weatherEnabled) weatherInfo?.compactBadge.orEmpty() else "",
                isOnline = isOnline,
                onSelectTab = { lastInteractionMs = System.currentTimeMillis(); activeTab = it },
                onOpenSettings = { lastInteractionMs = System.currentTimeMillis(); showArgusSettings = true }
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (activeTab) {
                    ArgusTab.HOME -> HomeTabContent(
                        heroItem = heroItem,
                        popularMovies = popularMovies,
                        trendingSeries = trendingSeries,
                        actionMovies = actionMovies,
                        sciFiMovies = sciFiMovies,
                        familyMovies = familyMovies,
                        jellyfinItems = jellyfinItems,
                        activeProfile = activeProfile,
                        historyList = historyList,
                        watchlist = watchlist,
                        apps = apps,
                        isLoading = isLoading,
                        isHeroSaved = heroItem != null && watchlist.any { it.id == heroItem.id && it.type == heroItem.type },
                        onHeroSave = { item ->
                            scope.launch {
                                val added = historyStore.toggleWatchlist(
                                    WatchlistEntry(item.id, item.type, item.name, item.poster, item.year, item.imdbRating)
                                )
                                showToast(if (added) "Saved to List" else "Removed from List")
                            }
                        },
                        onHeroTrailer = { item -> launchTrailer(context, item) },
                        onSurpriseMe = {
                            val pool = (popularMovies + actionMovies + sciFiMovies).filter { (it.imdbRating.toDoubleOrNull() ?: 0.0) >= 7.2 }
                            val pick = pool.randomOrNull() ?: popularMovies.randomOrNull()
                            if (pick != null) openDetail(pick)
                        },
                        onFocusItem = { lastInteractionMs = System.currentTimeMillis(); focusedHero = it },
                        onOpenDetail = { lastInteractionMs = System.currentTimeMillis(); openDetail(it) },
                        onResume = { entry -> lastInteractionMs = System.currentTimeMillis(); launchPlayer(context, entry.title, entry.url, entry.positionMs) },
                        onClearHistory = {
                            scope.launch {
                                historyList.forEach { historyStore.removeHistoryItem(it.url) }
                                showToast("Cleared Continue Watching")
                            }
                        },
                        onLaunchApp = { pkg -> lastInteractionMs = System.currentTimeMillis(); AppLauncherRepo.launch(context, pkg) }
                    )

                    ArgusTab.MOVIES -> {
                        val filteredMovies = when (movieMood) {
                            "Action" -> actionMovies.ifEmpty { popularMovies }
                            "Sci-Fi" -> sciFiMovies.ifEmpty { popularMovies }
                            "Thriller" -> thrillerMovies.ifEmpty { popularMovies }
                            "Animation" -> familyMovies.ifEmpty { popularMovies }
                            "Top Rated" -> popularMovies.sortedByDescending { it.imdbRating.toDoubleOrNull() ?: 0.0 }
                            else -> popularMovies
                        }
                        CatalogTabContent(
                            heroItem = heroItem,
                            sectionTitle = if (movieMood == "Trending") "Top 10 Movies Today" else "$movieMood Picks",
                            secondaryTitle = "More Cinema",
                            items = filteredMovies,
                            moods = listOf("Trending", "Action", "Sci-Fi", "Thriller", "Animation", "Top Rated"),
                            activeMood = movieMood,
                            onSelectMood = { movieMood = it },
                            isLoading = isLoading,
                            isHeroSaved = heroItem != null && watchlist.any { it.id == heroItem.id && it.type == heroItem.type },
                            onHeroSave = { item ->
                                scope.launch {
                                    val added = historyStore.toggleWatchlist(
                                        WatchlistEntry(item.id, item.type, item.name, item.poster, item.year, item.imdbRating)
                                    )
                                    showToast(if (added) "Saved to List" else "Removed from List")
                                }
                            },
                            onHeroTrailer = { item -> launchTrailer(context, item) },
                            onSurpriseMe = {
                                val pick = filteredMovies.filter { (it.imdbRating.toDoubleOrNull() ?: 0.0) >= 7.0 }.randomOrNull() ?: filteredMovies.randomOrNull()
                                if (pick != null) openDetail(pick)
                            },
                            onFocusItem = { lastInteractionMs = System.currentTimeMillis(); focusedHero = it },
                            onOpenDetail = { lastInteractionMs = System.currentTimeMillis(); openDetail(it) }
                        )
                    }

                    ArgusTab.SERIES -> {
                        val filteredSeries = when (seriesMood) {
                            "Top Rated" -> trendingSeries.sortedByDescending { it.imdbRating.toDoubleOrNull() ?: 0.0 }
                            "Short Binge" -> trendingSeries.filter {
                                val mins = Regex("\\d+").find(it.runtime)?.value?.toIntOrNull() ?: 45
                                mins <= 45
                            }.ifEmpty { trendingSeries }
                            "New" -> trendingSeries.filter { it.isNew }.ifEmpty { trendingSeries }
                            else -> trendingSeries
                        }
                        CatalogTabContent(
                            heroItem = heroItem,
                            sectionTitle = if (seriesMood == "Trending") "Top 10 Series Today" else "$seriesMood Series",
                            secondaryTitle = "Binge-Worthy Shows",
                            items = filteredSeries,
                            moods = listOf("Trending", "Top Rated", "Short Binge", "New"),
                            activeMood = seriesMood,
                            onSelectMood = { seriesMood = it },
                            isLoading = isLoading,
                            isHeroSaved = heroItem != null && watchlist.any { it.id == heroItem.id && it.type == heroItem.type },
                            onHeroSave = { item ->
                                scope.launch {
                                    val added = historyStore.toggleWatchlist(
                                        WatchlistEntry(item.id, item.type, item.name, item.poster, item.year, item.imdbRating)
                                    )
                                    showToast(if (added) "Saved to List" else "Removed from List")
                                }
                            },
                            onHeroTrailer = { item -> launchTrailer(context, item) },
                            onSurpriseMe = {
                                val pick = filteredSeries.filter { (it.imdbRating.toDoubleOrNull() ?: 0.0) >= 7.5 }.randomOrNull() ?: filteredSeries.randomOrNull()
                                if (pick != null) openDetail(pick)
                            },
                            onFocusItem = { lastInteractionMs = System.currentTimeMillis(); focusedHero = it },
                            onOpenDetail = { lastInteractionMs = System.currentTimeMillis(); openDetail(it) }
                        )
                    }

                    ArgusTab.LIVE -> LiveTabContent(
                        channels = iptvChannels,
                        favorites = iptvFavorites,
                        qrUrl = qrUrl,
                        onPlayChannel = { ch -> launchPlayer(context = context, title = ch.name, url = ch.url, startMs = 0L) },
                        onToggleFavorite = { ch ->
                            val added = IptvRepo.toggleFavorite(context, ch.url)
                            iptvFavorites = IptvRepo.getFavorites(context)
                            showToast(if (added) "Favorited ${ch.name}" else "Removed ${ch.name}")
                        },
                        onOpenPhoneQr = { showQrModal = true },
                        onRefresh = { scope.launch { iptvChannels = IptvRepo.loadChannels(context); showToast("Refreshed ${iptvChannels.size} channels") } }
                    )

                    ArgusTab.SEARCH -> SearchTabContent(
                        query = searchQuery,
                        qrUrl = qrUrl,
                        results = searchResults,
                        isSearching = isSearching,
                        suggested = (popularMovies.take(8) + trendingSeries.take(8)).take(12),
                        recentSearches = recentSearches,
                        onRunSearch = performSearch,
                        onOpenPhoneQr = { showQrModal = true },
                        onClearRecent = { scope.launch { historyStore.clearRecentSearches() } },
                        onOpenDetail = openDetail
                    )

                    ArgusTab.ADDONS -> AddonsTabContent(
                        addons = addons,
                        stremioEmail = stremioEmail,
                        directOnly = directOnly,
                        onToggleDirectOnly = { scope.launch { addonRepo.setDirectOnly(!directOnly) } },
                        onTop6Fast = {
                            scope.launch {
                                addonRepo.enableTopFast(6)
                                showToast("Enabled Top 6 fastest addons")
                            }
                        },
                        onResetCooldowns = {
                            scope.launch {
                                addonRepo.resetCooldowns()
                                showToast("Cooldowns reset")
                            }
                        },
                        onOpenPhoneQr = { showQrModal = true },
                        onToggleAddon = { url ->
                            if (guestLock) showToast("Locked by Guest Lock")
                            else scope.launch { addonRepo.toggleAddon(url) }
                        },
                        onRemoveAddon = { url ->
                            if (guestLock) showToast("Locked by Guest Lock")
                            else scope.launch { addonRepo.removeAddon(url) }
                        }
                    )

                    ArgusTab.APPS -> AppsTabContent(
                        apps = apps,
                        localVideos = localVideos,
                        qrUrl = qrUrl,
                        onLaunchApp = { pkg -> AppLauncherRepo.launch(context, pkg) },
                        onPlayLocal = { v -> launchPlayer(context = context, title = v.title, url = v.fileUri, startMs = 0L) },
                        onRefreshLocal = { scope.launch { localVideos = LocalMediaRepo.scanVideos(); showToast("Found ${localVideos.size} local videos") } },
                        onOpenPhoneQr = { showQrModal = true },
                        onOpenArgusSettings = { showArgusSettings = true },
                        onOpenAmbient = { showAmbient = true },
                        onOpenCalibration = { showCalibration = true }
                    )
                }
            }
        }

        statusBanner?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 68.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ArgusColors.DirectGreen)
                    .padding(horizontal = 18.dp, vertical = 9.dp)
            ) {
                Text(msg, color = Color(0xFF06281C), fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        ArgusKeyHintBar(
            hints = when {
                showQrModal -> listOf("Phone" to "Scan QR", "Back" to "Close")
                selectedItem != null -> listOf("D-pad" to "Choose", "OK" to "Play", "Back" to "Close")
                else -> listOf("D-pad" to "Nav", "OK" to "Select", "Back" to if (activeTab == ArgusTab.HOME) "Exit" else "Home")
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 28.dp, bottom = 14.dp)
        )

        val modal = selectedItem
        if (modal != null) {
            ArgusDetailModal(
                item = modal,
                isLoadingMeta = isLoadingMeta,
                streams = resolvedStreams,
                isLoadingStreams = isLoadingStreams,
                addonCount = addons.count { it.enabled && !it.isInCooldown },
                selectedEpisode = selectedEpisode,
                isWatchlisted = watchlist.any { it.id == modal.id && it.type == modal.type },
                onToggleWatchlist = {
                    scope.launch {
                        val added = historyStore.toggleWatchlist(
                            WatchlistEntry(
                                id = modal.id,
                                type = modal.type,
                                name = modal.name,
                                poster = modal.poster,
                                year = modal.year,
                                imdbRating = modal.imdbRating
                            )
                        )
                        showToast(if (added) "Saved to My Watchlist" else "Removed from Watchlist")
                    }
                },
                onSelectEpisode = { ep ->
                    selectedEpisode = ep
                    startStreamResolution(modal, ep.id)
                },
                onFindStreams = {
                    if (addons.none { it.enabled }) showQrModal = true
                    else startStreamResolution(modal, selectedEpisode?.id ?: modal.id)
                },
                onPlayStream = { stream ->
                    if (stream.isDirect && !stream.url.isNullOrBlank()) {
                        val fallbackItems = resolvedStreams
                            .filter { it.isDirect && !it.url.isNullOrBlank() && it.url != stream.url }
                            .take(4)
                        val qualityBadge = listOf(stream.quality, stream.sizeLabel)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                        val fallbackLabels = fallbackItems.map { f ->
                            listOf(f.quality, f.sizeLabel, f.addonName)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                        }
                        val displayTitle = selectedEpisode?.let { "${modal.name} · ${it.shortCode}" } ?: modal.name
                        launchPlayer(
                            context = context,
                            title = displayTitle,
                            url = stream.url,
                            startMs = 0L,
                            fallbackUrls = fallbackItems.mapNotNull { it.url },
                            addonName = stream.addonName,
                            qualityLabel = qualityBadge,
                            streamLabels = fallbackLabels,
                            isSeries = (modal.type == "series"),
                            mediaId = selectedEpisode?.id ?: modal.id,
                            mediaType = modal.type
                        )
                    } else if (!stream.infoHash.isNullOrBlank()) {
                        launchExternalMagnet(context, stream.infoHash, modal)
                    }
                },
                onVoteStream = { stream, upvote ->
                    val targetUrl = stream.url
                    if (!targetUrl.isNullOrBlank()) {
                        scope.launch {
                            addonRepo.recordStreamOutcome(targetUrl, stream.addonName, success = upvote)
                            showToast(if (upvote) "Trusted ${stream.addonName} (+150)" else "Hidden dead link (−200)")
                        }
                    } else {
                        showToast(if (upvote) "Saved preference" else "Hidden stream")
                    }
                },
                onSendToNuvio = { stream ->
                    if (!stream.infoHash.isNullOrBlank()) {
                        launchExternalMagnet(context, stream.infoHash, modal)
                    }
                },
                onOpenQrSetup = { showQrModal = true },
                onOpenTrailer = { launchTrailer(context, modal) },
                onClose = {
                    streamJob?.cancel()
                    isLoadingStreams = false
                    selectedEpisode = null
                    selectedItem = null
                }
            )
        }

        if (showQrModal) {
            QrRemoteModal(url = qrUrl, qrBitmap = qrBitmap, onClose = { showQrModal = false })
        }

        if (showAmbient) {
            AmbientModeOverlay(
                clockText = clockText,
                weatherInfo = if (weatherEnabled) weatherInfo else null,
                backdropUrl = heroItem?.backdropUrl.orEmpty(),
                onDismiss = { showAmbient = false }
            )
        }

        if (showCalibration) {
            CalibrationGridOverlay(onDismiss = { showCalibration = false })
        }

        if (showArgusSettings) {
            ArgusSettingsModal(
                qrUrl = qrUrl,
                ambientIdleMin = ambientIdleMin,
                onAmbientIdleChange = {
                    ambientIdleMin = it
                    lastInteractionMs = System.currentTimeMillis()
                    PlayerPrefs.setAmbientIdleMinutes(context, it)
                },
                sleepTimerMin = sleepTimerMin,
                onSleepTimerChange = {
                    sleepTimerMin = it
                    PlayerPrefs.setSleepTimerMinutes(context, it)
                },
                screenDimPct = screenDimPct,
                onScreenDimChange = {
                    screenDimPct = it
                    PlayerPrefs.setScreenDimPercent(context, it)
                },
                activeProfile = activeProfile,
                onProfileChange = {
                    activeProfile = it
                    PlayerPrefs.setActiveProfile(context, it)
                },
                guestLock = guestLock,
                onGuestLockChange = {
                    guestLock = it
                    PlayerPrefs.setGuestLock(context, it)
                },
                weatherEnabled = weatherEnabled,
                onWeatherEnabledChange = {
                    weatherEnabled = it
                    PlayerPrefs.setWeatherEnabled(context, it)
                },
                bootAppPkg = bootAppPkg,
                onBootAppChange = {
                    bootAppPkg = it
                    PlayerPrefs.setBootApp(context, it)
                },
                onOpenCalibration = {
                    showArgusSettings = false
                    showAmbient = false
                    showCalibration = true
                },
                onClose = {
                    lastInteractionMs = System.currentTimeMillis()
                    showArgusSettings = false
                }
            )
        }

        if (screenDimPct > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (screenDimPct / 100f).coerceIn(0f, 0.45f)))
            )
        }
    }
}

@Composable
private fun HomeTabContent(
    heroItem: MediaItem?,
    popularMovies: List<MediaItem>,
    trendingSeries: List<MediaItem>,
    actionMovies: List<MediaItem>,
    sciFiMovies: List<MediaItem>,
    familyMovies: List<MediaItem>,
    jellyfinItems: List<MediaItem>,
    activeProfile: String,
    historyList: List<LastWatched>,
    watchlist: List<WatchlistEntry>,
    apps: List<InstalledTvApp>,
    isLoading: Boolean,
    isHeroSaved: Boolean = false,
    onHeroSave: (MediaItem) -> Unit = {},
    onHeroTrailer: (MediaItem) -> Unit = {},
    onSurpriseMe: () -> Unit = {},
    onFocusItem: (MediaItem) -> Unit,
    onOpenDetail: (MediaItem) -> Unit,
    onResume: (LastWatched) -> Unit,
    onClearHistory: () -> Unit = {},
    onLaunchApp: (String) -> Unit
) {
    val tonightsPick = remember(popularMovies, trendingSeries) {
        (popularMovies.take(8) + trendingSeries.take(4))
            .maxByOrNull { it.imdbRating.toDoubleOrNull() ?: 0.0 }
    }
    val allTimeFavorites = remember(popularMovies, trendingSeries) {
        (popularMovies + trendingSeries)
            .filter { (it.imdbRating.toDoubleOrNull() ?: 0.0) >= 8.0 }
            .distinctBy { "${it.type}:${it.id}" }
            .sortedByDescending { it.imdbRating.toDoubleOrNull() ?: 0.0 }
            .take(14)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 56.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item {
            HeroInfoBlock(
                heroItem = heroItem,
                isLoading = isLoading,
                isSaved = isHeroSaved,
                onWatchNow = { heroItem?.let(onOpenDetail) },
                onSave = { heroItem?.let(onHeroSave) },
                onTrailer = { heroItem?.let(onHeroTrailer) },
                onSurpriseMe = onSurpriseMe
            )
        }
        if (historyList.isNotEmpty()) {
            item {
                ContinueWatchingRail(
                    entries = historyList.take(8),
                    onResume = onResume,
                    onClearAll = { onClearHistory() }
                )
            }
        }
        if (jellyfinItems.isNotEmpty()) {
            item {
                RailHeader(title = "Jellyfin Home Server", trailing = "${jellyfinItems.size} LAN items")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
                    items(jellyfinItems, key = { it.id }) { item ->
                        PosterCard(
                            item = item,
                            onClick = { onOpenDetail(item) },
                            modifier = Modifier.onFocusChanged { if (it.isFocused) onFocusItem(item) }
                        )
                    }
                }
            }
        }
        if (watchlist.isNotEmpty()) {
            item {
                RailHeader(title = "My Watchlist", trailing = "${watchlist.size} saved")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
                    items(watchlist, key = { "wl_${it.type}_${it.id}" }) { w ->
                        val mi = MediaItem(
                            id = w.id, type = w.type, name = w.name, year = w.year,
                            imdbRating = w.imdbRating, runtime = "", genres = emptyList(),
                            description = "", poster = w.poster, background = w.poster, logo = ""
                        )
                        PosterCard(
                            item = mi,
                            isTopTen = false,
                            onClick = { onOpenDetail(mi) },
                            modifier = Modifier.onFocusChanged { if (it.isFocused) onFocusItem(mi) }
                        )
                    }
                }
            }
        }
        if (tonightsPick != null && activeProfile != "Kids") {
            item {
                RailHeader(title = "Tonight's Pick", trailing = "Can't-miss")
                Box(modifier = Modifier.padding(horizontal = 36.dp)) {
                    LandscapeMediaCard(
                        item = tonightsPick,
                        onClick = { onOpenDetail(tonightsPick) },
                        modifier = Modifier.width(380.dp).onFocusChanged { if (it.isFocused) onFocusItem(tonightsPick) }
                    )
                }
            }
        }
        item {
            RailHeader(title = "Popular Movies", trailing = if (popularMovies.isNotEmpty()) "${popularMovies.size} titles ›" else "")
            if (isLoading && popularMovies.isEmpty()) LoadingPosterRow()
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
                itemsIndexed(popularMovies.take(18), key = { _, it -> "m_${it.id}" }) { idx, item ->
                    PosterCard(
                        item = item,
                        isTopTen = idx < 10,
                        rank = idx + 1,
                        onClick = { onOpenDetail(item) },
                        modifier = Modifier.onFocusChanged { if (it.isFocused) onFocusItem(item) }
                    )
                }
            }
        }
        if (allTimeFavorites.isNotEmpty() && activeProfile != "Kids") {
            item {
                RailHeader(title = "All-Time Favorites", trailing = "Rated 8.0+")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
                    items(allTimeFavorites, key = { "fav_${it.type}_${it.id}" }) { item ->
                        PosterCard(
                            item = item,
                            onClick = { onOpenDetail(item) },
                            modifier = Modifier.onFocusChanged { if (it.isFocused) onFocusItem(item) }
                        )
                    }
                }
            }
        }
        item {
            RailHeader(title = "Trending Series", trailing = if (trendingSeries.isNotEmpty()) "${trendingSeries.size} shows ›" else "")
            if (isLoading && trendingSeries.isEmpty()) LoadingPosterRow()
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
                itemsIndexed(trendingSeries.take(18), key = { _, it -> "s_${it.id}" }) { idx, item ->
                    PosterCard(
                        item = item,
                        isTopTen = idx < 10,
                        onClick = { onOpenDetail(item) },
                        modifier = Modifier.onFocusChanged { if (it.isFocused) onFocusItem(item) }
                    )
                }
            }
        }
        if (activeProfile == "Kids" && familyMovies.isNotEmpty()) {
            item {
                RailHeader(title = "Family & Animation", trailing = "Kids Profile")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
                    items(familyMovies.take(16), key = { "fam_k_${it.id}" }) { item ->
                        PosterCard(item = item, onClick = { onOpenDetail(item) }, modifier = Modifier.onFocusChanged { if (it.isFocused) onFocusItem(item) })
                    }
                }
            }
        }
        if (activeProfile != "Kids" && actionMovies.isNotEmpty()) {
            item {
                RailHeader(title = "Action Movies", trailing = "")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
                    items(actionMovies.take(16), key = { "act_${it.id}" }) { item ->
                        PosterCard(item = item, onClick = { onOpenDetail(item) }, modifier = Modifier.onFocusChanged { if (it.isFocused) onFocusItem(item) })
                    }
                }
            }
        }
        if (activeProfile != "Kids" && sciFiMovies.isNotEmpty()) {
            item {
                RailHeader(title = "Sci-Fi Movies", trailing = "")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
                    items(sciFiMovies.take(16), key = { "sci_${it.id}" }) { item ->
                        PosterCard(item = item, onClick = { onOpenDetail(item) }, modifier = Modifier.onFocusChanged { if (it.isFocused) onFocusItem(item) })
                    }
                }
            }
        }
        if (activeProfile != "Kids" && familyMovies.isNotEmpty()) {
            item {
                RailHeader(title = "Family & Animation", trailing = "")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
                    items(familyMovies.take(16), key = { "fam_${it.id}" }) { item ->
                        PosterCard(item = item, onClick = { onOpenDetail(item) }, modifier = Modifier.onFocusChanged { if (it.isFocused) onFocusItem(item) })
                    }
                }
            }
        }
        if (apps.isNotEmpty()) {
            item {
                RailHeader(title = "Projector Apps", trailing = "")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
                    items(apps, key = { it.packageName }) { app ->
                        TvAppCard(app = app, onClick = { onLaunchApp(app.packageName) })
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogTabContent(
    heroItem: MediaItem?,
    sectionTitle: String,
    secondaryTitle: String,
    items: List<MediaItem>,
    moods: List<String> = emptyList(),
    activeMood: String = "Trending",
    onSelectMood: (String) -> Unit = {},
    isLoading: Boolean,
    isHeroSaved: Boolean = false,
    onHeroSave: (MediaItem) -> Unit = {},
    onHeroTrailer: (MediaItem) -> Unit = {},
    onSurpriseMe: () -> Unit = {},
    onFocusItem: (MediaItem) -> Unit,
    onOpenDetail: (MediaItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 56.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            HeroInfoBlock(
                heroItem = heroItem,
                isLoading = isLoading,
                isSaved = isHeroSaved,
                onWatchNow = { heroItem?.let(onOpenDetail) },
                onSave = { heroItem?.let(onHeroSave) },
                onTrailer = { heroItem?.let(onHeroTrailer) },
                onSurpriseMe = onSurpriseMe
            )
        }
        if (moods.isNotEmpty()) {
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 36.dp)
                ) {
                    items(moods) { mood ->
                        val selected = mood == activeMood
                        Button(
                            onClick = { onSelectMood(mood) },
                            colors = ButtonDefaults.colors(
                                containerColor = if (selected) ArgusColors.AccentAmber else Color(0x22FFFFFF),
                                contentColor = if (selected) Color(0xFF0A0B0D) else ArgusColors.TextPrimary,
                                focusedContainerColor = ArgusColors.FocusWhite,
                                focusedContentColor = Color(0xFF0A0B0D)
                            ),
                            shape = ButtonDefaults.shape(RoundedCornerShape(999.dp))
                        ) {
                            Text(mood, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
        }
        item {
            RailHeader(title = sectionTitle, trailing = "See all ›")
            if (isLoading && items.isEmpty()) LoadingPosterRow()
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
                itemsIndexed(items.take(10), key = { _, it -> "t10_${it.id}" }) { idx, item ->
                    TopTenPosterCard(
                        rank = idx + 1,
                        item = item,
                        onClick = { onOpenDetail(item) },
                        modifier = Modifier.onFocusChanged { if (it.isFocused) onFocusItem(item) }
                    )
                }
            }
        }
        item {
            RailHeader(title = secondaryTitle, trailing = "")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
                items(items.drop(10).ifEmpty { items }, key = { "more_${it.id}" }) { item ->
                    PosterCard(
                        item = item,
                        isTopTen = false,
                        onClick = { onOpenDetail(item) },
                        modifier = Modifier.onFocusChanged { if (it.isFocused) onFocusItem(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchTabContent(
    query: String,
    qrUrl: String,
    results: List<MediaItem>,
    isSearching: Boolean,
    suggested: List<MediaItem>,
    recentSearches: List<String>,
    onRunSearch: (String) -> Unit,
    onOpenPhoneQr: () -> Unit,
    onClearRecent: () -> Unit,
    onOpenDetail: (MediaItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp)
    ) {
        // D-pad-safe Search Pill (replaces trapping BasicTextField — type on phone, zero soft keyboard!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                onClick = onOpenPhoneQr,
                modifier = Modifier.weight(1f).height(50.dp),
                shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
                colors = CardDefaults.colors(
                    containerColor = Color(0x20FFFFFF),
                    focusedContainerColor = Color(0x34FFFFFF)
                ),
                border = CardDefaults.border(
                    border = Border(BorderStroke(1.dp, ArgusColors.GlassBorder), shape = RoundedCornerShape(12.dp)),
                    focusedBorder = Border(BorderStroke(2.dp, ArgusColors.AccentAmber), shape = RoundedCornerShape(12.dp))
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (query.isNotBlank()) "Showing: \"$query\"  —  tap to search on phone"
                        else "Search on your phone at $qrUrl  (no TV keyboard)",
                        color = if (query.isNotBlank()) ArgusColors.TextPrimary else ArgusColors.TextSecondary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Button(
                onClick = onOpenPhoneQr,
                colors = ButtonDefaults.colors(containerColor = ArgusColors.AccentAmber, contentColor = Color(0xFF0A0B0D), focusedContainerColor = ArgusColors.FocusWhite, focusedContentColor = Color(0xFF0A0B0D)),
                shape = ButtonDefaults.shape(RoundedCornerShape(10.dp))
            ) {
                Text("Phone QR", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            if (query.isNotBlank()) {
                Button(
                    onClick = { onRunSearch(query) },
                    colors = ButtonDefaults.colors(containerColor = Color(0x30FFFFFF), contentColor = ArgusColors.TextPrimary, focusedContainerColor = ArgusColors.FocusWhite, focusedContentColor = Color(0xFF0A0B0D)),
                    shape = ButtonDefaults.shape(RoundedCornerShape(10.dp))
                ) {
                    Text(if (isSearching) "…" else "Refresh", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (recentSearches.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                item { Text("RECENT", color = ArgusColors.TextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(end = 4.dp)) }
                items(recentSearches) { chip ->
                    Card(
                        onClick = { onRunSearch(chip) },
                        shape = CardDefaults.shape(RoundedCornerShape(999.dp)),
                        colors = CardDefaults.colors(containerColor = Color(0x1EFFFFFF), focusedContainerColor = ArgusColors.FocusWhite),
                        border = CardDefaults.border(focusedBorder = Border(BorderStroke(1.dp, ArgusColors.FocusWhite), shape = RoundedCornerShape(999.dp)))
                    ) {
                        Text(chip, color = ArgusColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                    }
                }
                item {
                    Card(onClick = onClearRecent, shape = CardDefaults.shape(RoundedCornerShape(999.dp)), colors = CardDefaults.colors(containerColor = Color.Transparent)) {
                        Text("Clear", color = ArgusColors.TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = when {
                query.isNotBlank() && results.isNotEmpty() -> "RESULTS (${results.size})"
                query.isNotBlank() && isSearching -> "SEARCHING…"
                query.isNotBlank() -> "NO MATCHES — TRY ANOTHER TITLE"
                else -> "SUGGESTED"
            },
            color = ArgusColors.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp,
            modifier = Modifier.padding(bottom = 10.dp)
        )

        val gridItems = if (results.isNotEmpty()) results else suggested
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 48.dp)
        ) {
            items(gridItems, key = { "${it.type}_${it.id}" }) { item ->
                LandscapeMediaCard(item = item, onClick = { onOpenDetail(item) })
            }
        }
    }
}

@Composable
private fun AddonsTabContent(
    addons: List<InstalledAddon>,
    stremioEmail: String,
    directOnly: Boolean,
    onToggleDirectOnly: () -> Unit,
    onTop6Fast: () -> Unit,
    onResetCooldowns: () -> Unit,
    onOpenPhoneQr: () -> Unit,
    onToggleAddon: (String) -> Unit,
    onRemoveAddon: (String) -> Unit
) {
    var filter by remember { mutableStateOf(AddonFilter.ACTIVE) }
    val activeCount = addons.count { it.enabled && !it.isInCooldown }
    val standbyCount = addons.count { !it.enabled }
    val cooldownCount = addons.count { it.isInCooldown }

    val visible = remember(addons, filter) {
        when (filter) {
            AddonFilter.ACTIVE -> addons.filter { it.enabled && !it.isInCooldown }
            AddonFilter.STANDBY -> addons.filter { !it.enabled }
            AddonFilter.SLOW -> addons.filter { it.isInCooldown }
            AddonFilter.ALL -> addons
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Addons & Speed Filter", color = ArgusColors.TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = if (stremioEmail.isNotBlank()) "$stremioEmail · $activeCount active · $standbyCount standby · $cooldownCount cooldown"
                    else "$activeCount active of ${addons.size} total · Max 6 concurrent, 3s timeout",
                    color = ArgusColors.TextSecondary,
                    fontSize = 12.5.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onTop6Fast,
                    colors = ButtonDefaults.colors(containerColor = Color(0x2EFFFFFF), contentColor = ArgusColors.TextPrimary, focusedContainerColor = ArgusColors.FocusWhite, focusedContentColor = Color(0xFF0A0B0D)),
                    shape = ButtonDefaults.shape(RoundedCornerShape(10.dp))
                ) {
                    Text("Top 6 Fast", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onOpenPhoneQr,
                    colors = ButtonDefaults.colors(containerColor = ArgusColors.AccentAmber, contentColor = Color(0xFF0A0B0D), focusedContainerColor = ArgusColors.FocusWhite, focusedContentColor = Color(0xFF0A0B0D)),
                    shape = ButtonDefaults.shape(RoundedCornerShape(10.dp))
                ) {
                    Text("Phone QR Manager", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Filter chips + Direct Only toggle + Reset Cooldowns
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            items(AddonFilter.entries) { f ->
                val selected = f == filter
                val count = when (f) {
                    AddonFilter.ACTIVE -> activeCount
                    AddonFilter.STANDBY -> standbyCount
                    AddonFilter.SLOW -> cooldownCount
                    AddonFilter.ALL -> addons.size
                }
                Button(
                    onClick = { filter = f },
                    colors = ButtonDefaults.colors(
                        containerColor = if (selected) ArgusColors.FocusWhite else Color(0x1EFFFFFF),
                        contentColor = if (selected) Color(0xFF0A0B0D) else ArgusColors.TextSecondary
                    ),
                    shape = ButtonDefaults.shape(RoundedCornerShape(999.dp))
                ) {
                    Text("${f.label} ($count)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            item {
                Button(
                    onClick = onToggleDirectOnly,
                    colors = ButtonDefaults.colors(
                        containerColor = if (directOnly) ArgusColors.DirectGreen else Color(0x1EFFFFFF),
                        contentColor = if (directOnly) Color(0xFF06281C) else ArgusColors.TextSecondary
                    ),
                    shape = ButtonDefaults.shape(RoundedCornerShape(999.dp))
                ) {
                    Text(if (directOnly) "Direct HTTPS Only: ON" else "Direct HTTPS Only: OFF", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (cooldownCount > 0) {
                item {
                    Button(
                        onClick = onResetCooldowns,
                        colors = ButtonDefaults.colors(containerColor = Color(0x2EFF9F5A), contentColor = ArgusColors.AccentAmber),
                        shape = ButtonDefaults.shape(RoundedCornerShape(999.dp))
                    ) {
                        Text("Reset Cooldowns", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (visible.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x16FFFFFF))
                    .padding(24.dp)
            ) {
                Text(
                    text = if (addons.isEmpty()) "No addons yet. Tap 'Phone QR Manager' to sync Stremio (auto-filters to Top 8 active so 123 addons never slow the projector down)."
                    else "No addons in ${filter.label}.",
                    color = ArgusColors.TextSecondary,
                    fontSize = 13.5.sp
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 52.dp)
            ) {
                items(visible, key = { it.manifestUrl }) { addon ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x1AFFFFFF))
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(addon.name, color = ArgusColors.TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                if (addon.avgLatencyMs > 0L) {
                                    Text("${addon.avgLatencyMs} ms", color = ArgusColors.DirectGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                                if (addon.isInCooldown) {
                                    Text("COOLDOWN", color = ArgusColors.TopTenOrange, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                }
                                if (addon.directCount > 0) {
                                    Text("${addon.directCount} direct", color = ArgusColors.AccentAmber, fontSize = 10.5.sp)
                                }
                            }
                            Text(addon.manifestUrl, color = ArgusColors.TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onToggleAddon(addon.manifestUrl) },
                                colors = ButtonDefaults.colors(
                                    containerColor = if (addon.enabled) ArgusColors.DirectGreen else Color(0x33FFFFFF),
                                    contentColor = if (addon.enabled) Color(0xFF06281C) else ArgusColors.TextPrimary
                                ),
                                shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                            ) {
                                Text(if (addon.enabled) "ON" else "OFF", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = { onRemoveAddon(addon.manifestUrl) },
                                colors = ButtonDefaults.colors(containerColor = Color(0x28FF5A5A), contentColor = Color(0xFFFFB4B4)),
                                shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                            ) {
                                Text("Remove", fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppsTabContent(
    apps: List<InstalledTvApp>,
    localVideos: List<LocalVideoItem>,
    qrUrl: String,
    onLaunchApp: (String) -> Unit,
    onPlayLocal: (LocalVideoItem) -> Unit,
    onRefreshLocal: () -> Unit,
    onOpenPhoneQr: () -> Unit,
    onOpenArgusSettings: () -> Unit,
    onOpenAmbient: () -> Unit,
    onOpenCalibration: () -> Unit
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 36.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Projector Tools & Apps", color = ArgusColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Button(
                onClick = onOpenPhoneQr,
                colors = ButtonDefaults.colors(containerColor = ArgusColors.AccentAmber, contentColor = Color(0xFF0A0B0D), focusedContainerColor = ArgusColors.FocusWhite, focusedContentColor = Color(0xFF0A0B0D)),
                shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
            ) { Text("Phone Remote ($qrUrl)", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 14.dp)
        ) {
            item {
                Button(
                    onClick = onOpenArgusSettings,
                    colors = ButtonDefaults.colors(containerColor = ArgusColors.AccentAmber, contentColor = Color(0xFF0A0B0D), focusedContainerColor = ArgusColors.FocusWhite, focusedContentColor = Color(0xFF0A0B0D)),
                    shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                ) { Text("Argus Settings", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
            }
            item {
                Button(
                    onClick = { onLaunchApp("com.htc.luminaos") },
                    colors = ButtonDefaults.colors(containerColor = Color(0x2EFFFFFF), contentColor = ArgusColors.TextPrimary, focusedContainerColor = ArgusColors.AccentAmber, focusedContentColor = Color(0xFF0A0B0D)),
                    shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                ) { Text("Projector Controls", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
            }
            item {
                Button(
                    onClick = { openSystemSettings(context, Settings.ACTION_SETTINGS) },
                    colors = ButtonDefaults.colors(containerColor = Color(0x2EFFFFFF), contentColor = ArgusColors.TextPrimary, focusedContainerColor = ArgusColors.AccentAmber, focusedContentColor = Color(0xFF0A0B0D)),
                    shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                ) { Text("Settings", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
            }
            item {
                Button(
                    onClick = { openSystemSettings(context, Settings.ACTION_WIFI_SETTINGS) },
                    colors = ButtonDefaults.colors(containerColor = Color(0x2EFFFFFF), contentColor = ArgusColors.TextPrimary, focusedContainerColor = ArgusColors.AccentAmber, focusedContentColor = Color(0xFF0A0B0D)),
                    shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                ) { Text("Wi-Fi", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
            }
            item {
                Button(
                    onClick = { openSystemSettings(context, Settings.ACTION_BLUETOOTH_SETTINGS) },
                    colors = ButtonDefaults.colors(containerColor = Color(0x2EFFFFFF), contentColor = ArgusColors.TextPrimary, focusedContainerColor = ArgusColors.AccentAmber, focusedContentColor = Color(0xFF0A0B0D)),
                    shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                ) { Text("Bluetooth", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
            }
            item {
                Button(
                    onClick = onOpenAmbient,
                    colors = ButtonDefaults.colors(containerColor = Color(0x2EFFFFFF), contentColor = ArgusColors.TextPrimary, focusedContainerColor = ArgusColors.AccentAmber, focusedContentColor = Color(0xFF0A0B0D)),
                    shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                ) { Text("Ambient", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
            }
            item {
                Button(
                    onClick = onOpenCalibration,
                    colors = ButtonDefaults.colors(containerColor = Color(0x2EFFFFFF), contentColor = ArgusColors.TextPrimary, focusedContainerColor = ArgusColors.AccentAmber, focusedContentColor = Color(0xFF0A0B0D)),
                    shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                ) { Text("Focus Grid", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
            }
            item {
                Button(
                    onClick = onRefreshLocal,
                    colors = ButtonDefaults.colors(containerColor = Color(0x2EFFFFFF), contentColor = ArgusColors.TextPrimary, focusedContainerColor = ArgusColors.AccentAmber, focusedContentColor = Color(0xFF0A0B0D)),
                    shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                ) { Text("Refresh USB (${localVideos.size})", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        if (localVideos.isNotEmpty()) {
            Text("USB & Local Videos", color = ArgusColors.AccentAmber, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 14.dp)) {
                items(localVideos.take(20), key = { it.path }) { vid ->
                    Card(
                        onClick = { onPlayLocal(vid) },
                        modifier = Modifier.width(196.dp).height(64.dp),
                        shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = CardDefaults.colors(containerColor = Color(0x22FFFFFF), focusedContainerColor = ArgusColors.AccentAmber),
                        border = CardDefaults.border(focusedBorder = Border(BorderStroke(1.5.dp, ArgusColors.FocusWhite), shape = RoundedCornerShape(10.dp)))
                    ) {
                        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Text(vid.title, color = ArgusColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${vid.sourceLabel} · ${vid.sizeLabel}", color = ArgusColors.TextSecondary, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 48.dp)
        ) {
            items(apps, key = { it.packageName }) { app -> TvAppCard(app = app, onClick = { onLaunchApp(app.packageName) }) }
        }
    }
}

@Composable
private fun HeroInfoBlock(
    heroItem: MediaItem?,
    isLoading: Boolean,
    isSaved: Boolean = false,
    onWatchNow: () -> Unit = {},
    onSave: () -> Unit = {},
    onTrailer: () -> Unit = {},
    onSurpriseMe: () -> Unit = {}
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxWidth(0.66f).padding(start = 36.dp, top = 26.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (heroItem == null) {
            Text(if (isLoading) "Loading Argus catalog…" else "Offline — open Apps below", color = ArgusColors.TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("Standalone native TV experience — zero Mac required", color = ArgusColors.TextSecondary, fontSize = 13.5.sp)
        } else {
            if (heroItem.logoUrl.isNotBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(heroItem.logoUrl)
                        .size(440, 120)
                        .crossfade(220)
                        .build(),
                    contentDescription = heroItem.name,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    modifier = Modifier.height(54.dp).fillMaxWidth(0.68f)
                )
            } else {
                Text(heroItem.name, color = ArgusColors.TextPrimary, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ArgusImdbBadge(heroItem.imdbRating)
                if (heroItem.year.isNotBlank()) Text(heroItem.year, color = ArgusColors.TextSecondary, fontSize = 12.5.sp)
                if (heroItem.runtime.isNotBlank()) Text(heroItem.runtime, color = ArgusColors.TextSecondary, fontSize = 12.5.sp)
                if (heroItem.genreLine.isNotBlank()) Text(heroItem.genreLine, color = ArgusColors.TextSecondary, fontSize = 12.5.sp, maxLines = 1)
            }
            if (heroItem.description.isNotBlank()) {
                Text(heroItem.description, color = ArgusColors.TextPrimary.copy(alpha = 0.84f), fontSize = 13.5.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onWatchNow,
                    colors = ButtonDefaults.colors(
                        containerColor = ArgusColors.FocusWhite,
                        contentColor = Color(0xFF060709),
                        focusedContainerColor = ArgusColors.AccentAmber,
                        focusedContentColor = Color(0xFF060709)
                    ),
                    shape = ButtonDefaults.shape(RoundedCornerShape(999.dp))
                ) {
                    Text(if (heroItem.type == "series") "▶ Play Next" else "▶ Watch Now", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onSave,
                    colors = ButtonDefaults.colors(
                        containerColor = if (isSaved) ArgusColors.DirectGreen else Color(0x28FFFFFF),
                        contentColor = if (isSaved) Color(0xFF06281C) else ArgusColors.TextPrimary,
                        focusedContainerColor = ArgusColors.AccentAmber,
                        focusedContentColor = Color(0xFF060709)
                    ),
                    shape = ButtonDefaults.shape(RoundedCornerShape(999.dp))
                ) {
                    Text(if (isSaved) "✓ Saved" else "+ Save", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onTrailer,
                    colors = ButtonDefaults.colors(
                        containerColor = Color(0x20FFFFFF),
                        contentColor = ArgusColors.TextPrimary,
                        focusedContainerColor = ArgusColors.FocusWhite,
                        focusedContentColor = Color(0xFF060709)
                    ),
                    shape = ButtonDefaults.shape(RoundedCornerShape(999.dp))
                ) {
                    Text("Trailer", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Button(
                    onClick = onSurpriseMe,
                    colors = ButtonDefaults.colors(
                        containerColor = Color(0x20E8A95C),
                        contentColor = ArgusColors.AccentAmber,
                        focusedContainerColor = ArgusColors.AccentAmber,
                        focusedContentColor = Color(0xFF060709)
                    ),
                    shape = ButtonDefaults.shape(RoundedCornerShape(999.dp))
                ) {
                    Text("Surprise Me", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingRail(
    entries: List<LastWatched>,
    onResume: (LastWatched) -> Unit,
    onClearAll: () -> Unit = {}
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Continue Watching", color = ArgusColors.TextPrimary, fontSize = 17.5.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (entries.size > 1) {
                    Text("${entries.size} titles", color = ArgusColors.TextSecondary, fontSize = 12.sp)
                }
                Card(
                    onClick = onClearAll,
                    shape = CardDefaults.shape(RoundedCornerShape(8.dp)),
                    colors = CardDefaults.colors(containerColor = Color(0x1EFFFFFF), focusedContainerColor = ArgusColors.AccentAmber),
                    border = CardDefaults.border(focusedBorder = Border(BorderStroke(1.dp, ArgusColors.FocusWhite), shape = RoundedCornerShape(8.dp)))
                ) {
                    Text("Clear", color = ArgusColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 36.dp)
        ) {
            items(entries, key = { "${it.title}_${it.url}" }) { entry ->
                Card(
                    onClick = { onResume(entry) },
                    modifier = Modifier.width(248.dp).height(76.dp),
                    shape = CardDefaults.shape(RoundedCornerShape(14.dp)),
                    scale = CardDefaults.scale(focusedScale = 1.04f),
                    colors = CardDefaults.colors(containerColor = Color(0x22FFFFFF)),
                    border = CardDefaults.border(
                        border = Border(BorderStroke(0.5.dp, ArgusColors.GlassBorder), shape = RoundedCornerShape(14.dp)),
                        focusedBorder = Border(BorderStroke(2.dp, ArgusColors.AccentAmber), shape = RoundedCornerShape(14.dp))
                    )
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("RESUME", color = ArgusColors.AccentAmber, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Text(entry.title, color = ArgusColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(modifier = Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x28FFFFFF))) {
                                Box(modifier = Modifier.fillMaxWidth(entry.progress.coerceIn(0.03f, 1f)).height(4.dp).clip(RoundedCornerShape(2.dp)).background(ArgusColors.AccentAmber))
                            }
                            if (entry.durationMs > entry.positionMs && entry.durationMs > 0L) {
                                val remMin = ((entry.durationMs - entry.positionMs) / 60_000L).coerceAtLeast(1L)
                                Text("${remMin}m left", color = ArgusColors.TextMuted, fontSize = 9.5.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RailHeader(title: String, trailing: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = ArgusColors.TextPrimary, fontSize = 17.5.sp, fontWeight = FontWeight.Bold)
        if (trailing.isNotBlank()) Text(trailing, color = ArgusColors.TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun LoadingPosterRow() {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
        items(7) { Box(modifier = Modifier.width(136.dp).height(204.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x14FFFFFF))) }
    }
}

@Composable
private fun TvAppCard(app: InstalledTvApp, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.width(152.dp).height(104.dp),
        shape = CardDefaults.shape(RoundedCornerShape(14.dp)),
        scale = CardDefaults.scale(focusedScale = 1.06f),
        border = CardDefaults.border(
            border = Border(BorderStroke(0.5.dp, ArgusColors.GlassBorder), shape = RoundedCornerShape(14.dp)),
            focusedBorder = Border(BorderStroke(2.dp, ArgusColors.FocusWhite), shape = RoundedCornerShape(14.dp))
        ),
        colors = CardDefaults.colors(containerColor = Color(0x1CFFFFFF))
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            if (app.icon != null) {
                Image(painter = rememberAsyncImagePainter(model = app.icon), contentDescription = app.label, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
                Spacer(modifier = Modifier.height(8.dp))
            }
            Text(app.label, color = ArgusColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun launchPlayer(
    context: Context,
    title: String,
    url: String,
    startMs: Long,
    fallbackUrls: List<String> = emptyList(),
    addonName: String = "",
    qualityLabel: String = "",
    streamLabels: List<String> = emptyList(),
    isSeries: Boolean = false,
    mediaId: String = "",
    mediaType: String = "movie"
) {
    val intent = Intent(context, PlayerActivity::class.java).apply {
        putExtra(PlayerActivity.EXTRA_TITLE, title)
        putExtra(PlayerActivity.EXTRA_URL, url)
        putExtra(PlayerActivity.EXTRA_START_MS, startMs)
        putExtra(PlayerActivity.EXTRA_ADDON_NAME, addonName)
        putExtra(PlayerActivity.EXTRA_QUALITY_LABEL, qualityLabel)
        putExtra(PlayerActivity.EXTRA_IS_SERIES, isSeries)
        putExtra(PlayerActivity.EXTRA_MEDIA_ID, mediaId)
        putExtra(PlayerActivity.EXTRA_MEDIA_TYPE, mediaType)
        if (fallbackUrls.isNotEmpty()) {
            putStringArrayListExtra(PlayerActivity.EXTRA_FALLBACK_URLS, ArrayList(fallbackUrls))
        }
        if (streamLabels.isNotEmpty()) {
            putStringArrayListExtra(PlayerActivity.EXTRA_STREAM_LABELS, ArrayList(streamLabels))
        }
    }
    context.startActivity(intent)
}

private fun launchExternalMagnet(context: Context, infoHash: String, item: MediaItem) {
    val magnet = Uri.parse("magnet:?xt=urn:btih:$infoHash")
    val magnetIntent = Intent(Intent.ACTION_VIEW, magnet).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    val opened = runCatching { context.startActivity(magnetIntent); true }.getOrDefault(false)
    if (!opened) {
        val stremioUri = Uri.parse("stremio:///detail/${item.type}/${item.id}")
        val fallback = Intent(Intent.ACTION_VIEW, stremioUri).apply {
            setPackage("com.nuvio.tv")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
    }
}

private fun launchTrailer(context: Context, item: MediaItem) {
    val url = if (!item.trailerYoutubeId.isNullOrBlank()) "https://www.youtube.com/watch?v=${item.trailerYoutubeId}"
    else "https://www.youtube.com/results?search_query=${URLEncoder.encode("${item.name} ${item.year} official trailer", "UTF-8")}"
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }) }
}

private fun checkOnline(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

@Composable
private fun AmbientModeOverlay(clockText: String, weatherInfo: WeatherInfo? = null, backdropUrl: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val dateText = remember { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date()) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060709))
            .clickable { onDismiss() }
    ) {
        if (backdropUrl.isNotBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(backdropUrl).size(960, 540).crossfade(500).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.24f,
                modifier = Modifier.fillMaxSize()
            )
        }
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 52.dp, bottom = 52.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(clockText, color = Color.White.copy(alpha = 0.90f), fontSize = 68.sp, fontWeight = FontWeight.Light)
            Text(dateText, color = ArgusColors.AccentAmber.copy(alpha = 0.85f), fontSize = 18.sp, fontWeight = FontWeight.Medium)
            if (weatherInfo != null) {
                Text(
                    text = "${weatherInfo.icon} ${weatherInfo.tempC}°C · ${weatherInfo.condition} · ${weatherInfo.city} · Sunrise ${weatherInfo.sunrise} / Sunset ${weatherInfo.sunset}",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 13.5.sp
                )
            }
            Text("Press Back to return to ArgusTV", color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp)
        }
    }
}

@Composable
private fun CalibrationGridOverlay(onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { onDismiss() }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cols = 16
            val rows = 9
            for (i in 0..cols) {
                val x = (w / cols) * i
                drawLine(Color.White.copy(alpha = 0.28f), Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
            }
            for (j in 0..rows) {
                val y = (h / rows) * j
                drawLine(Color.White.copy(alpha = 0.28f), Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            }
            // Border & center crosshairs for Beem 470 keystone/focus alignment
            drawRect(Color(0xFFE8A95C), Offset(2f, 2f), Size(w - 4f, h - 4f), style = Stroke(width = 4f))
            drawLine(Color(0xFFE8A95C), Offset(w / 2f, 0f), Offset(w / 2f, h), strokeWidth = 2f)
            drawLine(Color(0xFFE8A95C), Offset(0f, h / 2f), Offset(w, h / 2f), strokeWidth = 2f)
            drawCircle(Color.White, radius = minOf(w, h) * 0.38f, center = Offset(w / 2f, h / 2f), style = Stroke(width = 2.5f))
            // Greyscale ramp along bottom for brightness/contrast check
            val steps = 8
            val barW = (w * 0.6f) / steps
            val startX = w * 0.2f
            val barY = h - 72f
            for (s in 0 until steps) {
                val v = s / (steps - 1f)
                drawRect(Color(v, v, v), Offset(startX + s * barW, barY), Size(barW, 38f))
            }
        }
        Text(
            "Beem 470 Focus & Calibration Grid · Press Back to close",
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xAA000000))
                .padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
}

private fun openSystemSettings(context: Context, action: String) {
    runCatching {
        context.startActivity(Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }.onFailure {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        }
    }
}

@Composable
private fun ArgusSettingsModal(
    qrUrl: String,
    ambientIdleMin: Int,
    onAmbientIdleChange: (Int) -> Unit,
    sleepTimerMin: Int,
    onSleepTimerChange: (Int) -> Unit,
    screenDimPct: Int,
    onScreenDimChange: (Int) -> Unit,
    activeProfile: String,
    onProfileChange: (String) -> Unit,
    guestLock: Boolean,
    onGuestLockChange: (Boolean) -> Unit,
    weatherEnabled: Boolean,
    onWeatherEnabledChange: (Boolean) -> Unit,
    bootAppPkg: String,
    onBootAppChange: (String) -> Unit,
    onOpenCalibration: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val firstRowRequester = remember { FocusRequester() }

    var audioLang by remember { mutableStateOf(PlayerPrefs.getPreferredAudio(context)) }
    var subSize by remember { mutableStateOf(PlayerPrefs.getSubSizeIndex(context)) }
    var aspect by remember { mutableStateOf(PlayerPrefs.getAspectIndex(context)) }
    var speed by remember { mutableStateOf(PlayerPrefs.getSpeedIndex(context)) }
    var timeoutMs by remember { mutableStateOf(PlayerPrefs.getAddonTimeoutMs(context)) }
    var boostLevel by remember { mutableStateOf(PlayerPrefs.getDialogueBoostLevel(context)) }
    var eqPreset by remember { mutableStateOf(PlayerPrefs.getEqPreset(context)) }
    var autoNext by remember { mutableStateOf(PlayerPrefs.getAutoPlayNext(context)) }
    var boostTrusted by remember { mutableStateOf(PlayerPrefs.getBoostTrustedHosts(context)) }
    var hasCrash by remember { mutableStateOf(CrashLogHelper.readLastCrash(context).isNotBlank()) }

    val subLabels = listOf("Small", "Medium", "Large")
    val subPreviewSp = listOf(13.sp, 16.sp, 20.sp)
    val aspectLabels = listOf("Fit", "Fill", "Zoom")
    val speedLabels = listOf("0.75×", "1.0×", "1.25×", "1.5×")

    LaunchedEffect(Unit) {
        delay(80L)
        runCatching { firstRowRequester.requestFocus() }
    }

    val cycleAudio: (Int) -> Unit = { dir ->
        val opts = listOf("hi", "en", "orig")
        val next = (opts.indexOf(audioLang).coerceAtLeast(0) + dir + opts.size) % opts.size
        audioLang = opts[next]
        PlayerPrefs.setPreferredAudio(context, audioLang)
    }
    val cycleSubSize: (Int) -> Unit = { dir ->
        subSize = (subSize + dir + subLabels.size) % subLabels.size
        PlayerPrefs.setSubSizeIndex(context, subSize)
    }
    val cycleAspect: (Int) -> Unit = { dir ->
        aspect = (aspect + dir + aspectLabels.size) % aspectLabels.size
        PlayerPrefs.setAspectIndex(context, aspect)
    }
    val cycleSpeed: (Int) -> Unit = { dir ->
        speed = (speed + dir + speedLabels.size) % speedLabels.size
        PlayerPrefs.setSpeedIndex(context, speed)
    }
    val cycleTimeout: (Int) -> Unit = { dir ->
        val opts = listOf(3000, 5500, 8000)
        val next = (opts.indexOf(timeoutMs).coerceAtLeast(1) + dir + opts.size) % opts.size
        timeoutMs = opts[next]
        PlayerPrefs.setAddonTimeoutMs(context, timeoutMs)
    }
    val cycleAmbient: (Int) -> Unit = { dir ->
        val opts = listOf(0, 5, 10)
        val next = (opts.indexOf(ambientIdleMin).coerceAtLeast(1) + dir + opts.size) % opts.size
        onAmbientIdleChange(opts[next])
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE0060709)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(660.dp)
                .heightIn(max = 472.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF14161A))
                .focusGroup()
                .padding(horizontal = 26.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("ArgusTV Settings", color = ArgusColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("D-pad ↑↓ navigate · ←→ or OK change · v1.7.0", color = ArgusColors.TextMuted, fontSize = 11.5.sp)
                }
                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.colors(
                        containerColor = Color(0x28FFFFFF),
                        contentColor = Color.White,
                        focusedContainerColor = ArgusColors.AccentAmber,
                        focusedContentColor = Color.Black
                    ),
                    shape = ButtonDefaults.shape(RoundedCornerShape(999.dp))
                ) { Text("Done", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }

            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 2.dp)
                    ) {
                        item {
                            QuickToolPill("Projector Controls") {
                                onClose()
                                AppLauncherRepo.launch(context, "com.htc.luminaos")
                            }
                        }
                        item { QuickToolPill("Wi-Fi") { onClose(); openSystemSettings(context, Settings.ACTION_WIFI_SETTINGS) } }
                        item { QuickToolPill("Bluetooth") { onClose(); openSystemSettings(context, Settings.ACTION_BLUETOOTH_SETTINGS) } }
                        item { QuickToolPill("Focus Grid") { onOpenCalibration() } }
                    }
                }

                item {
                    SettingsCycleRow(
                        label = "Preferred Audio",
                        value = when (audioLang) { "hi" -> "Hindi (Default)"; "en" -> "English"; else -> "Original" },
                        modifier = Modifier.focusRequester(firstRowRequester),
                        onStep = cycleAudio
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Subtitle Size",
                        value = subLabels[subSize],
                        previewText = "Sample subtitle preview",
                        previewFontSize = subPreviewSp[subSize],
                        onStep = cycleSubSize
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Default Aspect Ratio",
                        value = aspectLabels[aspect],
                        onStep = cycleAspect
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Default Playback Speed",
                        value = speedLabels[speed],
                        onStep = cycleSpeed
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Addon Search Timeout",
                        value = when (timeoutMs) { 3000 -> "Fast (3s)"; 8000 -> "Thorough (8s)"; else -> "Balanced (5.5s)" },
                        onStep = cycleTimeout
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "PixelDrain & HubCloud Boost",
                        value = if (boostTrusted) "ON" else "OFF",
                        onStep = {
                            boostTrusted = !boostTrusted
                            PlayerPrefs.setBoostTrustedHosts(context, boostTrusted)
                        }
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Dialogue Boost / Night Mode",
                        value = when (boostLevel) { 1 -> "Dialogue (+6 dB)"; 2 -> "Night (+10 dB)"; else -> "Off" },
                        onStep = { dir ->
                            boostLevel = (boostLevel + dir + 3) % 3
                            PlayerPrefs.setDialogueBoostLevel(context, boostLevel)
                        }
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Auto-Play Next Episode",
                        value = if (autoNext) "ON" else "OFF",
                        onStep = {
                            autoNext = !autoNext
                            PlayerPrefs.setAutoPlayNext(context, autoNext)
                        }
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Equalizer Preset",
                        value = PlayerActivity.EQ_PRESET_LABELS[eqPreset.coerceIn(0, 4)],
                        onStep = { dir ->
                            eqPreset = (eqPreset + dir + 5) % 5
                            PlayerPrefs.setEqPreset(context, eqPreset)
                        }
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Sleep Timer",
                        value = if (sleepTimerMin == 0) "Off" else "$sleepTimerMin min",
                        onStep = { dir ->
                            val opts = listOf(0, 15, 30, 60, 90)
                            val next = (opts.indexOf(sleepTimerMin).coerceAtLeast(0) + dir + opts.size) % opts.size
                            onSleepTimerChange(opts[next])
                        }
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Screen Dimming (Bedtime)",
                        value = "$screenDimPct%",
                        onStep = { dir ->
                            val opts = listOf(0, 10, 20, 30, 40)
                            val next = (opts.indexOf(screenDimPct).coerceAtLeast(0) + dir + opts.size) % opts.size
                            onScreenDimChange(opts[next])
                        }
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Active Profile",
                        value = activeProfile,
                        onStep = { dir ->
                            val opts = listOf("Personal", "Family", "Kids")
                            val next = (opts.indexOf(activeProfile).coerceAtLeast(0) + dir + opts.size) % opts.size
                            onProfileChange(opts[next])
                        }
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Guest Lock (Addon Edits)",
                        value = if (guestLock) "LOCKED" else "Unlocked",
                        onStep = { onGuestLockChange(!guestLock) }
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Weather Badge (Purulia)",
                        value = if (weatherEnabled) "ON" else "OFF",
                        onStep = { onWeatherEnabledChange(!weatherEnabled) }
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Boot-to-App Shortcut",
                        value = when (bootAppPkg) {
                            "com.google.android.youtube.tv" -> "YouTube"
                            "com.nuvio.tv" -> "NuvioTV"
                            "org.videolan.vlc" -> "VLC"
                            else -> "ArgusTV Home"
                        },
                        onStep = { dir ->
                            val opts = listOf("", "com.google.android.youtube.tv", "com.nuvio.tv", "org.videolan.vlc")
                            val next = (opts.indexOf(bootAppPkg).coerceAtLeast(0) + dir + opts.size) % opts.size
                            onBootAppChange(opts[next])
                        }
                    )
                }

                item {
                    SettingsCycleRow(
                        label = "Ambient Idle Timer",
                        value = when (ambientIdleMin) { 0 -> "Off"; 10 -> "10 min"; else -> "5 min" },
                        onStep = cycleAmbient
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x14FFFFFF))
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Family-Safe Adult Filter", color = ArgusColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        Text("LOCKED ON", color = ArgusColors.DirectGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x14FFFFFF))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (hasCrash) "Crash saved — report at $qrUrl" else "Diagnostics: All healthy",
                            color = if (hasCrash) ArgusColors.AccentAmber else ArgusColors.TextSecondary,
                            fontSize = 12.5.sp
                        )
                        if (hasCrash) {
                            Button(
                                onClick = { CrashLogHelper.clearLastCrash(context); hasCrash = false },
                                colors = ButtonDefaults.colors(
                                    containerColor = Color(0x28FF5A5A),
                                    contentColor = Color(0xFFFFB4B4),
                                    focusedContainerColor = Color(0xFFFF5A5A),
                                    focusedContentColor = Color.White
                                ),
                                shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                            ) { Text("Clear", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickToolPill(label: String, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = CardDefaults.shape(RoundedCornerShape(9.dp)),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        border = CardDefaults.border(
            border = Border(BorderStroke(0.5.dp, ArgusColors.GlassBorder), shape = RoundedCornerShape(9.dp)),
            focusedBorder = Border(BorderStroke(1.5.dp, ArgusColors.AccentAmber), shape = RoundedCornerShape(9.dp))
        ),
        colors = CardDefaults.colors(
            containerColor = Color(0x22FFFFFF),
            focusedContainerColor = ArgusColors.AccentAmber
        )
    ) {
        Text(
            text = label,
            color = ArgusColors.TextPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun SettingsCycleRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    previewText: String? = null,
    previewFontSize: androidx.compose.ui.unit.TextUnit = 14.sp,
    onStep: (Int) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = { onStep(1) },
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    when (ev.key) {
                        Key.DirectionLeft -> { onStep(-1); true }
                        Key.DirectionRight -> { onStep(1); true }
                        else -> false
                    }
                } else false
            },
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        scale = CardDefaults.scale(focusedScale = 1.015f),
        border = CardDefaults.border(
            border = Border(BorderStroke(0.5.dp, Color(0x18FFFFFF)), shape = RoundedCornerShape(12.dp)),
            focusedBorder = Border(BorderStroke(2.dp, ArgusColors.AccentAmber), shape = RoundedCornerShape(12.dp))
        ),
        colors = CardDefaults.colors(
            containerColor = Color(0x1CFFFFFF),
            focusedContainerColor = Color(0x30FFFFFF)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                Text(label, color = ArgusColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                if (previewText != null) {
                    Text(
                        text = previewText,
                        color = ArgusColors.TextSecondary.copy(alpha = 0.85f),
                        fontSize = previewFontSize,
                        maxLines = 1
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (focused) ArgusColors.AccentAmber else Color(0x2AFFFFFF))
                    .padding(horizontal = 11.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "‹",
                    color = if (focused) Color(0xFF0A0B0D) else ArgusColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = value,
                    color = if (focused) Color(0xFF0A0B0D) else ArgusColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "›",
                    color = if (focused) Color(0xFF0A0B0D) else ArgusColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun LiveTabContent(
    channels: List<IptvChannel>,
    favorites: Set<String>,
    qrUrl: String,
    onPlayChannel: (IptvChannel) -> Unit,
    onToggleFavorite: (IptvChannel) -> Unit,
    onOpenPhoneQr: () -> Unit,
    onRefresh: () -> Unit
) {
    var activeGroup by remember { mutableStateOf("All") }
    val groups = remember(channels, favorites) {
        val g = channels.map { it.group }.distinct().sorted()
        buildList {
            add("All")
            if (favorites.isNotEmpty()) add("Favorites")
            addAll(g.take(10))
        }
    }
    val visible = remember(channels, favorites, activeGroup) {
        when (activeGroup) {
            "All" -> channels
            "Favorites" -> channels.filter { it.url in favorites }
            else -> channels.filter { it.group == activeGroup }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Live TV (IPTV)", color = ArgusColors.TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text("${channels.size} channels · Load any .m3u playlist at $qrUrl", color = ArgusColors.TextSecondary, fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRefresh,
                    colors = ButtonDefaults.colors(containerColor = Color(0x2EFFFFFF), contentColor = ArgusColors.TextPrimary),
                    shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                ) { Text("Refresh", fontSize = 12.sp) }
                Button(
                    onClick = onOpenPhoneQr,
                    colors = ButtonDefaults.colors(containerColor = ArgusColors.AccentAmber, contentColor = Color(0xFF0A0B0D)),
                    shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
                ) { Text("Add Playlist", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }
        }

        if (channels.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0x16FFFFFF)).padding(24.dp)
            ) {
                Text(
                    "No IPTV channels loaded yet. Open the Magic Phone Remote ($qrUrl) → Live TV / IPTV (.M3U) to paste a playlist URL or raw #EXTM3U text.",
                    color = ArgusColors.TextSecondary,
                    fontSize = 13.5.sp
                )
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(groups) { g ->
                    val sel = g == activeGroup
                    Button(
                        onClick = { activeGroup = g },
                        colors = ButtonDefaults.colors(
                            containerColor = if (sel) ArgusColors.FocusWhite else Color(0x1EFFFFFF),
                            contentColor = if (sel) Color(0xFF0A0B0D) else ArgusColors.TextSecondary
                        ),
                        shape = ButtonDefaults.shape(RoundedCornerShape(999.dp))
                    ) { Text(g, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 48.dp)
            ) {
                items(visible, key = { "${it.name}_${it.url}" }) { ch ->
                    val isFav = ch.url in favorites
                    Card(
                        onClick = { onPlayChannel(ch) },
                        modifier = Modifier.fillMaxWidth().height(92.dp),
                        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
                        colors = CardDefaults.colors(containerColor = Color(0x1EFFFFFF), focusedContainerColor = Color(0x36FFFFFF)),
                        border = CardDefaults.border(focusedBorder = Border(BorderStroke(2.dp, ArgusColors.AccentAmber), shape = RoundedCornerShape(12.dp)))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text(ch.group.take(16), color = ArgusColors.AccentAmber, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                Card(
                                    onClick = { onToggleFavorite(ch) },
                                    shape = CardDefaults.shape(RoundedCornerShape(4.dp)),
                                    colors = CardDefaults.colors(containerColor = if (isFav) ArgusColors.AccentAmber else Color(0x22FFFFFF))
                                ) {
                                    Text(if (isFav) "★" else "☆", color = if (isFav) Color.Black else Color.White, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                                }
                            }
                            Text(ch.name, color = ArgusColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

private fun formatClock(): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
