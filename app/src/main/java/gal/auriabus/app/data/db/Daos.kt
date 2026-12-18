package gal.auriabus.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

// Resultados de consulta (los nombres de campo coinciden con los alias de columna).
data class StopTimeRowDb(val tripId: String, val arrival: Int, val timepoint: Boolean, val serviceId: String, val lineName: String, val lineColor: String?, val headsign: String)
data class TripRowDb(val tripId: String, val serviceId: String, val lineName: String, val lineColor: String?, val headsign: String, val directionId: Int, val shapeId: String?)
data class TripStopDb(val stopId: String, val arrival: Int, val departure: Int, val lat: Double?, val lon: Double?)
data class PointDb(val lat: Double, val lon: Double)
data class LineDb(val name: String, val longName: String, val color: String?, val textColor: String?)
data class HeadsignDb(val directionId: Int, val headsign: String, val n: Int)
data class NoticeRowDb(val id: String, val title: String, val body: String, val hasImages: Boolean, val read: Boolean, val firstSeen: Long)

/** Operaciones de sincronización. Son bloqueantes: se llaman dentro de una transacción en un hilo de E/S. */
@Dao
interface ImportDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertRoutes(list: List<RouteEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertTrips(list: List<TripEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertStops(list: List<StopEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertStopTimes(list: List<StopTimeEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertShapePoints(list: List<ShapePointEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertCalendars(list: List<CalendarEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertCalendarDates(list: List<CalendarDateEntity>)

    @Query("DELETE FROM routes") fun clearRoutes()
    @Query("DELETE FROM trips") fun clearTrips()
    @Query("DELETE FROM stops") fun clearStops()
    @Query("DELETE FROM stop_times") fun clearStopTimes()
    @Query("DELETE FROM shapes") fun clearShapes()
    @Query("DELETE FROM calendar") fun clearCalendar()
    @Query("DELETE FROM calendar_dates") fun clearCalendarDates()

    @Query(
        "UPDATE trips SET " +
            "startSec = (SELECT MIN(st.departure) FROM stop_times st WHERE st.tripId = trips.id), " +
            "endSec = (SELECT MAX(st.arrival) FROM stop_times st WHERE st.tripId = trips.id)"
    )
    fun computeTripSpans()

    @Insert fun insertOsmStops(list: List<OsmStopEntity>)
    @Query("DELETE FROM osm_stops") fun clearOsmStops()
    @Query("SELECT * FROM osm_stops") fun osmStops(): List<OsmStopEntity>
}

/** Consultas del motor de horario. */
@Dao
interface ScheduleDao {
    @Query(
        "SELECT st.tripId AS tripId, st.arrival AS arrival, (st.sequence = 0) AS timepoint, t.serviceId AS serviceId, r.shortName AS lineName, " +
            "r.color AS lineColor, t.headsign AS headsign " +
            "FROM stop_times st JOIN trips t ON t.id = st.tripId JOIN routes r ON r.id = t.routeId " +
            "WHERE st.stopId = :stopId AND st.arrival BETWEEN :fromSec AND :toSec " +
            // Fuera los viajes que terminan aquí: a ese bus no se puede subir.
            "AND st.sequence < (SELECT MAX(x.sequence) FROM stop_times x WHERE x.tripId = st.tripId) " +
            "ORDER BY st.arrival"
    )
    suspend fun stopTimesAt(stopId: String, fromSec: Int, toSec: Int): List<StopTimeRowDb>

    @Query(
        "SELECT t.id AS tripId, t.serviceId AS serviceId, r.shortName AS lineName, r.color AS lineColor, " +
            "t.headsign AS headsign, t.directionId AS directionId, t.shapeId AS shapeId " +
            "FROM trips t JOIN routes r ON r.id = t.routeId " +
            "WHERE t.startSec <= :sec AND t.endSec >= :sec AND (:lineName IS NULL OR r.shortName = :lineName)"
    )
    suspend fun tripsRunning(sec: Int, lineName: String?): List<TripRowDb>

    @Query(
        "SELECT st.stopId AS stopId, st.arrival AS arrival, st.departure AS departure, s.lat AS lat, s.lon AS lon " +
            "FROM stop_times st JOIN stops s ON s.id = st.stopId WHERE st.tripId = :tripId ORDER BY st.sequence"
    )
    suspend fun stopTimesOf(tripId: String): List<TripStopDb>

    @Query("SELECT lat, lon FROM shapes WHERE shapeId = :shapeId ORDER BY sequence")
    suspend fun shape(shapeId: String): List<PointDb>

    @Query("SELECT * FROM calendar") suspend fun calendars(): List<CalendarEntity>
    @Query("SELECT * FROM calendar_dates") suspend fun calendarDates(): List<CalendarDateEntity>
}

/** Consultas de líneas y paradas para las pantallas. */
@Dao
interface LinesDao {
    @Query(
        "SELECT r.shortName AS name, MIN(r.longName) AS longName, MIN(r.color) AS color, MIN(r.textColor) AS textColor " +
            "FROM routes r WHERE r.id IN (SELECT routeId FROM trips) GROUP BY r.shortName"
    )
    fun lines(): Flow<List<LineDb>>

    @Query(
        "SELECT t.directionId AS directionId, t.headsign AS headsign, COUNT(*) AS n " +
            "FROM trips t JOIN routes r ON r.id = t.routeId WHERE r.shortName = :line " +
            "GROUP BY t.directionId, t.headsign ORDER BY n DESC"
    )
    suspend fun headsigns(line: String): List<HeadsignDb>

    /** El viaje con más paradas de una línea y sentido: sirve de recorrido tipo. */
    @Query(
        "SELECT st.tripId FROM stop_times st JOIN trips t ON t.id = st.tripId JOIN routes r ON r.id = t.routeId " +
            "WHERE r.shortName = :line AND t.directionId = :directionId " +
            "GROUP BY st.tripId ORDER BY COUNT(*) DESC LIMIT 1"
    )
    suspend fun longestTrip(line: String, directionId: Int): String?

    @Query("SELECT s.* FROM stop_times st JOIN stops s ON s.id = st.stopId WHERE st.tripId = :tripId ORDER BY st.sequence")
    suspend fun stopsOfTrip(tripId: String): List<StopEntity>

    @Query("SELECT shapeId FROM trips WHERE id = :tripId")
    suspend fun shapeIdOf(tripId: String): String?

    @Query("SELECT lat, lon FROM shapes WHERE shapeId = :shapeId ORDER BY sequence")
    suspend fun shape(shapeId: String): List<PointDb>

    @Query("SELECT * FROM stops") fun stops(): Flow<List<StopEntity>>
    @Query("SELECT * FROM stops WHERE id = :id") suspend fun stop(id: String): StopEntity?
    @Query("SELECT * FROM stops WHERE id IN (:ids)") suspend fun stopsByIds(ids: List<String>): List<StopEntity>

    @Query(
        "SELECT DISTINCT r.shortName AS name, '' AS longName, r.color AS color, r.textColor AS textColor " +
            "FROM stop_times st JOIN trips t ON t.id = st.tripId JOIN routes r ON r.id = t.routeId WHERE st.stopId = :stopId"
    )
    suspend fun linesAt(stopId: String): List<LineDb>

    @Query("SELECT COUNT(*) FROM stops") fun stopCount(): Flow<Int>
    @Query("SELECT COUNT(*) FROM stops WHERE lat IS NOT NULL AND approximate = 0") fun locatedStopCount(): Flow<Int>
    @Query("SELECT COUNT(DISTINCT shortName) FROM routes WHERE id IN (SELECT routeId FROM trips)") fun lineCount(): Flow<Int>
}

/** Consultas de avisos. Al listar no se traen las imágenes: pesan y solo hacen falta al abrir uno. */
@Dao
interface NoticesDao {
    @Query("SELECT id, title, body, (LENGTH(images) > 0) AS hasImages, read, firstSeen FROM notices ORDER BY position")
    fun notices(): Flow<List<NoticeRowDb>>

    @Query("SELECT COUNT(*) FROM notices WHERE read = 0") fun unreadCount(): Flow<Int>
    @Query("SELECT images FROM notices WHERE id = :id") suspend fun images(id: String): String?
    @Query("SELECT * FROM notices") suspend fun all(): List<NoticeEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(list: List<NoticeEntity>)
    @Query("DELETE FROM notices WHERE id NOT IN (:keep)") suspend fun deleteOthers(keep: List<String>)
    @Query("UPDATE notices SET read = 1 WHERE id = :id") suspend fun markRead(id: String)
    @Query("UPDATE notices SET read = 1") suspend fun markAllRead()
}
