package gal.auriabus.app.ui.map

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import gal.auriabus.app.AppContainer
import gal.auriabus.app.R
import gal.auriabus.app.data.LinePattern
import gal.auriabus.app.data.db.StopEntity
import gal.auriabus.app.ui.components.BrandTitle
import gal.auriabus.app.ui.components.appViewModel
import gal.auriabus.app.ui.components.brandTopBarColors
import gal.auriabus.app.ui.components.SourceTag
import gal.auriabus.app.ui.stop.DATE_FORMAT
import gal.auriabus.core.DataSource
import gal.auriabus.core.LatLon
import gal.auriabus.core.Vehicle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

/** Centro de Ourense (Praza Maior). */
private const val OURENSE_LAT = 42.3358
private const val OURENSE_LON = -7.8639
private const val START_ZOOM = 14.5
/** Por debajo de este zoom no se pintan paradas (serían cientos de puntos amontonados). */
private const val STOPS_MIN_ZOOM = 13.5
private const val MAX_STOP_MARKERS = 300

data class Camera(val lat: Double, val lon: Double, val zoom: Double)

/** Trazado de una línea listo para pintar en el mapa. */
data class MapRoute(val colorHex: String?, val points: List<LatLon>)

class MapViewModel(private val c: AppContainer) : ViewModel() {
    val lines = c.lines.lines.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val stops = c.lines.stops.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Línea filtrada; null = todas. */
    val selectedLine = MutableStateFlow<String?>(null)

    val vehicles: StateFlow<List<Vehicle>> = combine(c.refresh, selectedLine) { _, line -> c.transit.vehicles(line, Instant.now()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Recorridos (uno por sentido) de la línea filtrada. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val patterns: StateFlow<List<LinePattern>> = selectedLine
        .mapLatest { line -> if (line == null) emptyList() else c.lines.directions(line).map { c.lines.pattern(line, it.id) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Trazados a pintar: el de la línea filtrada, o el de todas si no hay filtro, cada una con su color. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val routes: StateFlow<List<MapRoute>> = combine(c.lines.lines, selectedLine) { all, sel -> all to sel }
        .mapLatest { (all, sel) ->
            val wanted = if (sel == null) all else all.filter { it.name == sel }
            wanted.flatMap { line ->
                c.lines.directions(line.name).map { d -> MapRoute(line.color, c.lines.pattern(line.name, d.id).shape) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Fecha en que caducó el calendario importado; null si sigue vigente. */
    val expiredSince = c.refresh.map { c.engine.expiredSince(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Se guarda al salir de la pestaña para volver al mismo sitio. */
    var camera = Camera(OURENSE_LAT, OURENSE_LON, START_ZOOM)
}

@OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun MapScreen(onOpenStop: (String) -> Unit, onOpenData: () -> Unit) {
    val vm = appViewModel { MapViewModel(it) }
    val lines by vm.lines.collectAsStateWithLifecycle()
    val stops by vm.stops.collectAsStateWithLifecycle()
    val vehicles by vm.vehicles.collectAsStateWithLifecycle()
    val selectedLine by vm.selectedLine.collectAsStateWithLifecycle()
    val patterns by vm.patterns.collectAsStateWithLifecycle()
    val routes by vm.routes.collectAsStateWithLifecycle()
    val expiredSince by vm.expiredSince.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var selectedStop by remember { mutableStateOf<StopEntity?>(null) }
    var zoom by remember { mutableStateOf(vm.camera.zoom) }
    var bounds by remember { mutableStateOf<BoundingBox?>(null) }
    val moves = remember { MutableStateFlow(0) }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            // osmdroid pinta fuera de su rectángulo mientras se arrastra: recortarlo a sus bordes
            // para que no tape la barra superior ni los filtros.
            clipToOutline = true
            // Teselas al tamaño de la pantalla: sin esto los rótulos salen diminutos en móviles de alta densidad.
            isTilesScaledToDpi = true
            // El mapa no se repite ni deja irse lejos de Ourense: fuera de aquí no hay nada que ver.
            setHorizontalMapRepetitionEnabled(false)
            setVerticalMapRepetitionEnabled(false)
            setScrollableAreaLimitDouble(BoundingBox(42.47, -7.65, 42.20, -8.08))
            setMinZoomLevel(12.0)
            setMaxZoomLevel(19.0)
            // Mientras se arrastra el mapa, que ningún contenedor de la pantalla le quite el gesto.
            setOnTouchListener { v, _ -> v.parent?.requestDisallowInterceptTouchEvent(true); false }
            controller.setZoom(vm.camera.zoom)
            controller.setCenter(GeoPoint(vm.camera.lat, vm.camera.lon))
            addMapListener(object : MapListener {
                override fun onScroll(event: ScrollEvent?): Boolean { moves.value++; return false }
                override fun onZoom(event: ZoomEvent?): Boolean { moves.value++; return false }
            })
        }
    }
    val layers = remember { MapLayers(mapView) }
    val myLocation = remember { MyLocationNewOverlay(GpsMyLocationProvider(context), mapView) }

    fun showMyLocation() {
        if (myLocation !in mapView.overlays) mapView.overlays.add(myLocation)
        myLocation.enableMyLocation()
        myLocation.runOnFirstFix {
            mapView.post {
                myLocation.myLocation?.let { here ->
                    mapView.controller.setZoom(16.5)
                    mapView.controller.animateTo(here)
                }
            }
        }
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) showMyLocation()
    }

    // El mapa necesita saber cuándo la pantalla está activa; al salir se guarda la cámara.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            vm.camera = Camera(mapView.mapCenter.latitude, mapView.mapCenter.longitude, mapView.zoomLevelDouble)
            myLocation.disableMyLocation()
            mapView.onDetach()
        }
    }

    // Tras mover o hacer zoom, esperar a que el mapa se pare antes de recalcular qué paradas se ven.
    LaunchedEffect(Unit) {
        moves.debounce(350).collect {
            zoom = mapView.zoomLevelDouble
            bounds = mapView.boundingBox
        }
    }

    val lineStops = remember(patterns) { patterns.flatMap { it.stops }.distinctBy { it.id } }
    val visibleStops = remember(stops, lineStops, selectedLine, zoom, bounds) {
        val box = bounds
        when {
            selectedLine != null -> lineStops
            zoom < STOPS_MIN_ZOOM || box == null -> emptyList()
            else -> stops.filter { s -> s.lat != null && s.lon != null && box.contains(s.lat, s.lon) }.take(MAX_STOP_MARKERS)
        }
    }
    // Cada capa se actualiza por separado: mover el mapa solo toca las paradas, nunca los buses ni el trazado.
    LaunchedEffect(routes, selectedLine) { layers.setRoutes(routes, bold = selectedLine != null) }
    LaunchedEffect(visibleStops, selectedStop) { layers.setStops(visibleStops, selectedStop?.id) { selectedStop = it } }
    LaunchedEffect(vehicles) { layers.setVehicles(vehicles) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            modifier = Modifier.zIndex(2f),
            title = { BrandTitle() },
            actions = {
                IconButton(onClick = onOpenData) { Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.data_settings)) }
            },
            colors = brandTopBarColors(),
        )
        Row(
            modifier = Modifier.zIndex(2f).fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = selectedLine == null, onClick = { vm.selectedLine.value = null }, label = { Text(stringResource(R.string.map_all_lines)) })
            lines.forEach { line ->
                FilterChip(
                    selected = selectedLine == line.name,
                    onClick = { vm.selectedLine.value = if (selectedLine == line.name) null else line.name },
                    label = { Text(line.name) },
                )
            }
        }
        expiredSince?.let { date ->
            Text(
                stringResource(R.string.calendar_expired, date.format(DATE_FORMAT)),
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        if (stops.isNotEmpty() && stops.none { it.lat != null }) {
            Text(
                stringResource(R.string.map_no_positions),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        Box(Modifier.fillMaxSize().clipToBounds()) {
            AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize().clipToBounds())

            if (selectedLine == null && zoom < STOPS_MIN_ZOOM) {
                Text(
                    stringResource(R.string.map_zoom_hint),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }

            Column(Modifier.align(Alignment.BottomStart).padding(6.dp)) {
                // Los buses del mapa son una estimación mientras no haya fuente en vivo: decirlo.
                if (vehicles.any { it.source == DataSource.ESTIMATED }) {
                    Text(
                        stringResource(R.string.map_schedule_positions),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                } else if (vehicles.isNotEmpty()) {
                    SourceTag(DataSource.LIVE, Modifier.padding(bottom = 4.dp))
                }
                Text(
                    stringResource(R.string.map_attribution),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF0F2227),
                    modifier = Modifier.background(Color.White.copy(alpha = 0.8f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }

            Column(Modifier.align(Alignment.BottomEnd).padding(12.dp), horizontalAlignment = Alignment.End) {
                SmallFloatingActionButton(
                    onClick = { locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                ) {
                    Icon(Icons.Filled.MyLocation, contentDescription = stringResource(R.string.map_my_location))
                }
                selectedStop?.let { stop ->
                    Card(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        Row(Modifier.padding(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stop.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                stop.code?.let { Text(stringResource(R.string.stop_code, it), style = MaterialTheme.typography.bodySmall) }
                            }
                            Button(onClick = { onOpenStop(stop.id) }) { Text(stringResource(R.string.map_see_arrivals)) }
                            IconButton(onClick = { selectedStop = null }) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close)) }
                        }
                    }
                }
            }
        }
    }
}
