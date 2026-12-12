package com.example.frameline.recorder

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import java.io.File
import java.nio.ByteOrder

/**
 * Captures other apps' playback audio (API 29+ AudioPlaybackCapture) and optionally the microphone,
 * mixes both to stereo PCM, encodes AAC-LC and writes an audio-only MP4 (.m4a) to [outFile].
 * Apps that opt out of playback capture are silent in the result; that is an OS rule.
 */
class AudioCapture(
    private val projection: MediaProjection,
    private val includeMic: Boolean,
    private val outFile: File,
) {
    private val sampleRate = 44_100
    private val channelMask = AudioFormat.CHANNEL_IN_STEREO

    @Volatile private var running = false
    @Volatile private var wroteSamples = false
    private var thread: Thread? = null
    private var sysRecord: AudioRecord? = null
    private var micRecord: AudioRecord? = null

    @SuppressLint("MissingPermission") // RECORD_AUDIO is checked by the caller before includeMic is set
    fun start() {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(channelMask)
            .build()
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelMask, AudioFormat.ENCODING_PCM_16BIT)
        val bufBytes = maxOf(minBuf, 16_384) * 2

        val config = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val sys = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufBytes)
            .setAudioPlaybackCaptureConfig(config)
            .build()
        val mic = if (includeMic) {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.MIC)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufBytes)
                .build()
        } else null

        sysRecord = sys
        micRecord = mic
        sys.startRecording()
        mic?.startRecording()
        running = true
        thread = Thread({ encodeLoop(sys, mic) }, "frameline-audio").also { it.start() }
    }

    /** Stops capture, finalizes the file, returns true if at least one encoded frame was written. */
    fun stop(): Boolean {
        running = false
        thread?.join(4_000)
        thread = null
        runCatching { sysRecord?.stop() }
        runCatching { micRecord?.stop() }
        sysRecord?.release(); sysRecord = null
        micRecord?.release(); micRecord = null
        return wroteSamples
    }

    private fun encodeLoop(sys: AudioRecord, mic: AudioRecord?) {
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec = c
            val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
            }
            c.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()
            val m = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            var track = -1
            val info = MediaCodec.BufferInfo()

            fun drain(endOfStream: Boolean) {
                var idle = 0
                while (true) {
                    val idx = c.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
                    if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!endOfStream || ++idle > 50) return
                        continue
                    }
                    if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        track = m.addTrack(c.outputFormat)
                        m.start()
                        muxerStarted = true
                        continue
                    }
                    if (idx < 0) continue
                    val out = c.getOutputBuffer(idx)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0
                    if (out != null && info.size > 0 && muxerStarted) {
                        out.position(info.offset)
                        out.limit(info.offset + info.size)
                        m.writeSampleData(track, out, info)
                        wroteSamples = true
                    }
                    c.releaseOutputBuffer(idx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                }
            }

            val sBuf = ShortArray(2048)
            val mBuf = ShortArray(2048)
            var frames = 0L // sample frames (per channel) queued so far

            while (running) {
                val n = sys.read(sBuf, 0, sBuf.size)
                if (n < 0) break
                if (n == 0) continue
                if (mic != null) {
                    val mCount = mic.read(mBuf, 0, n).coerceAtLeast(0)
                    for (i in 0 until n) {
                        val mv = if (i < mCount) mBuf[i].toInt() else 0
                        sBuf[i] = (sBuf[i] + mv).coerceIn(-32768, 32767).toShort()
                    }
                }
                var offset = 0
                while (offset < n) {
                    val inIdx = c.dequeueInputBuffer(10_000L)
                    if (inIdx < 0) { drain(false); continue }
                    val inBuf = c.getInputBuffer(inIdx) ?: break
                    inBuf.clear()
                    val chunk = minOf(n - offset, inBuf.capacity() / 2) and 1.inv()
                    if (chunk == 0) { c.queueInputBuffer(inIdx, 0, 0, 0, 0); break }
                    inBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(sBuf, offset, chunk)
                    c.queueInputBuffer(inIdx, 0, chunk * 2, frames * 1_000_000L / sampleRate, 0)
                    frames += chunk / 2
                    offset += chunk
                    drain(false)
                }
            }

            val eosIdx = c.dequeueInputBuffer(100_000L)
            if (eosIdx >= 0) {
                c.queueInputBuffer(eosIdx, 0, 0, frames * 1_000_000L / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drain(true)
        } catch (_: Exception) {
            // Leave wroteSamples as-is; the caller falls back to a silent video if nothing was written.
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }
}
