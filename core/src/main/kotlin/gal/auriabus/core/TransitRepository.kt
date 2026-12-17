package gal.auriabus.core

import gal.auriabus.core.realtime.RealtimeSource
import gal.auriabus.core.schedule.ScheduleEngine
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException

/** Punto único de consulta: primero tiempo real y, si no hay o falla, el horario. */
class TransitRepository(private val engine: ScheduleEngine, private val realtime: RealtimeSource) {

    suspend fun arrivals(stopId: String, now: Instant): List<Arrival> =
        live { realtime.arrivals(stopId) } ?: engine.arrivals(stopId, now)

    suspend fun vehicles(lineName: String?, now: Instant): List<Vehicle> =
        live { realtime.vehicles(lineName) } ?: engine.vehicles(lineName, now)

    private suspend fun <T> live(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
