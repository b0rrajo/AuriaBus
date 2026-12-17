package gal.auriabus.core.realtime

import gal.auriabus.core.Arrival
import gal.auriabus.core.Vehicle

/**
 * Fuente de datos en vivo. Para conectar un servidor real (por ejemplo el de la app oficial
 * de Avanza) se implementa esta interfaz y se pasa a [gal.auriabus.core.TransitRepository].
 * Devolver null significa "no tengo este dato"; entonces se usa el horario.
 * Los [Arrival] y [Vehicle] devueltos deben llevar source = LIVE.
 */
interface RealtimeSource {
    suspend fun arrivals(stopId: String): List<Arrival>?
    suspend fun vehicles(lineName: String?): List<Vehicle>?
}

/** Sin tiempo real: todo sale del horario. */
object NoRealtimeSource : RealtimeSource {
    override suspend fun arrivals(stopId: String): List<Arrival>? = null
    override suspend fun vehicles(lineName: String?): List<Vehicle>? = null
}
