package com.mangotv.app.data.layout

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangotv.app.MangoTvApplication
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Settings > Layout: the modern pages, or the ones the app had before them. */
enum class LayoutChoice { MODERN, ORIGINAL }

/**
 * Which layout this TV shows. Kept on this device only, not in the account (as on the web app). SharedPreferences and not DataStore like the other settings:
 * the first picture on the screen depends on it, so it has to be known before that is drawn, and reading this one small file takes no waiting.
 */
class LayoutPreferencesRepository(context: Context) {
    private val store = context.applicationContext.getSharedPreferences("arc_layout_preferences", Context.MODE_PRIVATE)

    private val _choice = MutableStateFlow(if (store.getString(KEY, null) == LayoutChoice.ORIGINAL.name) LayoutChoice.ORIGINAL else LayoutChoice.MODERN)
    val choice: StateFlow<LayoutChoice> = _choice.asStateFlow()

    fun set(choice: LayoutChoice) {
        _choice.value = choice
        store.edit().putString(KEY, choice.name).apply()
    }

    private companion object {
        const val KEY = "layout"
    }
}

/** True while the person has chosen the original layout in Settings > Layout; a screen that uses it changes the moment the choice does. */
@Composable
fun isOriginalLayout(): Boolean {
    val context = LocalContext.current
    val repository = remember { (context.applicationContext as MangoTvApplication).container.layoutPreferencesRepository }
    val choice by repository.choice.collectAsStateWithLifecycle()
    return choice == LayoutChoice.ORIGINAL
}
