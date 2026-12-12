package com.example.frameline.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.frameline.FramelineApp
import com.example.frameline.R
import com.example.frameline.data.SoundMode
import com.example.frameline.recorder.RecorderState
import com.example.frameline.recorder.RecorderUiState
import com.example.frameline.recorder.RecordingService

/**
 * Invisible activity that runs the permission chain (notifications -> microphone -> screen capture)
 * and then hands the capture grant to [RecordingService]. Used by both the app and the QS tile.
 */
class CaptureRequestActivity : ComponentActivity() {

    private val projectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == RESULT_OK && data != null) {
                RecordingService.start(this, result.resultCode, data)
            } else {
                RecorderState.message(R.string.err_capture_denied)
            }
            finish()
        }
    private val micLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { requestProjection() }
    private val notifLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { askMicIfNeeded() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = (application as FramelineApp).settings
        if (!settings.current().disclaimerAccepted) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }
        if (RecorderState.state.value !is RecorderUiState.Idle) {
            finish()
            return
        }
        if (savedInstanceState != null) return // permission chain already running before a config change/process restore
        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            askMicIfNeeded()
        }
    }

    private fun askMicIfNeeded() {
        val mode = (application as FramelineApp).settings.current().soundMode
        if (mode == SoundMode.SYSTEM_AND_MIC && !granted(Manifest.permission.RECORD_AUDIO)) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            requestProjection()
        }
    }

    private fun requestProjection() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        projectionLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}
