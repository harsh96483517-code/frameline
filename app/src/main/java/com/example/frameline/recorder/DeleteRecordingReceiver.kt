package com.example.frameline.recorder

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.frameline.FramelineApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Handles the "Delete" action of the finished-recording notification. */
class DeleteRecordingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        if (id < 0) return
        val app = context.applicationContext as FramelineApp
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.repository.delete(id)
            } finally {
                context.getSystemService(NotificationManager::class.java).cancel(RecordingService.RESULT_NOTIF_ID)
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_ID = "recording_id"
    }
}
