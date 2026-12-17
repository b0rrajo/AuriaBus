package gal.auriabus.core.osm

import gal.auriabus.core.LatLon
import gal.auriabus.core.json.double
import gal.auriabus.core.json.list
import gal.auriabus.core.json.obj
import gal.auriabus.core.json.parseJson
import gal.auriabus.core.json.string
import java.net.URLEncoder
import java.text.Normalizer

/** Una parada de bus de OpenStreetMap, con todos los nombres que tenga. */
data class OsmStop(val names: List<String>, val lat: Double, val lon: Double)

/** Consulta a OpenStreetMap (Overpass) de las paradas de bus del municipio de Ourense y alrededores. */
object Overpass {
    private const val BBOX = "42.26,-7.98,42.42,-7.75"
    private const val QUERY = "[out:json][timeout:25];(node[highway=bus_stop]($BBOX);node[public_transport=platform][bus=yes]($BBOX););out;"

    fun url(server: String = "https://overpass-api.de/api/interpreter"): String =
        server + "?data=" + URLEncoder.encode(QUERY, "UTF-8")

    fun parse(body: String): List<OsmStop> = parseJson(body).obj("elements").list().mapNotNull { e ->
        val lat = e.obj("lat").double() ?: return@mapNotNull null
        val lon = e.obj("lon").double() ?: return@mapNotNull null
        val tags = e.obj("tags")
        val names = listOf("name", "name:gl", "name:es", "official_name", "alt_name", "old_name", "short_name")
            .mapNotNull { tags.obj(it).string() }.flatMap { it.split(';') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (names.isEmpty()) null else OsmStop(names, lat, lon)
    }
}

private val ABBREVIATIONS = mapOf(
    "AVDA" to "AVENIDA", "AV" to "AVENIDA", "AVD" to "AVENIDA", "PZA" to "PRAZA", "PLAZA" to "PRAZA", "PRZA" to "PRAZA",
    "R" to "RUA", "CALLE" to "RUA", "C" to "RUA", "STA" to "SANTA", "STO" to "SANTO", "S" to "SAN", "CTRA" to "ESTRADA",
    "CARRETERA" to "ESTRADA", "NTRA" to "NOSA", "SRA" to "SEÑORA", "JUAN" to "XOAN", "ROT" to "ROTONDA", "CRUZ" to "CRUCE",
    "JARDIN" to "XARDIN", "PUENTE" to "PONTE", "GUARDERIA" to "GARDERIA", "IGLESIA" to "IGREXA",
)
private val STOPWORDS = setOf("DA", "DO", "DE", "DAS", "DOS", "DEL", "LA", "EL", "A", "O", "AS", "OS", "E", "Y", "N", "Nº", "NUM", "NUMERO", "FRONTE", "FRENTE")

/** Mayúsculas, sin tildes (la Ñ se conserva) y sin signos: sirve de identificador de parada. */
fun stopKey(name: String): String {
    val upper = name.uppercase().replace("Ñ", "\u0001")
    val plain = Normalizer.normalize(upper, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace("\u0001", "Ñ")
    return plain.replace(Regex("[^A-Z0-9Ñ]+"), " ").trim()
}

/** Palabras significativas de un nombre de parada, con abreviaturas desplegadas. */
fun stopTokens(name: String): Set<String> =
    stopKey(name).split(' ').filter { it.isNotEmpty() }.map { ABBREVIATIONS[it] ?: it }.filter { it !in STOPWORDS }.toSet()

/** Casa nombres de parada de Avanza con paradas de OpenStreetMap. */
class StopLocator(osm: List<OsmStop>) {
    private class Candidate(val tokens: Set<String>, val pos: LatLon)

    private val candidates = osm.flatMap { s -> s.names.map { Candidate(stopTokens(it), LatLon(s.lat, s.lon)) } }.filter { it.tokens.isNotEmpty() }

    /**
     * Posición de la parada llamada [name], o null si ninguna de OpenStreetMap se parece lo bastante.
     * Coincidencia exacta de palabras o, si no, al menos un 60 % de palabras en común (y los números
     * de portal, si los hay, deben coincidir). Si hay varias iguales —las dos aceras de una calle—
     * se usa el punto medio.
     */
    fun locate(name: String): LatLon? {
        val want = stopTokens(name)
        if (want.isEmpty()) return null
        val wantNumbers = want.filter { it.all(Char::isDigit) }.toSet()
        var best = 0.0
        val hits = ArrayList<LatLon>()
        for (c in candidates) {
            if (c.tokens.filter { it.all(Char::isDigit) }.toSet() != wantNumbers) continue
            val common = want.count { it in c.tokens }
            val score = common.toDouble() / (want.size + c.tokens.size - common)
            if (score > best + 1e-9) { best = score; hits.clear(); hits.add(c.pos) } else if (score > best - 1e-9 && score > 0) hits.add(c.pos)
        }
        if (best < 0.6 || hits.isEmpty()) return null
        // Coincidencias repartidas por la ciudad (nombres genéricos): mejor no situar que situar mal.
        val lat = hits.map { it.lat }.average(); val lon = hits.map { it.lon }.average()
        if (hits.any { Math.abs(it.lat - lat) > 0.004 || Math.abs(it.lon - lon) > 0.005 }) return null
        return LatLon(lat, lon)
    }
}
