package gal.auriabus.core.avanza

import gal.auriabus.core.html.Html

/**
 * Un aviso publicado en la web de Avanza Ourense.
 *
 * [id] se deriva del título: sirve para reconocer entre descargas un aviso que ya se había visto.
 * [hash] cambia si Avanza reescribe el contenido, para poder volver a marcarlo como nuevo.
 * [images] imágenes incrustadas como «data:image/…;base64,…»: bastantes avisos son solo una imagen.
 */
data class AvanzaAviso(
    val id: String,
    val title: String,
    val body: String,
    val images: List<String>,
) {
    val hash: Int = (body.hashCode() * 31 + images.sumOf { it.length }) * 31 + images.size
}

/**
 * Lector de https://ourense.avanzagrupo.com/gl/avisos. La web no publica RSS ni API, así que se
 * lee el HTML: cada aviso es un `div.tab-pane` con un `h4.warning-title` y un `p.warning-detail`.
 * Si Avanza cambia su web, este fichero es el que hay que adaptar.
 */
object AvanzaAvisos {
    const val URL = "https://ourense.avanzagrupo.com/gl/avisos"

    private val PANE = Regex("<div\\b[^>]*\\bclass=\"[^\"]*\\btab-pane\\b[^\"]*\"[^>]*>", RegexOption.IGNORE_CASE)
    private val TITLE = Regex("<h\\d\\b[^>]*\\bclass=\"[^\"]*\\bwarning-title\\b[^\"]*\"[^>]*>(.*?)</h\\d>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val DETAIL = Regex("<p\\b[^>]*\\bclass=\"[^\"]*\\bwarning-detail\\b[^\"]*\"[^>]*>", RegexOption.IGNORE_CASE)
    private val IMG = Regex("<img\\b[^>]*\\bsrc=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
    private val NOT_ID = Regex("[^a-z0-9áéíóúüñ]+")

    /** @throws AvanzaException si la página ya no tiene el formato que la app sabe leer. */
    fun parse(html: String): List<AvanzaAviso> {
        val panes = PANE.findAll(html).toList()
        if (panes.isEmpty()) throw AvanzaException("la página de avisos ha cambiado de formato")
        val avisos = LinkedHashMap<String, AvanzaAviso>()
        panes.forEachIndexed { i, pane ->
            val end = panes.getOrNull(i + 1)?.range?.first ?: html.length
            val chunk = html.substring(pane.range.last + 1, end)
            val title = TITLE.find(chunk)?.groupValues?.get(1)?.let { Html.text(it) }.orEmpty()
            if (title.isEmpty()) return@forEachIndexed          // no es un aviso: otro componente con pestañas
            val detail = detailOf(chunk)
            val aviso = AvanzaAviso(
                id = idOf(title),
                title = title,
                body = Html.text(detail),
                images = IMG.findAll(detail).map { it.groupValues[1] }.filter { it.startsWith("data:image") }.toList(),
            )
            avisos.putIfAbsent(aviso.id, aviso)
        }
        if (avisos.isEmpty()) throw AvanzaException("la página de avisos ha cambiado de formato")
        return avisos.values.toList()
    }

    /** Cuerpo del aviso: lo que hay tras `p.warning-detail` hasta que se cierra el panel. */
    private fun detailOf(chunk: String): String {
        val open = DETAIL.find(chunk) ?: return ""
        val from = open.range.last + 1
        val to = chunk.indexOf("</div>", from).takeIf { it >= 0 } ?: chunk.length
        return chunk.substring(from, to)
    }

    private fun idOf(title: String): String =
        NOT_ID.replace(title.lowercase(), "-").trim('-').take(80).ifEmpty { title.hashCode().toString() }
}
