package gal.auriabus.core

/**
 * De dónde sale un dato:
 *  - LIVE: del servidor en tiempo real;
 *  - SCHEDULE: hora oficial publicada (salida desde cabecera);
 *  - ESTIMATED: calculado por la app a partir de la hora oficial (paradas intermedias, posición del bus).
 */
enum class DataSource { LIVE, SCHEDULE, ESTIMATED }

data class LatLon(val lat: Double, val lon: Double)

/** Próxima llegada de un bus a una parada. */
data class Arrival(
    val lineName: String,
    val lineColor: String?,
    val headsign: String,
    val tripId: String?,
    val etaSeconds: Int,
    val source: DataSource,
)

/** Un bus en servicio. [lat]/[lon] null = no se puede situar en el mapa. [progress] es la fracción 0..1 recorrida entre [prevStopId] y [nextStopId]. */
data class Vehicle(
    val id: String,
    val lineName: String,
    val lineColor: String?,
    val headsign: String,
    val directionId: Int,
    val lat: Double?,
    val lon: Double?,
    val bearing: Float?,
    val prevStopId: String?,
    val nextStopId: String?,
    val progress: Float,
    val source: DataSource,
)
