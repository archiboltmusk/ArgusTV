package app.argus.tv.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Text
import app.argus.tv.data.MediaItem
import app.argus.tv.data.ResolvedStream
import coil.compose.AsyncImage
import coil.request.ImageRequest

object ArgusColors {
    val Canvas = Color(0xFF060709)
    val Surface = Color(0xFF121418)
    val GlassBorder = Color(0x2EFFFFFF)
    val FocusWhite = Color(0xFFF3F3F3)
    val ImdbYellow = Color(0xFFF5C518)
    val TopTenOrange = Color(0xFFE86A33)
    val AccentAmber = Color(0xFFE8A95C)
    val DirectGreen = Color(0xFF34D399)
    val TextPrimary = Color(0xFFF3F3F3)
    val TextSecondary = Color(0xFFA8B0BC)
    val TextMuted = Color(0xFF727986)
}

enum class ArgusTab(val label: String) {
    HOME("Home"),
    MOVIES("Movies"),
    SERIES("Series"),
    LIVE("Live"),
    SEARCH("Search"),
    ADDONS("Addons"),
    APPS("Apps")
}

@Composable
fun ArgusBrand(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Canvas(modifier = Modifier.size(26.dp)) {
            val w = size.width
            val h = size.height
            val outer = Path().apply {
                moveTo(w * 0.05f, h * 0.50f)
                cubicTo(w * 0.22f, h * 0.16f, w * 0.78f, h * 0.16f, w * 0.95f, h * 0.50f)
                cubicTo(w * 0.78f, h * 0.84f, w * 0.22f, h * 0.84f, w * 0.05f, h * 0.50f)
                close()
            }
            drawPath(
                path = outer,
                color = ArgusColors.TextPrimary,
                style = Stroke(width = w * 0.095f, cap = StrokeCap.Round)
            )
            drawCircle(
                color = ArgusColors.TextPrimary,
                radius = w * 0.12f,
                center = Offset(w * 0.50f, h * 0.50f)
            )
        }
        Text(
            text = "Argus",
            color = ArgusColors.TextPrimary,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Serif,
            letterSpacing = 0.2.sp
        )
    }
}

@Composable
fun ArgusTopBar(
    activeTab: ArgusTab,
    clockText: String,
    weatherText: String = "",
    isOnline: Boolean,
    onSelectTab: (ArgusTab) -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 36.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ArgusBrand()
            Spacer(modifier = Modifier.width(12.dp))
            ArgusTab.entries.forEach { tab ->
                val isSelected = tab == activeTab
                Card(
                    onClick = { onSelectTab(tab) },
                    shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
                    scale = CardDefaults.scale(focusedScale = 1.06f),
                    border = CardDefaults.border(
                        border = Border(
                            BorderStroke(
                                width = if (isSelected) 1.dp else 0.dp,
                                color = if (isSelected) ArgusColors.GlassBorder else Color.Transparent
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ),
                        focusedBorder = Border(
                            BorderStroke(1.5.dp, ArgusColors.FocusWhite),
                            shape = RoundedCornerShape(10.dp)
                        )
                    ),
                    colors = CardDefaults.colors(
                        containerColor = if (isSelected) Color(0x36FFFFFF) else Color.Transparent,
                        focusedContainerColor = Color(0x45FFFFFF)
                    )
                ) {
                    Text(
                        text = tab.label,
                        color = if (isSelected) ArgusColors.TextPrimary else ArgusColors.TextSecondary,
                        fontSize = 13.5.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (weatherText.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0x20FFFFFF))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = weatherText,
                        color = ArgusColors.AccentAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isOnline) ArgusColors.DirectGreen else ArgusColors.TopTenOrange)
            )
            Text(
                text = clockText,
                color = ArgusColors.TextPrimary.copy(alpha = 0.92f),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.5.sp
            )
            Card(
                onClick = onOpenSettings,
                shape = CardDefaults.shape(CircleShape),
                scale = CardDefaults.scale(focusedScale = 1.12f),
                border = CardDefaults.border(
                    border = Border(BorderStroke(0.5.dp, ArgusColors.GlassBorder), shape = CircleShape),
                    focusedBorder = Border(BorderStroke(1.5.dp, ArgusColors.AccentAmber), shape = CircleShape)
                ),
                colors = CardDefaults.colors(
                    containerColor = Color(0x22FFFFFF),
                    focusedContainerColor = Color(0x45FFFFFF)
                )
            ) {
                Box(
                    modifier = Modifier.size(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "⚙",
                        color = ArgusColors.TextPrimary,
                        fontSize = 14.5.sp
                    )
                }
            }
        }
    }
}

@Composable
fun ArgusImdbBadge(rating: String) {
    if (rating.isBlank()) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(ArgusColors.ImdbYellow)
                .padding(horizontal = 5.dp, vertical = 1.5.dp)
        ) {
            Text(
                text = "IMDb",
                color = Color(0xFF0A0B0D),
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        Text(
            text = rating,
            color = ArgusColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun PosterCard(
    item: MediaItem,
    isTopTen: Boolean = false,
    rank: Int = -1,
    onClick: () -> Unit,
    width: Dp = 136.dp,
    height: Dp = 204.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ratingVal = item.imdbRating.toDoubleOrNull() ?: 0.0
    val isTopRated = ratingVal >= 8.0
    Card(
        onClick = onClick,
        modifier = modifier
            .width(width)
            .height(height),
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        scale = CardDefaults.scale(focusedScale = 1.08f),
        border = CardDefaults.border(
            border = Border(BorderStroke(0.5.dp, Color(0x1FFFFFFF)), shape = RoundedCornerShape(12.dp)),
            focusedBorder = Border(BorderStroke(2.5.dp, ArgusColors.AccentAmber), shape = RoundedCornerShape(12.dp))
        ),
        colors = CardDefaults.colors(containerColor = ArgusColors.Surface)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (item.mediumPosterUrl.isNotBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(item.mediumPosterUrl)
                        .size(260, 390)
                        .crossfade(200)
                        .build(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF1F232D), Color(0xFF111319))
                            )
                        )
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = item.name,
                        color = ArgusColors.AccentAmber,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(colors = listOf(Color.Transparent, Color(0xE608090B)))
                    )
            )
            if (item.isNew) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xEBF3F3F3))
                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = "NEW",
                        color = Color(0xFF111214),
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp
                    )
                }
            }
            if (rank == 1) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(ArgusColors.TopTenOrange)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text("#1 TODAY", color = Color.White, fontSize = 7.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp)
                }
            } else if (isTopTen) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 7.dp)
                        .clip(RoundedCornerShape(bottomStart = 5.dp, bottomEnd = 5.dp))
                        .background(ArgusColors.TopTenOrange)
                        .padding(horizontal = 5.dp, vertical = 4.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("TOP", color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 8.sp)
                        Text("10", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black, lineHeight = 11.sp)
                    }
                }
            } else if (isTopRated) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xE6E8A95C))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text("★ ${item.imdbRating}", color = Color(0xFF0A0B0D), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            Text(
                text = item.name,
                color = ArgusColors.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                lineHeight = 14.sp,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
fun TopTenPosterCard(
    rank: Int,
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(198.dp)
            .height(206.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        Canvas(
            modifier = Modifier
                .width(116.dp)
                .height(190.dp)
                .align(Alignment.BottomStart)
                .offset(x = if (rank >= 10) (-12).dp else 2.dp, y = 8.dp)
        ) {
            drawIntoCanvas { canvas ->
                val text = rank.toString()
                val textSizePx = if (rank >= 10) size.height * 0.72f else size.height * 0.94f
                val strokePaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    style = android.graphics.Paint.Style.STROKE
                    strokeWidth = 4.5f
                    color = android.graphics.Color.argb(150, 215, 220, 230)
                    typeface = android.graphics.Typeface.create(
                        android.graphics.Typeface.DEFAULT,
                        android.graphics.Typeface.BOLD
                    )
                    textSize = textSizePx
                }
                val fillPaint = android.graphics.Paint(strokePaint).apply {
                    style = android.graphics.Paint.Style.FILL
                    color = android.graphics.Color.argb(24, 255, 255, 255)
                }
                val y = size.height - 14f
                canvas.nativeCanvas.drawText(text, 0f, y, fillPaint)
                canvas.nativeCanvas.drawText(text, 0f, y, strokePaint)
            }
        }
        PosterCard(
            item = item,
            isTopTen = false,
            onClick = onClick,
            width = 134.dp,
            height = 200.dp,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

@Composable
fun LandscapeMediaCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f),
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        scale = CardDefaults.scale(focusedScale = 1.05f),
        border = CardDefaults.border(
            border = Border(BorderStroke(0.5.dp, Color(0x1FFFFFFF)), shape = RoundedCornerShape(12.dp)),
            focusedBorder = Border(BorderStroke(2.dp, ArgusColors.FocusWhite), shape = RoundedCornerShape(12.dp))
        ),
        colors = CardDefaults.colors(containerColor = ArgusColors.Surface)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(item.backdropUrl)
                    .size(480, 270)
                    .crossfade(160)
                    .build(),
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.55f)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(colors = listOf(Color.Transparent, Color(0xEA08090B)))
                    )
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = item.name,
                    color = ArgusColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (item.imdbRating.isNotBlank()) {
                    Text(
                        text = item.imdbRating,
                        color = ArgusColors.ImdbYellow,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ArgusKeyHintBar(
    hints: List<Pair<String, String>>,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xB80A0B0D))
            .padding(horizontal = 14.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        hints.forEach { (key, action) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x28FFFFFF))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = key,
                        color = ArgusColors.TextPrimary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = action,
                    color = ArgusColors.TextSecondary,
                    fontSize = 11.5.sp
                )
            }
        }
    }
}

/**
 * Pixel-accurate QR phone remote modal matching Argus desktop/TV screenshot.
 */
@Composable
fun QrRemoteModal(
    url: String,
    qrBitmap: Bitmap?,
    onClose: () -> Unit
) {
    val closeRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { closeRequester.requestFocus() }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD9050608)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF1A1C21))
                .padding(28.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Type on your phone",
                        color = ArgusColors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Button(
                        onClick = onClose,
                        modifier = Modifier.focusRequester(closeRequester),
                        colors = ButtonDefaults.colors(
                            containerColor = ArgusColors.FocusWhite,
                            contentColor = Color(0xFF0A0B0D),
                            focusedContainerColor = ArgusColors.AccentAmber,
                            focusedContentColor = Color(0xFF0A0B0D)
                        ),
                        shape = ButtonDefaults.shape(CircleShape)
                    ) {
                        Text("×", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(196.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "QR code for phone remote",
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text("Generating…", color = Color.Black, fontSize = 12.sp)
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Scan this with your phone camera to search, add Stremio addons, or link your Stremio account.",
                            color = ArgusColors.TextSecondary,
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp
                        )
                        Text(
                            text = "SAME WI-FI AS THIS PROJECTOR",
                            color = ArgusColors.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x22FFFFFF))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = url,
                                color = ArgusColors.TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private enum class StreamFilter(val label: String) {
    ALL("All"),
    DIRECT("Direct"),
    HINDI("Hindi"),
    HD1080("1080p"),
    UHD4K("4K")
}

/**
 * Full-screen detail modal with integrated direct Stream Picker (ExoPlayer native playback).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ArgusDetailModal(
    item: MediaItem,
    isLoadingMeta: Boolean,
    streams: List<ResolvedStream>,
    isLoadingStreams: Boolean,
    addonCount: Int,
    selectedEpisode: app.argus.tv.data.EpisodeItem? = null,
    onSelectEpisode: (app.argus.tv.data.EpisodeItem) -> Unit = {},
    onFindStreams: () -> Unit,
    onPlayStream: (ResolvedStream) -> Unit,
    onVoteStream: (ResolvedStream, Boolean) -> Unit = { _, _ -> },
    onSendToNuvio: (ResolvedStream) -> Unit = {},
    isWatchlisted: Boolean = false,
    onToggleWatchlist: () -> Unit = {},
    onOpenQrSetup: () -> Unit,
    onOpenTrailer: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var streamFilter by remember { mutableStateOf(StreamFilter.ALL) }
    val playBtnRequester = remember { FocusRequester() }
    val trailerBtnRequester = remember { FocusRequester() }
    val backBtnRequester = remember { FocusRequester() }
    val firstStreamRequester = remember { FocusRequester() }

    val seasons = remember(item.episodes) { item.episodes.map { it.season }.distinct().sorted() }
    var activeSeason by remember(item.id, seasons) {
        mutableStateOf(selectedEpisode?.season ?: seasons.firstOrNull() ?: 1)
    }
    val seasonEpisodes = remember(item.episodes, activeSeason) {
        item.episodes.filter { it.season == activeSeason }
    }

    val filteredStreams = remember(streams, streamFilter) {
        when (streamFilter) {
            StreamFilter.ALL -> streams
            StreamFilter.DIRECT -> streams.filter { it.isDirect }
            StreamFilter.HINDI -> streams.filter {
                val hay = "${it.title} ${it.description} ${it.addonName}".lowercase()
                hay.contains("hindi") || hay.contains("hin") || hay.contains("dual audio") || hay.contains("multi audio")
            }
            StreamFilter.HD1080 -> streams.filter {
                it.quality.contains("1080", ignoreCase = true) ||
                    it.description.contains("1080", ignoreCase = true)
            }
            StreamFilter.UHD4K -> streams.filter {
                it.quality.contains("4K", ignoreCase = true) ||
                    it.quality.contains("2160", ignoreCase = true) ||
                    it.description.contains("4K", ignoreCase = true) ||
                    it.description.contains("2160", ignoreCase = true)
            }
        }
    }

    val bestStream = remember(filteredStreams, streams) {
        filteredStreams.firstOrNull { it.isDirect }
            ?: filteredStreams.firstOrNull()
            ?: streams.firstOrNull { it.isDirect }
            ?: streams.firstOrNull()
    }

    LaunchedEffect(item.id) {
        runCatching { playBtnRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF508090B))
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(item.backdropUrl)
                .size(960, 540)
                .crossfade(200)
                .build(),
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color(0xFA08090B), Color(0xE008090B), Color(0x8808090B))
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 44.dp, vertical = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Poster metadata + optional Season/Episode picker + action buttons
            Column(
                modifier = Modifier.weight(0.52f),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                if (item.logoUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(item.logoUrl)
                            .size(420, 120)
                            .build(),
                        contentDescription = item.name,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.CenterStart,
                        modifier = Modifier
                            .height(58.dp)
                            .fillMaxWidth(0.75f)
                    )
                } else {
                    Text(
                        text = item.name,
                        color = ArgusColors.TextPrimary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ArgusImdbBadge(item.imdbRating)
                    if (item.year.isNotBlank()) Text(item.year, color = ArgusColors.TextSecondary, fontSize = 13.sp)
                    if (item.runtime.isNotBlank()) Text(item.runtime, color = ArgusColors.TextSecondary, fontSize = 13.sp)
                    if (item.genreLine.isNotBlank()) Text(item.genreLine, color = ArgusColors.TextSecondary, fontSize = 13.sp, maxLines = 1)
                }

                Text(
                    text = item.description.ifBlank {
                        if (isLoadingMeta) "Loading synopsis…" else "No synopsis available."
                    },
                    color = ArgusColors.TextPrimary.copy(alpha = 0.88f),
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    maxLines = if (seasons.isNotEmpty()) 2 else 4,
                    overflow = TextOverflow.Ellipsis
                )

                // Compact Season & Episode picker for TV series
                if (seasons.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(seasons) { sNum ->
                                val isSel = sNum == activeSeason
                                Card(
                                    onClick = { activeSeason = sNum },
                                    shape = CardDefaults.shape(RoundedCornerShape(8.dp)),
                                    border = CardDefaults.border(
                                        focusedBorder = Border(BorderStroke(1.5.dp, ArgusColors.AccentAmber), shape = RoundedCornerShape(8.dp))
                                    ),
                                    colors = CardDefaults.colors(
                                        containerColor = if (isSel) ArgusColors.FocusWhite else Color(0x22FFFFFF),
                                        focusedContainerColor = if (isSel) ArgusColors.FocusWhite else Color(0x44FFFFFF)
                                    )
                                ) {
                                    Text(
                                        text = "S$sNum",
                                        color = if (isSel) Color(0xFF0A0B0D) else ArgusColors.TextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(seasonEpisodes, key = { it.id }) { ep ->
                                val isSel = selectedEpisode?.id == ep.id
                                Card(
                                    onClick = { onSelectEpisode(ep) },
                                    shape = CardDefaults.shape(RoundedCornerShape(8.dp)),
                                    border = CardDefaults.border(
                                        focusedBorder = Border(BorderStroke(1.5.dp, ArgusColors.AccentAmber), shape = RoundedCornerShape(8.dp))
                                    ),
                                    colors = CardDefaults.colors(
                                        containerColor = if (isSel) ArgusColors.AccentAmber else Color(0x20FFFFFF),
                                        focusedContainerColor = if (isSel) ArgusColors.AccentAmber else Color(0x44FFFFFF)
                                    )
                                ) {
                                    Text(
                                        text = "E${ep.episode} · ${ep.title.take(18)}",
                                        color = if (isSel) Color(0xFF0A0B0D) else ArgusColors.TextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                } else if (item.director.isNotEmpty() || item.cast.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (item.director.isNotEmpty()) {
                            Text(
                                text = "Director: ${item.director.take(2).joinToString(", ")}",
                                color = ArgusColors.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                        if (item.cast.isNotEmpty()) {
                            Text(
                                text = "Cast: ${item.cast.take(4).joinToString(", ")}",
                                color = ArgusColors.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            if (bestStream != null) {
                                onPlayStream(bestStream)
                            } else {
                                onFindStreams()
                            }
                        },
                        modifier = Modifier
                            .focusRequester(playBtnRequester)
                            .focusProperties {
                                right = if (filteredStreams.isNotEmpty()) firstStreamRequester else trailerBtnRequester
                            },
                        colors = ButtonDefaults.colors(
                            containerColor = ArgusColors.FocusWhite,
                            contentColor = Color(0xFF0A0B0D),
                            focusedContainerColor = ArgusColors.AccentAmber,
                            focusedContentColor = Color(0xFF0A0B0D)
                        ),
                        shape = ButtonDefaults.shape(RoundedCornerShape(10.dp))
                    ) {
                        val prefix = if (selectedEpisode != null) "Play ${selectedEpisode.shortCode}" else "Play Best"
                        val primaryLabel = when {
                            bestStream != null && bestStream.sizeLabel.isNotBlank() ->
                                "$prefix (${bestStream.quality} · ${bestStream.sizeLabel})"
                            bestStream != null -> "$prefix (${bestStream.quality})"
                            isLoadingStreams -> "Finding…"
                            else -> "Play in Argus"
                        }
                        Text(
                            text = primaryLabel,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    Button(
                        onClick = onOpenTrailer,
                        modifier = Modifier
                            .focusRequester(trailerBtnRequester)
                            .focusProperties {
                                right = if (filteredStreams.isNotEmpty()) firstStreamRequester else backBtnRequester
                            },
                        colors = ButtonDefaults.colors(
                            containerColor = Color(0x28FFFFFF),
                            contentColor = ArgusColors.TextPrimary,
                            focusedContainerColor = Color(0x55FFFFFF),
                            focusedContentColor = ArgusColors.TextPrimary
                        ),
                        shape = ButtonDefaults.shape(RoundedCornerShape(10.dp))
                    ) {
                        Text("Trailer", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = onToggleWatchlist,
                        colors = ButtonDefaults.colors(
                            containerColor = if (isWatchlisted) ArgusColors.DirectGreen else Color(0x28FFFFFF),
                            contentColor = if (isWatchlisted) Color(0xFF06281C) else ArgusColors.TextPrimary,
                            focusedContainerColor = ArgusColors.AccentAmber,
                            focusedContentColor = Color(0xFF0A0B0D)
                        ),
                        shape = ButtonDefaults.shape(RoundedCornerShape(10.dp))
                    ) {
                        Text(if (isWatchlisted) "✓ Saved" else "+ List", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = onClose,
                        modifier = Modifier
                            .focusRequester(backBtnRequester)
                            .focusProperties {
                                if (filteredStreams.isNotEmpty()) right = firstStreamRequester
                            },
                        colors = ButtonDefaults.colors(
                            containerColor = Color(0x18FFFFFF),
                            contentColor = ArgusColors.TextSecondary,
                            focusedContainerColor = Color(0x45FFFFFF),
                            focusedContentColor = ArgusColors.TextPrimary
                        ),
                        shape = ButtonDefaults.shape(RoundedCornerShape(10.dp))
                    ) {
                        Text("Back", fontSize = 13.5.sp)
                    }
                }
            }

            // Right: Live Progressive Stream Picker
            Column(
                modifier = Modifier
                    .weight(0.48f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xCC121418))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "STREAMS (${filteredStreams.size}/${streams.size})",
                        color = ArgusColors.AccentAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp
                    )
                    if (isLoadingStreams) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0x33E8A95C))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Searching…",
                                color = ArgusColors.AccentAmber,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (streams.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(end = 4.dp)
                    ) {
                        itemsIndexed(StreamFilter.entries) { _, filter ->
                            val selected = streamFilter == filter
                            Card(
                                onClick = { streamFilter = filter },
                                shape = CardDefaults.shape(RoundedCornerShape(8.dp)),
                                border = CardDefaults.border(
                                    focusedBorder = Border(
                                        BorderStroke(1.5.dp, ArgusColors.AccentAmber),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                ),
                                colors = CardDefaults.colors(
                                    containerColor = if (selected) ArgusColors.AccentAmber else Color(0x22FFFFFF),
                                    focusedContainerColor = if (selected) ArgusColors.AccentAmber else Color(0x44FFFFFF)
                                )
                            ) {
                                Text(
                                    text = filter.label,
                                    color = if (selected) Color(0xFF0A0B0D) else ArgusColors.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                when {
                    addonCount == 0 -> {
                        Text(
                            text = "No addons linked yet. Scan the QR code with your phone to sync your Stremio account or paste any addon URL.",
                            color = ArgusColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                        Button(
                            onClick = onOpenQrSetup,
                            colors = ButtonDefaults.colors(
                                containerColor = ArgusColors.AccentAmber,
                                contentColor = Color(0xFF0A0B0D),
                                focusedContainerColor = ArgusColors.FocusWhite,
                                focusedContentColor = Color(0xFF0A0B0D)
                            ),
                            shape = ButtonDefaults.shape(RoundedCornerShape(10.dp))
                        ) {
                            Text("Sync Addons via Phone QR", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    streams.isEmpty() && isLoadingStreams -> {
                        Text(
                            text = "Querying $addonCount enabled addons…",
                            color = ArgusColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }

                    streams.isEmpty() -> {
                        Text(
                            text = "Press Play in Argus to resolve streams from your addons.",
                            color = ArgusColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }

                    filteredStreams.isEmpty() -> {
                        Text(
                            text = "No ${streamFilter.label} streams found yet. Switch filter to All.",
                            color = ArgusColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }

                    else -> {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 8.dp)
                        ) {
                            itemsIndexed(
                                items = filteredStreams,
                                key = { _, s -> s.dedupeKey.ifBlank { "${s.addonName}|${s.title}|${s.sizeLabel}" } }
                            ) { index, stream ->
                                Card(
                                    onClick = { onPlayStream(stream) },
                                    modifier = Modifier
                                        .then(
                                            if (index == 0) Modifier.focusRequester(firstStreamRequester) else Modifier
                                        )
                                        .focusProperties {
                                            left = playBtnRequester
                                        },
                                    shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
                                    scale = CardDefaults.scale(focusedScale = 1.03f),
                                    colors = CardDefaults.colors(
                                        containerColor = Color(0x20FFFFFF),
                                        focusedContainerColor = Color(0x42FFFFFF)
                                    ),
                                    border = CardDefaults.border(
                                        border = Border(
                                            BorderStroke(0.5.dp, Color(0x1FFFFFFF)),
                                            shape = RoundedCornerShape(10.dp)
                                        ),
                                        focusedBorder = Border(
                                            BorderStroke(2.dp, ArgusColors.AccentAmber),
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = stream.addonName,
                                                color = ArgusColors.TextPrimary,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(if (stream.isDirect) ArgusColors.DirectGreen else ArgusColors.TopTenOrange)
                                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        text = if (stream.isDirect) "DIRECT" else "EXT",
                                                        color = Color(0xFF0A0B0D),
                                                        fontSize = 8.5.sp,
                                                        fontWeight = FontWeight.ExtraBold
                                                    )
                                                }
                                                if (stream.sizeLabel.isNotBlank()) {
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(4.dp))
                                                            .background(Color(0x28E8A95C))
                                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                                    ) {
                                                        Text(
                                                            text = stream.sizeLabel,
                                                            color = ArgusColors.AccentAmber,
                                                            fontSize = 8.5.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color(0x33FFFFFF))
                                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        text = stream.quality,
                                                        color = ArgusColors.TextPrimary,
                                                        fontSize = 8.5.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                        if (stream.description.isNotBlank()) {
                                            Text(
                                                text = stream.description,
                                                color = ArgusColors.TextSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (stream.codecTag.isNotBlank()) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color(0x28FFFFFF))
                                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                                ) {
                                                    Text(stream.codecTag, color = ArgusColors.TextSecondary, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            Spacer(modifier = Modifier.weight(1f))
                                            Card(
                                                onClick = { onVoteStream(stream, true) },
                                                shape = CardDefaults.shape(RoundedCornerShape(5.dp)),
                                                colors = CardDefaults.colors(containerColor = Color(0x2234D399), focusedContainerColor = ArgusColors.DirectGreen)
                                            ) {
                                                Text("▲ Trust", color = ArgusColors.DirectGreen, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                            }
                                            Card(
                                                onClick = { onVoteStream(stream, false) },
                                                shape = CardDefaults.shape(RoundedCornerShape(5.dp)),
                                                colors = CardDefaults.colors(containerColor = Color(0x22F87171), focusedContainerColor = Color(0xFFF87171))
                                            ) {
                                                Text("▼ Hide", color = Color(0xFFFCA5A5), fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                            }
                                            if (!stream.isDirect && !stream.infoHash.isNullOrBlank()) {
                                                Card(
                                                    onClick = { onSendToNuvio(stream) },
                                                    shape = CardDefaults.shape(RoundedCornerShape(5.dp)),
                                                    colors = CardDefaults.colors(containerColor = Color(0x33E8A95C), focusedContainerColor = ArgusColors.AccentAmber)
                                                ) {
                                                    Text("Nuvio", color = ArgusColors.AccentAmber, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
