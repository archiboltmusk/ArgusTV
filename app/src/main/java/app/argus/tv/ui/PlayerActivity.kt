package app.argus.tv.ui

import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import app.argus.tv.data.WatchHistoryStore
import kotlinx.coroutines.launch

/**
 * Hardware-accelerated Media3 ExoPlayer activity tuned for family projector viewing:
 * - Auto-resumes from last saved timestamp
 * - Big, high-contrast subtitles readable from across the room
 * - D-pad Left/Right seeks ±10s, OK/Center toggles play/pause
 * - Retries once automatically on transient Wi-Fi glitches
 */
class PlayerActivity : ComponentActivity() {
    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_START_MS = "extra_start_ms"
    }

    private var player: ExoPlayer? = null
    private lateinit var historyStore: WatchHistoryStore
    private var mediaTitle: String = "Movie"
    private var mediaUrl: String = ""
    private var retriedOnce = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        historyStore = WatchHistoryStore(applicationContext)
        mediaTitle = intent.getStringExtra(EXTRA_TITLE) ?: "Movie"
        mediaUrl = intent.getStringExtra(EXTRA_URL).orEmpty()
        val startMs = intent.getLongExtra(EXTRA_START_MS, 0L)

        val playerView = PlayerView(this).apply {
            setBackgroundColor(Color.BLACK)
            useController = true
            subtitleView?.apply {
                setStyle(
                    CaptionStyleCompat(
                        Color.WHITE,
                        Color.argb(145, 0, 0, 0),
                        Color.TRANSPARENT,
                        CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                        Color.BLACK,
                        null
                    )
                )
                setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            }
        }

        val root = FrameLayout(this).apply {
            addView(playerView)
        }
        setContentView(root)

        if (mediaUrl.isBlank()) {
            finish()
            return
        }

        val exo = ExoPlayer.Builder(this).build().apply {
            setMediaItem(MediaItem.fromUri(mediaUrl))
            if (startMs > 0L) seekTo(startMs)
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    if (!retriedOnce) {
                        retriedOnce = true
                        prepare()
                        play()
                    }
                }
            })
            prepare()
            playWhenReady = true
        }
        playerView.player = exo
        player = exo
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val exo = player ?: return super.onKeyDown(keyCode, event)
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                exo.seekTo((exo.currentPosition + 10_000L).coerceAtMost(exo.duration.coerceAtLeast(0L)))
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                exo.seekTo((exo.currentPosition - 10_000L).coerceAtLeast(0L))
                true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (exo.isPlaying) exo.pause() else exo.play()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onPause() {
        super.onPause()
        saveCurrentProgress()
        player?.pause()
    }

    override fun onDestroy() {
        saveCurrentProgress()
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun saveCurrentProgress() {
        val exo = player ?: return
        if (mediaUrl.isBlank()) return
        val pos = exo.currentPosition
        val dur = exo.duration.coerceAtLeast(0L)
        lifecycleScope.launch {
            historyStore.saveProgress(mediaTitle, mediaUrl, pos, dur)
        }
    }
}
