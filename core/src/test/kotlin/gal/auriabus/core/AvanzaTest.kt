package gal.auriabus.core

import gal.auriabus.core.avanza.AvanzaApi
import gal.auriabus.core.avanza.AvanzaException
import gal.auriabus.core.avanza.AvanzaHorario
import gal.auriabus.core.avanza.AvanzaLine
import gal.auriabus.core.avanza.AvanzaLineRef
import gal.auriabus.core.avanza.AvanzaParada
import gal.auriabus.core.avanza.AvanzaTipoDia
import gal.auriabus.core.avanza.buildNetwork
import gal.auriabus.core.avanza.easterSunday
import gal.auriabus.core.avanza.ourenseHolidays
import gal.auriabus.core.avanza.prettyStopName
import gal.auriabus.core.json.JsonException
import gal.auriabus.core.json.parseJson
import gal.auriabus.core.model.*
import gal.auriabus.core.osm.OsmStop
import gal.auriabus.core.osm.Overpass
import gal.auriabus.core.osm.StopLocator
import gal.auriabus.core.osm.stopKey
import gal.auriabus.core.schedule.ServiceCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class JsonTest {
    @Test fun parsesNestedValues() {
        val v = parseJson("""{"a":[1,-2.5e1,true,false,null],"b":{"c":"l\u00ednea \"1\"\n"},"d":[]}""") as Map<*, *>
        assertEquals(listOf(1.0, -25.0, true, false, null), v["a"])
        assertEquals("línea \"1\"\n", (v["b"] as Map<*, *>)["c"])
        assertEquals(emptyList<Any?>(), v["d"])
    }

    @Test fun rejectsBrokenJson() {
        for (bad in listOf("", "{", "[1,", "{\"a\" 1}", "[1] x", "<html>")) {
            try { parseJson(bad); fail("debía fallar: $bad") } catch (e: JsonException) {}
        }
    }
}

class AvanzaApiTest {
    private val linea1 = AvanzaApi.parseLinea(resource("linea-1.json"))

    @Test fun urlsMatchTheOnesTheWebsiteUses() {
        assertEquals(
            "https://servicios-especiales.avanzagrupo.com/api/trpc/publicSite.linea?batch=1&input=%7B%220%22%3A%7B%22json%22%3A%7B%22explotacionSlug%22%3A%22ourense%22%2C%22lineaSlug%22%3A%22linea-1%22%7D%7D%7D",
            AvanzaApi.lineaUrl("linea-1"),
        )
        assertTrue(AvanzaApi.explotacionUrl().endsWith("publicSite.explotacion?batch=1&input=%7B%220%22%3A%7B%22json%22%3A%7B%22slug%22%3A%22ourense%22%7D%7D%7D"))
    }

    @Test fun parsesRealLine1Response() {
        assertEquals(AvanzaLineRef("linea-1", "1", "#000A99", "6º Instituto - Berrocás", 0), linea1.ref)
        assertEquals(listOf(AvanzaTipoDia("laborable", listOf(1, 2, 3, 4, 5)), AvanzaTipoDia("sabado", listOf(6)), AvanzaTipoDia("domingo_festivo", listOf(0))), linea1.tiposDia)
        assertEquals(21, linea1.paradas.count { it.sentido == "ida" })
        assertEquals(20, linea1.paradas.count { it.sentido == "vuelta" })
        assertEquals("GARDERIA BERROCAS", linea1.paradas.last { it.sentido == "ida" }.nombre)
        assertEquals(31, linea1.horarios.count { it.tipoDia == "laborable" && it.sentido == "ida" })
        assertEquals("06:45", linea1.horarios.first { it.tipoDia == "laborable" && it.sentido == "ida" }.hora)
        assertEquals(22, linea1.horarios.count { it.tipoDia == "domingo_festivo" && it.sentido == "vuelta" })
    }

    @Test fun parsesLineList() {
        val body = """[{"result":{"data":{"json":{"lineas":[
            {"id":2,"nombre":"14A","slug":"linea-14a","color":"#23949F","trayectoCabecera":"Valdorregueiro - Universidade Laboral","activa":true,"orden":13},
            {"id":1,"nombre":"1","slug":"linea-1","color":"#000A99","trayectoCabecera":"6º Instituto - Berrocás","activa":true,"orden":0},
            {"id":3,"nombre":"99","slug":"linea-99","activa":false,"orden":20}]}}}}]"""
        assertEquals(listOf("linea-1", "linea-14a"), AvanzaApi.parseExplotacion(body).map { it.slug })
    }

    @Test fun serverErrorAndGarbageBecomeAvanzaException() {
        for (bad in listOf("""[{"error":{"json":{"message":"No procedure found"}}}]""", "<html>Mantenimiento</html>", "[]", """[{"result":{}}]""")) {
            try { AvanzaApi.parseLinea(bad); fail("debía fallar: $bad") } catch (e: AvanzaException) {}
        }
    }
}

class StopLocatorTest {
    private val osm = listOf(
        OsmStop(listOf("Avenida de Santiago, 83"), 42.350, -7.870),
        OsmStop(listOf("Avenida de Santiago, 53"), 42.348, -7.868),
        OsmStop(listOf("Alameda"), 42.3350, -7.8650), OsmStop(listOf("Alameda"), 42.3352, -7.8653),
        OsmStop(listOf("Praza da Mariña", "Plaza Marina"), 42.345, -7.866),
        OsmStop(listOf("Residencia"), 42.330, -7.860), OsmStop(listOf("Residencia"), 42.360, -7.900),
    )
    private val locator = StopLocator(osm)

    @Test fun keysIgnoreAccentsCaseAndPunctuation() {
        assertEquals("AVDA SANTIAGO N 83", stopKey("Avda. Santiago Nº 83"))
        assertEquals(stopKey("RÚA DA CORUÑA"), stopKey("rua da coruña"))
        assertTrue(stopKey("CORUÑA") != stopKey("CORUNA"))
    }

    @Test fun matchesAbbreviationsAndRequiresSameNumber() {
        assertEquals(42.350, locator.locate("AVDA. SANTIAGO Nº 83")!!.lat, 1e-9)
        assertEquals(42.348, locator.locate("AVDA. SANTIAGO Nº 53")!!.lat, 1e-9)
        assertNull(locator.locate("AVDA. SANTIAGO Nº 40"))
    }

    @Test fun twoSidesOfTheStreetGiveTheMidpoint() = assertEquals(42.3351, locator.locate("ALAMEDA")!!.lat, 1e-9)
    @Test fun alternativeNamesCount() = assertNotNull(locator.locate("PRAZA DA MARINA"))
    @Test fun sameNameFarApartIsNotLocated() = assertNull(locator.locate("RESIDENCIA"))
    @Test fun unknownNameIsNotLocated() = assertNull(locator.locate("6º INSTITUTO"))

    @Test fun parsesOverpassResponse() {
        val body = """{"elements":[{"type":"node","id":1,"lat":42.33,"lon":-7.86,"tags":{"highway":"bus_stop","name":"Alameda","alt_name":"A;B"}},
            {"type":"node","id":2,"lat":42.34,"lon":-7.87,"tags":{"highway":"bus_stop"}}]}"""
        assertEquals(listOf(OsmStop(listOf("Alameda", "A", "B"), 42.33, -7.86)), Overpass.parse(body))
        assertTrue(Overpass.url().startsWith("https://overpass-api.de/api/interpreter?data=%5Bout%3Ajson%5D"))
    }
}

class NetworkBuilderTest {
    class Collect : NetworkSink {
        val routes = ArrayList<NetRoute>(); val trips = ArrayList<NetTrip>(); val stops = ArrayList<NetStop>()
        val stopTimes = ArrayList<NetStopTime>(); val cal = ArrayList<NetCalendar>(); val dates = ArrayList<NetCalendarDate>()
        override fun route(r: NetRoute) { routes.add(r) }
        override fun trip(t: NetTrip) { trips.add(t) }
        override fun stop(s: NetStop) { stops.add(s) }
        override fun stopTime(st: NetStopTime) { stopTimes.add(st) }
        override fun shapePoint(p: NetShapePoint) {}
        override fun calendar(c: NetCalendar) { cal.add(c) }
        override fun calendarDate(d: NetCalendarDate) { dates.add(d) }
    }

    private val today = LocalDate.of(2026, 12, 17) // jueves
    private fun build(lines: List<AvanzaLine>, locate: (String) -> LatLon? = { null }): Pair<NetworkSummary, Collect> {
        val c = Collect(); return buildNetwork(lines, locate, today, c) to c
    }

    @Test fun realLine1WithoutPositions() {
        val (sum, c) = build(listOf(AvanzaApi.parseLinea(resource("linea-1.json"))))
        assertEquals(NetRoute("linea-1", "1", "6º Instituto - Berrocás", "000A99", null), c.routes.single())
        assertEquals(31 + 31 + 24 + 24 + 22 + 22, sum.trips)
        assertEquals(0, sum.locatedStops)
        // 41 paradas en la web, pero las que comparten nombre en ida y vuelta cuentan una vez.
        assertEquals(c.stops.map { it.id }.toSet().size, c.stops.size)
        assertTrue(c.stops.size in 25..41)
        val first = c.trips.first { it.id == "linea-1|laborable|ida|0" }
        assertEquals("Garderia Berrocas", first.headsign); assertEquals(0, first.directionId)
        assertEquals(1, c.trips.first { it.id == "linea-1|laborable|vuelta|0" }.directionId)
        val times = c.stopTimes.filter { it.tripId == first.id }
        assertEquals(21, times.size)
        assertEquals(6 * 3600 + 45 * 60, times[0].arrival)          // 06:45 oficial en cabecera
        assertEquals(times[0].arrival + 20 * 75, times.last().arrival) // sin posiciones: 75 s por parada
        assertEquals("6º Instituto", c.stops.first { it.id == times[0].stopId }.name)
    }

    @Test fun calendarFollowsDayTypesAndHolidays() {
        val (_, c) = build(listOf(AvanzaApi.parseLinea(resource("linea-1.json"))))
        val cal = ServiceCalendar(c.cal, c.dates)
        assertEquals(setOf("linea-1|laborable"), cal.activeOn(LocalDate.of(2026, 12, 17)))
        assertEquals(setOf("linea-1|sabado"), cal.activeOn(LocalDate.of(2026, 12, 19)))
        assertEquals(setOf("linea-1|domingo_festivo"), cal.activeOn(LocalDate.of(2026, 12, 20)))
        assertEquals(setOf("linea-1|domingo_festivo"), cal.activeOn(LocalDate.of(2026, 12, 25))) // Nadal, viernes
        assertEquals(setOf("linea-1|domingo_festivo"), cal.activeOn(LocalDate.of(2027, 1, 1)))
        assertTrue(cal.lastDate!!.isAfter(LocalDate.of(2027, 12, 1)))
    }

    private fun nightLine() = AvanzaLine(
        AvanzaLineRef("linea-14a", "14A", "#23949F", "Valdorregueiro - Universidade Laboral", 13),
        listOf(AvanzaTipoDia("viernes", listOf(5)), AvanzaTipoDia("sabado", listOf(6))),
        listOf("23:00", "00:00", "01:00").mapIndexed { i, h -> AvanzaHorario("viernes", "ida", h, i) },
        listOf("A", "B", "C", "D").mapIndexed { i, n -> AvanzaParada("ida", n, i) },
    )

    @Test fun departuresAfterMidnightStayInTheSameServiceDay() {
        val (_, c) = build(listOf(nightLine()))
        assertEquals(listOf(23 * 3600, 24 * 3600, 25 * 3600), c.trips.map { t -> c.stopTimes.first { it.tripId == t.id }.arrival })
        assertEquals(listOf(false, false, false, false, true, false, false), c.cal.single().days) // solo viernes
    }

    @Test fun positionsDriveTravelTimeAndGapsAreInterpolated() {
        val pos = mapOf("A" to LatLon(42.0, -7.0), "D" to LatLon(42.0, -6.97))
        val (sum, c) = build(listOf(nightLine())) { pos[it] }
        assertEquals(2, sum.locatedStops)
        val b = c.stops.first { it.id == "B" }
        assertTrue(b.approximate); assertEquals(-6.99, b.lon!!, 1e-9)
        assertFalse(c.stops.first { it.id == "A" }.approximate)
        // ~827 m por tramo × 1,3 a 15 km/h ≈ 258 s
        val t = c.stopTimes.filter { it.tripId == "linea-14a|viernes|ida|0" }.map { it.arrival - 23 * 3600 }
        assertEquals(0, t[0]); assertTrue("$t", t[1] in 250..265); assertTrue("$t", Math.abs(t[3] - 3 * t[1]) <= 3)
    }

    @Test fun emptyLineProducesRouteButNoTrips() {
        val (sum, c) = build(listOf(AvanzaLine(AvanzaLineRef("linea-12", "12", null, "Fechos - Mende", 11), emptyList(), emptyList(), emptyList())))
        assertEquals(1, c.routes.size); assertEquals(0, sum.trips); assertNull(c.routes[0].color)
    }

    @Test fun prettyNames() {
        assertEquals("Praza da Marina", prettyStopName("PRAZA DA MARINA"))
        assertEquals("Avda. Santiago Nº 83", prettyStopName("AVDA. SANTIAGO Nº 83"))
        assertEquals("I.E.S 12 de Outubro (Vicente Risco)", prettyStopName("I.E.S 12 DE OUTUBRO (VICENTE RISCO)"))
    }

    @Test fun holidays() {
        assertEquals(LocalDate.of(2027, 3, 28), easterSunday(2027))
        val h = ourenseHolidays(2027)
        assertTrue(LocalDate.of(2027, 3, 26) in h) // Venres Santo
        assertTrue(LocalDate.of(2027, 2, 9) in h)  // Martes de Entroido
        assertTrue(LocalDate.of(2027, 11, 11) in h)
    }
}
