package com.mangotv.app.data.trailer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private val Context.trailerPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(name = "arc_trailer_preferences")

/** Settings > Home Rows: whether a focused poster on Home plays its trailer, and whether that trailer has sound. Both on until turned off. */
data class TrailerPreferences(val autoplay: Boolean = true, val sound: Boolean = true)

/** Kept on this device only (a TV in the living room and one in a bedroom may well want different answers). */
class TrailerPreferencesRepository(context: Context) {

    private val store = context.applicationContext.trailerPreferencesDataStore

    /** Null until read from disk, so a trailer never starts before it is known that it may. */
    val preferences: StateFlow<TrailerPreferences?> = store.data
        .map { TrailerPreferences(autoplay = it[AUTOPLAY] ?: true, sound = it[SOUND] ?: true) }
        .catch { emit(TrailerPreferences()) }
        .stateIn(CoroutineScope(SupervisorJob() + Dispatchers.IO), SharingStarted.Eagerly, null)

    suspend fun setAutoplay(on: Boolean) { store.edit { it[AUTOPLAY] = on } }

    suspend fun setSound(on: Boolean) { store.edit { it[SOUND] = on } }

    private companion object {
        val AUTOPLAY = booleanPreferencesKey("autoplay")
        val SOUND = booleanPreferencesKey("sound")
    }
}
