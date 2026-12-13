package com.roomba.roombaapk.data.repository

import com.roomba.roombaapk.data.model.CleaningLogEntry
import com.roomba.roombaapk.data.model.RoombaSensors
import com.roomba.roombaapk.data.model.RoombaState
import com.roomba.roombaapk.data.model.RoombaStatus
import com.roomba.roombaapk.data.model.SuctionPower
import kotlin.math.roundToInt
import kotlin.random.Random

class DemoRoombaSimulator {

    private var state = RoombaState(
        status = RoombaStatus.ONLINE,
        batteryPercent = 86,
        isCharging = false,
        isDocked = false,
        voltageMv = 15840,
        currentMa = -180,
        temperatureC = 26,
        capacityMah = 2580,
        wifiRssi = -54,
        espIp = "192.168.1.50 (Démo)",
        espPort = 80,
        espUptimeSec = 14820L,
        espFirmware = "ESP32-OI v1.4.2-demo",
        roombaModel = "iRobot Roomba 675 (Simulé)",
        binFull = false,
        errorCode = 0,
        errorMessage = null,
        suctionPower = SuctionPower.STANDARD,
        mainBrushOn = false,
        sideBrushOn = false,
        activeCleanSeconds = 0,
        activeCleanAreaM2 = 0f,
        totalCleanRuns = 42,
        totalCleanHours = 38.5f,
        totalCleanAreaM2 = 1480,
        sensors = RoombaSensors(),
        latencyMs = 14L,
        lastUpdatedMillis = System.currentTimeMillis(),
        isDemo = true
    )

    private val logs = mutableListOf(
        CleaningLogEntry(
            id = "log-1",
            timestampLabel = "Aujourd'hui • 09:30",
            modeLabel = "Auto",
            durationSec = 2420,
            areaM2 = 44.5f,
            batteryDelta = -38,
            statusLabel = "Terminé",
            isSuccess = true
        ),
        CleaningLogEntry(
            id = "log-2",
            timestampLabel = "Hier • 18:15",
            modeLabel = "Zone (Spot)",
            durationSec = 310,
            areaM2 = 6.2f,
            batteryDelta = -9,
            statusLabel = "Terminé",
            isSuccess = true
        ),
        CleaningLogEntry(
            id = "log-3",
            timestampLabel = "Il y a 2 jours • 09:30",
            modeLabel = "Auto",
            durationSec = 1650,
            areaM2 = 29.0f,
            batteryDelta = -22,
            statusLabel = "Bac plein",
            isSuccess = false
        )
    )

    fun currentState(): RoombaState = state

    fun currentLogs(): List<CleaningLogEntry> = logs.toList()

    fun tick(elapsedSec: Int): RoombaState {
        val nextUptime = state.espUptimeSec + elapsedSec
        val jitterRssi = (-58..-50).random()
        val latency = (9L..22L).random()

        state = when (state.status) {
            RoombaStatus.OFFLINE -> state.copy(
                latencyMs = null,
                wifiRssi = 0,
                currentMa = 0,
                mainBrushOn = false,
                sideBrushOn = false,
                lastUpdatedMillis = System.currentTimeMillis()
            )

            RoombaStatus.CLEANING -> {
                val newSeconds = state.activeCleanSeconds + elapsedSec
                val areaGain = when (state.suctionPower) {
                    SuctionPower.ECO -> 0.018f
                    SuctionPower.STANDARD -> 0.021f
                    SuctionPower.TURBO -> 0.023f
                } * elapsedSec
                val drainTick = if (newSeconds % 18 < elapsedSec) 1 else 0
                val newBattery = (state.batteryPercent - drainTick).coerceAtLeast(8)
                val dirt = Random.nextFloat() < 0.25f
                val bumpL = Random.nextFloat() < 0.12f
                val bumpR = !bumpL && Random.nextFloat() < 0.12f
                state.copy(
                    batteryPercent = newBattery,
                    voltageMv = 13800 + newBattery * 24,
                    currentMa = -(1150 + state.suctionPower.pwmPercent * 8),
                    temperatureC = 31 + (state.suctionPower.ordinal * 2),
                    capacityMah = (3000 * newBattery) / 100,
                    espUptimeSec = nextUptime,
                    wifiRssi = jitterRssi,
                    activeCleanSeconds = newSeconds,
                    activeCleanAreaM2 = state.activeCleanAreaM2 + areaGain,
                    sensors = RoombaSensors(
                        bumperLeft = bumpL,
                        bumperRight = bumpR,
                        dirtDetect = dirt
                    ),
                    latencyMs = latency,
                    lastUpdatedMillis = System.currentTimeMillis()
                )
            }

            RoombaStatus.CHARGING -> {
                val gain = if (nextUptime % 8 < elapsedSec && state.batteryPercent < 100) 1 else 0
                val newBattery = (state.batteryPercent + gain).coerceAtMost(100)
                state.copy(
                    batteryPercent = newBattery,
                    isCharging = newBattery < 100,
                    isDocked = true,
                    voltageMv = 14400 + newBattery * 26,
                    currentMa = if (newBattery < 100) 1250 else 80,
                    temperatureC = if (newBattery < 100) 29 else 24,
                    capacityMah = (3000 * newBattery) / 100,
                    espUptimeSec = nextUptime,
                    wifiRssi = jitterRssi,
                    mainBrushOn = false,
                    sideBrushOn = false,
                    sensors = RoombaSensors(),
                    latencyMs = latency,
                    lastUpdatedMillis = System.currentTimeMillis()
                )
            }

            RoombaStatus.RETURNING -> {
                val nextBattery = (state.batteryPercent).coerceAtLeast(5)
                state.copy(
                    batteryPercent = nextBattery,
                    espUptimeSec = nextUptime,
                    wifiRssi = jitterRssi,
                    currentMa = -650,
                    mainBrushOn = false,
                    sideBrushOn = true,
                    latencyMs = latency,
                    lastUpdatedMillis = System.currentTimeMillis()
                )
            }

            else -> state.copy(
                espUptimeSec = nextUptime,
                wifiRssi = jitterRssi,
                currentMa = if (state.status == RoombaStatus.IDLE) -45 else -160,
                temperatureC = 25,
                sensors = RoombaSensors(),
                latencyMs = latency,
                lastUpdatedMillis = System.currentTimeMillis()
            )
        }
        return state
    }

    fun applyCommand(command: String, suction: SuctionPower? = null): Pair<RoombaState, String> {
        val nextSuction = suction ?: state.suctionPower
        val feedback: String
        state = when (command.lowercase()) {
            "clean", "spot" -> {
                val label = if (command.lowercase() == "spot") "Zone (Spot)" else "Nettoyage auto"
                feedback = "$label démarré (${nextSuction.label})"
                state.copy(
                    status = RoombaStatus.CLEANING,
                    isCharging = false,
                    isDocked = false,
                    errorCode = 0,
                    errorMessage = null,
                    suctionPower = nextSuction,
                    mainBrushOn = true,
                    sideBrushOn = true,
                    activeCleanSeconds = if (state.status == RoombaStatus.PAUSED) state.activeCleanSeconds else 0,
                    activeCleanAreaM2 = if (state.status == RoombaStatus.PAUSED) state.activeCleanAreaM2 else 0f
                )
            }

            "pause" -> {
                feedback = "Nettoyage mis en pause"
                state.copy(
                    status = RoombaStatus.PAUSED,
                    mainBrushOn = false,
                    sideBrushOn = false
                )
            }

            "resume" -> {
                feedback = "Reprise du nettoyage"
                state.copy(
                    status = RoombaStatus.CLEANING,
                    mainBrushOn = true,
                    sideBrushOn = true
                )
            }

            "dock" -> {
                archiveActiveSessionIfAny("Retour base")
                feedback = "Retour vers la base de charge"
                state.copy(
                    status = RoombaStatus.RETURNING,
                    mainBrushOn = false,
                    sideBrushOn = true,
                    errorCode = 0,
                    errorMessage = null
                )
            }

            "stop" -> {
                archiveActiveSessionIfAny("Arrêté")
                feedback = "Moteurs arrêtés — Roomba prêt"
                state.copy(
                    status = RoombaStatus.ONLINE,
                    mainBrushOn = false,
                    sideBrushOn = false
                )
            }

            "sleep" -> {
                archiveActiveSessionIfAny("Veille")
                feedback = "Roomba mis en veille"
                state.copy(
                    status = RoombaStatus.IDLE,
                    mainBrushOn = false,
                    sideBrushOn = false
                )
            }

            "wake" -> {
                feedback = "Roomba réveillé"
                state.copy(
                    status = RoombaStatus.ONLINE,
                    errorCode = 0,
                    errorMessage = null
                )
            }

            "locate" -> {
                feedback = "Signal sonore émis par le Roomba !"
                state
            }

            "reboot_esp" -> {
                feedback = "ESP32 redémarré (simulé)"
                state.copy(
                    espUptimeSec = 2L,
                    status = RoombaStatus.ONLINE
                )
            }

            else -> {
                feedback = "Commande envoyée : $command"
                state
            }
        }
        return state.copy(lastUpdatedMillis = System.currentTimeMillis()) to feedback
    }

    fun setSuction(suction: SuctionPower): RoombaState {
        state = state.copy(suctionPower = suction)
        return state
    }

    fun setBrushes(main: Boolean, side: Boolean): RoombaState {
        state = state.copy(mainBrushOn = main, sideBrushOn = side)
        return state
    }

    fun setMotors(main: Boolean, side: Boolean, vacuum: Boolean): RoombaState {
        state = state.copy(mainBrushOn = main, sideBrushOn = side, vacuumOn = vacuum)
        return state
    }

    fun forceStatus(target: RoombaStatus): RoombaState {
        state = when (target) {
            RoombaStatus.OFFLINE -> state.copy(
                status = RoombaStatus.OFFLINE,
                wifiRssi = 0,
                latencyMs = null,
                mainBrushOn = false,
                sideBrushOn = false,
                errorCode = 0,
                errorMessage = null
            )

            RoombaStatus.ONLINE -> state.copy(
                status = RoombaStatus.ONLINE,
                wifiRssi = -53,
                latencyMs = 12L,
                isCharging = false,
                isDocked = false,
                mainBrushOn = false,
                sideBrushOn = false,
                errorCode = 0,
                errorMessage = null
            )

            RoombaStatus.IDLE -> state.copy(
                status = RoombaStatus.IDLE,
                wifiRssi = -56,
                latencyMs = 15L,
                isCharging = false,
                mainBrushOn = false,
                sideBrushOn = false,
                errorCode = 0,
                errorMessage = null
            )

            RoombaStatus.CLEANING -> state.copy(
                status = RoombaStatus.CLEANING,
                wifiRssi = -55,
                latencyMs = 14L,
                isCharging = false,
                isDocked = false,
                mainBrushOn = true,
                sideBrushOn = true,
                errorCode = 0,
                errorMessage = null
            )

            RoombaStatus.PAUSED -> state.copy(
                status = RoombaStatus.PAUSED,
                wifiRssi = -54,
                latencyMs = 13L,
                mainBrushOn = false,
                sideBrushOn = false,
                errorCode = 0,
                errorMessage = null
            )

            RoombaStatus.CHARGING -> state.copy(
                status = RoombaStatus.CHARGING,
                wifiRssi = -51,
                latencyMs = 11L,
                isCharging = true,
                isDocked = true,
                mainBrushOn = false,
                sideBrushOn = false,
                errorCode = 0,
                errorMessage = null
            )

            RoombaStatus.RETURNING -> state.copy(
                status = RoombaStatus.RETURNING,
                wifiRssi = -54,
                latencyMs = 15L,
                isCharging = false,
                isDocked = false,
                mainBrushOn = false,
                sideBrushOn = true,
                errorCode = 0,
                errorMessage = null
            )

            RoombaStatus.ERROR -> state.copy(
                status = RoombaStatus.ERROR,
                wifiRssi = -57,
                latencyMs = 18L,
                mainBrushOn = false,
                sideBrushOn = false,
                errorCode = 2,
                errorMessage = "Brosse principale bloquée — vérifiez le rouleau",
                sensors = state.sensors.copy(wheelDropLeft = true)
            )
        }
        return state.copy(lastUpdatedMillis = System.currentTimeMillis())
    }

    fun resetStats() {
        logs.clear()
        state = state.copy(
            totalCleanRuns = 0,
            totalCleanHours = 0f,
            totalCleanAreaM2 = 0,
            activeCleanSeconds = 0,
            activeCleanAreaM2 = 0f
        )
    }

    private fun archiveActiveSessionIfAny(resultLabel: String) {
        if (state.activeCleanSeconds >= 5) {
            val addedRuns = state.totalCleanRuns + 1
            val addedArea = state.totalCleanAreaM2 + state.activeCleanAreaM2.roundToInt()
            val addedHours = state.totalCleanHours + (state.activeCleanSeconds / 3600f)
            logs.add(
                0,
                CleaningLogEntry(
                    id = "log-${System.currentTimeMillis()}",
                    timestampLabel = "À l'instant",
                    modeLabel = "Auto • ${state.suctionPower.label}",
                    durationSec = state.activeCleanSeconds,
                    areaM2 = state.activeCleanAreaM2,
                    batteryDelta = -((state.activeCleanSeconds / 60).coerceAtLeast(1)),
                    statusLabel = resultLabel,
                    isSuccess = true
                )
            )
            state = state.copy(
                totalCleanRuns = addedRuns,
                totalCleanAreaM2 = addedArea,
                totalCleanHours = addedHours,
                activeCleanSeconds = 0,
                activeCleanAreaM2 = 0f
            )
        }
    }
}
