package gal.auriabus.app.ui.map

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import gal.auriabus.app.data.db.StopEntity
import gal.auriabus.core.Vehicle
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.FolderOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

private const val TEAL = 0xFF035F72.toInt()
private const val AMBER = 0xFFEB9B02.toInt()
private const val INK = 0xFF0F2227.toInt()

private fun parseColor(hex: String?): Int = try {
    if (hex == null) TEAL else Color.parseColor("#$hex")
} catch (e: IllegalArgumentException) {
    TEAL
}

private fun isLight(color: Int): Boolean =
    (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) > 150

/**
 * Dibuja y mantiene las capas del mapa: trazado de línea, paradas y buses.
 * Cada capa se actualiza por diferencias (solo se añade lo nuevo y se quita lo que sobra):
 * rehacer todos los marcadores en cada movimiento del mapa lo hace parpadear y dar saltos.
 */
class MapLayers(private val map: MapView) {
    private val res: Resources = map.resources
    private val density = res.displayMetrics.density
    // Orden de pintado: trazado debajo, paradas en medio, buses encima.
    private val shapeLayer = FolderOverlay()
    private val stopLayer = FolderOverlay()
    private val busLayer = FolderOverlay()
    private val stopMarkers = HashMap<String, Marker>()
    private val busMarkers = HashMap<String, Marker>()
    private var shapesKey: Any? = null
    private var selectedStopId: String? = null
    private val busIcons = HashMap<String, Drawable>()
    private val stopIcon: Drawable by lazy { stopDrawable(selected = false) }
    private val selectedStopIcon: Drawable by lazy { stopDrawable(selected = true) }

    init {
        map.overlays.add(shapeLayer)
        map.overlays.add(stopLayer)
        map.overlays.add(busLayer)
    }

    /**
     * Trazados de línea, cada uno con su color. [bold] = hay una línea filtrada: trazo más grueso
     * y opaco; con todas a la vez se pinta más fino y translucido para que no tapen el mapa.
     */
    fun setRoutes(routes: List<MapRoute>, bold: Boolean) {
        val key = routes to bold
        if (key == shapesKey) return
        shapesKey = key
        shapeLayer.items.toList().forEach { shapeLayer.remove(it) }
        for (route in routes) {
            if (route.points.size < 2) continue
            shapeLayer.add(Polyline().apply {
                setPoints(route.points.map { GeoPoint(it.lat, it.lon) })
                outlinePaint.color = parseColor(route.colorHex).let { if (bold) it else it and 0x00FFFFFF or (0xB4 shl 24) }
                outlinePaint.strokeWidth = (if (bold) 5f else 3.5f) * density
                outlinePaint.strokeCap = Paint.Cap.ROUND
                outlinePaint.strokeJoin = Paint.Join.ROUND
                // Que tocar un trazado no bloquee el toque a paradas o al mapa.
                setOnClickListener { _, _, _ -> false }
            })
        }
        map.invalidate()
    }

    fun setStops(stops: List<StopEntity>, selectedId: String?, onStopClick: (StopEntity) -> Unit) {
        val wanted = HashSet<String>()
        for (stop in stops) {
            val lat = stop.lat ?: continue
            val lon = stop.lon ?: continue
            wanted.add(stop.id)
            if (stop.id in stopMarkers) continue
            val marker = Marker(map).apply {
                position = GeoPoint(lat, lon)
                icon = stopIcon
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                title = stop.name
                // Devolver true evita el globo de información por defecto.
                setOnMarkerClickListener { _, _ -> onStopClick(stop); true }
            }
            stopMarkers[stop.id] = marker
            stopLayer.add(marker)
        }
        stopMarkers.keys.filter { it !in wanted }.forEach { id -> stopMarkers.remove(id)?.let { stopLayer.remove(it) } }
        if (selectedId != selectedStopId) {
            stopMarkers[selectedStopId]?.icon = stopIcon
            selectedStopId = selectedId
        }
        stopMarkers[selectedId]?.icon = selectedStopIcon
        map.invalidate()
    }

    fun setVehicles(vehicles: List<Vehicle>) {
        val wanted = HashSet<String>()
        for (v in vehicles) {
            val lat = v.lat ?: continue
            val lon = v.lon ?: continue
            wanted.add(v.id)
            val existing = busMarkers[v.id]
            if (existing != null) {
                existing.position = GeoPoint(lat, lon)   // el mismo bus solo se mueve
                continue
            }
            val marker = Marker(map).apply {
                position = GeoPoint(lat, lon)
                icon = busIcons.getOrPut("${v.lineName}|${v.lineColor}") { busDrawable(v.lineName, parseColor(v.lineColor)) }
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                title = "${v.lineName} → ${v.headsign}"
                setOnMarkerClickListener { _, _ -> true }
            }
            busMarkers[v.id] = marker
            busLayer.add(marker)
        }
        busMarkers.keys.filter { it !in wanted }.forEach { id -> busMarkers.remove(id)?.let { busLayer.remove(it) } }
        map.invalidate()
    }

    private fun bitmap(sizeDp: Float, draw: (Canvas, Float, Paint) -> Unit): Drawable {
        val size = (sizeDp * density).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        draw(Canvas(bmp), size.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG))
        return BitmapDrawable(res, bmp)
    }

    /** Parada: punto blanco con borde verde azulado; ámbar si está seleccionada. */
    private fun stopDrawable(selected: Boolean): Drawable = bitmap(if (selected) 22f else 16f) { c, s, p ->
        p.color = if (selected) AMBER else TEAL
        c.drawCircle(s / 2, s / 2, s / 2, p)
        p.color = Color.WHITE
        c.drawCircle(s / 2, s / 2, s / 2 - 3 * density, p)
    }

    /** Bus: círculo del color de la línea con su número, con borde blanco para destacar sobre el mapa. */
    private fun busDrawable(label: String, color: Int): Drawable = bitmap(32f) { c, s, p ->
        p.color = Color.WHITE
        c.drawCircle(s / 2, s / 2, s / 2, p)
        p.color = color
        c.drawCircle(s / 2, s / 2, s / 2 - 2 * density, p)
        p.color = if (isLight(color)) INK else Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.DEFAULT_BOLD
        p.textSize = (if (label.length > 2) 10f else 14f) * density
        c.drawText(label.take(4), s / 2, s / 2 - (p.descent() + p.ascent()) / 2, p)
    }
}
