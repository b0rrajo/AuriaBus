package gal.auriabus.app.ui.data

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import gal.auriabus.app.AppContainer
import gal.auriabus.app.R
import gal.auriabus.app.data.SyncState
import gal.auriabus.app.ui.components.appViewModel
import gal.auriabus.app.ui.components.brandTopBarColors
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class DataViewModel(private val c: AppContainer) : ViewModel() {
    val state = c.sync.state
    val lineCount = c.lines.lineCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val stopCount = c.lines.stopCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val locatedCount = c.lines.locatedStopCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val lastSync = c.sync.lastSync.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun syncNow() = c.syncNow()
}

private val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("d/M/yyyy HH:mm")

/** Estado de los datos descargados y botón para actualizarlos. [onBack] null = es la primera pantalla (aún no hay datos). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataScreen(onBack: (() -> Unit)?) {
    val vm = appViewModel { DataViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val lineCount by vm.lineCount.collectAsStateWithLifecycle()
    val stopCount by vm.stopCount.collectAsStateWithLifecycle()
    val locatedCount by vm.locatedCount.collectAsStateWithLifecycle()
    val lastSync by vm.lastSync.collectAsStateWithLifecycle()
    val running = state is SyncState.Running

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.data_title)) },
            navigationIcon = {
                if (onBack != null) IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            },
            colors = brandTopBarColors(),
        )
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painterResource(R.drawable.logo_auriabus),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier.size(168.dp).clip(RoundedCornerShape(28.dp)),
            )
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.data_intro), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(20.dp))

            when (val s = state) {
                SyncState.Idle -> {}
                is SyncState.Running -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text(if (s.total == 0) stringResource(R.string.data_downloading_list) else stringResource(R.string.data_downloading, s.done, s.total))
                }
                is SyncState.Done -> Text(
                    stringResource(R.string.data_done, s.summary.lines, s.summary.stops, s.summary.trips),
                    color = MaterialTheme.colorScheme.primary,
                )
                is SyncState.Failed -> Text(
                    stringResource(if (s.network) R.string.data_failed_network else R.string.data_failed_format),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = vm::syncNow, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.data_update_now))
            }
            Spacer(Modifier.height(16.dp))
            if (stopCount == 0) {
                Text(stringResource(R.string.data_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(stringResource(R.string.data_current, lineCount, stopCount, locatedCount), color = MaterialTheme.colorScheme.onSurfaceVariant)
                lastSync?.let { millis ->
                    val text = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DATE_TIME)
                    Text(stringResource(R.string.data_last_sync, text), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(24.dp))
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.data_sources_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.data_source_avanza))
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.data_source_osm))
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.data_source_estimate))
                }
            }
        }
    }
}
