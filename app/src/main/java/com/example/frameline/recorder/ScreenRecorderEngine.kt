package com.example.frameline.recorder

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import com.example.frameline.data.AppSettings
import com.example.frameline.data.SoundMode
import java.io.File
import kotlin.math.min

/**
 * One recording session: MediaRecorder (video, surface input) fed by a VirtualDisplay from [projection],
 * plus an optional [AudioCapture]. Audio is muxed in afterwards by [Remuxer].
 */
class ScreenRecorderEngine(
    private val context: Context,
    private val projection: MediaProjection,
    private val settings: AppSettings,
) {
    private val stamp = System.currentTimeMillis()
    private val videoFile = File(context.cacheDir, "rec_${stamp}_v.mp4")
    private val audioFile = File(context.cacheDir, "rec_${stamp}_a.m4a")
    private val mergedFile = File(context.cacheDir, "rec_${stamp}_m.mp4")

    private var recorder: MediaRecorder? = null
    private var display: VirtualDisplay? = null
    private var audio: AudioCapture? = null
    private var audioOffsetUs = 0L
    private var audioOk = false

    var width = 0; private set
    var height = 0; private set

    val wantsAudio get() = settings.soundMode != SoundMode.MUTE
    /** True only if the final file contains an audio track. */
    var hasAudioTrack = false; private set

    fun start() {
        val bounds = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        val densityDpi = context.resources.configuration.densityDpi
        val scale = min(1f, settings.quality.maxShortEdge / min(bounds.width(), bounds.height()).toFloat())
        // Round down to a multiple of 16: encoders on some devices reject odd or unaligned sizes.
        width = ((bounds.width() * scale).toInt() / 16 * 16).coerceAtLeast(16)
        height = ((bounds.height() * scale).toInt() / 16 * 16).coerceAtLeast(16)

        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        recorder = r
        r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        r.setVideoSize(width, height)
        r.setVideoFrameRate(30)
        r.setVideoEncodingBitRate(settings.quality.bitrate)
        r.setOutputFile(videoFile.absolutePath)
        r.prepare()

        display = projection.createVirtualDisplay(
            "frameline-capture", width, height, densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null,
        )
        r.start()
        val videoStart = SystemClock.elapsedRealtimeNanos()

        if (wantsAudio) {
            try {
                val a = AudioCapture(projection, settings.soundMode == SoundMode.SYSTEM_AND_MIC, audioFile)
                a.start()
                audio = a
                audioOffsetUs = (SystemClock.elapsedRealtimeNanos() - videoStart) / 1_000
            } catch (_: Exception) {
                audio = null // keep recording video without sound rather than failing the whole session
            }
        }
    }

    /** Stops every component. Returns false if the video file is unusable (e.g. stopped immediately). */
    fun stop(): Boolean {
        audioOk = audio?.stop() ?: false
        audio = null
        var ok = true
        try { recorder?.stop() } catch (_: RuntimeException) { ok = false }
        recorder?.release(); recorder = null
        display?.release(); display = null
        return ok
    }

    /** Call after [stop] returned true. Returns the file to publish; merges audio when available. */
    fun buildFinalFile(): File {
        if (!wantsAudio || !audioOk) return videoFile
        return try {
            Remuxer.mux(videoFile, audioFile, mergedFile, audioOffsetUs)
            hasAudioTrack = true
            mergedFile
        } catch (_: Exception) {
            mergedFile.delete()
            videoFile // silent fallback
        }
    }

    fun abort() {
        runCatching { audio?.stop() }
        runCatching { recorder?.stop() }
        recorder?.release(); recorder = null
        display?.release(); display = null
        deleteTemp()
    }

    fun deleteTemp() {
        videoFile.delete(); audioFile.delete(); mergedFile.delete()
    }
}
