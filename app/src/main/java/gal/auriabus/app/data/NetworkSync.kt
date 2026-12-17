package gal.auriabus.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import gal.auriabus.app.data.db.AppDatabase
import gal.auriabus.app.data.db.CalendarDateEntity
import gal.auriabus.app.data.db.CalendarEntity
import gal.auriabus.app.data.db.ImportDao
import gal.auriabus.app.data.db.OsmStopEntity
import gal.auriabus.app.data.db.RouteEntity
import gal.auriabus.app.data.db.StopEntity
import gal.auriabus.app.data.db.StopTimeEntity
import gal.auriabus.app.data.db.TripEntity
import gal.auriabus.core.avanza.AvanzaApi
import gal.auriabus.core.avanza.AvanzaException
import gal.auriabus.core.avanza.AvanzaLine
import gal.auriabus.core.avanza.buildNetwork
import gal.auriabus.core.model.NetCalendar
import gal.auriabus.core.model.NetCalendarDate
import gal.auriabus.core.model.NetRoute
import gal.auriabus.core.model.NetShapePoint
import gal.auriabus.core.model.NetStop
import gal.auriabus.core.model.NetStopTime
import gal.auriabus.core.model.NetTrip
import gal.auriabus.core.model.NetworkSink
import gal.auriabus.core.model.NetworkSummary
import gal.auriabus.core.osm.OsmStop
import gal.auriabus.core.osm.Overpass
import gal.auriabus.core.osm.StopLocator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Callable

sealed interface SyncState {
    data object Idle : SyncState
    /** [done] de [total] líneas descargadas; total 0 = todavía pidiendo la lista. */
    data class Running(val done: Int, val total: Int) : SyncState
    data class Done(val summary: NetworkSummary) : SyncState
    /** [network] true = fallo de conexión; false = Avanza respondió algo que la app no entiende. */
    data class Failed(val network: Boolean) : SyncState
}

private const val BATCH = 2000
private const val HOUR = 3_600_000L
/** Los datos de Avanza se vuelven a descargar si tienen más de medio día. */
private const val AVANZA_MAX_AGE = 12 * HOUR
/** Las paradas de OpenStreetMap cambian poco: se refrescan una vez al mes. */
private const val OSM_MAX_AGE = 30 * 24 * HOUR
private val LAST_SYNC = longPreferencesKey("last_sync_millis")
private val LAST_OSM = longPreferencesKey("last_osm_millis")
private val OVERPASS_SERVERS = listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter")

/**
 * Descarga la red (líneas, paradas, horarios) de la web de Avanza y la posición de las paradas
 * de OpenStreetMap, y lo guarda todo en la base de datos en una sola transacción: si algo
 * falla, los datos anteriores se quedan como estaban.
 */
class NetworkSync(
    private val context: Context,
    private val db: AppDatabase,
    private val onSynced: () -> Unit,
) {
    private val _state = MutableStateFlow<SyncState>(SyncState.Idle)
    val state: StateFlow<SyncState> = _state
    private val mutex = Mutex()

    /** Momento (milisegundos de época) de la última sincronización correcta; null si no ha habido ninguna. */
    val lastSync: Flow<Long?> = context.appDataStore.data.map { it[LAST_SYNC] }

    /** Sincroniza si no hay datos o si son viejos. */
    suspend fun syncIfStale(hasData: Boolean) {
        val last = lastSync.first()
        if (!hasData || last == null || System.currentTimeMillis() - last > AVANZA_MAX_AGE) sync()
    }

    suspend fun sync() = mutex.withLock {
        _state.value = SyncState.Running(0, 0)
        _state.value = withContext(Dispatchers.IO) {
            try {
                val refs = AvanzaApi.parseExplotacion(httpGet(AvanzaApi.explotacionUrl()))
                if (refs.isEmpty()) throw AvanzaException("lista de líneas vacía")
                val lines = ArrayList<AvanzaLine>(refs.size)
                for (ref in refs) {
                    _state.value = SyncState.Running(lines.size, refs.size)
                    lines += AvanzaApi.parseLinea(httpGet(AvanzaApi.lineaUrl(ref.slug)))
                }
                _state.value = SyncState.Running(refs.size, refs.size)
                val locator = StopLocator(osmStops())
                val today = LocalDate.now(ZoneId.of("Europe/Madrid"))
                val summary = db.runInTransaction(Callable { replaceNetwork(lines, locator, today) })
                if (summary.trips == 0) throw AvanzaException("sin horarios")
                context.appDataStore.edit { it[LAST_SYNC] = System.currentTimeMillis() }
                onSynced()
                SyncState.Done(summary)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                SyncState.Failed(network = true)
            } catch (e: Exception) {
                SyncState.Failed(network = false)
            }
        }
    }

    /** Paradas de OpenStreetMap: de la copia local si es reciente; si no, de la red (y si falla, la copia que haya). */
    private suspend fun osmStops(): List<OsmStop> {
        val dao = db.importDao()
        val cached = dao.osmStops().map { OsmStop(it.names.split('\n'), it.lat, it.lon) }
        val last = context.appDataStore.data.first()[LAST_OSM]
        if (cached.isNotEmpty() && last != null && System.currentTimeMillis() - last < OSM_MAX_AGE) return cached
        for (server in OVERPASS_SERVERS) {
            val fresh = try { Overpass.parse(httpGet(Overpass.url(server))) } catch (e: CancellationException) { throw e } catch (e: Exception) { continue }
            if (fresh.isEmpty()) continue
            db.runInTransaction(Runnable {
                dao.clearOsmStops()
                fresh.chunked(BATCH).forEach { part -> dao.insertOsmStops(part.map { OsmStopEntity(names = it.names.joinToString("\n"), lat = it.lat, lon = it.lon) }) }
            })
            context.appDataStore.edit { it[LAST_OSM] = System.currentTimeMillis() }
            return fresh
        }
        return cached
    }

    private fun replaceNetwork(lines: List<AvanzaLine>, locator: StopLocator, today: LocalDate): NetworkSummary {
        val dao = db.importDao()
        dao.clearRoutes(); dao.clearTrips(); dao.clearStops(); dao.clearStopTimes()
        dao.clearShapes(); dao.clearCalendar(); dao.clearCalendarDates()
        val sink = RoomSink(dao)
        val summary = buildNetwork(lines, locator::locate, today, sink)
        sink.finish()
        dao.computeTripSpans()
        // Si la descarga salió vacía, deshacer para no borrar los datos buenos que hubiera.
        if (summary.trips == 0) throw AvanzaException("sin horarios")
        return summary
    }

    private fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 40_000
            c.setRequestProperty("User-Agent", "AuriaBus/0.2 (Android; gal.auriabus.app)")
            c.setRequestProperty("Accept", "application/json")
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** Acumula filas y las inserta por lotes. */
    private class Batch<T>(private val insert: (List<T>) -> Unit) {
        private var buffer = ArrayList<T>(BATCH)
        fun add(item: T) {
            buffer.add(item)
            if (buffer.size >= BATCH) flush()
        }
        fun flush() {
            if (buffer.isNotEmpty()) {
                insert(buffer)
                buffer = ArrayList(BATCH)
            }
        }
    }

    private class RoomSink(dao: ImportDao) : NetworkSink {
        private val routes = Batch(dao::insertRoutes)
        private val trips = Batch(dao::insertTrips)
        private val stops = Batch(dao::insertStops)
        private val stopTimes = Batch(dao::insertStopTimes)
        private val calendars = Batch(dao::insertCalendars)
        private val calendarDates = Batch(dao::insertCalendarDates)

        override fun route(r: NetRoute) = routes.add(RouteEntity(r.id, r.shortName, r.longName, r.color, r.textColor))
        override fun trip(t: NetTrip) = trips.add(TripEntity(t.id, t.routeId, t.serviceId, t.headsign, t.directionId, t.shapeId))
        override fun stop(s: NetStop) = stops.add(StopEntity(s.id, s.code, s.name, s.lat, s.lon, s.approximate))
        override fun stopTime(st: NetStopTime) = stopTimes.add(StopTimeEntity(st.tripId, st.sequence, st.stopId, st.arrival, st.departure))
        override fun shapePoint(p: NetShapePoint) {}
        override fun calendar(c: NetCalendar) {
            var mask = 0
            c.days.forEachIndexed { i, on -> if (on) mask = mask or (1 shl i) }
            calendars.add(CalendarEntity(c.serviceId, mask, c.start.toEpochDay(), c.end.toEpochDay()))
        }
        override fun calendarDate(d: NetCalendarDate) = calendarDates.add(CalendarDateEntity(d.serviceId, d.date.toEpochDay(), d.added))

        fun finish() {
            routes.flush(); trips.flush(); stops.flush(); stopTimes.flush(); calendars.flush(); calendarDates.flush()
        }
    }
}
