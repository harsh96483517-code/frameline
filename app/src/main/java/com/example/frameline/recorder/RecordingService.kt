package com.example.frameline.recorder

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.frameline.FramelineApp
import com.example.frameline.R
import com.example.frameline.data.AppSettings
import com.example.frameline.data.RecordingEntity
import com.example.frameline.data.SoundMode
import com.example.frameline.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RecordingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as FramelineApp

    private var engine: ScreenRecorderEngine? = null
    private var projection: MediaProjection? = null
    private var sessionJob: Job? = null
    private var limitJob: Job? = null
    private var stopping = false
    private var startedAtElapsed = 0L
    private var previousShowTouches: Int? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> beginSession(intent)
            ACTION_STOP -> endSession(reason = null)
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    // ---- start ---------------------------------------------------------------------------------

    private fun beginSession(intent: Intent) {
        if (sessionJob?.isActive == true || engine != null) return
        stopping = false

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_DATA)
        }
        val saved = app.settings.current()
        val micGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val useMic = saved.soundMode == SoundMode.SYSTEM_AND_MIC && micGranted
        // Without the mic permission, "system sound and microphone" degrades to system sound only.
        val settings = if (saved.soundMode == SoundMode.SYSTEM_AND_MIC && !micGranted) {
            saved.copy(soundMode = SoundMode.SYSTEM)
        } else saved

        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        if (useMic && Build.VERSION.SDK_INT >= 30) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE

        try {
            ServiceCompat.startForeground(
                this, NOTIF_ID,
                ongoingBuilder(getString(R.string.notif_recording_title), getString(R.string.notif_recording_text)).build(),
                type,
            )
        } catch (_: Exception) {
            fail(R.string.err_start_failed)
            return
        }
        if (data == null || resultCode == 0) {
            fail(R.string.err_capture_denied)
            return
        }
        sessionJob = scope.launch { runSession(resultCode, data, settings) }
    }

    private suspend fun runSession(resultCode: Int, data: Intent, settings: AppSettings) {
        val manager = getSystemService(MediaProjectionManager::class.java)
        val proj = try { manager.getMediaProjection(resultCode, data) } catch (_: Exception) { null }
        if (proj == null) { fail(R.string.err_start_failed); return }
        projection = proj
        // Required before createVirtualDisplay on Android 14+; also fires if the user stops sharing from the system UI.
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { scope.launch { endSession(null) } }
        }, Handler(Looper.getMainLooper()))

        if (settings.countdown) {
            for (i in 3 downTo 1) {
                RecorderState.set(RecorderUiState.Countdown(i))
                postOngoing(ongoingBuilder(getString(R.string.notif_recording_title), getString(R.string.home_countdown, i)).build())
                delay(1_000)
            }
        }
        if (!hasEnoughStorage()) { fail(R.string.err_storage); return }

        val eng = ScreenRecorderEngine(this, proj, settings)
        try {
            eng.start()
        } catch (_: Exception) {
            eng.abort()
            fail(R.string.err_start_failed)
            return
        }
        engine = eng
        applyShowTouches(settings.showTouches)
        startedAtElapsed = SystemClock.elapsedRealtime()
        RecorderState.set(RecorderUiState.Recording(startedAtElapsed))
        postOngoing(
            ongoingBuilder(getString(R.string.notif_recording_title), getString(R.string.notif_recording_text))
                .setUsesChronometer(true).setShowWhen(true).setWhen(System.currentTimeMillis())
                .build()
        )
        limitJob = scope.launch {
            delay(MAX_DURATION_MS)
            endSession(R.string.err_max_time)
        }
    }

    // ---- stop ----------------------------------------------------------------------------------

    private fun endSession(reason: Int?) {
        if (stopping) return
        stopping = true
        limitJob?.cancel()
        val eng = engine
        if (eng == null) { // stopped during countdown, or setup never finished
            sessionJob?.cancel()
            projection?.stop(); projection = null
            finish()
            return
        }
        reason?.let { RecorderState.message(it) }
        RecorderState.set(RecorderUiState.Saving)
        postOngoing(ongoingBuilder(getString(R.string.notif_saving_title), "").build())
        restoreShowTouches()

        val elapsed = SystemClock.elapsedRealtime() - startedAtElapsed
        scope.launch {
            var entity: RecordingEntity? = null
            try {
                entity = withContext(Dispatchers.IO) { finalizeRecording(eng, elapsed) }
            } catch (_: Exception) {
                RecorderState.message(R.string.err_save_failed)
            } finally {
                eng.deleteTemp()
                engine = null
            }
            entity?.let { postDoneNotification(it) }
            finish()
        }
    }

    private suspend fun finalizeRecording(eng: ScreenRecorderEngine, elapsedMs: Long): RecordingEntity? {
        val videoOk = eng.stop()
        projection?.stop(); projection = null
        if (!videoOk || elapsedMs < MIN_DURATION_MS) {
            RecorderState.message(R.string.err_too_short)
            return null
        }
        val file: File = eng.buildFinalFile()
        val name = "Frameline_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        val duration = Gallery.durationMs(file) ?: elapsedMs
        val size = file.length()
        val uri: Uri = Gallery.save(this, file, name)
        val entity = RecordingEntity(
            uri = uri.toString(), displayName = name, createdAt = System.currentTimeMillis(),
            durationMs = duration, sizeBytes = size, width = eng.width, height = eng.height,
            hasAudio = eng.hasAudioTrack,
        )
        return entity.copy(id = app.repository.add(entity))
    }

    private fun finish() {
        RecorderState.set(RecorderUiState.Idle)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun fail(messageRes: Int) {
        RecorderState.message(messageRes)
        stopping = true
        limitJob?.cancel()
        projection?.stop(); projection = null
        finish()
    }

    // ---- notifications -------------------------------------------------------------------------

    private fun postOngoing(n: Notification) =
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, n)

    private fun ongoingBuilder(title: String, text: String): NotificationCompat.Builder {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, RecordingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, FramelineApp.CHANNEL_RECORDING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.action_stop), stop)
    }

    private fun postDoneNotification(entity: RecordingEntity) {
        val rc = entity.id.toInt() * 4
        val open = PendingIntent.getActivity(
            this, rc,
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_RECORDING_ID, entity.id)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val send = Intent(Intent.ACTION_SEND).setType("video/mp4")
            .putExtra(Intent.EXTRA_STREAM, Uri.parse(entity.uri))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val share = PendingIntent.getActivity(
            this, rc + 1, Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val delete = PendingIntent.getBroadcast(
            this, rc + 2,
            Intent(this, DeleteRecordingReceiver::class.java).putExtra(DeleteRecordingReceiver.EXTRA_ID, entity.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, FramelineApp.CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notif_done_title))
            .setContentText(getString(R.string.notif_done_text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, getString(R.string.share), share)
            .addAction(0, getString(R.string.delete), delete)
            .build()
        getSystemService(NotificationManager::class.java).notify(RESULT_NOTIF_ID, n)
    }

    // ---- helpers -------------------------------------------------------------------------------

    private fun hasEnoughStorage(): Boolean =
        StatFs(cacheDir.absolutePath).availableBytes > MIN_FREE_BYTES

    /**
     * Best effort. Writing the system "show_touches" setting needs the user-granted "modify system settings"
     * permission and may still be rejected on some Android versions/OEM builds (UNVERIFIED on real devices).
     */
    private fun applyShowTouches(enable: Boolean) {
        if (!enable) return
        try {
            if (Settings.System.canWrite(this)) {
                previousShowTouches = Settings.System.getInt(contentResolver, "show_touches", 0)
                Settings.System.putInt(contentResolver, "show_touches", 1)
            }
        } catch (_: Exception) {
            previousShowTouches = null
        }
    }

    private fun restoreShowTouches() {
        val prev = previousShowTouches ?: return
        previousShowTouches = null
        try { Settings.System.putInt(contentResolver, "show_touches", prev) } catch (_: Exception) { }
    }

    override fun onDestroy() {
        restoreShowTouches()
        scope.cancel()
        engine?.abort()
        projection?.stop()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.frameline.action.START"
        const val ACTION_STOP = "com.example.frameline.action.STOP"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_DATA = "projection_data"
        const val NOTIF_ID = 1001
        const val RESULT_NOTIF_ID = 1002
        const val MAX_DURATION_MS = 3L * 60 * 60 * 1000
        const val MIN_DURATION_MS = 1_000L
        private const val MIN_FREE_BYTES = 300L * 1024 * 1024

        fun start(context: Context, resultCode: Int, data: Intent) {
            val i = Intent(context, RecordingService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
            ContextCompat.startForegroundService(context, i)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, RecordingService::class.java).setAction(ACTION_STOP))
        }
    }
}
