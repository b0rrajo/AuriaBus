package gal.auriabus.app.ui.stop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import gal.auriabus.app.AppContainer
import gal.auriabus.app.R
import gal.auriabus.app.ui.components.LineBadge
import gal.auriabus.app.ui.components.SourceTag
import gal.auriabus.app.ui.components.appViewModel
import gal.auriabus.app.ui.components.brandTopBarColors
import gal.auriabus.app.ui.theme.BrandAmber
import gal.auriabus.core.Arrival
import gal.auriabus.core.formatEta
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** [updatedAt] null = todavía no se ha calculado nada. */
data class StopUi(val arrivals: List<Arrival> = emptyList(), val updatedAt: Instant? = null, val expiredSince: LocalDate? = null)

class StopViewModel(private val stopId: String, private val c: AppContainer) : ViewModel() {
    val stop = flow { emit(c.lines.stop(stopId)) }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val lines = flow { emit(c.lines.linesAt(stopId)) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val ui = c.refresh.map { now -> StopUi(c.transit.arrivals(stopId, now), now, c.engine.expiredSince(now)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StopUi())

    val isFavorite = c.favorites.ids.map { stopId in it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun toggleFavorite() {
        viewModelScope.launch { c.favorites.toggle(stopId) }
    }
}

val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d/M/yyyy")

/** Reloj de pantalla que avanza cada segundo, para la cuenta atrás entre dos recálculos. */
@Composable
fun rememberNow(): Instant {
    val now by produceState(Instant.now()) {
        while (true) {
            value = Instant.now()
            delay(1_000)
        }
    }
    return now
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StopScreen(stopId: String, onBack: () -> Unit) {
    val vm = appViewModel(key = "stop-$stopId") { StopViewModel(stopId, it) }
    val stop by vm.stop.collectAsStateWithLifecycle()
    val lines by vm.lines.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val favorite by vm.isFavorite.collectAsStateWithLifecycle()
    val now = rememberNow()
    val elapsed = ui.updatedAt?.let { Duration.between(it, now).seconds.coerceAtLeast(0).toInt() } ?: 0

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(stop?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    stop?.code?.let { Text(stringResource(R.string.stop_code, it), style = MaterialTheme.typography.bodySmall) }
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
            },
            actions = {
                IconButton(onClick = vm::toggleFavorite) {
                    if (favorite) Icon(Icons.Filled.Star, contentDescription = stringResource(R.string.remove_favorite), tint = BrandAmber)
                    else Icon(Icons.Outlined.StarBorder, contentDescription = stringResource(R.string.add_favorite))
                }
            },
            colors = brandTopBarColors(),
        )

        LazyColumn(Modifier.fillMaxSize(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
            if (lines.isNotEmpty()) item {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    lines.forEach { LineBadge(it.name, it.color) }
                }
            }
            ui.expiredSince?.let { date ->
                item {
                    Text(
                        stringResource(R.string.calendar_expired, date.format(DATE_FORMAT)),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            if (ui.updatedAt != null && ui.arrivals.isEmpty() && ui.expiredSince == null) item {
                Text(stringResource(R.string.no_arrivals), modifier = Modifier.padding(16.dp))
            }
            items(ui.arrivals) { arrival ->
                ArrivalRow(arrival, remaining = arrival.etaSeconds - elapsed, now = now)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (ui.updatedAt != null) item {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.updated_ago, elapsed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.padding(top = 4.dp))
                    Text(stringResource(R.string.schedule_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun ArrivalRow(arrival: Arrival, remaining: Int, now: Instant, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        LineBadge(arrival.lineName, arrival.lineColor, Modifier.width(56.dp))
        Spacer(Modifier.width(16.dp))
        Text(arrival.headsign, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(formatEta(remaining.coerceAtLeast(0), now), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            SourceTag(arrival.source)
        }
    }
}
