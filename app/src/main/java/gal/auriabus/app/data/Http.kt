package gal.auriabus.app.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

private const val USER_AGENT = "AuriaBus/0.2 (Android; gal.auriabus.app)"

/**
 * GET sencillo y bloqueante (se llama siempre desde un hilo de E/S). Pide gzip a mano, que para
 * la página de avisos (casi 2 MB de HTML con los carteles incrustados) ahorra bastantes datos.
 */
internal fun httpGet(url: String, accept: String = "application/json", readTimeoutMillis: Int = 40_000): String {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 15_000
        c.readTimeout = readTimeoutMillis
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", USER_AGENT)
        c.setRequestProperty("Accept", accept)
        c.setRequestProperty("Accept-Encoding", "gzip")
        if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
        val stream = if (c.contentEncoding.equals("gzip", ignoreCase = true)) GZIPInputStream(c.inputStream) else c.inputStream
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        c.disconnect()
    }
}
