package gal.auriabus.core.model

import java.time.LocalDate

// Modelo interno de la red (líneas, viajes, paradas, pasos y calendario), independiente de la fuente.

data class NetRoute(val id: String, val shortName: String, val longName: String, val color: String?, val textColor: String?)
data class NetTrip(val id: String, val routeId: String, val serviceId: String, val headsign: String, val directionId: Int, val shapeId: String?)
/** [lat]/[lon] null = no se conoce la posición. [approximate] = posición deducida de las paradas vecinas. */
data class NetStop(val id: String, val code: String?, val name: String, val lat: Double?, val lon: Double?, val approximate: Boolean = false)
/** Horas en segundos desde la medianoche del día de servicio (pueden pasar de 24 h). */
data class NetStopTime(val tripId: String, val stopId: String, val sequence: Int, val arrival: Int, val departure: Int)
data class NetShapePoint(val shapeId: String, val sequence: Int, val lat: Double, val lon: Double)

/** [days]: índice 0 = lunes … 6 = domingo. */
data class NetCalendar(val serviceId: String, val days: List<Boolean>, val start: LocalDate, val end: LocalDate)
data class NetCalendarDate(val serviceId: String, val date: LocalDate, val added: Boolean)

/** Recibe las filas de la red según se van generando. */
interface NetworkSink {
    fun route(r: NetRoute)
    fun trip(t: NetTrip)
    fun stop(s: NetStop)
    fun stopTime(st: NetStopTime)
    fun shapePoint(p: NetShapePoint)
    fun calendar(c: NetCalendar)
    fun calendarDate(d: NetCalendarDate)
}

data class NetworkSummary(val lines: Int, val stops: Int, val locatedStops: Int, val trips: Int)
