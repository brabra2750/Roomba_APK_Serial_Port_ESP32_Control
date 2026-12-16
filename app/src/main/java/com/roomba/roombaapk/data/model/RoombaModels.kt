package com.roomba.roombaapk.data.model

import androidx.compose.ui.graphics.Color

enum class RoombaStatus(
    val apiValue: String,
    val label: String,
    val defaultSubtitle: String,
    val accentColor: Color,
    val gifAssetUri: String
) {
    OFFLINE("offline", "Hors-ligne", "Roomba introuvable — vérifiez l'ESP32 et le Wi-Fi", Color(0xFF94A3B8), "file:///android_asset/gifs/roomba_offline.gif"),
    ONLINE("online", "En ligne", "Connecté et prêt à nettoyer", Color(0xFF10B981), "file:///android_asset/gifs/roomba_online.gif"),
    IDLE("idle", "En veille", "Mode économie d'énergie actif", Color(0xFF818CF8), "file:///android_asset/gifs/roomba_idle.gif"),
    CLEANING("cleaning", "Nettoyage", "Cycle de nettoyage automatique en cours", Color(0xFF06B6D4), "file:///android_asset/gifs/roomba_cleaning.gif"),
    PAUSED("paused", "En pause", "Nettoyage suspendu — prêt à reprendre", Color(0xFFF59E0B), "file:///android_asset/gifs/roomba_paused.gif"),
    CHARGING("charging", "En charge", "Sur la station d'accueil", Color(0xFF22C55E), "file:///android_asset/gifs/roomba_charging.gif"),
    RETURNING("returning", "Retour base", "Recherche de la station de charge", Color(0xFF3B82F6), "file:///android_asset/gifs/roomba_returning.gif"),
    ERROR("error", "Problème", "Une intervention est requise sur le Roomba", Color(0xFFEF4444), "file:///android_asset/gifs/roomba_error.gif");

    companion object {
        fun fromApi(value: String?): RoombaStatus {
            val normalized = value?.trim()?.lowercase() ?: return OFFLINE
            return entries.firstOrNull { it.apiValue == normalized } ?: when (normalized) {
                "ready", "connected" -> ONLINE
                "sleep", "sleeping", "standby" -> IDLE
                "clean", "spot", "running" -> CLEANING
                "pause" -> PAUSED
                "charge", "docked" -> CHARGING
                "dock", "docking", "homing" -> RETURNING
                "fault", "problem", "stuck" -> ERROR
                else -> OFFLINE
            }
        }
    }
}

enum class ThemeMode(val storageValue: String, val label: String, val description: String) {
    AUTO("auto", "Auto", "Suit le thème du système Android"),
    LIGHT("light", "Clair", "Interface lumineuse haute lisibilité"),
    DARK("dark", "Sombre", "Interface sombre adaptée à la nuit")
}

enum class SuctionPower(val apiValue: String, val label: String, val pwmPercent: Int) {
    ECO("eco", "Éco", 50),
    STANDARD("standard", "Standard", 75),
    TURBO("turbo", "Turbo", 100);

    companion object {
        fun fromApi(value: String?): SuctionPower =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: STANDARD
    }
}

enum class DriveControlMode(val storageValue: String, val label: String) {
    DPAD("dpad", "D-Pad"),
    JOYSTICK("joystick", "Joystick");

    companion object {
        fun fromStorage(value: String?): DriveControlMode =
            entries.firstOrNull { it.storageValue == value } ?: DPAD
    }
}

enum class CleanMode(val apiValue: String, val label: String) {
    CLEAN("clean", "Auto"),
    SPOT("spot", "Zone (Spot)")
}

data class RoombaSensors(
    val bumperLeft: Boolean = false,
    val bumperRight: Boolean = false,
    val cliffLeft: Boolean = false,
    val cliffFrontLeft: Boolean = false,
    val cliffFrontRight: Boolean = false,
    val cliffRight: Boolean = false,
    val wheelDropLeft: Boolean = false,
    val wheelDropRight: Boolean = false,
    val dirtDetect: Boolean = false,
    val leftWheelOvercurrent: Boolean = false,
    val rightWheelOvercurrent: Boolean = false,
    val mainBrushOvercurrent: Boolean = false,
    val sideBrushOvercurrent: Boolean = false
) {
    val anyCliff: Boolean get() = cliffLeft || cliffFrontLeft || cliffFrontRight || cliffRight
    val anyWheelDrop: Boolean get() = wheelDropLeft || wheelDropRight
    val anyBumper: Boolean get() = bumperLeft || bumperRight
    val anyOvercurrent: Boolean
        get() = leftWheelOvercurrent || rightWheelOvercurrent || mainBrushOvercurrent || sideBrushOvercurrent
}

data class RoombaState(
    val status: RoombaStatus = RoombaStatus.OFFLINE,
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val isDocked: Boolean = false,
    val voltageMv: Int = 0,
    val currentMa: Int = 0,
    val temperatureC: Int = 0,
    val capacityMah: Int = 0,
    val wifiRssi: Int = 0,
    val espIp: String = "192.168.1.50",
    val espPort: Int = 80,
    val espUptimeSec: Long = 0,
    val espFirmware: String = "Version inconnue",
    val otaEnabled: Boolean = false,
    val roombaModel: String = "iRobot Roomba 600/800",
    val binFull: Boolean = false,
    val errorCode: Int = 0,
    val errorEventId: Int = 0,
    val errorMessage: String? = null,
    val lastErrorEventId: Int = 0,
    val lastErrorCode: Int = 0,
    val lastErrorMessage: String? = null,
    val suctionPower: SuctionPower = SuctionPower.STANDARD,
    val vacuumOn: Boolean = false,
    val mainBrushOn: Boolean = false,
    val sideBrushOn: Boolean = false,
    val activeCleanSeconds: Int = 0,
    val activeCleanAreaM2: Float = 0f,
    val totalCleanRuns: Int = 0,
    val totalCleanHours: Float = 0f,
    val totalCleanAreaM2: Int = 0,
    val lastCycleId: String? = null,
    val lastCycleDurationSec: Int = 0,
    val lastCycleAreaM2: Float = 0f,
    val lastCycleBatteryDelta: Int = 0,
    val lastCycleStatus: String = "Terminé",
    val lastCycleError: String? = null,
    val sensors: RoombaSensors = RoombaSensors(),
    val latencyMs: Long? = null,
    val lastUpdatedMillis: Long = 0L,
    val lastActionFeedback: String? = null
)

data class CleaningLogEntry(
    val id: String,
    val timestampLabel: String,
    val modeLabel: String,
    val durationSec: Int,
    val areaM2: Float,
    val batteryDelta: Int,
    val statusLabel: String,
    val isSuccess: Boolean = true,
    val timestampMillis: Long = System.currentTimeMillis(),
    val errorMessage: String? = null
)

data class CleaningSchedule(
    val id: String,
    val hour: Int,
    val minute: Int,
    val days: Set<Int>,
    val mode: CleanMode = CleanMode.CLEAN,
    val suctionPower: SuctionPower = SuctionPower.STANDARD,
    val enabled: Boolean = true
)

data class AppSettings(
    val espHost: String = "192.168.1.50",
    val espPort: Int = 80,
    val apiToken: String = "",
    val pollingIntervalSec: Int = 2,
    val themeMode: ThemeMode = ThemeMode.AUTO,
    val hapticEnabled: Boolean = true,
    val autoWakeBeforeClean: Boolean = true,
    val keepScreenOnManual: Boolean = true,
    val manualSpeedMmSec: Int = 220,
    val driveControlMode: DriveControlMode = DriveControlMode.DPAD,
    val autoSyncMinutes: Int = 15,
    val notificationsEnabled: Boolean = true,
    val showNotificationsWhileAppOpen: Boolean = true,
    val lowBatteryAlertEnabled: Boolean = true,
    val lowBatteryThresholdPercent: Int = 20,
    val automaticSchedulesEnabled: Boolean = false,
    val backgroundMonitoringEnabled: Boolean = false,
    val hasCompletedFirstUse: Boolean = false
) {
    val baseUrl: String
        get() {
            val cleanHost = espHost.trim()
                .removePrefix("http://")
                .removePrefix("https://")
                .trimEnd('/')
            return "http://$cleanHost:$espPort"
        }
}
