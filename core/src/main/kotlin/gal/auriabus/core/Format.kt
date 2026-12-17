package gal.auriabus.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val HHMM = DateTimeFormatter.ofPattern("HH:mm")

/** Texto de espera: "Llegando" (< 1 min), "N min" (< 1 h) o la hora de paso. */
fun formatEta(etaSeconds: Int, now: Instant, zone: ZoneId = ZoneId.of("Europe/Madrid")): String = when {
    etaSeconds < 60 -> "Llegando"
    etaSeconds < 3600 -> "${etaSeconds / 60} min"
    else -> now.plusSeconds(etaSeconds.toLong()).atZone(zone).format(HHMM)
}

/** Orden natural de nombres de línea: 1, 2, 10, 14A, 14B, 16, y al final los no numéricos. */
val lineNameOrder: Comparator<String> = compareBy<String>(
    { it.takeWhile(Char::isDigit).toIntOrNull() ?: Int.MAX_VALUE },
    { it.dropWhile(Char::isDigit) },
)
