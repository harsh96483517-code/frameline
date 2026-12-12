package com.example.frameline.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.frameline.R
import com.example.frameline.data.VideoQuality

@Composable
fun SettingsScreen(vm: SettingsViewModel = viewModel()) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    var canWrite by remember { mutableStateOf(Settings.System.canWrite(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { canWrite = Settings.System.canWrite(context) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.setting_sound), style = MaterialTheme.typography.titleMedium)
                SoundModeSelector(settings.soundMode, enabled = true, onSelect = vm::setSoundMode)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.setting_quality), style = MaterialTheme.typography.titleMedium)
                RadioRow(stringResource(R.string.quality_high), settings.quality == VideoQuality.HIGH) { vm.setQuality(VideoQuality.HIGH) }
                RadioRow(stringResource(R.string.quality_medium), settings.quality == VideoQuality.MEDIUM) { vm.setQuality(VideoQuality.MEDIUM) }
                RadioRow(stringResource(R.string.quality_low), settings.quality == VideoQuality.LOW) { vm.setQuality(VideoQuality.LOW) }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                SwitchRow(
                    title = stringResource(R.string.setting_touches),
                    description = stringResource(R.string.setting_touches_desc),
                    checked = settings.showTouches,
                    onChange = vm::setShowTouches,
                )
                if (settings.showTouches && !canWrite) {
                    OutlinedButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName))
                        )
                    }) { Text(stringResource(R.string.setting_touches_grant)) }
                }
                SwitchRow(
                    title = stringResource(R.string.setting_countdown),
                    description = stringResource(R.string.setting_countdown_desc),
                    checked = settings.countdown,
                    onChange = vm::setCountdown,
                )
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.about_body), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
