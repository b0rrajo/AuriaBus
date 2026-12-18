package gal.auriabus.app

import android.app.Application
import android.content.Context
import androidx.room.Room
import gal.auriabus.app.data.FavoritesStore
import gal.auriabus.app.data.NetworkSync
import gal.auriabus.app.data.LinesRepository
import gal.auriabus.app.data.NoticesRepository
import gal.auriabus.app.data.RoomScheduleStore
import gal.auriabus.app.data.db.AppDatabase
import gal.auriabus.core.TransitRepository
import gal.auriabus.core.realtime.NoRealtimeSource
import gal.auriabus.core.realtime.RealtimeSource
import gal.auriabus.core.schedule.ScheduleEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import java.time.Instant

/** Cada cuánto se recalculan llegadas y posiciones. */
const val REFRESH_MILLIS = 20_000L

class AuriaBusApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // OpenStreetMap exige identificarse con un user-agent propio.
        Configuration.getInstance().load(this, getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        Configuration.getInstance().userAgentValue = packageName
        container = AppContainer(this)
    }
}

/** Dependencias de la app, creadas una vez. */
class AppContainer(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val db = Room.databaseBuilder(context, AppDatabase::class.java, "auriabus.db")
        .fallbackToDestructiveMigration()
        .build()

    val engine = ScheduleEngine(RoomScheduleStore(db.scheduleDao()))

    /**
     * Fuente de tiempo real. Para conectar un servidor en vivo, sustituir por una clase que
     * implemente [RealtimeSource]; el resto de la app no cambia (ver README).
     */
    private val realtime: RealtimeSource = NoRealtimeSource

    val transit = TransitRepository(engine, realtime)
    val lines = LinesRepository(db.linesDao())
    val favorites = FavoritesStore(context)

    /** Avisos de la web de Avanza (cortes de calle, cambios de recorrido…). */
    val notices = NoticesRepository(context, db.noticesDao())

    /** Cambia cada vez que se descargan datos nuevos. */
    private val dataVersion = MutableStateFlow(0)

    val sync = NetworkSync(context, db) {
        engine.invalidate()
        dataVersion.update { it + 1 }
    }

    /** Emite la hora actual al suscribirse, cada [REFRESH_MILLIS] y tras cada sincronización. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val refresh: Flow<Instant> = dataVersion.flatMapLatest {
        flow {
            while (true) {
                emit(Instant.now())
                delay(REFRESH_MILLIS)
            }
        }
    }

    init {
        // Al arrancar: descargar la red si no hay datos o si tienen más de medio día.
        scope.launch { sync.syncIfStale(hasData = lines.stopCount.first() > 0) }
        // …y mirar si Avanza ha publicado algún aviso nuevo.
        scope.launch { notices.refreshIfStale() }
    }

    /** Lanza la descarga en el ámbito de la app, para que no se corte al salir de la pantalla. */
    fun syncNow() {
        scope.launch { sync.sync() }
    }

    fun refreshNoticesNow() {
        scope.launch { notices.refresh() }
    }

    fun refreshNoticesIfStale() {
        scope.launch { notices.refreshIfStale() }
    }
}
