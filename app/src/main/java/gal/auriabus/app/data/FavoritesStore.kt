package gal.auriabus.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val FAVORITES = stringSetPreferencesKey("favorite_stops")

/** Paradas favoritas (ids de parada), guardadas en el dispositivo. */
class FavoritesStore(private val context: Context) {
    val ids: Flow<Set<String>> = context.appDataStore.data.map { it[FAVORITES] ?: emptySet() }

    suspend fun toggle(stopId: String) {
        context.appDataStore.edit { prefs ->
            val current = prefs[FAVORITES] ?: emptySet()
            prefs[FAVORITES] = if (stopId in current) current - stopId else current + stopId
        }
    }
}
