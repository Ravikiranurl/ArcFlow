package com.arcflow.archiver.data

import android.content.Context
import com.arcflow.archiver.data.model.CompressionLevel
import com.arcflow.archiver.data.model.EngineSettings
import com.arcflow.archiver.ui.theme.ThemeMode

data class DisplaySettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val pureBlackDark: Boolean = false,
    val gridView: Boolean = false,
    val compactDensity: Boolean = false
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("arcflow_prefs", Context.MODE_PRIVATE)

    fun loadEngineSettings(): EngineSettings {
        val defaultWorkers = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
        val compressionName = prefs.getString("default_compression", CompressionLevel.BALANCED.name)
        val compression = CompressionLevel.entries.find { it.name == compressionName } ?: CompressionLevel.BALANCED
        return EngineSettings(
            workerThreads = prefs.getInt("worker_threads", defaultWorkers).coerceIn(1, 8),
            bufferSizeBytes = prefs.getInt("buffer_size_bytes", 256 * 1024).coerceIn(64 * 1024, 1024 * 1024),
            zipSlipProtection = prefs.getBoolean("zip_slip_guard", true),
            zipBombGuard = prefs.getBoolean("zip_bomb_guard", true),
            defaultCompression = compression,
            deleteAfterExtract = prefs.getBoolean("delete_after_extract", false),
            showHiddenFiles = prefs.getBoolean("show_hidden", false)
        )
    }

    fun saveEngineSettings(settings: EngineSettings) {
        prefs.edit()
            .putInt("worker_threads", settings.workerThreads)
            .putInt("buffer_size_bytes", settings.bufferSizeBytes)
            .putBoolean("zip_slip_guard", settings.zipSlipProtection)
            .putBoolean("zip_bomb_guard", settings.zipBombGuard)
            .putString("default_compression", settings.defaultCompression.name)
            .putBoolean("delete_after_extract", settings.deleteAfterExtract)
            .putBoolean("show_hidden", settings.showHiddenFiles)
            .apply()
    }

    fun loadDisplaySettings(): DisplaySettings {
        val themeName = prefs.getString("theme_mode", ThemeMode.SYSTEM.name)
        val theme = ThemeMode.entries.find { it.name == themeName } ?: ThemeMode.SYSTEM
        return DisplaySettings(
            themeMode = theme,
            dynamicColor = prefs.getBoolean("dynamic_color", true),
            pureBlackDark = prefs.getBoolean("pure_black", false),
            gridView = prefs.getBoolean("grid_view", false),
            compactDensity = prefs.getBoolean("compact_density", false)
        )
    }

    fun saveDisplaySettings(settings: DisplaySettings) {
        prefs.edit()
            .putString("theme_mode", settings.themeMode.name)
            .putBoolean("dynamic_color", settings.dynamicColor)
            .putBoolean("pure_black", settings.pureBlackDark)
            .putBoolean("grid_view", settings.gridView)
            .putBoolean("compact_density", settings.compactDensity)
            .apply()
    }
}
