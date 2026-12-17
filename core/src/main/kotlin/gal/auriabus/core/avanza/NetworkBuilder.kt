package gal.auriabus.core.avanza

import gal.auriabus.core.LatLon
import gal.auriabus.core.model.NetCalendar
import gal.auriabus.core.model.NetCalendarDate
import gal.auriabus.core.model.NetRoute
import gal.auriabus.core.model.NetStop
import gal.auriabus.core.model.NetStopTime
import gal.auriabus.core.model.NetTrip
import gal.auriabus.core.model.NetworkSink
import gal.auriabus.core.model.NetworkSummary
import gal.auriabus.core.osm.stopKey
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.hypot

/** Segundos entre dos paradas cuando no se conoce la posición de alguna. */
private const val DEFAULT_HOP_SECONDS = 75
/** Velocidad comercial supuesta de un urbano, contando paradas y semáforos: 15 km/h. */
private const val SPEED_M_PER_S = 15_000.0 / 3600.0
/** Las calles no van en línea recta: se alarga la distancia entre paradas un 30 %. */
private const val DETOUR = 1.3
private const val DAY = 86_400
/** Días de calendario generados hacia delante desde la sincronización. */
const val CALENDAR_DAYS_AHEAD = 400L

private val DEFAULT_DAYS = mapOf(
    "laborable" to listOf(1, 2, 3, 4, 5), "sabado" to listOf(6), "domingo_festivo" to listOf(0), "viernes" to listOf(5),
)

/** "PRAZA DA MARINA" → "Praza da Marina". */
fun prettyStopName(name: String): String {
    val small = setOf("da", "do", "de", "das", "dos", "del", "a", "o", "e", "y", "la", "el")
    return name.trim().lowercase().split(Regex("\\s+")).mapIndexed { i, w ->
        if (i > 0 && w in small) w
        else w.replaceFirstChar { it.uppercase() }.replace(Regex("(?<=[.(\\-/])\\p{L}")) { it.value.uppercase() }
    }.joinToString(" ")
}

/** "HH:mm" → segundos; null si no es una hora. */
fun parseHora(s: String): Int? {
    val p = s.trim().split(':')
    val h = p.getOrNull(0)?.toIntOrNull() ?: return null
    val m = p.getOrNull(1)?.toIntOrNull() ?: return null
    return if (h in 0..47 && m in 0..59) h * 3600 + m * 60 else null
}

private fun meters(a: LatLon, b: LatLon): Double =
    hypot((b.lon - a.lon) * cos(Math.toRadians(a.lat)), b.lat - a.lat) * 111_320.0

/**
 * Convierte lo que publica la web de Avanza (paradas en orden y salidas desde cabecera) en la red
 * que usa la app. Lo que la web NO da se estima aquí:
 *  - la hora de paso por cada parada intermedia: salida de cabecera + tiempo de recorrido estimado
 *    por distancia (o [DEFAULT_HOP_SECONDS] por parada si no hay posiciones);
 *  - la posición de las paradas: [locate] (OpenStreetMap); las que no aparecen se sitúan entre
 *    sus vecinas y quedan marcadas como aproximadas.
 * Dos paradas con el mismo nombre se tratan como una sola (la web no las distingue).
 */
fun buildNetwork(lines: List<AvanzaLine>, locate: (String) -> LatLon?, today: LocalDate, sink: NetworkSink): NetworkSummary {
    val stops = LinkedHashMap<String, NetStop>()
    var trips = 0
    val start = today.minusDays(2)
    val end = today.plusDays(CALENDAR_DAYS_AHEAD)
    val holidays = (start.year..end.year).flatMap { ourenseHolidays(it) }
        .filter { !it.isBefore(start) && !it.isAfter(end) && it.dayOfWeek.value != 7 }

    for (line in lines) {
        val slug = line.ref.slug
        sink.route(NetRoute(slug, line.ref.nombre, line.ref.trayecto, line.ref.color?.removePrefix("#")?.uppercase(), null))

        // Sentidos en el orden en que aparecen; "ida" siempre primero.
        val sentidos = (line.paradas.map { it.sentido } + line.horarios.map { it.sentido }).distinct()
            .sortedBy { when (it) { "ida" -> 0; "vuelta" -> 1; else -> 2 } }

        val tiposUsados = line.horarios.map { it.tipoDia }.distinct()
        for (tipo in tiposUsados) {
            val dias = line.tiposDia.firstOrNull { it.codigo == tipo }?.diasSemana ?: DEFAULT_DAYS[tipo] ?: (0..6).toList()
            // Avanza: 0 = domingo … 6 = sábado. Aquí: índice 0 = lunes … 6 = domingo.
            val days = List(7) { i -> ((i + 1) % 7) in dias }
            val service = "$slug|$tipo"
            sink.calendar(NetCalendar(service, days, start, end))
            for (h in holidays) when (tipo) {
                "domingo_festivo" -> sink.calendarDate(NetCalendarDate(service, h, added = true))
                "laborable", "sabado" -> sink.calendarDate(NetCalendarDate(service, h, added = false))
            }
        }

        sentidos.forEachIndexed { directionId, sentido ->
            val paradas = line.paradas.filter { it.sentido == sentido }.sortedBy { it.orden }
            if (paradas.isEmpty()) return@forEachIndexed
            val keys = paradas.map { stopKey(it.nombre) }
            val exact = paradas.map { locate(it.nombre) }
            val pos = interpolateMissing(exact)
            paradas.forEachIndexed { i, p ->
                val known = stops[keys[i]]
                // Una posición exacta gana a una aproximada vista antes en otra línea.
                if (known == null || (known.lat == null && pos[i] != null) || (known.approximate && exact[i] != null)) {
                    stops[keys[i]] = NetStop(keys[i], null, prettyStopName(p.nombre), pos[i]?.lat, pos[i]?.lon, approximate = exact[i] == null && pos[i] != null)
                }
            }
            // Tiempo acumulado desde la cabecera hasta cada parada.
            val offsets = IntArray(paradas.size)
            for (i in 1 until paradas.size) {
                val a = pos[i - 1]; val b = pos[i]
                val hop = if (a != null && b != null) (meters(a, b) * DETOUR / SPEED_M_PER_S).toInt().coerceIn(30, 300) else DEFAULT_HOP_SECONDS
                offsets[i] = offsets[i - 1] + hop
            }
            val headsign = prettyStopName(paradas.last().nombre)

            for (tipo in tiposUsados) {
                var previous = -1
                var dayShift = 0
                for (h in line.horarios.filter { it.tipoDia == tipo && it.sentido == sentido }.sortedBy { it.orden }) {
                    val clock = parseHora(h.hora) ?: continue
                    // La lista sigue tras la medianoche (23:00, 00:00, 01:00…): sigue siendo el mismo día de servicio.
                    if (previous >= 0 && clock + dayShift < previous - 6 * 3600) dayShift += DAY
                    val depart = clock + dayShift
                    previous = depart
                    val tripId = "$slug|$tipo|$sentido|${h.orden}"
                    sink.trip(NetTrip(tripId, slug, "$slug|$tipo", headsign, directionId, null))
                    trips++
                    for (i in paradas.indices) sink.stopTime(NetStopTime(tripId, keys[i], i, depart + offsets[i], depart + offsets[i]))
                }
            }
        }
    }
    stops.values.forEach(sink::stop)
    return NetworkSummary(lines.size, stops.size, stops.values.count { it.lat != null && !it.approximate }, trips)
}

/** Rellena los huecos entre dos posiciones conocidas repartiéndolos en línea recta. Los extremos sin vecino quedan en null. */
internal fun interpolateMissing(points: List<LatLon?>): List<LatLon?> {
    val out = points.toMutableList()
    var prev = -1
    for (i in out.indices) {
        val p = out[i] ?: continue
        if (prev >= 0 && i - prev > 1) {
            val a = out[prev]!!
            for (k in prev + 1 until i) {
                val f = (k - prev).toDouble() / (i - prev)
                out[k] = LatLon(a.lat + f * (p.lat - a.lat), a.lon + f * (p.lon - a.lon))
            }
        }
        prev = i
    }
    return out
}
