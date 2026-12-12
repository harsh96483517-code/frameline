package com.example.frameline.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.frameline.FramelineApp
import com.example.frameline.R
import com.example.frameline.data.AppSettings
import com.example.frameline.data.RecordingEntity
import com.example.frameline.data.SoundMode
import com.example.frameline.data.VideoQuality
import com.example.frameline.recorder.RecorderState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = (application as FramelineApp).settings

    val settings: StateFlow<AppSettings> =
        repo.flow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), repo.current())

    fun setSoundMode(v: SoundMode) = repo.setSoundMode(v)
    fun setQuality(v: VideoQuality) = repo.setQuality(v)
    fun setShowTouches(v: Boolean) = repo.setShowTouches(v)
    fun setCountdown(v: Boolean) = repo.setCountdown(v)
}

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = (application as FramelineApp).repository

    val recordings: StateFlow<List<RecordingEntity>> =
        repo.recordings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun delete(id: Long) {
        viewModelScope.launch {
            if (repo.delete(id)) RecorderState.message(R.string.deleted)
        }
    }
}
