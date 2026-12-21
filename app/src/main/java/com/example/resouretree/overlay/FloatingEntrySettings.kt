package com.example.resouretree.overlay

import android.content.Context
import androidx.core.content.edit
import kotlin.math.roundToInt

/** Shares the existing position preferences; size changes never touch resource data. */
class FloatingEntrySettings(context: Context) {
    val preferences = context.applicationContext.getSharedPreferences("floating-entry", Context.MODE_PRIVATE)
    var wheelEnabled: Boolean
        get() = preferences.getBoolean(KEY_WHEEL, false)
        set(enabled) { preferences.edit { putBoolean(KEY_WHEEL, enabled) } }

    val sizeDp: Int get() = normalize(preferences.getInt(KEY_SIZE, DEFAULT_SIZE))

    fun setSize(value: Float): Int = normalize(value.roundToInt()).also { size ->
        preferences.edit { putInt(KEY_SIZE, size) }
    }

    companion object {
        const val KEY_WHEEL = "radial-menu"
        const val KEY_SIZE = "size-dp"
        const val MIN_SIZE = 36
        const val MAX_SIZE = 96
        const val DEFAULT_SIZE = 56
        fun normalize(value: Int): Int = (MIN_SIZE + ((value.coerceIn(MIN_SIZE, MAX_SIZE) - MIN_SIZE) / 4f).roundToInt() * 4)
            .coerceIn(MIN_SIZE, MAX_SIZE)
    }
}
