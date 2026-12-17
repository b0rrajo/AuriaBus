package gal.auriabus.core.schedule

import gal.auriabus.core.LatLon

/** [timepoint]: la hora es oficial (cabecera de línea), no estimada. */
data class StopTimeRow(val tripId: String, val arrival: Int, val timepoint: Boolean, val serviceId: String, val lineName: String, val lineColor: String?, val headsign: String)
data class TripRow(val tripId: String, val serviceId: String, val lineName: String, val lineColor: String?, val headsign: String, val directionId: Int, val shapeId: String?)
data class TripStop(val stopId: String, val arrival: Int, val departure: Int, val lat: Double?, val lon: Double?)

/** Lo que el motor de horario necesita de la base de datos. Horas en segundos del día de servicio. */
interface ScheduleStore {
    /** Pasos por la parada con llegada en [fromSec, toSec], de cualquier servicio. */
    suspend fun stopTimesAt(stopId: String, fromSec: Int, toSec: Int): List<StopTimeRow>
    /** Viajes cuyo intervalo [primera salida, última llegada] contiene [sec]. */
    suspend fun tripsRunning(sec: Int, lineName: String?): List<TripRow>
    /** Paradas del viaje en orden, solo las que tienen hora. */
    suspend fun stopTimesOf(tripId: String): List<TripStop>
    suspend fun shape(shapeId: String): List<LatLon>
    suspend fun calendar(): ServiceCalendar
}
