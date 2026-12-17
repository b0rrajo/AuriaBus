package gal.auriabus.core.schedule

import gal.auriabus.core.Arrival
import gal.auriabus.core.DataSource
import gal.auriabus.core.LatLon
import gal.auriabus.core.Vehicle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val DAY = 86_400

/** Calcula llegadas y posiciones de buses a partir del horario importado. */
class ScheduleEngine(
    private val store: ScheduleStore,
    private val zone: ZoneId = ZoneId.of("Europe/Madrid"),
) {
    private class TripGeometry(val stops: List<TripStop>, val path: ShapePath?, val stopAlong: DoubleArray?)

    private val geometry = HashMap<String, TripGeometry>()
    private val shapes = HashMap<String, ShapePath>()
    @Volatile private var calendar: ServiceCalendar? = null

    /** Olvida lo cacheado; llamar tras importar datos nuevos. */
    @Synchronized
    fun invalidate() {
        geometry.clear(); shapes.clear(); calendar = null
    }

    private suspend fun calendar(): ServiceCalendar =
        calendar ?: store.calendar().also { calendar = it }

    /**
     * Días de servicio que pueden tener buses a esta hora: ayer (viajes de madrugada, horas
     * de 24:00 en adelante), hoy y mañana (para el horizonte que cruza la medianoche).
     */
    private fun serviceDays(now: Instant): List<Pair<LocalDate, Int>> {
        val local = now.atZone(zone)
        val sec = local.toLocalTime().toSecondOfDay()
        val today = local.toLocalDate()
        return listOf(today.minusDays(1) to sec + DAY, today to sec, today.plusDays(1) to sec - DAY)
    }

    suspend fun arrivals(stopId: String, now: Instant, horizonSec: Int = 5400, limit: Int = 12): List<Arrival> {
        val cal = calendar()
        val out = ArrayList<Arrival>()
        for ((date, t) in serviceDays(now)) {
            if (t + horizonSec < 0) continue
            val active = cal.activeOn(date)
            if (active.isEmpty()) continue
            for (row in store.stopTimesAt(stopId, maxOf(t, 0), t + horizonSec)) {
                if (row.serviceId !in active) continue
                out.add(Arrival(row.lineName, row.lineColor, row.headsign, row.tripId, row.arrival - t, if (row.timepoint) DataSource.SCHEDULE else DataSource.ESTIMATED))
            }
        }
        return out.sortedBy { it.etaSeconds }.take(limit)
    }

    suspend fun vehicles(lineName: String?, now: Instant): List<Vehicle> {
        val cal = calendar()
        val out = ArrayList<Vehicle>()
        for ((date, t) in serviceDays(now)) {
            if (t < 0) continue
            val active = cal.activeOn(date)
            if (active.isEmpty()) continue
            for (trip in store.tripsRunning(t, lineName)) {
                if (trip.serviceId !in active) continue
                locate(trip, t)?.let { out.add(it) }
            }
        }
        return out
    }

    /** Fecha en que terminó el calendario importado, si ya ha pasado; null si sigue vigente. */
    suspend fun expiredSince(now: Instant): LocalDate? {
        val last = calendar().lastDate ?: return null
        return if (now.atZone(zone).toLocalDate().isAfter(last)) last else null
    }

    /** Último día cubierto por el calendario importado; null si no hay calendario. */
    suspend fun calendarEnd(): LocalDate? = calendar().lastDate

    private suspend fun geometryOf(trip: TripRow): TripGeometry {
        synchronized(this) { geometry[trip.tripId] }?.let { return it }
        val stops = store.stopTimesOf(trip.tripId)
        val path = trip.shapeId?.let { id ->
            synchronized(this) { shapes[id] } ?: ShapePath(store.shape(id)).also { synchronized(this) { shapes[id] = it } }
        }?.takeIf { it.usable }
        val points = stops.map { s -> if (s.lat != null && s.lon != null) LatLon(s.lat, s.lon) else null }
        val along = path?.takeIf { points.all { it != null } }?.let { p ->
            var prev = 0.0
            DoubleArray(stops.size) { i -> p.project(points[i]!!, prev).also { prev = it } }
        }
        return TripGeometry(stops, path, along).also {
            synchronized(this) {
                if (geometry.size > 600) geometry.clear()
                geometry[trip.tripId] = it
            }
        }
    }

    private suspend fun locate(trip: TripRow, t: Int): Vehicle? {
        val g = geometryOf(trip)
        val stops = g.stops
        if (stops.isEmpty()) return null
        if (stops.size == 1) return vehicle(trip, point(stops[0]), null, null, stops[0].stopId, 0f)

        // Tramo i → i+1 en el que está el bus, y fracción recorrida.
        var i = stops.size - 2
        var frac = 1.0
        for (k in 0 until stops.size - 1) {
            val a = stops[k]; val b = stops[k + 1]
            if (t < a.departure) { i = k; frac = 0.0; break }
            if (t < b.arrival) {
                i = k
                frac = (t - a.departure).toDouble() / (b.arrival - a.departure)
                break
            }
        }
        val a = stops[i]; val b = stops[i + 1]
        val pa = point(a); val pb = point(b)
        val along = g.stopAlong
        val (pos, brg) = when {
            g.path != null && along != null && along[i + 1] > along[i] -> g.path.pointAt(along[i] + frac * (along[i + 1] - along[i]))
            pa != null && pb != null -> LatLon(pa.lat + frac * (pb.lat - pa.lat), pa.lon + frac * (pb.lon - pa.lon)) to bearing(pa, pb)
            // Sin posición de alguna de las dos paradas el bus no se puede situar, pero sí se sabe entre cuáles va.
            else -> null to null
        }
        return vehicle(trip, pos, brg, a.stopId, b.stopId, frac.toFloat())
    }

    private fun point(s: TripStop): LatLon? = if (s.lat != null && s.lon != null) LatLon(s.lat, s.lon) else null

    private fun vehicle(trip: TripRow, pos: LatLon?, bearing: Float?, prev: String?, next: String?, progress: Float) =
        Vehicle(trip.tripId, trip.lineName, trip.lineColor, trip.headsign, trip.directionId, pos?.lat, pos?.lon, bearing, prev, next, progress, DataSource.ESTIMATED)
}
