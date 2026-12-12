package com.example.frameline.ui

import android.content.Intent
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frameline.R
import com.example.frameline.recorder.RecorderState
import com.example.frameline.recorder.RecorderUiState
import com.example.frameline.recorder.RecordingService
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(vm: SettingsViewModel = viewModel()) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val state by RecorderState.state.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (val s = state) {
                    RecorderUiState.Idle -> {
                        Text(stringResource(R.string.home_idle_title), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.home_idle_body), style = MaterialTheme.typography.bodyMedium)
                    }
                    is RecorderUiState.Countdown ->
                        Text(stringResource(R.string.home_countdown, s.secondsLeft), style = MaterialTheme.typography.headlineMedium)
                    is RecorderUiState.Recording -> {
                        Text(stringResource(R.string.home_recording), style = MaterialTheme.typography.titleMedium)
                        ElapsedText(s.startedAtElapsed)
                    }
                    RecorderUiState.Saving -> {
                        Text(stringResource(R.string.home_saving), style = MaterialTheme.typography.titleMedium)
                        CircularProgressIndicator()
                    }
                }
            }
        }

        when (state) {
            RecorderUiState.Idle -> Button(
                onClick = { context.startActivity(Intent(context, CaptureRequestActivity::class.java)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.action_start)) }

            is RecorderUiState.Countdown, is RecorderUiState.Recording -> Button(
                onClick = { RecordingService.stop(context) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(stringResource(R.string.action_stop)) }

            RecorderUiState.Saving -> Unit
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.setting_sound), style = MaterialTheme.typography.titleMedium)
                SoundModeSelector(settings.soundMode, enabled = state is RecorderUiState.Idle, onSelect = vm::setSoundMode)
                SwitchRow(
                    title = stringResource(R.string.setting_countdown),
                    description = null,
                    checked = settings.countdown,
                    enabled = state is RecorderUiState.Idle,
                    onChange = vm::setCountdown,
                )
            }
        }
    }
}

@Composable
private fun ElapsedText(startedAtElapsed: Long) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(startedAtElapsed) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    Text(formatDuration((now - startedAtElapsed).coerceAtLeast(0)), style = MaterialTheme.typography.displayMedium)
}
