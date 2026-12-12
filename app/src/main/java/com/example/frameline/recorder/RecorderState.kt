package com.example.frameline.recorder

import androidx.annotation.StringRes
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface RecorderUiState {
    data object Idle : RecorderUiState
    data class Countdown(val secondsLeft: Int) : RecorderUiState
    /** [startedAtElapsed] is SystemClock.elapsedRealtime() at the first frame. */
    data class Recording(val startedAtElapsed: Long) : RecorderUiState
    data object Saving : RecorderUiState
}

/** Process-wide state shared by the service, the tile and the UI (all run in one process). */
object RecorderState {
    private val _state = MutableStateFlow<RecorderUiState>(RecorderUiState.Idle)
    val state: StateFlow<RecorderUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val messages: SharedFlow<Int> = _messages.asSharedFlow()

    fun set(newState: RecorderUiState) { _state.value = newState }
    fun message(@StringRes res: Int) { _messages.tryEmit(res) }
}
