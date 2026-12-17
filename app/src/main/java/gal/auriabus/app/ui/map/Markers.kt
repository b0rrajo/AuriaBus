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
import gal.auriabus.core.LatLon
import gal.auriabus.core.Vehicle
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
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

/** Dibuja y mantiene las capas del mapa: trazado de línea, paradas y buses. */
class MapLayers(private val map: MapView) {
    private val res: Resources = map.resources
    private val density = res.displayMetrics.density
    private val shapeLines = ArrayList<Polyline>()
    private val stopMarkers = ArrayList<Marker>()
    private val busMarkers = ArrayList<Marker>()
    private val busIcons = HashMap<String, Drawable>()
    private val stopIcon: Drawable by lazy { stopDrawable(selected = false) }
    private val selectedStopIcon: Drawable by lazy { stopDrawable(selected = true) }

    fun render(
        shapes: List<List<LatLon>>,
        shapeColorHex: String?,
        stops: List<StopEntity>,
        selectedStopId: String?,
        vehicles: List<Vehicle>,
        onStopClick: (StopEntity) -> Unit,
    ) {
        map.overlays.removeAll(shapeLines.toSet())
        map.overlays.removeAll(stopMarkers.toSet())
        map.overlays.removeAll(busMarkers.toSet())
        shapeLines.clear(); stopMarkers.clear(); busMarkers.clear()

        for (shape in shapes) {
            if (shape.size < 2) continue
            shapeLines += Polyline().apply {
                setPoints(shape.map { GeoPoint(it.lat, it.lon) })
                outlinePaint.color = parseColor(shapeColorHex)
                outlinePaint.strokeWidth = 5 * density
                outlinePaint.strokeCap = Paint.Cap.ROUND
            }
        }
        for (stop in stops) {
            val lat = stop.lat ?: continue
            val lon = stop.lon ?: continue
            stopMarkers += Marker(map).apply {
                position = GeoPoint(lat, lon)
                icon = if (stop.id == selectedStopId) selectedStopIcon else stopIcon
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                title = stop.name
                // Devolver true evita el globo de información por defecto.
                setOnMarkerClickListener { _, _ -> onStopClick(stop); true }
            }
        }
        for (v in vehicles) {
            val lat = v.lat ?: continue
            val lon = v.lon ?: continue
            busMarkers += Marker(map).apply {
                position = GeoPoint(lat, lon)
                icon = busIcons.getOrPut("${v.lineName}|${v.lineColor}") { busDrawable(v.lineName, parseColor(v.lineColor)) }
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                title = "${v.lineName} → ${v.headsign}"
                setOnMarkerClickListener { _, _ -> true }
            }
        }
        // Orden de pintado: trazado debajo, paradas en medio, buses encima.
        map.overlays.addAll(shapeLines)
        map.overlays.addAll(stopMarkers)
        map.overlays.addAll(busMarkers)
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
