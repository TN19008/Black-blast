package com.blackblast.agent.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Application settings persisted in DataStore. */
data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val overlayAlpha: Float = 0.92f,
    val overlaySize: Int = 1,          // 0 small, 1 medium, 2 large
    val autoPerformance: Boolean = false,
    val activeProfileId: Long = 0L,
    val onboardingDone: Boolean = false,
    val language: String = "fa",
    /** Screen metrics the tray points were captured with (validation). */
    val calibScreenW: Int = 0,
    val calibScreenH: Int = 0,
    val calibRotation: Int = 0,
    /** HTTPS endpoint for report upload; empty = not configured. */
    val reportEndpoint: String = "",
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val ALPHA = floatPreferencesKey("overlay_alpha")
        val SIZE = intPreferencesKey("overlay_size")
        val AUTO = booleanPreferencesKey("auto_performance")
        val ACTIVE_PROFILE = longPreferencesKey("active_profile")
        val ONBOARDING = booleanPreferencesKey("onboarding_done")
        val LANG = stringPreferencesKey("language")
        val CALIB_W = intPreferencesKey("calib_screen_w")
        val CALIB_H = intPreferencesKey("calib_screen_h")
        val CALIB_ROT = intPreferencesKey("calib_rotation")
        val REPORT_ENDPOINT = stringPreferencesKey("report_endpoint")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            theme = runCatching { ThemeMode.valueOf(p[Keys.THEME] ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM),
            overlayAlpha = p[Keys.ALPHA] ?: 0.92f,
            overlaySize = p[Keys.SIZE] ?: 1,
            autoPerformance = p[Keys.AUTO] ?: false,
            activeProfileId = p[Keys.ACTIVE_PROFILE] ?: 0L,
            onboardingDone = p[Keys.ONBOARDING] ?: false,
            language = p[Keys.LANG] ?: "fa",
            calibScreenW = p[Keys.CALIB_W] ?: 0,
            calibScreenH = p[Keys.CALIB_H] ?: 0,
            calibRotation = p[Keys.CALIB_ROT] ?: 0,
            reportEndpoint = p[Keys.REPORT_ENDPOINT] ?: "",
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setTheme(mode: ThemeMode) = context.dataStore.edit { it[Keys.THEME] = mode.name }
    suspend fun setOverlayAlpha(value: Float) = context.dataStore.edit { it[Keys.ALPHA] = value }
    suspend fun setOverlaySize(value: Int) = context.dataStore.edit { it[Keys.SIZE] = value }
    suspend fun setAutoPerformance(value: Boolean) = context.dataStore.edit { it[Keys.AUTO] = value }
    suspend fun setActiveProfile(id: Long) = context.dataStore.edit { it[Keys.ACTIVE_PROFILE] = id }
    suspend fun setOnboardingDone(done: Boolean) = context.dataStore.edit { it[Keys.ONBOARDING] = done }
    suspend fun setLanguage(lang: String) = context.dataStore.edit { it[Keys.LANG] = lang }

    suspend fun setReportEndpoint(endpoint: String) =
        context.dataStore.edit { it[Keys.REPORT_ENDPOINT] = endpoint }

    /** Persists the screen metrics the tray points were captured with. */
    suspend fun setCalibrationMetrics(w: Int, h: Int, rotation: Int) =
        context.dataStore.edit {
            it[Keys.CALIB_W] = w
            it[Keys.CALIB_H] = h
            it[Keys.CALIB_ROT] = rotation
        }
}
