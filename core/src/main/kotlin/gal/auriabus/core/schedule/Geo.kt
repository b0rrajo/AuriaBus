package gal.auriabus.core.schedule

import gal.auriabus.core.LatLon
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

private const val M_PER_DEG = 111_320.0

/** Trazado de una línea con distancias acumuladas, en un plano local en metros. */
class ShapePath(points: List<LatLon>) {
    private val pts = points
    private val lat0 = if (points.isEmpty()) 0.0 else points[0].lat
    private val kx = cos(Math.toRadians(lat0)) * M_PER_DEG
    private val xs = DoubleArray(points.size) { points[it].lon * kx }
    private val ys = DoubleArray(points.size) { points[it].lat * M_PER_DEG }
    private val cum = DoubleArray(points.size)

    init {
        for (i in 1 until points.size) cum[i] = cum[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
    }

    val usable: Boolean get() = pts.size >= 2 && cum[pts.size - 1] > 0.0

    /**
     * Distancia a lo largo del trazado del punto más cercano a [p], buscando solo de
     * [minAlong] en adelante. Si el trazado pasa dos veces cerca, gana la primera pasada.
     */
    fun project(p: LatLon, minAlong: Double = 0.0): Double {
        val px = p.lon * kx; val py = p.lat * M_PER_DEG
        var bestD = Double.MAX_VALUE; var bestAlong = minAlong
        for (i in 0 until pts.size - 1) {
            if (cum[i + 1] < minAlong) continue
            val dx = xs[i + 1] - xs[i]; val dy = ys[i + 1] - ys[i]
            val len2 = dx * dx + dy * dy
            var t = if (len2 == 0.0) 0.0 else ((px - xs[i]) * dx + (py - ys[i]) * dy) / len2
            t = t.coerceIn(0.0, 1.0)
            var along = cum[i] + t * (cum[i + 1] - cum[i])
            if (along < minAlong) { along = minAlong; t = (minAlong - cum[i]) / (cum[i + 1] - cum[i]) }
            val d = hypot(px - (xs[i] + t * dx), py - (ys[i] + t * dy))
            if (d < bestD - 15.0) { bestD = d; bestAlong = along }
        }
        return bestAlong
    }

    /** Punto y rumbo (grados desde el norte) a [along] metros del inicio. */
    fun pointAt(along: Double): Pair<LatLon, Float> {
        val a = along.coerceIn(0.0, cum[pts.size - 1])
        var i = 0
        while (i < pts.size - 2 && cum[i + 1] < a) i++
        val seg = cum[i + 1] - cum[i]
        val t = if (seg == 0.0) 0.0 else (a - cum[i]) / seg
        val lat = pts[i].lat + t * (pts[i + 1].lat - pts[i].lat)
        val lon = pts[i].lon + t * (pts[i + 1].lon - pts[i].lon)
        return LatLon(lat, lon) to bearing(xs[i + 1] - xs[i], ys[i + 1] - ys[i])
    }
}

internal fun bearing(dx: Double, dy: Double): Float =
    ((Math.toDegrees(atan2(dx, dy)) + 360.0) % 360.0).toFloat()

internal fun bearing(a: LatLon, b: LatLon): Float? {
    val dx = (b.lon - a.lon) * cos(Math.toRadians(a.lat)); val dy = b.lat - a.lat
    return if (dx == 0.0 && dy == 0.0) null else bearing(dx, dy)
}
