package gal.auriabus.app.ui.favorites

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import gal.auriabus.app.data.db.StopEntity
import gal.auriabus.app.ui.components.LineBadge
import gal.auriabus.app.ui.components.SourceTag
import gal.auriabus.app.ui.components.appViewModel
import gal.auriabus.app.ui.components.brandTopBarColors
import gal.auriabus.app.ui.stop.DATE_FORMAT
import gal.auriabus.app.ui.stop.rememberNow
import gal.auriabus.core.Arrival
import gal.auriabus.core.formatEta
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

data class FavoriteUi(val stop: StopEntity, val next: Arrival?)

/** [items] null = cargando. */
data class FavoritesUi(val items: List<FavoriteUi>? = null, val updatedAt: Instant = Instant.now(), val expiredSince: LocalDate? = null)

class FavoritesViewModel(c: AppContainer) : ViewModel() {
    val ui = combine(c.favorites.ids, c.refresh) { ids, now ->
        val stops = c.lines.stops(ids.toList()).sortedBy { it.name }
        FavoritesUi(stops.map { FavoriteUi(it, c.transit.arrivals(it.id, now).firstOrNull()) }, now, c.engine.expiredSince(now))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FavoritesUi())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(onOpenStop: (String) -> Unit) {
    val vm = appViewModel { FavoritesViewModel(it) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val now = rememberNow()
    val elapsed = Duration.between(ui.updatedAt, now).seconds.coerceAtLeast(0).toInt()

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.favorites_title)) }, colors = brandTopBarColors())
        val favs = ui.items
        ui.expiredSince?.let { date ->
            Text(stringResource(R.string.calendar_expired, date.format(DATE_FORMAT)), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }
        if (favs != null && favs.isEmpty()) {
            Text(stringResource(R.string.favorites_empty), modifier = Modifier.padding(24.dp))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(favs.orEmpty(), key = { it.stop.id }) { fav ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenStop(fav.stop.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(fav.stop.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val next = fav.next
                        if (next == null) {
                            Text(stringResource(R.string.no_buses_soon), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Text(next.headsign, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    fav.next?.let { next ->
                        Spacer(Modifier.width(12.dp))
                        LineBadge(next.lineName, next.lineColor)
                        Spacer(Modifier.width(12.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(formatEta((next.etaSeconds - elapsed).coerceAtLeast(0), now), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            SourceTag(next.source)
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}
