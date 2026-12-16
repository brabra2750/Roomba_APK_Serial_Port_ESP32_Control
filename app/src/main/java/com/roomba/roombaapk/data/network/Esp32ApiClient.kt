package com.roomba.roombaapk.data.network

import com.roomba.roombaapk.data.model.AppSettings
import com.roomba.roombaapk.data.model.RoombaSensors
import com.roomba.roombaapk.data.model.RoombaState
import com.roomba.roombaapk.data.model.RoombaStatus
import com.roomba.roombaapk.data.model.SuctionPower
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

class Esp32ApiClient {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(3000, TimeUnit.MILLISECONDS)
        .writeTimeout(2500, TimeUnit.MILLISECONDS)
        .build()

    private val otaClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    suspend fun fetchStatus(settings: AppSettings): Result<RoombaState> = withContext(Dispatchers.IO) {
        runCatching {
            val startNs = System.nanoTime()
            val request = buildRequest(settings, "/api/status").get().build()
            client.newCall(request).execute().use { response ->
                val latencyMs = (System.nanoTime() - startNs) / 1_000_000L
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${response.message}")
                }
                parseStatusJson(body, settings, latencyMs)
            }
        }
    }

    suspend fun ping(settings: AppSettings): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val startNs = System.nanoTime()
            val request = buildRequest(settings, "/api/ping").get().build()
            client.newCall(request).execute().use { response ->
                val latencyMs = (System.nanoTime() - startNs) / 1_000_000L
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}")
                }
                latencyMs
            }
        }
    }

    suspend fun sendCommand(
        settings: AppSettings,
        command: String,
        suction: SuctionPower? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("cmd", command)
                if (suction != null) put("suction", suction.apiValue)
            }
            val request = buildRequest(settings, "/api/command")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${response.message}")
                }
                if (body.isNotBlank()) {
                    runCatching { JSONObject(body).optString("message", "OK") }.getOrDefault("OK")
                } else {
                    "OK"
                }
            }
        }
    }

    suspend fun sendDrive(
        settings: AppSettings,
        velocityMmPerSec: Int,
        radiusMm: Int
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("velocity", velocityMmPerSec.coerceIn(-500, 500))
                put("radius", radiusMm)
            }
            val request = buildRequest(settings, "/api/drive")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${response.message}")
                }
            }
        }
    }

    suspend fun sendMotors(
        settings: AppSettings,
        mainBrush: Boolean,
        sideBrush: Boolean,
        vacuumOn: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("main_brush", mainBrush)
                put("side_brush", sideBrush)
                put("vacuum_on", vacuumOn)
            }
            val request = buildRequest(settings, "/api/motors")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP " + response.code + ": " + response.message)
            }
        }
    }

    suspend fun uploadFirmware(settings: AppSettings, firmwareFile: File): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                check(firmwareFile.isFile && firmwareFile.length() > 0L) { "Fichier firmware vide." }
                val binaryMediaType = "application/octet-stream".toMediaType()
                val body = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart(
                        "firmware",
                        firmwareFile.name,
                        firmwareFile.asRequestBody(binaryMediaType)
                    )
                    .build()
                val request = buildRequest(settings, "/api/ota").post(body).build()
                otaClient.newCall(request).execute().use { response ->
                    val message = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val serverMessage = runCatching { JSONObject(message).optString("error") }
                            .getOrDefault(message)
                            .ifBlank { message }
                        error("OTA refusée (HTTP ${response.code}) : $serverMessage")
                    }
                }
            }
        }

    suspend fun resetStatistics(settings: AppSettings): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = "{}".toRequestBody(jsonMediaType)
            val request = buildRequest(settings, "/api/stats/reset")
                .post(payload)
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${response.message}")
                }
            }
        }
    }

    private fun buildRequest(settings: AppSettings, path: String): Request.Builder {
        val builder = Request.Builder().url("${settings.baseUrl}$path")
        if (settings.apiToken.isNotBlank()) {
            builder.header("Authorization", "Bearer ${settings.apiToken}")
        }
        return builder
    }

    private fun parseStatusJson(
        rawJson: String,
        settings: AppSettings,
        latencyMs: Long
    ): RoombaState {
        val json = JSONObject(rawJson)
        val sensorsObj = json.optJSONObject("sensors")
        val sensors = RoombaSensors(
            bumperLeft = sensorsObj?.optBoolean("bumper_left", false) ?: false,
            bumperRight = sensorsObj?.optBoolean("bumper_right", false) ?: false,
            cliffLeft = sensorsObj?.optBoolean("cliff_left", false) ?: false,
            cliffFrontLeft = sensorsObj?.optBoolean("cliff_front_left", false) ?: false,
            cliffFrontRight = sensorsObj?.optBoolean("cliff_front_right", false) ?: false,
            cliffRight = sensorsObj?.optBoolean("cliff_right", false) ?: false,
            wheelDropLeft = sensorsObj?.optBoolean("wheel_drop_left", false) ?: false,
            wheelDropRight = sensorsObj?.optBoolean("wheel_drop_right", false) ?: false,
            dirtDetect = sensorsObj?.optBoolean("dirt_detect", false) ?: false,
            leftWheelOvercurrent = sensorsObj?.optBoolean("left_wheel_overcurrent", false) ?: false,
            rightWheelOvercurrent = sensorsObj?.optBoolean("right_wheel_overcurrent", false) ?: false,
            mainBrushOvercurrent = sensorsObj?.optBoolean("main_brush_overcurrent", false) ?: false,
            sideBrushOvercurrent = sensorsObj?.optBoolean("side_brush_overcurrent", false) ?: false
        )

        val status = RoombaStatus.fromApi(json.optString("status", "online"))
        val errorCode = json.optInt("error_code", 0)
        val errorMsg = json.optString("error_message", "").takeIf { it.isNotBlank() }

        return RoombaState(
            status = if (errorCode != 0 && status != RoombaStatus.OFFLINE) RoombaStatus.ERROR else status,
            batteryPercent = json.optInt("battery", 0).coerceIn(0, 100),
            isCharging = json.optBoolean("charging", status == RoombaStatus.CHARGING),
            isDocked = json.optBoolean("docked", status == RoombaStatus.CHARGING),
            voltageMv = json.optInt("voltage_mv", 0),
            currentMa = json.optInt("current_ma", 0),
            temperatureC = json.optInt("temperature_c", 0),
            capacityMah = json.optInt("capacity_mah", 0),
            wifiRssi = json.optInt("wifi_rssi", -65),
            espIp = json.optString("ip", settings.espHost),
            espPort = settings.espPort,
            espUptimeSec = json.optLong("uptime_sec", 0L),
            espFirmware = json.optString("firmware", "Version inconnue"),
            otaEnabled = json.optBoolean("ota_enabled", false),
            roombaModel = json.optString("model", "iRobot Roomba"),
            binFull = json.optBoolean("bin_full", false),
            errorCode = errorCode,
            errorEventId = json.optInt("error_event_id", errorCode),
            errorMessage = errorMsg,
            lastErrorEventId = json.optInt("last_error_event_id", json.optInt("error_event_id", errorCode)),
            lastErrorCode = json.optInt("last_error_code", errorCode),
            lastErrorMessage = json.optString("last_error_message", "").takeIf { it.isNotBlank() } ?: errorMsg,
            suctionPower = SuctionPower.fromApi(json.optString("suction", "standard")),
            vacuumOn = json.optBoolean("vacuum_on", false),
            mainBrushOn = json.optBoolean("main_brush", status == RoombaStatus.CLEANING),
            sideBrushOn = json.optBoolean("side_brush", status == RoombaStatus.CLEANING),
            activeCleanSeconds = json.optInt("clean_seconds", 0),
            activeCleanAreaM2 = json.optDouble("clean_area_m2", 0.0).toFloat(),
            totalCleanRuns = json.optInt("total_runs", 0),
            totalCleanHours = json.optDouble("total_hours", 0.0).toFloat(),
            totalCleanAreaM2 = json.optInt("total_area_m2", 0),
            lastCycleId = json.optString("last_cycle_id").takeIf { it.isNotBlank() },
            lastCycleDurationSec = json.optInt("last_cycle_duration_sec", 0),
            lastCycleAreaM2 = json.optDouble("last_cycle_area_m2", 0.0).toFloat(),
            lastCycleBatteryDelta = json.optInt("last_cycle_battery_delta", 0),
            lastCycleStatus = json.optString("last_cycle_status", "Terminé"),
            lastCycleError = json.optString("last_cycle_error").takeIf { it.isNotBlank() },
            sensors = sensors,
            latencyMs = latencyMs,
            lastUpdatedMillis = System.currentTimeMillis()
        )
    }
}
