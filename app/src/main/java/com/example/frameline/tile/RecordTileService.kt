package com.example.frameline.tile

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.frameline.recorder.RecorderState
import com.example.frameline.recorder.RecorderUiState
import com.example.frameline.recorder.RecordingService
import com.example.frameline.ui.CaptureRequestActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Quick Settings tile: starts the permission flow when idle, stops the recording when active. */
class RecordTileService : TileService() {
    private var job: Job? = null

    override fun onStartListening() {
        job = CoroutineScope(Dispatchers.Main).launch {
            RecorderState.state.collect { render(it) }
        }
    }

    override fun onStopListening() {
        job?.cancel()
        job = null
    }

    override fun onClick() {
        if (RecorderState.state.value is RecorderUiState.Idle) {
            val intent = Intent(this, CaptureRequestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION") startActivityAndCollapse(intent)
            }
        } else {
            RecordingService.stop(this)
        }
    }

    private fun render(state: RecorderUiState) {
        val tile = qsTile ?: return
        tile.state = if (state is RecorderUiState.Idle) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.updateTile()
    }
}
