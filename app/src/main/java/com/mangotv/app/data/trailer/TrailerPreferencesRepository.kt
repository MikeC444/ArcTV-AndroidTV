package com.mangotv.app.data.trailer

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

private val Context.trailerPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(name = "arc_trailer_preferences")

/**
 * Since about October 2026 Amazon's web view leaves the picture of many videos grey, black or white in apps, YouTube's too, while it says that they play
 * (community.amazondeveloper.com/t/29748, no cause or fix from Amazon yet). The page can't see that, so on Amazon's devices trailers wait to be turned on.
 */
val trailersMayStayGrey: Boolean get() = Build.MANUFACTURER.equals("Amazon", ignoreCase = true)

/** Settings > Home Rows: whether trailers play by themselves (on until turned off, see [trailersMayStayGrey] for where not), whether they have sound, and how loud that is, in percent of YouTube's own volume. */
data class TrailerPreferences(val autoplay: Boolean = !trailersMayStayGrey, val sound: Boolean = true, val volume: Int = 100) {
    /** What the player is given: 0 is silent. */
    val loudness: Int get() = if (sound) volume else 0
}

/** Kept on this device only (a TV in the living room and one in a bedroom may well want different answers). */
class TrailerPreferencesRepository(context: Context) {

    private val store = context.applicationContext.trailerPreferencesDataStore

    /** Null until read from disk, so a trailer never starts before it is known that it may. */
    val preferences: StateFlow<TrailerPreferences?> = store.data
        .map { TrailerPreferences(autoplay = it[AUTOPLAY] ?: !trailersMayStayGrey, sound = it[SOUND] ?: true, volume = (it[VOLUME] ?: 100).coerceIn(MIN_VOLUME, 100)) }
        .catch { emit(TrailerPreferences()) }
        .stateIn(CoroutineScope(SupervisorJob() + Dispatchers.IO), SharingStarted.Eagerly, null)

    suspend fun setAutoplay(on: Boolean) { store.edit { it[AUTOPLAY] = on } }

    suspend fun setSound(on: Boolean) { store.edit { it[SOUND] = on } }

    /** Added to what is stored, not to what is on the screen: that is a moment behind, and quick presses would be lost. */
    suspend fun changeVolume(by: Int) = withContext(Dispatchers.IO) {
        store.edit { it[VOLUME] = ((it[VOLUME] ?: 100) + by).coerceIn(MIN_VOLUME, 100) }
        Unit
    }

    companion object {
        /** Lower than this is what turning the sound off is for. */
        const val MIN_VOLUME = 10

        private val AUTOPLAY = booleanPreferencesKey("autoplay")
        private val SOUND = booleanPreferencesKey("sound")
        private val VOLUME = intPreferencesKey("volume")
    }
}
