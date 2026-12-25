package app.argus.tv.ui

import android.content.Intent
import android.graphics.Color
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import org.json.JSONObject
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import app.argus.tv.data.AddonRepo
import app.argus.tv.data.PlayerPrefs
import app.argus.tv.data.WatchHistoryStore
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ArgusTV v0.6.0 native TV PlayerActivity — Best of Argus Mac + Nuvio TV:
 * - Zero Compose overhead during decode (pure Android Views, 60 fps on 938 MB RAM)
 * - Top scrim (Title, Quality/Size, Link #/#, live clock, "Ends at")
 * - Smooth amber SeekBar + elapsed/remaining time + center flash (±10s / Play / Pause / Aspect)
 * - 6 TV action pills: Play/Pause, Audio, Subtitles (with S/M/L size), Aspect (Fit/Fill/Zoom), Sources, Speed
 * - Floating "Skip Intro (+85s)" pill during the first 3 min of TV series episodes
 * - Fast low-RAM DefaultLoadControl, 5s micro-rewind, >8s stall auto-fallback, +150/-200 reputation
 */
@UnstableApi
class PlayerActivity : ComponentActivity() {
    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_START_MS = "extra_start_ms"
        const val EXTRA_FALLBACK_URLS = "extra_fallback_urls"
        const val EXTRA_ADDON_NAME = "extra_addon_name"
        const val EXTRA_QUALITY_LABEL = "extra_quality_label"
        const val EXTRA_STREAM_LABELS = "extra_stream_labels"
        const val EXTRA_IS_SERIES = "extra_is_series"
        const val EXTRA_MEDIA_ID = "extra_media_id"
        const val EXTRA_MEDIA_TYPE = "extra_media_type"

        private const val STALL_TIMEOUT_MS = 8_000L
        private const val VERIFY_PLAY_MS = 15_000L
        private const val HUD_AUTO_HIDE_MS = 4_200L
        private const val PROGRESS_TICK_MS = 500L
        private const val SKIP_INTRO_JUMP_MS = 85_000L
        private const val SKIP_INTRO_WINDOW_MS = 180_000L
        @Volatile private var activeRef: java.lang.ref.WeakReference<PlayerActivity>? = null

        fun dispatchRemoteAction(action: String): Boolean {
            val act = activeRef?.get() ?: return false
            act.runOnUiThread {
                val exo = act.player ?: return@runOnUiThread
                when (action) {
                    "playpause" -> { act.togglePlayPause(); act.setHudVisible(true) }
                    "rw10" -> {
                        exo.seekTo((exo.currentPosition - 10_000L).coerceAtLeast(0L))
                        act.showFlash("−10s")
                    }
                    "ff10" -> {
                        exo.seekTo((exo.currentPosition + 10_000L).coerceAtMost(exo.duration.coerceAtLeast(0L)))
                        act.showFlash("+10s")
                    }
                    "aspect" -> act.cycleAspectRatio()
                    "back" -> act.finish()
                    "home" -> act.finish()
                }
            }
            return true
        }
        private val SPEED_STEPS = floatArrayOf(0.75f, 1.0f, 1.25f, 1.5f)
        private val ASPECT_MODES = intArrayOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_FILL,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        )
        private val ASPECT_LABELS = arrayOf("Fit", "Fill", "Zoom")
        fun seekToRemote(posMs: Long): Boolean {
            val act = activeRef?.get() ?: return false
            act.runOnUiThread {
                val exo = act.player ?: return@runOnUiThread
                val target = posMs.coerceIn(0L, exo.duration.coerceAtLeast(0L))
                exo.seekTo(target)
                act.showFlash("Seek ${act.formatMs(target)}")
            }
            return true
        }
        fun getPlaybackStatusJson(): String {
            val act = activeRef?.get() ?: return """{"active":false}"""
            return runCatching {
                val exo = act.player ?: return """{"active":false}"""
                JSONObject()
                    .put("active", true)
                    .put("playing", exo.isPlaying)
                    .put("title", act.mediaTitle)
                    .put("posMs", exo.currentPosition.coerceAtLeast(0L))
                    .put("durMs", exo.duration.coerceAtLeast(0L))
                    .put("quality", act.currentQualityLabel)
                    .toString()
            }.getOrDefault("""{"active":false}""")
        }
        private val SUB_SIZES = floatArrayOf(18f, 22f, 28f)
        private val SUB_SIZE_LABELS = arrayOf("Small", "Medium", "Large")
        private val SUB_COLORS = intArrayOf(Color.WHITE, Color.rgb(255, 224, 96), Color.rgb(120, 235, 255))
        private val SUB_COLOR_LABELS = arrayOf("White", "Yellow", "Cyan")
        private val SUB_BG_LABELS = arrayOf("Box", "Shadow", "None")
        val EQ_PRESET_LABELS = arrayOf("Flat", "Vocal", "Bass", "Cinema", "Night")
    }

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var historyStore: WatchHistoryStore
    private lateinit var addonRepo: AddonRepo

    private lateinit var hudOverlay: FrameLayout
    private lateinit var titleView: TextView
    private lateinit var qualityBadge: TextView
    private lateinit var sourceBadge: TextView
    private lateinit var clockView: TextView
    private lateinit var endsAtView: TextView
    private lateinit var elapsedView: TextView
    private lateinit var durationView: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var bufferingSpinner: ProgressBar
    private lateinit var flashBadge: TextView
    private lateinit var skipIntroPill: TextView
    private lateinit var btnPlayPause: TextView
    private lateinit var btnAudio: TextView
    private lateinit var btnSubs: TextView
    private lateinit var btnAspect: TextView
    private lateinit var btnSources: TextView
    private lateinit var btnSpeed: TextView
    private lateinit var pickerOverlay: FrameLayout
    private lateinit var pickerTitle: TextView
    private lateinit var pickerList: LinearLayout

    private val handler = Handler(Looper.getMainLooper())
    private val clockFmt = SimpleDateFormat("h:mm a", Locale.getDefault())

    private var mediaTitle: String = "Movie"
    private var candidateUrls: List<String> = emptyList()
    private var candidateLabels: List<String> = emptyList()
    private var currentIndex: Int = 0
    private var currentUrl: String = ""
    private var currentAddonName: String = ""
    private var currentQualityLabel: String = ""
    private var verifiedCurrent: Boolean = false
    private var speedIndex: Int = 1 // 1.0x
    private var aspectIndex: Int = 0 // Fit
    private var subSizeIndex: Int = 1 // Medium (22sp)
    private var subColorIndex: Int = 0
    private var subBgIndex: Int = 0
    private var audioOffsetMs: Int = 0
    private var autoNextCountdown: Int = 0
    private var isSeriesEpisode: Boolean = false
    private var mediaId: String = ""
    private var mediaType: String = "movie"
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var equalizer: Equalizer? = null
    private var dialogueBoostLevel: Int = 0
    private var eqPresetIndex: Int = 1
    private var introSkipped: Boolean = false
    private var hudVisible: Boolean = false
    private var pickerVisible: Boolean = false
    private var isScrubbing: Boolean = false
    private var pendingSeekMs: Long = -1L
    private val commitSeekRunnable = Runnable {
        val target = pendingSeekMs
        pendingSeekMs = -1L
        if (target >= 0L) {
            player?.seekTo(target)
        }
    }

    private val stallRunnable = Runnable {
        if (player?.playbackState == Player.STATE_BUFFERING) {
            markAndFallback("Stream stalled")
        }
    }

    private val verifyRunnable = Runnable {
        val exo = player ?: return@Runnable
        if (!verifiedCurrent && exo.isPlaying && currentUrl.isNotBlank()) {
            verifiedCurrent = true
            lifecycleScope.launch {
                addonRepo.recordStreamOutcome(currentUrl, currentAddonName, success = true)
            }
        }
    }

    private val hideHudRunnable = Runnable {
        if (!pickerVisible && player?.isPlaying == true) {
            setHudVisible(false)
        }
    }

    private val hideFlashRunnable = Runnable {
        flashBadge.visibility = View.GONE
    }

    private val autoNextTick: Runnable = object : Runnable {
        override fun run() {
            if (autoNextCountdown <= 0) {
                setResult(RESULT_OK, Intent().putExtra(EXTRA_MEDIA_ID, mediaId).putExtra(EXTRA_MEDIA_TYPE, mediaType))
                finish()
                return
            }
            showFlash("Episode ended — Next in ${autoNextCountdown}s (Back to cancel)")
            autoNextCountdown--
            handler.postDelayed(this, 1000L)
        }
    }

    private val progressTicker = object : Runnable {
        override fun run() {
            updateProgressUi()
            if (hudVisible || isSeriesEpisode) {
                handler.postDelayed(this, PROGRESS_TICK_MS)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeRef = java.lang.ref.WeakReference(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        historyStore = WatchHistoryStore(applicationContext)
        addonRepo = AddonRepo(applicationContext)
        subSizeIndex = PlayerPrefs.getSubSizeIndex(this).coerceIn(0, SUB_SIZES.lastIndex)
        subColorIndex = PlayerPrefs.getSubColorIndex(this).coerceIn(0, SUB_COLORS.lastIndex)
        subBgIndex = PlayerPrefs.getSubBgIndex(this).coerceIn(0, SUB_BG_LABELS.lastIndex)
        audioOffsetMs = PlayerPrefs.getAudioOffsetMs(this)
        aspectIndex = PlayerPrefs.getAspectIndex(this).coerceIn(0, ASPECT_MODES.lastIndex)
        speedIndex = PlayerPrefs.getSpeedIndex(this).coerceIn(0, SPEED_STEPS.lastIndex)
        mediaTitle = intent.getStringExtra(EXTRA_TITLE) ?: "Movie"
        val primaryUrl = intent.getStringExtra(EXTRA_URL).orEmpty()
        val extras = intent.getStringArrayListExtra(EXTRA_FALLBACK_URLS).orEmpty()
        val extraLabels = intent.getStringArrayListExtra(EXTRA_STREAM_LABELS).orEmpty()
        currentAddonName = intent.getStringExtra(EXTRA_ADDON_NAME).orEmpty()
        currentQualityLabel = intent.getStringExtra(EXTRA_QUALITY_LABEL).orEmpty()
        isSeriesEpisode = intent.getBooleanExtra(EXTRA_IS_SERIES, false)
        mediaId = intent.getStringExtra(EXTRA_MEDIA_ID).orEmpty()
        mediaType = intent.getStringExtra(EXTRA_MEDIA_TYPE).orEmpty().ifBlank { if (isSeriesEpisode) "series" else "movie" }
        dialogueBoostLevel = PlayerPrefs.getDialogueBoostLevel(this)
        eqPresetIndex = PlayerPrefs.getEqPreset(this)

        val urls = mutableListOf<String>()
        val labels = mutableListOf<String>()
        if (primaryUrl.isNotBlank()) {
            urls.add(primaryUrl)
            labels.add(
                listOfNotNull(
                    currentQualityLabel.takeIf { it.isNotBlank() },
                    currentAddonName.takeIf { it.isNotBlank() }
                ).joinToString(" · ").ifBlank { "Primary Stream" }
            )
        }
        extras.forEachIndexed { idx, u ->
            if (u.isNotBlank() && u !in urls) {
                urls.add(u)
                labels.add(extraLabels.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: "Backup #${idx + 2}")
            }
        }
        candidateUrls = urls
        candidateLabels = labels
        if (candidateUrls.isEmpty()) {
            finish()
            return
        }

        val rawStartMs = intent.getLongExtra(EXTRA_START_MS, 0L)
        val startMs = if (rawStartMs > 10_000L) (rawStartMs - 5_000L).coerceAtLeast(0L) else rawStartMs

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        playerView = PlayerView(this).apply {
            setBackgroundColor(Color.BLACK)
            useController = false
            isFocusable = false
            resizeMode = ASPECT_MODES[aspectIndex]
            subtitleView?.apply {
                applySubtitleStyle()
            }
        }
        root.addView(playerView, FrameLayout.LayoutParams(MATCH, MATCH))

        bufferingSpinner = ProgressBar(this).apply {
            indeterminateTintList = android.content.res.ColorStateList.valueOf(AMBER)
            visibility = View.GONE
        }
        root.addView(bufferingSpinner, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))

        flashBadge = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            background = pillBg(Color.argb(210, 18, 20, 24), dp(14).toFloat(), Color.argb(90, 232, 169, 92))
            setPadding(dp(22), dp(12), dp(22), dp(12))
            visibility = View.GONE
        }
        root.addView(
            flashBadge,
            FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER).apply { bottomMargin = dp(40) }
        )

        // Floating Skip Intro pill (bottom-right above HUD for TV series episodes)
        skipIntroPill = TextView(this).apply {
            text = "Skip Intro  ›"
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            isFocusable = true
            isClickable = true
            background = pillBg(AMBER, dp(999).toFloat(), Color.WHITE)
            setPadding(dp(18), dp(10), dp(18), dp(10))
            visibility = View.GONE
            setOnClickListener { triggerSkipIntro() }
        }
        root.addView(
            skipIntroPill,
            FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, dp(40), dp(130))
            }
        )

        hudOverlay = buildHudOverlay()
        root.addView(hudOverlay, FrameLayout.LayoutParams(MATCH, MATCH))

        pickerOverlay = buildPickerOverlay()
        root.addView(pickerOverlay, FrameLayout.LayoutParams(MATCH, MATCH))

        setContentView(root)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(8_000, 25_000, 1_500, 3_000)
            .setTargetBufferBytes(24 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val renderersFactory = DefaultRenderersFactory(this)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(15_000)
            .setUserAgent("ArgusTV/1.6.1")

        val exo = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .setLoadControl(loadControl)
            .build()
            .apply {
                playbackParameters = PlaybackParameters(SPEED_STEPS[speedIndex])
                setSeekParameters(SeekParameters.CLOSEST_SYNC)
                val prefLang = PlayerPrefs.getPreferredAudio(this@PlayerActivity)
                val tsBuilder = trackSelectionParameters
                    .buildUpon()
                    .setMaxVideoSize(1920, 1080)
                when (prefLang) {
                    "hi" -> tsBuilder.setPreferredAudioLanguages("hi", "en")
                    "en" -> tsBuilder.setPreferredAudioLanguages("en", "hi")
                    else -> {}
                }
                trackSelectionParameters = tsBuilder.build()
                btnAspect.text = ASPECT_LABELS[aspectIndex]
                btnSpeed.text = "${SPEED_STEPS[speedIndex]}×"
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        when (playbackState) {
                            Player.STATE_BUFFERING -> {
                                bufferingSpinner.visibility = View.VISIBLE
                                handler.removeCallbacks(stallRunnable)
                                handler.postDelayed(stallRunnable, STALL_TIMEOUT_MS)
                            }
                            Player.STATE_READY -> {
                                bufferingSpinner.visibility = View.GONE
                                applyLoudnessBoost(audioSessionId)
                                applyEqualizerPreset(audioSessionId)
                                handler.removeCallbacks(stallRunnable)
                                val seekTag = if (isCurrentMediaItemSeekable) "" else " · Non-seekable"
                                sourceBadge.text = "Source ${currentIndex + 1}/${candidateUrls.size}$seekTag"
                                updatePlayPauseLabel()
                                updateProgressUi()
                                if (!verifiedCurrent) {
                                    handler.removeCallbacks(verifyRunnable)
                                    handler.postDelayed(verifyRunnable, VERIFY_PLAY_MS)
                                }
                            }
                            Player.STATE_ENDED -> {
                                bufferingSpinner.visibility = View.GONE
                                handler.removeCallbacks(stallRunnable)
                                updatePlayPauseLabel()
                                if (isSeriesEpisode && PlayerPrefs.getAutoPlayNext(this@PlayerActivity)) {
                                    autoNextCountdown = 8
                                    handler.removeCallbacks(autoNextTick)
                                    handler.post(autoNextTick)
                                }
                            }
                            Player.STATE_IDLE -> {
                                bufferingSpinner.visibility = View.GONE
                                handler.removeCallbacks(stallRunnable)
                                updatePlayPauseLabel()
                            }
                        }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        updatePlayPauseLabel()
                        if (isPlaying && hudVisible) scheduleHudHide()
                    }

                    override fun onTracksChanged(tracks: Tracks) {
                        val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                        if (audioGroups.isNotEmpty() && audioGroups.none { it.isSupported }) {
                            showFlash("No supported audio — open Sources › VLC")
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        bufferingSpinner.visibility = View.GONE
                        handler.removeCallbacks(stallRunnable)
                        markAndFallback("Playback error")
                    }
                })
            }

        playerView.player = exo
        player = exo
        playIndex(0, startMs)
        setHudVisible(true)
        handler.post(progressTicker)
    }

    private fun buildHudOverlay(): FrameLayout {
        val overlay = FrameLayout(this).apply { visibility = View.GONE }

        val topScrim = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(225, 8, 9, 12), Color.argb(0, 8, 9, 12))
            )
            setPadding(dp(40), dp(28), dp(40), dp(42))
        }

        val leftMeta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        titleView = TextView(this).apply {
            text = mediaTitle
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val badgesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        qualityBadge = makeSmallBadge(currentQualityLabel.ifBlank { "HD" }, AMBER, Color.BLACK)
        sourceBadge = makeSmallBadge("Source 1/${candidateUrls.size}", Color.argb(65, 255, 255, 255), Color.WHITE)
        badgesRow.addView(qualityBadge)
        badgesRow.addView(View(this), LinearLayout.LayoutParams(dp(8), 1))
        badgesRow.addView(sourceBadge)
        leftMeta.addView(titleView)
        leftMeta.addView(badgesRow)

        val rightClock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        clockView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.DEFAULT_BOLD
        }
        endsAtView = TextView(this).apply {
            setTextColor(Color.argb(190, 210, 216, 224))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        }
        rightClock.addView(clockView)
        rightClock.addView(endsAtView)

        topScrim.addView(leftMeta)
        topScrim.addView(rightClock)
        overlay.addView(topScrim, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))

        val bottomScrim = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(Color.argb(235, 8, 9, 12), Color.argb(0, 8, 9, 12))
            )
            setPadding(dp(40), dp(46), dp(40), dp(28))
        }

        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        elapsedView = TextView(this).apply {
            text = "0:00"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
        }
        seekBar = SeekBar(this).apply {
            max = 1000
            isFocusable = true
            progressTintList = android.content.res.ColorStateList.valueOf(AMBER)
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.argb(90, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                setMargins(dp(14), 0, dp(14), 0)
            }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val dur = player?.duration?.coerceAtLeast(0L) ?: 0L
                        elapsedView.text = formatMs((dur * progress) / 1000L)
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {
                    isScrubbing = true
                    handler.removeCallbacks(hideHudRunnable)
                }
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    isScrubbing = false
                    val dur = player?.duration?.coerceAtLeast(0L) ?: 0L
                    player?.seekTo((dur * (sb?.progress ?: 0)) / 1000L)
                    scheduleHudHide()
                }
            })
        }
        durationView = TextView(this).apply {
            text = "0:00"
            setTextColor(Color.argb(200, 210, 216, 224))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        }
        timeRow.addView(elapsedView)
        timeRow.addView(seekBar)
        timeRow.addView(durationView)

        val pillsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            setPadding(0, dp(12), 0, 0)
        }
        btnPlayPause = makeActionPill("Pause") { togglePlayPause() }
        btnAudio = makeActionPill("Audio") { openTrackPicker(C.TRACK_TYPE_AUDIO, "Audio Track") }
        btnSubs = makeActionPill("Subtitles") { openTrackPicker(C.TRACK_TYPE_TEXT, "Subtitles & Size") }
        btnAspect = makeActionPill("Fit") { cycleAspectRatio() }
        btnSources = makeActionPill("Sources (${candidateUrls.size})") { openSourcePicker() }
        btnSpeed = makeActionPill("1.0×") { cycleSpeed() }

        listOf(btnPlayPause, btnAudio, btnSubs, btnAspect, btnSources, btnSpeed).forEachIndexed { idx, v ->
            val lp = LinearLayout.LayoutParams(WRAP, WRAP).apply {
                if (idx > 0) marginStart = dp(10)
            }
            pillsRow.addView(v, lp)
        }

        bottomScrim.addView(timeRow)
        bottomScrim.addView(pillsRow)
        overlay.addView(bottomScrim, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        return overlay
    }

    private fun buildPickerOverlay(): FrameLayout {
        val backdrop = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(185, 5, 6, 8))
            visibility = View.GONE
            isClickable = true
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = pillBg(Color.rgb(22, 24, 28), dp(18).toFloat(), Color.argb(55, 255, 255, 255))
            setPadding(dp(24), dp(20), dp(24), dp(20))
        }
        pickerTitle = TextView(this).apply {
            setTextColor(AMBER)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(12))
        }
        val scroll = ScrollView(this)
        pickerList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(pickerList)
        panel.addView(pickerTitle)
        panel.addView(scroll, LinearLayout.LayoutParams(MATCH, WRAP))
        backdrop.addView(panel, FrameLayout.LayoutParams(dp(460), WRAP, Gravity.CENTER))
        return backdrop
    }

    private fun openTrackPicker(trackType: Int, heading: String) {
        val exo = player ?: return
        pickerTitle.text = heading
        pickerList.removeAllViews()

        val groups = exo.currentTracks.groups.filter { it.type == trackType }
        val entries = mutableListOf<Pair<String, () -> Unit>>()

        if (trackType == C.TRACK_TYPE_AUDIO) {
            val boostLabels = listOf("Off", "Dialogue (+6 dB)", "Night Mode (+10 dB)")
            boostLabels.forEachIndexed { idx, label ->
                val mark = if (idx == dialogueBoostLevel) "✓ " else ""
                entries.add("${mark}Sound: $label" to {
                    dialogueBoostLevel = idx
                    PlayerPrefs.setDialogueBoostLevel(this, idx)
                    applyLoudnessBoost(exo.audioSessionId)
                    showFlash("Sound: $label")
                    closePicker()
                })
            }
            EQ_PRESET_LABELS.forEachIndexed { idx, label ->
                val mark = if (idx == eqPresetIndex) "✓ " else ""
                entries.add("${mark}EQ: $label" to {
                    eqPresetIndex = idx
                    PlayerPrefs.setEqPreset(this, idx)
                    applyEqualizerPreset(exo.audioSessionId)
                    showFlash("EQ: $label")
                    closePicker()
                })
            }
            entries.add("Sync Nudge: −150ms (BT Audio)" to {
                audioOffsetMs = (audioOffsetMs - 150).coerceIn(-500, 500)
                PlayerPrefs.setAudioOffsetMs(this, audioOffsetMs)
                exo.seekTo((exo.currentPosition - 150L).coerceAtLeast(0L))
                showFlash("Audio Sync ${audioOffsetMs}ms")
                closePicker()
            })
            entries.add("Sync Nudge: +150ms (BT Audio)" to {
                audioOffsetMs = (audioOffsetMs + 150).coerceIn(-500, 500)
                PlayerPrefs.setAudioOffsetMs(this, audioOffsetMs)
                exo.seekTo((exo.currentPosition + 150L).coerceAtMost(exo.duration.coerceAtLeast(0L)))
                showFlash("Audio Sync +${audioOffsetMs}ms")
                closePicker()
            })
        }

        if (trackType == C.TRACK_TYPE_TEXT) {
            SUB_SIZE_LABELS.forEachIndexed { idx, label ->
                val mark = if (idx == subSizeIndex) "✓ " else ""
                entries.add("${mark}Text Size: $label (${SUB_SIZES[idx].toInt()}sp)" to {
                    subSizeIndex = idx
                    PlayerPrefs.setSubSizeIndex(this, idx)
                    applySubtitleStyle()
                    showFlash("Subtitles: $label")
                    closePicker()
                })
            }
            entries.add("Color: ${SUB_COLOR_LABELS[subColorIndex]} (tap to cycle)" to {
                subColorIndex = (subColorIndex + 1) % SUB_COLORS.size
                PlayerPrefs.setSubColorIndex(this, subColorIndex)
                applySubtitleStyle()
                showFlash("Subtitle Color: ${SUB_COLOR_LABELS[subColorIndex]}")
                closePicker()
            })
            entries.add("Style: ${SUB_BG_LABELS[subBgIndex]} (tap to cycle)" to {
                subBgIndex = (subBgIndex + 1) % SUB_BG_LABELS.size
                PlayerPrefs.setSubBgIndex(this, subBgIndex)
                applySubtitleStyle()
                showFlash("Subtitle Style: ${SUB_BG_LABELS[subBgIndex]}")
                closePicker()
            })
            entries.add("Off" to {
                exo.trackSelectionParameters = exo.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
                showFlash("Subtitles Off")
                closePicker()
            })
        }

        groups.forEachIndexed { gIdx, group ->
            for (tIdx in 0 until group.length) {
                val fmt = group.getTrackFormat(tIdx)
                val lang = fmt.language?.let { Locale(it).displayLanguage }?.takeIf { it.isNotBlank() }
                val rawLabel = fmt.label?.takeIf { it.isNotBlank() }
                val selectedMark = if (group.isTrackSelected(tIdx)) "✓ " else ""
                val codecInfo = if (trackType == C.TRACK_TYPE_AUDIO) {
                    val shortCodec = fmt.sampleMimeType?.substringAfter("/")?.uppercase()
                        ?.replace("EAC3-JOC", "DDP+")
                        ?.replace("EAC3", "EAC3")
                        ?.replace("MP4A-LATM", "AAC")
                        ?.replace("MPEG", "MP3")
                    val ch = if (fmt.channelCount > 0) "${fmt.channelCount}ch" else null
                    listOfNotNull(shortCodec, ch).joinToString(" ").takeIf { it.isNotBlank() }
                } else null
                val supportWarn = if (trackType == C.TRACK_TYPE_AUDIO && !group.isTrackSupported(tIdx)) " (Unsupported)" else ""
                val display = selectedMark + (listOfNotNull(rawLabel, lang, codecInfo).joinToString(" · ").ifBlank { "Track ${gIdx + 1}.${tIdx + 1}" }) + supportWarn
                entries.add(display to {
                    exo.trackSelectionParameters = exo.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(trackType, false)
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(tIdx)))
                        .build()
                    showFlash(display.removePrefix("✓ "))
                    closePicker()
                })
            }
        }

        if (entries.isEmpty()) {
            entries.add("No tracks available" to { closePicker() })
        }

        var firstItem: View? = null
        entries.forEach { (label, action) ->
            val row = makePickerRow(label, action)
            if (firstItem == null) firstItem = row
            pickerList.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(8) })
        }
        pickerVisible = true
        handler.removeCallbacks(hideHudRunnable)
        pickerOverlay.visibility = View.VISIBLE
        firstItem?.post { firstItem?.requestFocus() }
    }

    private fun openSourcePicker() {
        pickerTitle.text = "Switch Stream Source"
        pickerList.removeAllViews()
        var activeRow: View? = null
        candidateUrls.forEachIndexed { idx, _ ->
            val mark = if (idx == currentIndex) "✓ " else ""
            val label = "$mark${idx + 1}. ${candidateLabels.getOrNull(idx) ?: "Stream ${idx + 1}"}"
            val row = makePickerRow(label) {
                val pos = player?.currentPosition ?: 0L
                closePicker()
                if (idx != currentIndex) {
                    showFlash("Switching to source ${idx + 1}/${candidateUrls.size}…")
                    playIndex(idx, pos)
                }
            }
            if (idx == currentIndex) activeRow = row
            pickerList.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(8) })
        }
        val vlcRow = makePickerRow("Open Current Stream in VLC (Fallback)") {
            closePicker()
            openInVlc(currentUrl, mediaTitle)
        }
        pickerList.addView(vlcRow, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) })
        pickerVisible = true
        handler.removeCallbacks(hideHudRunnable)
        pickerOverlay.visibility = View.VISIBLE
        (activeRow ?: pickerList.getChildAt(0))?.post {
            (activeRow ?: pickerList.getChildAt(0))?.requestFocus()
        }
    }

    private fun closePicker() {
        pickerVisible = false
        pickerOverlay.visibility = View.GONE
        btnPlayPause.requestFocus()
        scheduleHudHide()
    }

    private fun triggerSkipIntro() {
        val exo = player ?: return
        introSkipped = true
        skipIntroPill.visibility = View.GONE
        exo.seekTo((exo.currentPosition + SKIP_INTRO_JUMP_MS).coerceAtMost(exo.duration.coerceAtLeast(0L)))
        showFlash("Skipped Intro (+85s)")
    }

    private fun cycleAspectRatio() {
        aspectIndex = (aspectIndex + 1) % ASPECT_MODES.size
        PlayerPrefs.setAspectIndex(this, aspectIndex)
        playerView.resizeMode = ASPECT_MODES[aspectIndex]
        val label = ASPECT_LABELS[aspectIndex]
        btnAspect.text = label
        showFlash("Aspect: $label")
    }

    private fun makeActionPill(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            isFocusable = true
            isClickable = true
            background = pillBg(Color.argb(65, 255, 255, 255), dp(999).toFloat(), Color.TRANSPARENT)
            setPadding(dp(18), dp(9), dp(18), dp(9))
            setOnFocusChangeListener { _, hasFocus ->
                background = if (hasFocus) {
                    pillBg(AMBER, dp(999).toFloat(), Color.WHITE)
                } else {
                    pillBg(Color.argb(65, 255, 255, 255), dp(999).toFloat(), Color.TRANSPARENT)
                }
                setTextColor(if (hasFocus) Color.BLACK else Color.WHITE)
                if (hasFocus) scheduleHudHide()
            }
            setOnClickListener {
                onClick()
                scheduleHudHide()
            }
        }

    private fun makePickerRow(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            isFocusable = true
            isClickable = true
            background = pillBg(Color.argb(38, 255, 255, 255), dp(10).toFloat(), Color.TRANSPARENT)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnFocusChangeListener { _, hasFocus ->
                background = if (hasFocus) {
                    pillBg(AMBER, dp(10).toFloat(), Color.WHITE)
                } else {
                    pillBg(Color.argb(38, 255, 255, 255), dp(10).toFloat(), Color.TRANSPARENT)
                }
                setTextColor(if (hasFocus) Color.BLACK else Color.WHITE)
            }
            setOnClickListener { onClick() }
        }

    private fun makeSmallBadge(label: String, bg: Int, fg: Int): TextView =
        TextView(this).apply {
            text = label
            setTextColor(fg)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            background = pillBg(bg, dp(6).toFloat(), Color.TRANSPARENT)
            setPadding(dp(9), dp(3), dp(9), dp(3))
        }

    private fun pillBg(fill: Int, radius: Float, strokeColor: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radius
            if (strokeColor != Color.TRANSPARENT) setStroke(dp(2), strokeColor)
        }

    private fun playIndex(index: Int, seekMs: Long) {
        val exo = player ?: return
        currentIndex = index
        currentUrl = candidateUrls[index]
        verifiedCurrent = false
        sourceBadge.text = "Source ${index + 1}/${candidateUrls.size}"
        handler.removeCallbacks(stallRunnable)
        handler.removeCallbacks(verifyRunnable)
        exo.setMediaItem(MediaItem.fromUri(currentUrl))
        if (seekMs > 0L) exo.seekTo(seekMs)
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun markAndFallback(reason: String) {
        val failedUrl = currentUrl
        val failedAddon = currentAddonName
        val pos = player?.currentPosition ?: 0L
        if (failedUrl.isNotBlank()) {
            lifecycleScope.launch {
                addonRepo.recordStreamOutcome(failedUrl, failedAddon, success = false)
            }
        }
        val next = currentIndex + 1
        if (next < candidateUrls.size) {
            showFlash("Trying backup ${next + 1}/${candidateUrls.size}…")
            playIndex(next, pos)
        } else {
            showFlash("$reason — no backups left")
            setHudVisible(true)
        }
    }

    private fun togglePlayPause() {
        val exo = player ?: return
        if (exo.isPlaying) {
            exo.pause()
            showFlash("Paused")
        } else {
            exo.play()
            showFlash("Playing")
        }
        updatePlayPauseLabel()
    }

    private fun cycleSpeed() {
        val exo = player ?: return
        speedIndex = (speedIndex + 1) % SPEED_STEPS.size
        PlayerPrefs.setSpeedIndex(this, speedIndex)
        val spd = SPEED_STEPS[speedIndex]
        exo.playbackParameters = PlaybackParameters(spd)
        val txt = "${spd}×"
        btnSpeed.text = txt
        showFlash("Speed $txt")
    }

    private fun updatePlayPauseLabel() {
        btnPlayPause.text = if (player?.isPlaying == true) "Pause" else "Play"
    }

    private fun updateProgressUi() {
        val exo = player ?: return
        val pos = exo.currentPosition.coerceAtLeast(0L)
        val dur = exo.duration.coerceAtLeast(0L)
        clockView.text = clockFmt.format(Date())

        val showSkip = isSeriesEpisode && !introSkipped && pos in 3_000L..SKIP_INTRO_WINDOW_MS && !pickerVisible
        skipIntroPill.visibility = if (showSkip) View.VISIBLE else View.GONE

        if (!isScrubbing) {
            elapsedView.text = formatMs(pos)
            durationView.text = if (dur > 0L) "-${formatMs((dur - pos).coerceAtLeast(0L))}" else "0:00"
            seekBar.progress = if (dur > 0L) ((pos * 1000L) / dur).toInt().coerceIn(0, 1000) else 0
        }
        endsAtView.text = if (dur > 0L && dur > pos) {
            val remainingMs = ((dur - pos) / SPEED_STEPS[speedIndex]).toLong()
            "Ends ${clockFmt.format(Date(System.currentTimeMillis() + remainingMs))}"
        } else ""
    }

    private fun setHudVisible(show: Boolean) {
        hudVisible = show
        hudOverlay.visibility = if (show) View.VISIBLE else View.GONE
        handler.removeCallbacks(hideHudRunnable)
        if (show) {
            updateProgressUi()
            updatePlayPauseLabel()
            if (!pickerVisible) {
                btnPlayPause.post { btnPlayPause.requestFocus() }
                scheduleHudHide()
            }
        }
    }

    private fun scheduleHudHide() {
        handler.removeCallbacks(hideHudRunnable)
        if (!pickerVisible && player?.isPlaying == true) {
            handler.postDelayed(hideHudRunnable, HUD_AUTO_HIDE_MS)
        }
    }

    private fun scheduleDebouncedSeek(deltaMs: Long) {
        val exo = player ?: return
        val dur = exo.duration.coerceAtLeast(0L)
        val base = if (pendingSeekMs >= 0L) pendingSeekMs else exo.currentPosition
        val next = (base + deltaMs).coerceIn(0L, if (dur > 0L) dur else Long.MAX_VALUE)
        pendingSeekMs = next
        elapsedView.text = formatMs(next)
        if (dur > 0L) {
            durationView.text = "-${formatMs((dur - next).coerceAtLeast(0L))}"
            seekBar.progress = ((next * 1000L) / dur).toInt().coerceIn(0, 1000)
        }
        val sign = if (deltaMs >= 0L) "+" else "−"
        showFlash("$sign${kotlin.math.abs(deltaMs) / 1000L}s  (${formatMs(next)})")
        handler.removeCallbacks(commitSeekRunnable)
        handler.postDelayed(commitSeekRunnable, 380L)
    }

    private fun showFlash(msg: String) {
        flashBadge.text = msg
        flashBadge.visibility = View.VISIBLE
        handler.removeCallbacks(hideFlashRunnable)
        handler.postDelayed(hideFlashRunnable, 1600L)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val exo = player ?: return super.onKeyDown(keyCode, event)

        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (autoNextCountdown > 0) {
                autoNextCountdown = 0
                handler.removeCallbacks(autoNextTick)
                showFlash("Auto-Next cancelled")
                return true
            }
            return when {
                pickerVisible -> {
                    closePicker()
                    true
                }
                hudVisible -> {
                    setHudVisible(false)
                    true
                }
                else -> super.onKeyDown(keyCode, event)
            }
        }

        if (pickerVisible) {
            if (keyCode == KeyEvent.KEYCODE_MENU) {
                closePicker()
                return true
            }
            return super.onKeyDown(keyCode, event)
        }

        if (keyCode == KeyEvent.KEYCODE_MENU) {
            setHudVisible(!hudVisible)
            return true
        }

        if (!hudVisible) {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val step = if ((event?.repeatCount ?: 0) > 0) 30_000L else 10_000L
                    scheduleDebouncedSeek(step)
                    true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    val step = if ((event?.repeatCount ?: 0) > 0) -30_000L else -10_000L
                    scheduleDebouncedSeek(step)
                    true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if (skipIntroPill.visibility == View.VISIBLE) {
                        triggerSkipIntro()
                    } else {
                        togglePlayPause()
                        setHudVisible(true)
                    }
                    true
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MENU -> {
                    setHudVisible(true)
                    true
                }
                else -> super.onKeyDown(keyCode, event)
            }
        } else {
            if (currentFocus === seekBar && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                val mag = if ((event?.repeatCount ?: 0) > 0) 30_000L else 10_000L
                val delta = if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) mag else -mag
                scheduleDebouncedSeek(delta)
                scheduleHudHide()
                return true
            }
            scheduleHudHide()
            return super.onKeyDown(keyCode, event)
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(stallRunnable)
        handler.removeCallbacks(verifyRunnable)
        handler.removeCallbacks(progressTicker)
        saveCurrentProgress()
        player?.pause()
    }

    override fun onDestroy() {
        if (activeRef?.get() === this) activeRef = null
        handler.removeCallbacksAndMessages(null)
        saveCurrentProgress()
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        runCatching { equalizer?.release() }
        equalizer = null
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun saveCurrentProgress() {
        val exo = player ?: return
        if (currentUrl.isBlank()) return
        val pos = exo.currentPosition
        val dur = exo.duration.coerceAtLeast(0L)
        lifecycleScope.launch {
            historyStore.saveProgress(mediaTitle, currentUrl, pos, dur)
        }
    }

    private fun formatMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    private fun applySubtitleStyle() {
        val bgColor = when (subBgIndex) {
            0 -> Color.argb(150, 0, 0, 0)
            else -> Color.TRANSPARENT
        }
        val edgeType = when (subBgIndex) {
            2 -> CaptionStyleCompat.EDGE_TYPE_NONE
            else -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
        }
        playerView.subtitleView?.apply {
            setStyle(
                CaptionStyleCompat(
                    SUB_COLORS[subColorIndex],
                    bgColor,
                    Color.TRANSPARENT,
                    edgeType,
                    Color.BLACK,
                    null
                )
            )
            setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, SUB_SIZES[subSizeIndex])
        }
    }

    private fun applyLoudnessBoost(sessionId: Int) {
        if (sessionId <= 0) return
        runCatching {
            val le = loudnessEnhancer ?: LoudnessEnhancer(sessionId).also { loudnessEnhancer = it }
            when (dialogueBoostLevel) {
                1 -> { le.setTargetGain(600); le.enabled = true }
                2 -> { le.setTargetGain(1000); le.enabled = true }
                else -> { le.setTargetGain(0); le.enabled = false }
            }
        }
    }

    private fun applyEqualizerPreset(sessionId: Int) {
        if (sessionId <= 0) return
        runCatching {
            val eq = equalizer ?: Equalizer(0, sessionId).also { equalizer = it }
            val bands = eq.numberOfBands.toInt()
            if (bands <= 0) return
            val range = eq.bandLevelRange
            val minLv = range[0].toInt()
            val maxLv = range[1].toInt()
            val targets = when (eqPresetIndex) {
                1 -> floatArrayOf(-0.1f, 0.25f, 0.45f, 0.35f, 0.1f)
                2 -> floatArrayOf(0.55f, 0.30f, 0.0f, 0.10f, 0.15f)
                3 -> floatArrayOf(0.40f, 0.15f, 0.20f, 0.25f, 0.35f)
                4 -> floatArrayOf(-0.35f, 0.15f, 0.35f, 0.20f, -0.25f)
                else -> floatArrayOf(0f, 0f, 0f, 0f, 0f)
            }
            for (b in 0 until bands) {
                val frac = targets[b.coerceAtMost(targets.lastIndex)]
                val level = (frac * (maxLv - minLv) / 2f).toInt().coerceIn(minLv, maxLv).toShort()
                eq.setBandLevel(b.toShort(), level)
            }
            eq.enabled = eqPresetIndex != 0
        }
    }

    private fun openInVlc(url: String, title: String) {
        if (url.isBlank()) return
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(url), "video/*")
            setPackage("org.videolan.vlc")
            putExtra("title", title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val opened = runCatching { startActivity(intent); true }.getOrDefault(false)
        if (!opened) {
            val generic = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(url), "video/*")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val ok = runCatching { startActivity(generic); true }.getOrDefault(false)
            if (!ok) showFlash("VLC not found on projector")
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
    private val WRAP = FrameLayout.LayoutParams.WRAP_CONTENT
    private val AMBER = Color.rgb(232, 169, 92)
}
