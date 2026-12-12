package com.example.frameline.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class SoundMode(val key: String) {
    MUTE("mute"), SYSTEM("system"), SYSTEM_AND_MIC("all");

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: MUTE
    }
}

/** Resolution cap (short edge) and bitrate are this project's own choices, not values taken from any other app. */
enum class VideoQuality(val key: String, val maxShortEdge: Int, val bitrate: Int) {
    HIGH("high", 1080, 10_000_000),
    MEDIUM("medium", 720, 5_000_000),
    LOW("low", 480, 2_500_000);

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: HIGH
    }
}

data class AppSettings(
    val soundMode: SoundMode = SoundMode.MUTE,
    val quality: VideoQuality = VideoQuality.HIGH,
    val showTouches: Boolean = true,
    val countdown: Boolean = true,
    val disclaimerAccepted: Boolean = false,
)

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun current() = AppSettings(
        soundMode = SoundMode.from(prefs.getString(K_SOUND, null)),
        quality = VideoQuality.from(prefs.getString(K_QUALITY, null)),
        showTouches = prefs.getBoolean(K_TOUCHES, true),
        countdown = prefs.getBoolean(K_COUNTDOWN, true),
        disclaimerAccepted = prefs.getBoolean(K_DISCLAIMER, false),
    )

    val flow: Flow<AppSettings> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(current()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(current())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun setSoundMode(v: SoundMode) = prefs.edit().putString(K_SOUND, v.key).apply()
    fun setQuality(v: VideoQuality) = prefs.edit().putString(K_QUALITY, v.key).apply()
    fun setShowTouches(v: Boolean) = prefs.edit().putBoolean(K_TOUCHES, v).apply()
    fun setCountdown(v: Boolean) = prefs.edit().putBoolean(K_COUNTDOWN, v).apply()
    fun acceptDisclaimer() = prefs.edit().putBoolean(K_DISCLAIMER, true).apply()

    private companion object {
        const val K_SOUND = "sound_mode"
        const val K_QUALITY = "video_quality"
        const val K_TOUCHES = "show_touches"
        const val K_COUNTDOWN = "countdown"
        const val K_DISCLAIMER = "disclaimer_accepted"
    }
}
