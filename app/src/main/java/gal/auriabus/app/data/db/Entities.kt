package gal.auriabus.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "routes", indices = [Index("shortName")])
data class RouteEntity(
    @PrimaryKey val id: String,
    val shortName: String,
    val longName: String,
    val color: String?,
    val textColor: String?,
)

/** [startSec]/[endSec]: primera salida y última llegada del viaje; se calculan al sincronizar. */
@Entity(tableName = "trips", indices = [Index("routeId"), Index("startSec", "endSec")])
data class TripEntity(
    @PrimaryKey val id: String,
    val routeId: String,
    val serviceId: String,
    val headsign: String,
    val directionId: Int,
    val shapeId: String?,
    val startSec: Int? = null,
    val endSec: Int? = null,
)

/** [lat]/[lon] null = parada sin situar en el mapa. [approximate] = situada entre sus vecinas, no en su sitio exacto. */
@Entity(tableName = "stops")
data class StopEntity(
    @PrimaryKey val id: String,
    val code: String?,
    val name: String,
    val lat: Double?,
    val lon: Double?,
    val approximate: Boolean,
)

/** Horas en segundos desde la medianoche del día de servicio. La parada de [sequence] 0 es la cabecera. */
@Entity(tableName = "stop_times", primaryKeys = ["tripId", "sequence"], indices = [Index("stopId", "arrival")])
data class StopTimeEntity(
    val tripId: String,
    val sequence: Int,
    val stopId: String,
    val arrival: Int,
    val departure: Int,
)

@Entity(tableName = "shapes", primaryKeys = ["shapeId", "sequence"])
data class ShapePointEntity(
    val shapeId: String,
    val sequence: Int,
    val lat: Double,
    val lon: Double,
)

/** [days]: máscara de bits, bit 0 = lunes … bit 6 = domingo. Fechas como día de época. */
@Entity(tableName = "calendar")
data class CalendarEntity(
    @PrimaryKey val serviceId: String,
    val days: Int,
    val startDay: Long,
    val endDay: Long,
)

@Entity(tableName = "calendar_dates", primaryKeys = ["serviceId", "day"])
data class CalendarDateEntity(
    val serviceId: String,
    val day: Long,
    val added: Boolean,
)

/** Copia local de las paradas de bus de OpenStreetMap. [names]: nombres separados por salto de línea. */
@Entity(tableName = "osm_stops")
data class OsmStopEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val names: String,
    val lat: Double,
    val lon: Double,
)

/**
 * Aviso descargado de la web de Avanza. [id] sale del título y [hash] del contenido: si cambia
 * cualquiera de los dos, el aviso se considera nuevo y vuelve a salir sin leer.
 * [position] es el orden en que los publica Avanza y [images] los carteles en base64, separados
 * por salto de línea (se consultan aparte para no cargarlos al listar).
 */
@Entity(tableName = "notices")
data class NoticeEntity(
    @PrimaryKey val id: String,
    val position: Int,
    val title: String,
    val body: String,
    val images: String,
    val hash: Int,
    val firstSeen: Long,
    val read: Boolean,
)
