package gal.auriabus.app.ui.lines

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import gal.auriabus.app.AppContainer
import gal.auriabus.app.R
import gal.auriabus.app.data.Direction
import gal.auriabus.app.data.LinePattern
import gal.auriabus.app.data.db.StopEntity
import gal.auriabus.app.ui.components.LineBadge
import gal.auriabus.app.ui.components.SourceTag
import gal.auriabus.app.ui.components.appViewModel
import gal.auriabus.app.ui.components.brandTopBarColors
import gal.auriabus.app.ui.components.lineColor
import gal.auriabus.app.ui.theme.BrandAmber
import gal.auriabus.core.Vehicle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

class LineDetailViewModel(private val line: String, private val c: AppContainer) : ViewModel() {
    /** null mientras carga. */
    val directions: StateFlow<List<Direction>?> =
        flow<List<Direction>?> { emit(c.lines.directions(line)) }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val selected = MutableStateFlow(0)

    /** Recorrido del sentido elegido; null mientras carga. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pattern: StateFlow<LinePattern?> = combine(directions, selected) { dirs, i -> dirs to i }
        .mapLatest { (dirs, i) ->
            when {
                dirs == null -> null
                else -> dirs.getOrNull(i)?.let { c.lines.pattern(line, it.id) } ?: LinePattern(0, emptyList(), emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val vehicles: StateFlow<List<Vehicle>> = c.refresh.map { now -> c.transit.vehicles(line, now) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val colorHex: StateFlow<String?> = c.lines.lines.map { all -> all.firstOrNull { it.name == line }?.color }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LineDetailScreen(lineName: String, onBack: () -> Unit, onOpenStop: (String) -> Unit) {
    val vm = appViewModel(key = "line-$lineName") { LineDetailViewModel(lineName, it) }
    val directions by vm.directions.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val pattern by vm.pattern.collectAsStateWithLifecycle()
    val vehicles by vm.vehicles.collectAsStateWithLifecycle()
    val colorHex by vm.colorHex.collectAsStateWithLifecycle()
    val color = lineColor(colorHex)

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LineBadge(lineName, colorHex)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.line_n, lineName), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
            },
            colors = brandTopBarColors(),
        )

        val dirs = directions.orEmpty()
        if (dirs.size > 1) {
            TabRow(selectedTabIndex = selected.coerceIn(0, dirs.lastIndex)) {
                dirs.forEachIndexed { i, dir ->
                    Tab(
                        selected = i == selected,
                        onClick = { vm.selected.value = i },
                        text = {
                            Text(dir.headsign.ifBlank { stringResource(R.string.direction_n, i + 1) }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                    )
                }
            }
        } else if (dirs.size == 1 && dirs[0].headsign.isNotBlank()) {
            Text(
                text = dirs[0].headsign,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }

        val p = pattern
        when {
            p == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            p.stops.isEmpty() -> Text(stringResource(R.string.line_no_stops), modifier = Modifier.padding(24.dp))
            else -> {
                val here = vehicles.filter { it.directionId == p.directionId }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
                    itemsIndexed(p.stops) { i, stop ->
                        // Buses que vienen hacia esta parada se dibujan en el tramo de encima.
                        here.filter { it.nextStopId == stop.id && it.progress > 0f }.forEach { BusOnTheWayRow(it, color) }
                        StopRow(
                            stop = stop,
                            color = color,
                            first = i == 0,
                            last = i == p.stops.lastIndex,
                            busHere = here.firstOrNull { it.prevStopId == stop.id && it.progress == 0f },
                            onClick = { onOpenStop(stop.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StopRow(stop: StopEntity, color: Color, first: Boolean, last: Boolean, busHere: Vehicle?, onClick: () -> Unit) {
    val dotFill = MaterialTheme.colorScheme.surface
    Row(
        modifier = Modifier.fillMaxWidth().height(60.dp).clickable(onClick = onClick).padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.width(56.dp).fillMaxHeight()) {
            val x = size.width / 2
            val stroke = 4.dp.toPx()
            if (!first) drawLine(color, Offset(x, 0f), Offset(x, size.height / 2), stroke)
            if (!last) drawLine(color, Offset(x, size.height / 2), Offset(x, size.height), stroke)
            drawCircle(color, 8.dp.toPx(), Offset(x, size.height / 2))
            drawCircle(dotFill, 4.5.dp.toPx(), Offset(x, size.height / 2))
        }
        Column(Modifier.weight(1f)) {
            Text(stop.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            stop.code?.let {
                Text(stringResource(R.string.stop_code, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (busHere != null) {
            BusDot(contentDescription = stringResource(R.string.bus_at_stop))
            Spacer(Modifier.width(8.dp))
            SourceTag(busHere.source)
        }
    }
}

@Composable
private fun BusOnTheWayRow(vehicle: Vehicle, color: Color) {
    Row(Modifier.fillMaxWidth().height(40.dp).padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(56.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 4.dp.toPx())
            }
            BusDot(contentDescription = null)
        }
        Text(stringResource(R.string.bus_on_the_way), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        SourceTag(vehicle.source)
    }
}

/** Bus en ámbar: el acento de la marca señala siempre "aquí hay un bus". */
@Composable
private fun BusDot(contentDescription: String?) {
    Box(Modifier.size(28.dp).background(BrandAmber, CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.DirectionsBus, contentDescription = contentDescription, tint = Color(0xFF2B1B00), modifier = Modifier.size(18.dp))
    }
}
