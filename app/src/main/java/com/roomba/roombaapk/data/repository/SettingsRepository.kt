package com.roomba.roombaapk.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.roomba.roombaapk.data.model.AppSettings
import com.roomba.roombaapk.data.model.CleanMode
import com.roomba.roombaapk.data.model.CleaningSchedule
import com.roomba.roombaapk.data.model.DriveControlMode
import com.roomba.roombaapk.data.model.SuctionPower
import com.roomba.roombaapk.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "roomba_settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val ESP_HOST = stringPreferencesKey("esp_host")
        val ESP_PORT = intPreferencesKey("esp_port")
        val API_TOKEN = stringPreferencesKey("api_token")
        val POLLING_INTERVAL = intPreferencesKey("polling_interval_sec")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        val AUTO_WAKE = booleanPreferencesKey("auto_wake_before_clean")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on_manual")
        val MANUAL_SPEED = intPreferencesKey("manual_speed_mm_sec")
        val DRIVE_CONTROL = stringPreferencesKey("drive_control_mode")
        val AUTO_SYNC_MINUTES = intPreferencesKey("auto_sync_minutes")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val SHOW_NOTIFICATIONS_WHILE_APP_OPEN = booleanPreferencesKey("show_notifications_while_app_open")
        val LOW_BATTERY_ALERT_ENABLED = booleanPreferencesKey("low_battery_alert_enabled")
        val LOW_BATTERY_THRESHOLD = intPreferencesKey("low_battery_threshold_percent")
        val AUTOMATIC_SCHEDULES_ENABLED = booleanPreferencesKey("automatic_schedules_enabled")
        val BACKGROUND_MONITORING_ENABLED = booleanPreferencesKey("background_monitoring_enabled")
        val FIRST_USE_COMPLETED = booleanPreferencesKey("first_use_completed")
        val SCHEDULES_JSON = stringPreferencesKey("schedules_json")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            espHost = prefs[Keys.ESP_HOST] ?: "192.168.1.50",
            espPort = prefs[Keys.ESP_PORT] ?: 80,
            apiToken = prefs[Keys.API_TOKEN] ?: "",
            pollingIntervalSec = prefs[Keys.POLLING_INTERVAL] ?: 2,
            themeMode = ThemeMode.entries.firstOrNull { it.storageValue == prefs[Keys.THEME_MODE] } ?: ThemeMode.AUTO,
            hapticEnabled = prefs[Keys.HAPTIC_ENABLED] ?: true,
            autoWakeBeforeClean = prefs[Keys.AUTO_WAKE] ?: true,
            keepScreenOnManual = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            manualSpeedMmSec = (prefs[Keys.MANUAL_SPEED] ?: 220).coerceIn(80, 450),
            driveControlMode = DriveControlMode.fromStorage(prefs[Keys.DRIVE_CONTROL]),
            autoSyncMinutes = (prefs[Keys.AUTO_SYNC_MINUTES] ?: 15).coerceIn(15, 1440),
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            showNotificationsWhileAppOpen = prefs[Keys.SHOW_NOTIFICATIONS_WHILE_APP_OPEN] ?: true,
            lowBatteryAlertEnabled = prefs[Keys.LOW_BATTERY_ALERT_ENABLED] ?: true,
            lowBatteryThresholdPercent = (prefs[Keys.LOW_BATTERY_THRESHOLD] ?: 20).coerceIn(5, 50),
            automaticSchedulesEnabled = prefs[Keys.AUTOMATIC_SCHEDULES_ENABLED] ?: false,
            backgroundMonitoringEnabled = prefs[Keys.BACKGROUND_MONITORING_ENABLED] ?: false,
            hasCompletedFirstUse = prefs[Keys.FIRST_USE_COMPLETED] ?: false
        )
    }

    val schedulesFlow: Flow<List<CleaningSchedule>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.SCHEDULES_JSON]
        val schedules = if (raw.isNullOrBlank()) defaultSchedules() else decodeSchedules(raw)
        // Retire the two sample schedules shipped by older versions on existing installs too.
        schedules.filterNot { it.id == "sched-morning" || it.id == "sched-weekend" }
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.storageValue }
    }

    suspend fun updateEspConnection(host: String, port: Int, token: String) {
        context.dataStore.edit {
            it[Keys.ESP_HOST] = host.trim().ifEmpty { "192.168.1.50" }
            it[Keys.ESP_PORT] = port.coerceIn(1, 65535)
            it[Keys.API_TOKEN] = token.trim()
        }
    }

    suspend fun updatePollingInterval(seconds: Int) {
        context.dataStore.edit { it[Keys.POLLING_INTERVAL] = seconds.coerceIn(1, 30) }
    }

    suspend fun updateManualSpeed(speedMmSec: Int) {
        context.dataStore.edit { it[Keys.MANUAL_SPEED] = speedMmSec.coerceIn(80, 450) }
    }

    suspend fun updateDriveControlMode(mode: DriveControlMode) {
        context.dataStore.edit { it[Keys.DRIVE_CONTROL] = mode.storageValue }
    }

    suspend fun updateAutoSyncMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.AUTO_SYNC_MINUTES] = minutes.coerceIn(15, 1440) }
    }

    suspend fun updateNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun updateShowNotificationsWhileAppOpen(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_NOTIFICATIONS_WHILE_APP_OPEN] = enabled }
    }

    suspend fun updateLowBatteryAlertEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LOW_BATTERY_ALERT_ENABLED] = enabled }
    }

    suspend fun updateLowBatteryThreshold(percent: Int) {
        context.dataStore.edit { it[Keys.LOW_BATTERY_THRESHOLD] = percent.coerceIn(5, 50) }
    }

    suspend fun updateAutomaticSchedulesEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTOMATIC_SCHEDULES_ENABLED] = enabled }
    }

    suspend fun updateBackgroundMonitoringEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BACKGROUND_MONITORING_ENABLED] = enabled }
    }

    suspend fun updateFirstUseCompleted() {
        context.dataStore.edit { it[Keys.FIRST_USE_COMPLETED] = true }
    }

    suspend fun updateHapticEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTIC_ENABLED] = enabled }
    }

    suspend fun updateAutoWake(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_WAKE] = enabled }
    }

    suspend fun updateKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun saveSchedules(schedules: List<CleaningSchedule>) {
        context.dataStore.edit { it[Keys.SCHEDULES_JSON] = encodeSchedules(schedules) }
    }

    suspend fun resetToDefaults() {
        context.dataStore.edit { preferences ->
            val firstUseCompleted = preferences[Keys.FIRST_USE_COMPLETED] ?: false
            preferences.clear()
            if (firstUseCompleted) preferences[Keys.FIRST_USE_COMPLETED] = true
        }
    }

    private fun defaultSchedules(): List<CleaningSchedule> = emptyList()

    private fun encodeSchedules(schedules: List<CleaningSchedule>): String {
        val arr = JSONArray()
        schedules.forEach { schedule ->
            val days = JSONArray()
            schedule.days.sorted().forEach(days::put)
            arr.put(JSONObject().apply {
                put("id", schedule.id)
                put("hour", schedule.hour)
                put("minute", schedule.minute)
                put("days", days)
                put("mode", schedule.mode.apiValue)
                put("suction", schedule.suctionPower.apiValue)
                put("enabled", schedule.enabled)
            })
        }
        return arr.toString()
    }

    private fun decodeSchedules(raw: String): List<CleaningSchedule> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val dayArray = obj.optJSONArray("days")
                val days = buildSet {
                    if (dayArray != null) for (j in 0 until dayArray.length()) add(dayArray.getInt(j))
                }
                add(CleaningSchedule(
                    id = obj.getString("id"),
                    hour = obj.getInt("hour"),
                    minute = obj.getInt("minute"),
                    days = days,
                    mode = if (obj.optString("mode") == CleanMode.SPOT.apiValue) CleanMode.SPOT else CleanMode.CLEAN,
                    suctionPower = SuctionPower.fromApi(obj.optString("suction")),
                    enabled = obj.optBoolean("enabled", true)
                ))
            }
        }
    }.getOrElse { defaultSchedules() }
}
