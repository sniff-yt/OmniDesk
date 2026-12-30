package com.omnidesk.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

data class AppSettingsState(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val cursorSpeed: Float = 1.45f,
    val showFpsOverlay: Boolean = true,
)

class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("omnidesk_prefs", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettingsState> = _state.asStateFlow()

    private fun load(): AppSettingsState {
        val themeName = prefs.getString("theme_mode", AppThemeMode.SYSTEM.name)
        return AppSettingsState(
            themeMode = AppThemeMode.entries.firstOrNull { it.name == themeName } ?: AppThemeMode.SYSTEM,
            dynamicColor = prefs.getBoolean("dynamic_color", true),
            cursorSpeed = prefs.getFloat("cursor_speed", 1.45f),
            showFpsOverlay = prefs.getBoolean("show_fps", true),
        )
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString("theme_mode", mode.name).apply()
        _state.value = _state.value.copy(themeMode = mode)
    }

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean("dynamic_color", enabled).apply()
        _state.value = _state.value.copy(dynamicColor = enabled)
    }

    fun setCursorSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.6f, 3.0f)
        prefs.edit().putFloat("cursor_speed", clamped).apply()
        _state.value = _state.value.copy(cursorSpeed = clamped)
    }

    fun setShowFpsOverlay(show: Boolean) {
        prefs.edit().putBoolean("show_fps", show).apply()
        _state.value = _state.value.copy(showFpsOverlay = show)
    }
}
