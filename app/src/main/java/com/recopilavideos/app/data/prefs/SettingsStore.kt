package com.recopilavideos.app.data.prefs

import android.content.Context
import com.recopilavideos.app.data.model.SortOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val label: String) { SYSTEM("Según el sistema"), LIGHT("Claro"), DARK("Oscuro") }

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val gridView: Boolean = true,
    val sort: SortOrder = SortOrder.DATE_DESC,
    val autoUpload: Boolean = true,
    val wifiOnly: Boolean = false,
    /** Eliminar la copia temporal cuando YouTube confirma el procesado. Desactivado por defecto. */
    val autoDeleteTemp: Boolean = false,
    /** El usuario eligió "Configurar más tarde" en el asistente. */
    val setupPostponed: Boolean = false,
)

/** Preferencias no sensibles de la aplicación. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<UserSettings> = _state.asStateFlow()
    val current: UserSettings get() = _state.value

    @Synchronized
    fun update(transform: (UserSettings) -> UserSettings) {
        val s = transform(_state.value)
        prefs.edit()
            .putString("themeMode", s.themeMode.name)
            .putBoolean("dynamicColor", s.dynamicColor)
            .putBoolean("gridView", s.gridView)
            .putString("sort", s.sort.name)
            .putBoolean("autoUpload", s.autoUpload)
            .putBoolean("wifiOnly", s.wifiOnly)
            .putBoolean("autoDeleteTemp", s.autoDeleteTemp)
            .putBoolean("setupPostponed", s.setupPostponed)
            .apply()
        _state.value = s
    }

    private fun read() = UserSettings(
        themeMode = runCatching { ThemeMode.valueOf(prefs.getString("themeMode", null)!!) }.getOrDefault(ThemeMode.SYSTEM),
        dynamicColor = prefs.getBoolean("dynamicColor", false),
        gridView = prefs.getBoolean("gridView", true),
        sort = runCatching { SortOrder.valueOf(prefs.getString("sort", null)!!) }.getOrDefault(SortOrder.DATE_DESC),
        autoUpload = prefs.getBoolean("autoUpload", true),
        wifiOnly = prefs.getBoolean("wifiOnly", false),
        autoDeleteTemp = prefs.getBoolean("autoDeleteTemp", false),
        setupPostponed = prefs.getBoolean("setupPostponed", false),
    )
}
