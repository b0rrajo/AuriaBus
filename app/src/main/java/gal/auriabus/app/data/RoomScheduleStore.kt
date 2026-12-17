package gal.auriabus.app.data

import gal.auriabus.app.data.db.ScheduleDao
import gal.auriabus.core.LatLon
import gal.auriabus.core.model.NetCalendar
import gal.auriabus.core.model.NetCalendarDate
import gal.auriabus.core.schedule.ScheduleStore
import gal.auriabus.core.schedule.ServiceCalendar
import gal.auriabus.core.schedule.StopTimeRow
import gal.auriabus.core.schedule.TripRow
import gal.auriabus.core.schedule.TripStop
import java.time.LocalDate

/** Implementa sobre Room lo que el motor de horario de :core necesita. */
class RoomScheduleStore(private val dao: ScheduleDao) : ScheduleStore {

    override suspend fun stopTimesAt(stopId: String, fromSec: Int, toSec: Int): List<StopTimeRow> =
        dao.stopTimesAt(stopId, fromSec, toSec).map { StopTimeRow(it.tripId, it.arrival, it.timepoint, it.serviceId, it.lineName, it.lineColor, it.headsign) }

    override suspend fun tripsRunning(sec: Int, lineName: String?): List<TripRow> =
        dao.tripsRunning(sec, lineName).map { TripRow(it.tripId, it.serviceId, it.lineName, it.lineColor, it.headsign, it.directionId, it.shapeId) }

    override suspend fun stopTimesOf(tripId: String): List<TripStop> =
        dao.stopTimesOf(tripId).map { TripStop(it.stopId, it.arrival, it.departure, it.lat, it.lon) }

    override suspend fun shape(shapeId: String): List<LatLon> =
        dao.shape(shapeId).map { LatLon(it.lat, it.lon) }

    override suspend fun calendar(): ServiceCalendar = ServiceCalendar(
        dao.calendars().map { c ->
            NetCalendar(c.serviceId, List(7) { bit -> c.days and (1 shl bit) != 0 }, LocalDate.ofEpochDay(c.startDay), LocalDate.ofEpochDay(c.endDay))
        },
        dao.calendarDates().map { NetCalendarDate(it.serviceId, LocalDate.ofEpochDay(it.day), it.added) },
    )
}
