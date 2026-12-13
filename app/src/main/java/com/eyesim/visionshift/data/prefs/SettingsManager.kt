package com.eyesim.visionshift.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class CameraResolution(val width: Int, val height: Int, val label: String) {
    HD_720P(1280, 720, "720p (HD)"),
    FHD_1080P(1920, 1080, "1080p (Full HD)");

    companion object {
        fun fromName(name: String?): CameraResolution {
            return entries.firstOrNull { it.name == name } ?: HD_720P
        }
    }
}

data class AppSettings(
    val resolution: CameraResolution = CameraResolution.HD_720P,
    val shutterSoundEnabled: Boolean = true,
    val gridLinesEnabled: Boolean = false,
    val autoOpenPreview: Boolean = true,
    val watermarkEnabled: Boolean = true
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "eyesim_settings")

/**
 * Persists user camera and app preferences via Jetpack DataStore.
 */
class SettingsManager(private val context: Context) {

    private object Keys {
        val RESOLUTION = stringPreferencesKey("camera_resolution")
        val SHUTTER_SOUND = booleanPreferencesKey("shutter_sound")
        val GRID_LINES = booleanPreferencesKey("grid_lines")
        val AUTO_PREVIEW = booleanPreferencesKey("auto_preview")
        val WATERMARK = booleanPreferencesKey("watermark_enabled")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            resolution = CameraResolution.fromName(prefs[Keys.RESOLUTION]),
            shutterSoundEnabled = prefs[Keys.SHUTTER_SOUND] ?: true,
            gridLinesEnabled = prefs[Keys.GRID_LINES] ?: false,
            autoOpenPreview = prefs[Keys.AUTO_PREVIEW] ?: true,
            watermarkEnabled = prefs[Keys.WATERMARK] ?: true
        )
    }

    suspend fun setResolution(resolution: CameraResolution) {
        context.dataStore.edit { it[Keys.RESOLUTION] = resolution.name }
    }

    suspend fun setShutterSound(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHUTTER_SOUND] = enabled }
    }

    suspend fun setGridLines(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GRID_LINES] = enabled }
    }

    suspend fun setAutoPreview(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PREVIEW] = enabled }
    }

    suspend fun setWatermark(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WATERMARK] = enabled }
    }
}
