package gal.auriabus.core.html

/** Utilidades mínimas para sacar texto legible de un HTML sin depender de ninguna librería. */
object Html {
    private val SCRIPT = Regex("<(script|style)\\b[^>]*>.*?</\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val BREAK = Regex("<br\\s*/?>|</(p|div|li|tr|h[1-6]|table)>", RegexOption.IGNORE_CASE)
    private val TAG = Regex("<[^>]*>", RegexOption.DOT_MATCHES_ALL)
    private val SPACES = Regex("[ \\t\\x0B\\u000C\\r]+")
    private val BLANK_LINES = Regex("\n{3,}")
    private val ENTITY = Regex("&(#[xX][0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")

    private val NAMED = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0",
        "ndash" to "–", "mdash" to "—", "hellip" to "…", "bull" to "•", "middot" to "·", "deg" to "°",
        "laquo" to "«", "raquo" to "»", "ldquo" to "\u201C", "rdquo" to "\u201D", "lsquo" to "\u2018", "rsquo" to "\u2019",
        "euro" to "€", "aacute" to "á", "eacute" to "é", "iacute" to "í", "oacute" to "ó", "uacute" to "ú",
        "ntilde" to "ñ", "uuml" to "ü", "Aacute" to "Á", "Eacute" to "É", "Iacute" to "Í", "Oacute" to "Ó",
        "Uacute" to "Ú", "Ntilde" to "Ñ", "Uuml" to "Ü",
    )

    /** Quita etiquetas y deja un texto con saltos de línea donde los había de verdad. */
    fun text(html: String): String {
        val withoutTags = TAG.replace(BREAK.replace(SCRIPT.replace(html, ""), "\n"), "")
        return decodeEntities(withoutTags)
            .replace('\u00A0', ' ')
            .lineSequence()
            .joinToString("\n") { SPACES.replace(it, " ").trim() }
            .let { BLANK_LINES.replace(it, "\n\n") }
            .trim()
    }

    fun decodeEntities(s: String): String {
        if ('&' !in s) return s
        return ENTITY.replace(s) { m ->
            val name = m.groupValues[1]
            val code = when {
                name.startsWith("#x") || name.startsWith("#X") -> name.drop(2).toIntOrNull(16)
                name.startsWith("#") -> name.drop(1).toIntOrNull()
                else -> null
            }
            when {
                code != null && code in 1..0x10FFFF -> String(Character.toChars(code))
                else -> NAMED[name] ?: NAMED[name.lowercase()] ?: m.value
            }
        }
    }
}
