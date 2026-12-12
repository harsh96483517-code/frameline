package com.example.frameline.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf

class MainActivity : ComponentActivity() {
    private val openRecordingId = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openRecordingId.value = extractId(intent)
        setContent { FramelineTheme { FramelineRoot(openRecordingId) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractId(intent)?.let { openRecordingId.value = it }
    }

    private fun extractId(intent: Intent?): Long? =
        intent?.getLongExtra(EXTRA_OPEN_RECORDING_ID, -1L)?.takeIf { it >= 0 }

    companion object {
        const val EXTRA_OPEN_RECORDING_ID = "open_recording_id"
    }
}
