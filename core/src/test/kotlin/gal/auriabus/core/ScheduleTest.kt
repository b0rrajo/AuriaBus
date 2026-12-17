package gal.auriabus.core

import gal.auriabus.core.model.NetCalendar
import gal.auriabus.core.model.NetCalendarDate
import gal.auriabus.core.realtime.NoRealtimeSource
import gal.auriabus.core.realtime.RealtimeSource
import gal.auriabus.core.schedule.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private val ZONE = ZoneId.of("Europe/Madrid")
private fun at(date: String, time: String): Instant = LocalDateTime.parse("${date}T$time").atZone(ZONE).toInstant()
private val WEEKDAYS = listOf(true, true, true, true, true, false, false)
private val SATURDAY = listOf(false, false, false, false, false, true, false)
private fun d(s: String) = LocalDate.parse(s)
private fun hms(h: Int, m: Int, s: Int = 0) = h * 3600 + m * 60 + s

class ServiceCalendarTest {
    private val cal = ServiceCalendar(
        listOf(NetCalendar("LAB", WEEKDAYS, d("2026-01-01"), d("2026-12-31")), NetCalendar("SAB", SATURDAY, d("2026-01-01"), d("2026-12-31"))),
        listOf(NetCalendarDate("LAB", d("2026-12-25"), false), NetCalendarDate("FES", d("2026-12-25"), true)),
    )

    @Test fun weekdayAndSaturday() {
        assertEquals(setOf("LAB"), cal.activeOn(d("2026-12-17"))) // jueves
        assertEquals(setOf("SAB"), cal.activeOn(d("2026-12-19")))
        assertEquals(emptySet<String>(), cal.activeOn(d("2026-12-20"))) // domingo
    }

    @Test fun exceptionsRemoveAndAdd() = assertEquals(setOf("FES"), cal.activeOn(d("2026-12-25")))
    @Test fun outOfRangeIsEmpty() = assertEquals(emptySet<String>(), cal.activeOn(d("2027-01-04")))
    @Test fun lastDate() = assertEquals(d("2026-12-31"), cal.lastDate)

    @Test fun onlyCalendarDates() {
        val c = ServiceCalendar(emptyList(), listOf(NetCalendarDate("X", d("2026-12-17"), true)))
        assertEquals(setOf("X"), c.activeOn(d("2026-12-17")))
        assertEquals(d("2026-12-17"), c.lastDate)
        assertNull(ServiceCalendar(emptyList(), emptyList()).lastDate)
    }
}

/** Almacén en memoria: una línea "1" con tres paradas A(0,0) → B(0,0.01) → C(0.01,0.01). */
private class FakeStore(private val withShape: Boolean = false) : ScheduleStore {
    var stopPos = mapOf("A" to LatLon(42.0, -7.0), "B" to LatLon(42.0, -6.99), "C" to LatLon(42.01, -6.99))
    // viaje → (servicio, [(parada, llegada, salida)])
    val trips = LinkedHashMap<String, Pair<String, List<Triple<String, Int, Int>>>>()

    fun trip(id: String, service: String, vararg st: Triple<String, Int, Int>) { trips[id] = service to st.toList() }

    override suspend fun stopTimesAt(stopId: String, fromSec: Int, toSec: Int) = trips.flatMap { (id, v) ->
        v.second.filter { it.first == stopId && it.second in fromSec..toSec }.map { StopTimeRow(id, it.second, it === v.second.first(), v.first, "1", "EB9B02", "Destino") }
    }

    override suspend fun tripsRunning(sec: Int, lineName: String?) = trips.filter { (_, v) ->
        sec >= v.second.first().third && sec <= v.second.last().second && (lineName == null || lineName == "1")
    }.map { (id, v) -> TripRow(id, v.first, "1", "EB9B02", "Destino", 0, if (withShape) "S" else null) }

    override suspend fun stopTimesOf(tripId: String) = trips.getValue(tripId).second.map { (s, a, dep) ->
        TripStop(s, a, dep, stopPos[s]?.lat, stopPos[s]?.lon)
    }

    // Trazado en L que da un rodeo: A → esquina (42.01,-7.0) → C → B no existe; va A → (42.005,-7.0) → (42.005,-6.99) → B → C
    override suspend fun shape(shapeId: String) = listOf(
        LatLon(42.0, -7.0), LatLon(42.005, -7.0), LatLon(42.005, -6.99), LatLon(42.0, -6.99), LatLon(42.01, -6.99),
    )

    override suspend fun calendar() = ServiceCalendar(
        listOf(NetCalendar("LAB", WEEKDAYS, d("2026-01-01"), d("2026-12-31"))), emptyList(),
    )
}

class ScheduleEngineTest {
    private fun store(withShape: Boolean = false) = FakeStore(withShape).apply {
        trip("T1", "LAB", Triple("A", hms(13, 0), hms(13, 0)), Triple("B", hms(13, 10), hms(13, 11)), Triple("C", hms(13, 21), hms(13, 21)))
        trip("T2", "LAB", Triple("A", hms(13, 30), hms(13, 30)), Triple("B", hms(13, 40), hms(13, 40)))
        trip("SAB1", "SAB", Triple("A", hms(13, 5), hms(13, 5)), Triple("B", hms(13, 8), hms(13, 8)))
        trip("NOCHE", "LAB", Triple("A", hms(24, 50), hms(24, 50)), Triple("B", hms(25, 10), hms(25, 10)))
    }

    @Test fun arrivalsSortedWithEtaAndOnlyActiveServices() {
        val a = runSuspend { ScheduleEngine(store(), ZONE).arrivals("B", at("2026-12-17", "13:04:00")) }
        assertEquals(listOf("T1" to 360, "T2" to 2160), a.map { it.tripId to it.etaSeconds })
        assertTrue(a.all { it.source == DataSource.ESTIMATED && it.lineName == "1" })
    }

    @Test fun tripPastMidnightBelongsToYesterdaysService() {
        // Sábado 19 a las 01:05: el viaje 25:10 del servicio LAB del viernes 18 sigue en marcha.
        val engine = ScheduleEngine(store(), ZONE)
        val a = runSuspend { engine.arrivals("B", at("2026-12-19", "01:05:00")) }
        assertEquals(listOf("NOCHE" to 300), a.map { it.tripId to it.etaSeconds })
        val v = runSuspend { engine.vehicles(null, at("2026-12-19", "01:00:00")) }
        assertEquals(listOf("NOCHE"), v.map { it.id })
        assertEquals(0.5f, v[0].progress, 0.001f)
    }

    @Test fun horizonCrossingMidnightSeesTomorrowsEarlyTrips() {
        val s = store().apply { trip("ALBA", "LAB", Triple("A", hms(0, 20), hms(0, 20)), Triple("B", hms(0, 30), hms(0, 30))) }
        // Jueves 17 a las 23:50 → el viaje 00:20 del viernes 18.
        val a = runSuspend { ScheduleEngine(s, ZONE).arrivals("A", at("2026-12-17", "23:50:00")) }
        // También el viaje 24:50 del propio jueves.
        assertEquals(listOf("ALBA" to 1800, "NOCHE" to 3600), a.map { it.tripId to it.etaSeconds })
    }

    @Test fun vehicleHalfwayOnStraightSegment() {
        val v = runSuspend { ScheduleEngine(store(), ZONE).vehicles("1", at("2026-12-17", "13:05:00")) }.single()
        assertEquals("T1", v.id)
        assertEquals(42.0, v.lat!!, 1e-9); assertEquals(-6.995, v.lon!!, 1e-9)
        assertEquals("A", v.prevStopId); assertEquals("B", v.nextStopId)
        assertEquals(0.5f, v.progress, 0.001f)
        assertEquals(90f, v.bearing!!, 0.5f) // hacia el este
    }

    @Test fun vehicleFollowsShapeInsteadOfDiagonal() {
        val v = runSuspend { ScheduleEngine(store(withShape = true), ZONE).vehicles("1", at("2026-12-17", "13:05:00")) }.single()
        // A mitad del rodeo A → B el bus está arriba, en el tramo horizontal del trazado.
        assertEquals(42.005, v.lat!!, 1e-4)
        assertTrue(v.lon!! > -7.0 && v.lon!! < -6.99)
    }

    @Test fun vehicleWaitingAtStopHasZeroProgress() {
        val v = runSuspend { ScheduleEngine(store(), ZONE).vehicles("1", at("2026-12-17", "13:10:30")) }.single()
        assertEquals(0f, v.progress, 0f)
        assertEquals("B", v.prevStopId); assertEquals("C", v.nextStopId)
        assertEquals(-6.99, v.lon!!, 1e-9)
    }

    @Test fun firstStopIsOfficialTimeAndUnlocatedStopsStillGiveProgress() {
        val engine = ScheduleEngine(store(), ZONE)
        assertEquals(DataSource.SCHEDULE, runSuspend { engine.arrivals("A", at("2026-12-17", "12:55:00")) }.first().source)
        val s = store().apply { stopPos = stopPos - "B" }
        val v = runSuspend { ScheduleEngine(s, ZONE).vehicles("1", at("2026-12-17", "13:05:00")) }.single()
        assertNull(v.lat); assertNull(v.lon)
        assertEquals("B", v.nextStopId); assertEquals(0.5f, v.progress, 0.001f)
    }

    @Test fun expiredCalendarGivesNothingAndSaysSince() {
        val engine = ScheduleEngine(store(), ZONE)
        val now = at("2027-01-04", "13:04:00")
        assertEquals(emptyList<Arrival>(), runSuspend { engine.arrivals("B", now) })
        assertEquals(emptyList<Vehicle>(), runSuspend { engine.vehicles(null, now) })
        assertEquals(d("2026-12-31"), runSuspend { engine.expiredSince(now) })
        assertNull(runSuspend { engine.expiredSince(at("2026-12-17", "13:00:00")) })
    }
}

class TransitRepositoryTest {
    private val engine = ScheduleEngine(FakeStore().apply { trip("T1", "LAB", Triple("A", hms(13, 0), hms(13, 0)), Triple("B", hms(13, 10), hms(13, 10))) }, ZONE)
    private val now = at("2026-12-17", "13:04:00")
    private val live = Arrival("1", null, "Vivo", null, 120, DataSource.LIVE)

    private fun source(block: () -> List<Arrival>?) = object : RealtimeSource {
        override suspend fun arrivals(stopId: String) = block()
        override suspend fun vehicles(lineName: String?): List<Vehicle>? = null
    }

    @Test fun usesLiveWhenAvailable() =
        assertEquals(listOf(live), runSuspend { TransitRepository(engine, source { listOf(live) }).arrivals("B", now) })

    @Test fun fallsBackToScheduleOnNull() =
        assertEquals(listOf(DataSource.ESTIMATED), runSuspend { TransitRepository(engine, NoRealtimeSource).arrivals("B", now) }.map { it.source })

    @Test fun fallsBackToScheduleOnError() =
        assertEquals(listOf(360), runSuspend { TransitRepository(engine, source { throw java.io.IOException("sin red") }).arrivals("B", now) }.map { it.etaSeconds })

    @Test fun vehiclesFallBackToo() =
        assertEquals(listOf("T1"), runSuspend { TransitRepository(engine, NoRealtimeSource).vehicles(null, now) }.map { it.id })
}

class FormatTest {
    private val now = at("2026-12-17", "13:04:00")
    @Test fun eta() {
        assertEquals("Llegando", formatEta(59, now, ZONE))
        assertEquals("1 min", formatEta(60, now, ZONE))
        assertEquals("59 min", formatEta(3599, now, ZONE))
        assertEquals("14:04", formatEta(3600, now, ZONE))
    }

    @Test fun naturalLineOrder() = assertEquals(
        listOf("1", "2", "10", "14A", "14B", "16", "Nocturno"),
        listOf("16", "14B", "Nocturno", "10", "2", "14A", "1").sortedWith(lineNameOrder),
    )
}
