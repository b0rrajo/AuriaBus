package gal.auriabus.core.json

/** Error de formato en un JSON. */
class JsonException(message: String) : Exception(message)

/**
 * Analizador JSON mínimo: objetos → Map<String, Any?>, listas → List<Any?>, cadenas → String,
 * números → Double, true/false → Boolean, null → null.
 */
fun parseJson(text: String): Any? {
    val p = JsonParser(text)
    val value = p.value()
    p.skipWs()
    if (!p.atEnd()) throw JsonException("Sobra texto tras el JSON")
    return value
}

private class JsonParser(private val s: String) {
    private var i = 0

    fun atEnd() = i >= s.length
    fun skipWs() { while (i < s.length && s[i].isWhitespace()) i++ }
    private fun fail(msg: String): Nothing = throw JsonException("$msg (posición $i)")

    fun value(): Any? {
        skipWs()
        if (atEnd()) fail("JSON incompleto")
        return when (val c = s[i]) {
            '{' -> obj()
            '[' -> arr()
            '"' -> str()
            't' -> lit("true", true)
            'f' -> lit("false", false)
            'n' -> lit("null", null)
            else -> if (c == '-' || c.isDigit()) num() else fail("Carácter inesperado '$c'")
        }
    }

    private fun lit(word: String, v: Any?): Any? {
        if (!s.startsWith(word, i)) fail("Se esperaba $word")
        i += word.length
        return v
    }

    private fun num(): Double {
        val start = i
        while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
        return s.substring(start, i).toDoubleOrNull() ?: fail("Número no válido")
    }

    private fun str(): String {
        i++ // comilla de apertura
        val sb = StringBuilder()
        while (true) {
            if (atEnd()) fail("Cadena sin cerrar")
            when (val c = s[i++]) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (atEnd()) fail("Escape incompleto")
                    when (val e = s[i++]) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                        'u' -> {
                            if (i + 4 > s.length) fail("Escape \\u incompleto")
                            sb.append((s.substring(i, i + 4).toIntOrNull(16) ?: fail("Escape \\u no válido")).toChar())
                            i += 4
                        }
                        else -> sb.append(e) // \" \\ \/
                    }
                }
                else -> sb.append(c)
            }
        }
    }

    private fun arr(): List<Any?> {
        i++
        val out = ArrayList<Any?>()
        skipWs()
        if (!atEnd() && s[i] == ']') { i++; return out }
        while (true) {
            out.add(value())
            skipWs()
            if (atEnd()) fail("Lista sin cerrar")
            when (s[i++]) { ',' -> {}; ']' -> return out; else -> fail("Se esperaba , o ]") }
        }
    }

    private fun obj(): Map<String, Any?> {
        i++
        val out = LinkedHashMap<String, Any?>()
        skipWs()
        if (!atEnd() && s[i] == '}') { i++; return out }
        while (true) {
            skipWs()
            if (atEnd() || s[i] != '"') fail("Se esperaba una clave")
            val key = str()
            skipWs()
            if (atEnd() || s[i++] != ':') fail("Se esperaba :")
            out[key] = value()
            skipWs()
            if (atEnd()) fail("Objeto sin cerrar")
            when (s[i++]) { ',' -> {}; '}' -> return out; else -> fail("Se esperaba , o }") }
        }
    }
}

// Accesos tolerantes: devuelven null si el tipo no es el esperado.
@Suppress("UNCHECKED_CAST")
fun Any?.obj(key: String): Any? = (this as? Map<String, Any?>)?.get(key)
fun Any?.list(): List<Any?> = this as? List<Any?> ?: emptyList()
fun Any?.string(): String? = this as? String
fun Any?.int(): Int? = (this as? Double)?.toInt()
fun Any?.double(): Double? = this as? Double
