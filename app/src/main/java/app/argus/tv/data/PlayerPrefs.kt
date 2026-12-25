package app.argus.tv.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Lightweight, zero-overhead SharedPreferences store for native ArgusTV settings.
 * Shared across HomeScreen Settings, AddonRepo stream scoring, and PlayerActivity.
 */
object PlayerPrefs {
    private const val FILE = "argus_tv_player_prefs"

    private const val KEY_SUB_SIZE = "sub_size_index"
    private const val KEY_ASPECT = "aspect_index"
    private const val KEY_SPEED = "speed_index"
    private const val KEY_AUDIO_LANG = "preferred_audio_lang"
    private const val KEY_ADDON_TIMEOUT_MS = "addon_timeout_ms"
    private const val KEY_BOOST_TRUSTED = "boost_trusted_hosts"
    private const val KEY_AMBIENT_IDLE_MIN = "ambient_idle_min"
    private const val KEY_DIALOGUE_BOOST = "dialogue_boost_level"
    private const val KEY_AUTO_NEXT_EP = "auto_next_episode"
    private const val KEY_EQ_PRESET = "eq_preset_index"
    private const val KEY_SLEEP_MIN = "sleep_timer_min"
    private const val KEY_SCREEN_DIM = "screen_dim_percent"
    private const val KEY_PROFILE = "active_profile"
    private const val KEY_GUEST_LOCK = "guest_lock_enabled"
    private const val KEY_WEATHER_CITY = "weather_city"
    private const val KEY_WEATHER_ENABLED = "weather_enabled"
    private const val KEY_BOOT_APP = "boot_app_package"
    private const val KEY_SUB_COLOR = "sub_color_index"
    private const val KEY_SUB_BG = "sub_bg_index"
    private const val KEY_AUDIO_OFFSET_MS = "audio_offset_ms"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getSubSizeIndex(context: Context): Int = prefs(context).getInt(KEY_SUB_SIZE, 1).coerceIn(0, 2)
    fun setSubSizeIndex(context: Context, index: Int) {
        prefs(context).edit().putInt(KEY_SUB_SIZE, index.coerceIn(0, 2)).apply()
    }

    fun getAspectIndex(context: Context): Int = prefs(context).getInt(KEY_ASPECT, 0).coerceIn(0, 2)
    fun setAspectIndex(context: Context, index: Int) {
        prefs(context).edit().putInt(KEY_ASPECT, index.coerceIn(0, 2)).apply()
    }

    fun getSpeedIndex(context: Context): Int = prefs(context).getInt(KEY_SPEED, 1).coerceIn(0, 3)
    fun setSpeedIndex(context: Context, index: Int) {
        prefs(context).edit().putInt(KEY_SPEED, index.coerceIn(0, 3)).apply()
    }

    /** "hi" (Hindi default), "en" (English), or "orig" (Original track). */
    fun getPreferredAudio(context: Context): String =
        prefs(context).getString(KEY_AUDIO_LANG, "hi").orEmpty().ifBlank { "hi" }

    fun setPreferredAudio(context: Context, lang: String) {
        prefs(context).edit().putString(KEY_AUDIO_LANG, lang).apply()
    }

    /** Default 5500ms so smooth hosts like PixelDrain & HubCloud never get cut off early. */
    fun getAddonTimeoutMs(context: Context): Int =
        prefs(context).getInt(KEY_ADDON_TIMEOUT_MS, 5500).coerceIn(2500, 10000)

    fun setAddonTimeoutMs(context: Context, timeoutMs: Int) {
        prefs(context).edit().putInt(KEY_ADDON_TIMEOUT_MS, timeoutMs.coerceIn(2500, 10000)).apply()
    }

    fun getBoostTrustedHosts(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BOOST_TRUSTED, true)

    fun setBoostTrustedHosts(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BOOST_TRUSTED, enabled).apply()
    }

    /** 0 = Off, 5 = 5 min (default), 10 = 10 min */
    fun getAmbientIdleMinutes(context: Context): Int =
        prefs(context).getInt(KEY_AMBIENT_IDLE_MIN, 5).coerceIn(0, 30)

    fun setAmbientIdleMinutes(context: Context, minutes: Int) {
        prefs(context).edit().putInt(KEY_AMBIENT_IDLE_MIN, minutes.coerceIn(0, 30)).apply()
    }

    /** 0 = Off, 1 = Dialogue Boost (+6 dB), 2 = Night Mode (+10 dB) */
    fun getDialogueBoostLevel(context: Context): Int =
        prefs(context).getInt(KEY_DIALOGUE_BOOST, 0).coerceIn(0, 2)

    fun setDialogueBoostLevel(context: Context, level: Int) {
        prefs(context).edit().putInt(KEY_DIALOGUE_BOOST, level.coerceIn(0, 2)).apply()
    }

    fun getAutoPlayNext(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_NEXT_EP, true)

    fun setAutoPlayNext(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_NEXT_EP, enabled).apply()
    }

    /** 0=Flat, 1=Vocal, 2=Bass, 3=Cinema, 4=Night */
    fun getEqPreset(context: Context): Int = prefs(context).getInt(KEY_EQ_PRESET, 1).coerceIn(0, 4)
    fun setEqPreset(context: Context, preset: Int) {
        prefs(context).edit().putInt(KEY_EQ_PRESET, preset.coerceIn(0, 4)).apply()
    }

    /** 0=Off, 15, 30, 60, 90 min */
    fun getSleepTimerMinutes(context: Context): Int = prefs(context).getInt(KEY_SLEEP_MIN, 0).coerceIn(0, 120)
    fun setSleepTimerMinutes(context: Context, min: Int) {
        prefs(context).edit().putInt(KEY_SLEEP_MIN, min.coerceIn(0, 120)).apply()
    }

    /** 0..40 percent bedtime dimming overlay */
    fun getScreenDimPercent(context: Context): Int = prefs(context).getInt(KEY_SCREEN_DIM, 0).coerceIn(0, 40)
    fun setScreenDimPercent(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_SCREEN_DIM, pct.coerceIn(0, 40)).apply()
    }

    /** Personal / Family / Kids */
    fun getActiveProfile(context: Context): String =
        prefs(context).getString(KEY_PROFILE, "Personal").orEmpty().ifBlank { "Personal" }
    fun setActiveProfile(context: Context, profile: String) {
        prefs(context).edit().putString(KEY_PROFILE, profile).apply()
    }

    fun getGuestLock(context: Context): Boolean = prefs(context).getBoolean(KEY_GUEST_LOCK, false)
    fun setGuestLock(context: Context, locked: Boolean) {
        prefs(context).edit().putBoolean(KEY_GUEST_LOCK, locked).apply()
    }

    fun getWeatherCity(context: Context): String =
        prefs(context).getString(KEY_WEATHER_CITY, "Purulia").orEmpty().ifBlank { "Purulia" }
    fun setWeatherCity(context: Context, city: String) {
        prefs(context).edit().putString(KEY_WEATHER_CITY, city).apply()
    }

    fun getWeatherEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_WEATHER_ENABLED, true)
    fun setWeatherEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_WEATHER_ENABLED, enabled).apply()
    }

    fun getBootApp(context: Context): String = prefs(context).getString(KEY_BOOT_APP, "").orEmpty()
    fun setBootApp(context: Context, pkg: String) {
        prefs(context).edit().putString(KEY_BOOT_APP, pkg).apply()
    }

    /** 0=White, 1=Yellow, 2=Cyan */
    fun getSubColorIndex(context: Context): Int = prefs(context).getInt(KEY_SUB_COLOR, 0).coerceIn(0, 2)
    fun setSubColorIndex(context: Context, index: Int) {
        prefs(context).edit().putInt(KEY_SUB_COLOR, index.coerceIn(0, 2)).apply()
    }

    /** 0=Box, 1=Shadow, 2=None */
    fun getSubBgIndex(context: Context): Int = prefs(context).getInt(KEY_SUB_BG, 0).coerceIn(0, 2)
    fun setSubBgIndex(context: Context, index: Int) {
        prefs(context).edit().putInt(KEY_SUB_BG, index.coerceIn(0, 2)).apply()
    }

    /** Bluetooth lip-sync nudge reference (-500..+500 ms) */
    fun getAudioOffsetMs(context: Context): Int = prefs(context).getInt(KEY_AUDIO_OFFSET_MS, 0).coerceIn(-500, 500)
    fun setAudioOffsetMs(context: Context, ms: Int) {
        prefs(context).edit().putInt(KEY_AUDIO_OFFSET_MS, ms.coerceIn(-500, 500)).apply()
    }
}
