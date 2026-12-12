package com.example.frameline.recorder

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/** Combines the MediaRecorder video-only MP4 with the AAC audio MP4 into one MP4 (no re-encode). */
object Remuxer {
    fun mux(video: File, audio: File, out: File, audioOffsetUs: Long) {
        val ve = MediaExtractor()
        val ae = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            ve.setDataSource(video.absolutePath)
            ae.setDataSource(audio.absolutePath)
            val vTrack = findTrack(ve, "video/")
            val aTrack = findTrack(ae, "audio/")
            require(vTrack >= 0 && aTrack >= 0) { "missing track" }

            muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val vOut = muxer.addTrack(ve.getTrackFormat(vTrack))
            val aOut = muxer.addTrack(ae.getTrackFormat(aTrack))
            ve.selectTrack(vTrack)
            ae.selectTrack(aTrack)
            muxer.start()
            started = true
            copy(ve, muxer, vOut, 0L)
            copy(ae, muxer, aOut, audioOffsetUs.coerceAtLeast(0L))
        } finally {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            ve.release()
            ae.release()
        }
    }

    private fun findTrack(ex: MediaExtractor, prefix: String): Int =
        (0 until ex.trackCount).firstOrNull {
            ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true
        } ?: -1

    private fun copy(ex: MediaExtractor, muxer: MediaMuxer, track: Int, shiftUs: Long) {
        val buf = ByteBuffer.allocate(4 * 1024 * 1024)
        val info = MediaCodec.BufferInfo()
        while (true) {
            buf.clear()
            val size = ex.readSampleData(buf, 0)
            if (size < 0) break
            info.set(0, size, ex.sampleTime + shiftUs, ex.sampleFlags)
            muxer.writeSampleData(track, buf, info)
            ex.advance()
        }
    }
}
