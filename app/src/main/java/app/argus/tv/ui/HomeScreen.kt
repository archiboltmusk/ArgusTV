package app.argus.tv.ui

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import app.argus.tv.data.CinemetaRepo
import app.argus.tv.data.InstalledAddon
import app.argus.tv.data.InstalledTvApp
import app.argus.tv.data.LastWatched
import app.argus.tv.data.MediaItem
import app.argus.tv.data.QrRemoteServer
import app.argus.tv.data.ResolvedStream
import app.argus.tv.data.SyncResult
import app.argus.tv.data.WatchHistoryStore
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
fun HomeScreen(historyStore: WatchHistoryStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val addonRepo = remember { AddonRepo(context.applicationContext) }

    var activeTab by remember { mutableStateOf(ArgusTab.HOME) }
    var clockText by remember { mutableStateOf(formatClock()) }
    var isOnline by remember { mutableStateOf(checkOnline(context)) }

    var popularMovies by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var trendingSeries by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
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
    var statusBanner by remember { mutableStateOf<String?>(null) }

    val apps = remember { AppLauncherRepo.loadApps(context) }
    val lastWatched by historyStore.lastWatchedFlow.collectAsState(initial = null)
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

    val startStreamResolution: (MediaItem, String?) -> Unit = { item, targetId ->
        val resolveId = targetId ?: item.id
        streamJob?.cancel()
        resolvedStreams = emptyList()
        if (addons.none { it.enabled && !it.isInCooldown }) {
            isLoadingStreams = false
        } else {
            isLoadingStreams = true
            streamJob = scope.launch {
                addonRepo.resolveStreamsFlow(item.type, resolveId, directOnly).collect { partial ->
                    if (selectedItem?.id == item.id) {
                        resolvedStreams = partial
                    }
                }
                isLoadingStreams = false
            }
        }
    }

    val qrServer = remember {
        QrRemoteServer(
            port = 8765,
            getAddons = { addons },
            onSearch = { q -> scope.launch { performSearch(q) } },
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

    val qrUrl = remember(showQrModal) { qrServer.getLocalUrl() }
    val qrBitmap = remember(showQrModal, qrUrl) {
        if (showQrModal) QrRemoteServer.generateQrBitmap(qrUrl) else null
    }

    DisposableEffect(showQrModal) {
        if (showQrModal) qrServer.start() else qrServer.stop()
        onDispose { qrServer.stop() }
    }

    LaunchedEffect(Unit) {
        val movies = CinemetaRepo.getPopularMovies()
        val series = CinemetaRepo.getTrendingSeries()
        popularMovies = movies
        trendingSeries = series
        focusedHero = movies.firstOrNull() ?: series.firstOrNull()
        isLoading = false
    }

    LaunchedEffect(Unit) {
        while (true) {
            clockText = formatClock()
            isOnline = checkOnline(context)
            delay(30_000L)
        }
    }

    val openDetail: (MediaItem) -> Unit = { item ->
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

    BackHandler(enabled = showQrModal || selectedItem != null || activeTab != ArgusTab.HOME) {
        when {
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
                isOnline = isOnline,
                onSelectTab = { activeTab = it }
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
                        lastWatched = lastWatched,
                        apps = apps,
                        isLoading = isLoading,
                        onFocusItem = { focusedHero = it },
                        onOpenDetail = openDetail,
                        onResume = { entry -> launchPlayer(context, entry.title, entry.url, entry.positionMs) },
                        onLaunchApp = { pkg -> AppLauncherRepo.launch(context, pkg) }
                    )

                    ArgusTab.MOVIES -> CatalogTabContent(
                        heroItem = heroItem,
                        sectionTitle = "Top 10 Movies Today",
                        secondaryTitle = "Popular Movies",
                        items = popularMovies,
                        isLoading = isLoading,
                        onFocusItem = { focusedHero = it },
                        onOpenDetail = openDetail
                    )

                    ArgusTab.SERIES -> CatalogTabContent(
                        heroItem = heroItem,
                        sectionTitle = "Top 10 Series Today",
                        secondaryTitle = "Trending Series",
                        items = trendingSeries,
                        isLoading = isLoading,
                        onFocusItem = { focusedHero = it },
                        onOpenDetail = openDetail
                    )

                    ArgusTab.SEARCH -> SearchTabContent(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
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
                        onToggleAddon = { url -> scope.launch { addonRepo.toggleAddon(url) } },
                        onRemoveAddon = { url -> scope.launch { addonRepo.removeAddon(url) } }
                    )

                    ArgusTab.APPS -> AppsTabContent(
                        apps = apps,
                        onLaunchApp = { pkg -> AppLauncherRepo.launch(context, pkg) }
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
                            isSeries = (modal.type == "series")
                        )
                    } else if (!stream.infoHash.isNullOrBlank()) {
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
    }
}

@Composable
private fun HomeTabContent(
    heroItem: MediaItem?,
    popularMovies: List<MediaItem>,
    trendingSeries: List<MediaItem>,
    lastWatched: LastWatched?,
    apps: List<InstalledTvApp>,
    isLoading: Boolean,
    onFocusItem: (MediaItem) -> Unit,
    onOpenDetail: (MediaItem) -> Unit,
    onResume: (LastWatched) -> Unit,
    onLaunchApp: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 10.dp, bottom = 56.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item { HeroInfoBlock(heroItem = heroItem, isLoading = isLoading) }
        if (lastWatched != null) {
            item { ContinueWatchingStrip(entry = lastWatched, onResume = { onResume(lastWatched) }) }
        }
        item {
            RailHeader(title = "Popular Movies", trailing = if (popularMovies.isNotEmpty()) "${popularMovies.size} titles ›" else "")
            if (isLoading && popularMovies.isEmpty()) LoadingPosterRow()
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 36.dp)) {
                itemsIndexed(popularMovies.take(18), key = { _, it -> "m_${it.id}" }) { idx, item ->
                    PosterCard(
                        item = item,
                        isTopTen = idx < 10,
                        onClick = { onOpenDetail(item) },
                        modifier = Modifier.onFocusChanged { if (it.isFocused) onFocusItem(item) }
                    )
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
    isLoading: Boolean,
    onFocusItem: (MediaItem) -> Unit,
    onOpenDetail: (MediaItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 10.dp, bottom = 56.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        item { HeroInfoBlock(heroItem = heroItem, isLoading = isLoading) }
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
    onQueryChange: (String) -> Unit,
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x1EFFFFFF))
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = ArgusColors.TextPrimary, fontSize = 15.sp),
                cursorBrush = SolidColor(ArgusColors.AccentAmber),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onRunSearch(query) }),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text("Search Argus movies & series…", color = ArgusColors.TextMuted, fontSize = 15.sp)
                        inner()
                    }
                },
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = onOpenPhoneQr,
                colors = ButtonDefaults.colors(containerColor = ArgusColors.AccentAmber, contentColor = Color(0xFF0A0B0D), focusedContainerColor = ArgusColors.FocusWhite, focusedContentColor = Color(0xFF0A0B0D)),
                shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
            ) {
                Text("Phone QR", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { onRunSearch(query) },
                colors = ButtonDefaults.colors(containerColor = Color(0x30FFFFFF), contentColor = ArgusColors.TextPrimary, focusedContainerColor = ArgusColors.FocusWhite, focusedContentColor = Color(0xFF0A0B0D)),
                shape = ButtonDefaults.shape(RoundedCornerShape(8.dp))
            ) {
                Text(if (isSearching) "…" else "Search", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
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
private fun AppsTabContent(apps: List<InstalledTvApp>, onLaunchApp: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 36.dp)) {
        Text("Installed Projector Apps", color = ArgusColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 16.dp))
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
private fun HeroInfoBlock(heroItem: MediaItem?, isLoading: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth(0.58f).padding(start = 36.dp, top = 38.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (heroItem == null) {
            Text(if (isLoading) "Loading Argus catalog…" else "Offline — open Apps below", color = ArgusColors.TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("Standalone native TV experience — zero Mac required", color = ArgusColors.TextSecondary, fontSize = 13.5.sp)
        } else {
            Text(heroItem.name, color = ArgusColors.TextPrimary, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ArgusImdbBadge(heroItem.imdbRating)
                if (heroItem.year.isNotBlank()) Text(heroItem.year, color = ArgusColors.TextSecondary, fontSize = 12.5.sp)
                if (heroItem.runtime.isNotBlank()) Text(heroItem.runtime, color = ArgusColors.TextSecondary, fontSize = 12.5.sp)
                if (heroItem.genreLine.isNotBlank()) Text(heroItem.genreLine, color = ArgusColors.TextSecondary, fontSize = 12.5.sp, maxLines = 1)
            }
            if (heroItem.description.isNotBlank()) {
                Text(heroItem.description, color = ArgusColors.TextPrimary.copy(alpha = 0.80f), fontSize = 13.5.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ContinueWatchingStrip(entry: LastWatched, onResume: () -> Unit) {
    Card(
        onClick = onResume,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 36.dp).height(68.dp),
        shape = CardDefaults.shape(RoundedCornerShape(14.dp)),
        colors = CardDefaults.colors(containerColor = Color(0x20FFFFFF)),
        border = CardDefaults.border(
            border = Border(BorderStroke(0.5.dp, ArgusColors.GlassBorder), shape = RoundedCornerShape(14.dp)),
            focusedBorder = Border(BorderStroke(2.dp, ArgusColors.AccentAmber), shape = RoundedCornerShape(14.dp))
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                Text("CONTINUE WATCHING", color = ArgusColors.AccentAmber, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(entry.title, color = ArgusColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(modifier = Modifier.width(120.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x28FFFFFF))) {
                Box(modifier = Modifier.fillMaxWidth(entry.progress).height(4.dp).clip(RoundedCornerShape(2.dp)).background(ArgusColors.AccentAmber))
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
    isSeries: Boolean = false
) {
    val intent = Intent(context, PlayerActivity::class.java).apply {
        putExtra(PlayerActivity.EXTRA_TITLE, title)
        putExtra(PlayerActivity.EXTRA_URL, url)
        putExtra(PlayerActivity.EXTRA_START_MS, startMs)
        putExtra(PlayerActivity.EXTRA_ADDON_NAME, addonName)
        putExtra(PlayerActivity.EXTRA_QUALITY_LABEL, qualityLabel)
        putExtra(PlayerActivity.EXTRA_IS_SERIES, isSeries)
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

private fun formatClock(): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
