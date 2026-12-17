package gal.auriabus.core.schedule

import gal.auriabus.core.model.NetCalendar
import gal.auriabus.core.model.NetCalendarDate
import java.time.LocalDate

/** Qué servicios (service_id) circulan cada día. */
class ServiceCalendar(private val calendars: List<NetCalendar>, dates: List<NetCalendarDate>) {
    private val added = HashMap<LocalDate, MutableSet<String>>()
    private val removed = HashMap<LocalDate, MutableSet<String>>()

    init {
        for (d in dates) (if (d.added) added else removed).getOrPut(d.date) { HashSet() }.add(d.serviceId)
    }

    /** Último día con algún servicio definido; null si el calendario está vacío. */
    val lastDate: LocalDate? = (calendars.map { it.end } + dates.filter { it.added }.map { it.date }).maxOrNull()

    fun activeOn(date: LocalDate): Set<String> {
        val dow = date.dayOfWeek.value - 1
        val out = HashSet<String>()
        for (c in calendars) if (!date.isBefore(c.start) && !date.isAfter(c.end) && c.days[dow]) out.add(c.serviceId)
        added[date]?.let { out.addAll(it) }
        removed[date]?.let { out.removeAll(it) }
        return out
    }
}
