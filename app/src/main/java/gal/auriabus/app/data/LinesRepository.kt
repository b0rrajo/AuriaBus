package gal.auriabus.app.data

import gal.auriabus.app.data.db.LineDb
import gal.auriabus.app.data.db.LinesDao
import gal.auriabus.app.data.db.StopEntity
import gal.auriabus.core.LatLon
import gal.auriabus.core.lineNameOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Un sentido de una línea, con el letrero más habitual de sus viajes. */
data class Direction(val id: Int, val headsign: String)

/**
 * Recorrido tipo de una línea en un sentido: paradas en orden y trazado para el mapa.
 * Avanza no publica el trazado real, así que [shape] une las paradas situadas con rectas.
 */
data class LinePattern(val directionId: Int, val stops: List<StopEntity>, val shape: List<LatLon>)

class LinesRepository(private val dao: LinesDao) {
    val lines: Flow<List<LineDb>> = dao.lines().map { list -> list.sortedWith(compareBy(lineNameOrder) { it.name }) }
    val stops: Flow<List<StopEntity>> = dao.stops()
    val stopCount: Flow<Int> = dao.stopCount()
    val lineCount: Flow<Int> = dao.lineCount()
    val locatedStopCount: Flow<Int> = dao.locatedStopCount()

    suspend fun stop(id: String): StopEntity? = dao.stop(id)

    /** Paradas en el mismo orden que [ids]; las que ya no existen se omiten. */
    suspend fun stops(ids: List<String>): List<StopEntity> {
        if (ids.isEmpty()) return emptyList()
        val byId = dao.stopsByIds(ids).associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    suspend fun linesAt(stopId: String): List<LineDb> =
        dao.linesAt(stopId).distinctBy { it.name }.sortedWith(compareBy(lineNameOrder) { it.name })

    suspend fun directions(line: String): List<Direction> =
        dao.headsigns(line)                       // ya viene ordenado por nº de viajes, de más a menos
            .groupBy { it.directionId }
            .map { (id, rows) -> Direction(id, rows.first().headsign) }
            .sortedBy { it.id }

    suspend fun pattern(line: String, directionId: Int): LinePattern {
        val tripId = dao.longestTrip(line, directionId) ?: return LinePattern(directionId, emptyList(), emptyList())
        val stops = dao.stopsOfTrip(tripId)
        // Trazado oficial si algún día lo hay; si no, las paradas situadas unidas en orden.
        val shape = dao.shapeIdOf(tripId)?.let { id -> dao.shape(id).map { LatLon(it.lat, it.lon) } }.orEmpty()
            .ifEmpty { stops.mapNotNull { s -> s.lat?.let { lat -> s.lon?.let { lon -> LatLon(lat, lon) } } } }
        return LinePattern(directionId, stops, shape)
    }
}
