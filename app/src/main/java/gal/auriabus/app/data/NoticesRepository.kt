package gal.auriabus.app.data

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import gal.auriabus.app.data.db.NoticeEntity
import gal.auriabus.app.data.db.NoticeRowDb
import gal.auriabus.app.data.db.NoticesDao
import gal.auriabus.core.avanza.AvanzaAvisos
import gal.auriabus.core.avanza.AvanzaException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

sealed interface NoticesState {
    data object Idle : NoticesState
    data object Loading : NoticesState
    /** [fresh] = avisos nuevos o reescritos desde la última consulta. */
    data class Done(val total: Int, val fresh: Int) : NoticesState
    /** [network] true = fallo de conexión; false = Avanza publicó algo que la app no entiende. */
    data class Failed(val network: Boolean) : NoticesState
}

/** Los avisos se vuelven a mirar solos como mucho una vez cada seis horas. */
private const val NOTICES_MAX_AGE = 6 * 3_600_000L
private val LAST_NOTICES = longPreferencesKey("last_notices_millis")

/**
 * Avisos de la web de Avanza Ourense: los descarga, los compara con los guardados y deja marcados
 * como sin leer los que son nuevos o han cambiado. Si la descarga falla se conservan los anteriores.
 */
class NoticesRepository(
    private val context: Context,
    private val dao: NoticesDao,
) {
    private val _state = MutableStateFlow<NoticesState>(NoticesState.Idle)
    val state: StateFlow<NoticesState> = _state
    private val mutex = Mutex()

    val notices: Flow<List<NoticeRowDb>> = dao.notices()
    val unreadCount: Flow<Int> = dao.unreadCount()
    /** Momento de la última consulta correcta; null si todavía no ha habido ninguna. */
    val lastCheck: Flow<Long?> = context.appDataStore.data.map { it[LAST_NOTICES] }

    /** Carteles del aviso (data URIs en base64); lista vacía si no tiene. */
    suspend fun images(id: String): List<String> =
        dao.images(id)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    suspend fun markRead(id: String) = dao.markRead(id)

    suspend fun markAllRead() = dao.markAllRead()

    /** Mira si hay avisos nuevos, pero solo si hace rato de la última vez y no se está mirando ya. */
    suspend fun refreshIfStale() {
        if (mutex.isLocked) return
        val last = lastCheck.first()
        if (last == null || System.currentTimeMillis() - last > NOTICES_MAX_AGE) refresh()
    }

    suspend fun refresh() = mutex.withLock {
        _state.value = NoticesState.Loading
        _state.value = withContext(Dispatchers.IO) {
            try {
                val avisos = AvanzaAvisos.parse(httpGet(AvanzaAvisos.URL, accept = "text/html", readTimeoutMillis = 60_000))
                if (avisos.isEmpty()) throw AvanzaException("sin avisos")
                val known = dao.all().associateBy { it.id }
                val now = System.currentTimeMillis()
                val rows = avisos.mapIndexed { i, a ->
                    val old = known[a.id]?.takeIf { it.hash == a.hash }
                    NoticeEntity(
                        id = a.id,
                        position = i,
                        title = a.title,
                        body = a.body,
                        images = a.images.joinToString("\n"),
                        hash = a.hash,
                        firstSeen = old?.firstSeen ?: now,
                        read = old?.read ?: false,
                    )
                }
                dao.insert(rows)
                dao.deleteOthers(rows.map { it.id })
                context.appDataStore.edit { it[LAST_NOTICES] = now }
                NoticesState.Done(total = rows.size, fresh = rows.count { it.firstSeen == now })
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.w("AuriaBus", "avisos: fallo de red", e)
                NoticesState.Failed(network = true)
            } catch (e: Exception) {
                Log.w("AuriaBus", "avisos: respuesta ilegible", e)
                NoticesState.Failed(network = false)
            }
        }
    }
}
