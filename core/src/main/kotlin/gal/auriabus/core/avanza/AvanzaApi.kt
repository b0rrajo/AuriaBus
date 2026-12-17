package gal.auriabus.core.avanza

import gal.auriabus.core.json.JsonException
import gal.auriabus.core.json.int
import gal.auriabus.core.json.list
import gal.auriabus.core.json.obj
import gal.auriabus.core.json.parseJson
import gal.auriabus.core.json.string
import java.net.URLEncoder

/**
 * Servicio público de la web de líneas de Avanza (el mismo que usa
 * https://servicios-especiales.avanzagrupo.com/ourense). No es una API documentada:
 * si Avanza cambia su web, este fichero es el que hay que adaptar.
 */
object AvanzaApi {
    const val BASE = "https://servicios-especiales.avanzagrupo.com/api/trpc"
    const val EXPLOTACION = "ourense"

    private fun url(procedure: String, inputJson: String): String =
        "$BASE/$procedure?batch=1&input=" + URLEncoder.encode("{\"0\":{\"json\":$inputJson}}", "UTF-8")

    /** Lista de líneas de la ciudad. */
    fun explotacionUrl(): String = url("publicSite.explotacion", "{\"slug\":\"$EXPLOTACION\"}")

    /** Paradas y horarios de una línea. */
    fun lineaUrl(lineaSlug: String): String =
        url("publicSite.linea", "{\"explotacionSlug\":\"$EXPLOTACION\",\"lineaSlug\":\"$lineaSlug\"}")

    private fun payload(body: String): Any? {
        val first = try { parseJson(body).list().firstOrNull() } catch (e: JsonException) { throw AvanzaException("respuesta ilegible") }
        first.obj("error")?.let { throw AvanzaException(it.obj("json").obj("message").string() ?: "error del servidor") }
        return first.obj("result").obj("data").obj("json") ?: throw AvanzaException("respuesta sin datos")
    }

    fun parseExplotacion(body: String): List<AvanzaLineRef> =
        payload(body).obj("lineas").list().mapNotNull { l ->
            val slug = l.obj("slug").string() ?: return@mapNotNull null
            if (l.obj("activa") == false) return@mapNotNull null
            AvanzaLineRef(
                slug = slug,
                nombre = l.obj("nombre").string() ?: slug,
                color = l.obj("color").string(),
                trayecto = l.obj("trayectoCabecera").string().orEmpty(),
                orden = l.obj("orden").int() ?: 0,
            )
        }.sortedBy { it.orden }

    fun parseLinea(body: String): AvanzaLine {
        val json = payload(body)
        val l = json.obj("linea")
        val slug = l.obj("slug").string() ?: throw AvanzaException("línea sin identificador")
        return AvanzaLine(
            ref = AvanzaLineRef(
                slug = slug,
                nombre = l.obj("nombre").string() ?: slug,
                color = l.obj("color").string(),
                trayecto = l.obj("trayectoCabecera").string().orEmpty(),
                orden = l.obj("orden").int() ?: 0,
            ),
            tiposDia = json.obj("tiposDia").list().mapNotNull { t ->
                val codigo = t.obj("codigo").string() ?: return@mapNotNull null
                AvanzaTipoDia(codigo, t.obj("diasSemana").list().mapNotNull { it.int() })
            },
            horarios = json.obj("horarios").list().mapNotNull { h ->
                AvanzaHorario(
                    tipoDia = h.obj("tipoDia").string() ?: return@mapNotNull null,
                    sentido = h.obj("sentido").string() ?: return@mapNotNull null,
                    hora = h.obj("hora").string() ?: return@mapNotNull null,
                    orden = h.obj("orden").int() ?: 0,
                )
            },
            paradas = json.obj("paradas").list().mapNotNull { p ->
                AvanzaParada(
                    sentido = p.obj("sentido").string() ?: return@mapNotNull null,
                    nombre = p.obj("nombreParada").string()?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null,
                    orden = p.obj("orden").int() ?: 0,
                )
            },
        )
    }
}

class AvanzaException(message: String) : Exception(message)

data class AvanzaLineRef(val slug: String, val nombre: String, val color: String?, val trayecto: String, val orden: Int)
/** [diasSemana]: 0 = domingo, 1 = lunes … 6 = sábado (como en la web). */
data class AvanzaTipoDia(val codigo: String, val diasSemana: List<Int>)
/** Salida desde la cabecera de un sentido. [hora] "HH:mm". */
data class AvanzaHorario(val tipoDia: String, val sentido: String, val hora: String, val orden: Int)
data class AvanzaParada(val sentido: String, val nombre: String, val orden: Int)
data class AvanzaLine(val ref: AvanzaLineRef, val tiposDia: List<AvanzaTipoDia>, val horarios: List<AvanzaHorario>, val paradas: List<AvanzaParada>)
