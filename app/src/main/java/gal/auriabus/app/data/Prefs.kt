package gal.auriabus.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

/** Único almacén de preferencias de la app (favoritas y fechas de sincronización). */
internal val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(name = "auriabus")
