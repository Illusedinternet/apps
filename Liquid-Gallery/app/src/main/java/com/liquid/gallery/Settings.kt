package com.liquid.gallery

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.liquid.gallery.ui.ThemeMode

/** Настройки галереи. Каждое изменение сразу сохраняется. */
class Settings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    val ai: SharedPreferences = context.getSharedPreferences("ai", Context.MODE_PRIVATE)

    private inner class Saved<T>(initial: T, val write: SharedPreferences.Editor.(T) -> Unit) {
        private var state by mutableStateOf(initial)
        operator fun getValue(owner: Any?, property: kotlin.reflect.KProperty<*>) = state
        operator fun setValue(owner: Any?, property: kotlin.reflect.KProperty<*>, value: T) {
            state = value
            prefs.edit().apply { write(value) }.apply()
        }
    }

    private fun int(key: String, default: Int) = Saved(prefs.getInt(key, default)) { putInt(key, it) }
    private fun flag(key: String, default: Boolean) = Saved(prefs.getBoolean(key, default)) { putBoolean(key, it) }

    private var themeIndex by int("theme", 0)
    var theme: ThemeMode
        get() = ThemeMode.entries[themeIndex.coerceIn(0, 2)]
        set(value) { themeIndex = value.ordinal }

    var columns by int("columns", 3)
    var newestAtBottom by flag("newestBottom", true)
    var autoplay by flag("autoplay", true)
    var loop by flag("loop", true)
    var startMuted by flag("startMuted", false)
    var slideSeconds by int("slide", 3)
    var smartSearch by flag("smartSearch", false)
    var descriptions by flag("descriptions", false)

    private var keyState by mutableStateOf(ai.getString("pollinations", "").orEmpty())
    var apiKey: String
        get() = keyState
        set(value) { keyState = value.trim(); ai.edit().putString("pollinations", keyState).apply() }
}
