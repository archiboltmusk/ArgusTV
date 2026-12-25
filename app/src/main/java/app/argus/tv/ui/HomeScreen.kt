package app.argus.tv.ui

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Text
import app.argus.tv.data.AppLauncherRepo
import app.argus.tv.data.InstalledTvApp
import app.argus.tv.data.LastWatched
import app.argus.tv.data.WatchHistoryStore
import coil.compose.rememberAsyncImagePainter
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BgDeep = Color(0xFF06070B)
private val GlassSurface = Color(0x18FFFFFF)
private val GlassBorder = Color(0x30FFFFFF)
private val AccentGlow = Color(0xFFFF9F5A)

@Composable
fun HomeScreen(historyStore: WatchHistoryStore) {
    val context = LocalContext.current
    val apps = remember { AppLauncherRepo.loadApps(context) }
    val lastWatched by historyStore.lastWatchedFlow.collectAsState(initial = null)
    var clockText by remember { mutableStateOf(formatClock()) }

    LaunchedEffect(Unit) {
        while (true) {
            clockText = formatClock()
            delay(30_000L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF1A1424), BgDeep),
                    radius = 1200f
                )
            )
            .padding(horizontal = 44.dp, vertical = 32.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: Brand + minimal live clock
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ARGUS TV",
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.sp
                )
                Text(
                    text = clockText,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Light
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            // Hero Continue Watching card
            ContinueWatchingHero(
                lastWatched = lastWatched,
                onPlay = { entry ->
                    val intent = Intent(context, PlayerActivity::class.java).apply {
                        putExtra(PlayerActivity.EXTRA_TITLE, entry.title)
                        putExtra(PlayerActivity.EXTRA_URL, entry.url)
                        putExtra(PlayerActivity.EXTRA_START_MS, entry.positionMs)
                    }
                    context.startActivity(intent)
                },
                onOpenNuvio = { AppLauncherRepo.launch(context, "com.nuvio.tv") }
            )

            Spacer(modifier = Modifier.height(32.dp))

            Text(
                text = "Apps",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 14.dp)
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(end = 24.dp)
            ) {
                items(apps, key = { it.packageName }) { app ->
                    TvAppCard(app = app) {
                        AppLauncherRepo.launch(context, app.packageName)
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingHero(
    lastWatched: LastWatched?,
    onPlay: (LastWatched) -> VoidUnit,
    onOpenNuvio: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }

    Card(
        onClick = {
            if (lastWatched != null) onPlay(lastWatched) else onOpenNuvio()
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .onFocusChanged { focused = it.isFocused }
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) AccentGlow else GlassBorder,
                shape = RoundedCornerShape(22.dp)
            ),
        shape = CardDefaults.shape(RoundedCornerShape(22.dp)),
        colors = CardDefaults.colors(containerColor = GlassSurface)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (lastWatched != null) "CONTINUE WATCHING" else "READY FOR MOVIE NIGHT",
                    color = AccentGlow,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp
                )
                Text(
                    text = lastWatched?.title ?: "Press OK to open Nuvio",
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (lastWatched != null) "Resume right where you left off with hardware 1080p playback"
                    else "Standalone native TV interface — no Mac required",
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 14.sp
                )
                if (lastWatched != null && lastWatched.durationMs > 0L) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White.copy(alpha = 0.18f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(lastWatched.progress)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(AccentGlow)
                        )
                    }
                }
            }
        }
    }
}

private typealias VoidUnit = (LastWatched) -> Unit

@Composable
private fun TvAppCard(app: InstalledTvApp, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }

    Card(
        onClick = onClick,
        modifier = Modifier
            .width(152.dp)
            .height(104.dp)
            .onFocusChanged { focused = it.isFocused }
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Color.White else GlassBorder,
                shape = RoundedCornerShape(16.dp)
            ),
        shape = CardDefaults.shape(RoundedCornerShape(16.dp)),
        colors = CardDefaults.colors(containerColor = GlassSurface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (app.icon != null) {
                Image(
                    painter = rememberAsyncImagePainter(model = app.icon),
                    contentDescription = app.label,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            Text(
                text = app.label,
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatClock(): String {
    return SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
}
