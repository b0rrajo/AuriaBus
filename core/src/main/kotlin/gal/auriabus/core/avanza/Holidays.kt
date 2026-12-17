package gal.auriabus.core.avanza

import java.time.LocalDate

/**
 * Festivos en Ourense: nacionales, de Galicia y los dos locales habituales (Martes de Entroido y
 * San Martiño). Es una aproximación: no recoge los traslados de festivos que caen en domingo ni
 * los cambios que apruebe cada año la Xunta o el Concello.
 */
fun ourenseHolidays(year: Int): Set<LocalDate> {
    val easter = easterSunday(year)
    return setOf(
        LocalDate.of(year, 1, 1),    // Ano Novo
        LocalDate.of(year, 1, 6),    // Reis
        easter.minusDays(47),        // Martes de Entroido (local)
        easter.minusDays(3),         // Xoves Santo
        easter.minusDays(2),         // Venres Santo
        LocalDate.of(year, 5, 1),    // Día do Traballo
        LocalDate.of(year, 5, 17),   // Letras Galegas
        LocalDate.of(year, 7, 25),   // Día de Galicia
        LocalDate.of(year, 8, 15),   // Asunción
        LocalDate.of(year, 10, 12),  // Festa Nacional
        LocalDate.of(year, 11, 1),   // Todos os Santos
        LocalDate.of(year, 11, 11),  // San Martiño (local)
        LocalDate.of(year, 12, 6),   // Constitución
        LocalDate.of(year, 12, 8),   // Inmaculada
        LocalDate.of(year, 12, 25),  // Nadal
    )
}

/** Domingo de Pascua (algoritmo gregoriano anónimo). */
fun easterSunday(year: Int): LocalDate {
    val a = year % 19; val b = year / 100; val c = year % 100
    val d = b / 4; val e = b % 4; val f = (b + 8) / 25; val g = (b - f + 1) / 3
    val h = (19 * a + b - d - g + 15) % 30
    val i = c / 4; val k = c % 4
    val l = (32 + 2 * e + 2 * i - h - k) % 7
    val m = (a + 11 * h + 22 * l) / 451
    val month = (h + l - 7 * m + 114) / 31
    val day = (h + l - 7 * m + 114) % 31 + 1
    return LocalDate.of(year, month, day)
}
