package com.example.frameline

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.example.frameline.data.AppDatabase
import com.example.frameline.data.RecordingRepository
import com.example.frameline.data.SettingsRepository

class FramelineApp : Application() {
    val settings by lazy { SettingsRepository(this) }
    val repository by lazy { RecordingRepository(this, AppDatabase.get(this).recordingDao()) }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_RECORDING, getString(R.string.channel_recording), NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_RESULTS, getString(R.string.channel_results), NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    companion object {
        const val CHANNEL_RECORDING = "recording"
        const val CHANNEL_RESULTS = "results"
    }
}
