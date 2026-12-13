package com.roomba.roombaapk.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.roomba.roombaapk.data.local.CleaningCycleRepository
import com.roomba.roombaapk.data.model.AppSettings
import com.roomba.roombaapk.data.model.CleanMode
import com.roomba.roombaapk.data.model.CleaningLogEntry
import com.roomba.roombaapk.data.model.CleaningSchedule
import com.roomba.roombaapk.data.model.DriveControlMode
import com.roomba.roombaapk.data.model.RoombaState
import com.roomba.roombaapk.data.model.RoombaStatus
import com.roomba.roombaapk.data.model.SuctionPower
import com.roomba.roombaapk.data.model.ThemeMode
import com.roomba.roombaapk.data.network.AppUpdateInfo
import com.roomba.roombaapk.data.network.Esp32ApiClient
import com.roomba.roombaapk.data.network.GitHubUpdateRepository
import com.roomba.roombaapk.data.repository.CycleSyncResult
import com.roomba.roombaapk.data.repository.DemoRoombaSimulator
import com.roomba.roombaapk.data.repository.FirebaseCycleSyncRepository
import com.roomba.roombaapk.data.repository.HistorySyncScheduler
import com.roomba.roombaapk.data.repository.SettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RoombaViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val settingsRepository = SettingsRepository(application)
    private val apiClient = Esp32ApiClient()
    private val simulator = DemoRoombaSimulator()
    private val cycleRepository = CleaningCycleRepository(application)
    private val cloudRepository = FirebaseCycleSyncRepository(application)
    private val updateRepository = GitHubUpdateRepository(application)
    private val driveCommands = Channel<Pair<Int, Int>>(Channel.CONFLATED)
    private var speedSaveJob: Job? = null

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow.stateIn(
        viewModelScope, SharingStarted.Eagerly, AppSettings()
    )
    val schedules: StateFlow<List<CleaningSchedule>> = settingsRepository.schedulesFlow.stateIn(
        viewModelScope, SharingStarted.Eagerly, emptyList()
    )
    private val _settingsLoaded = MutableStateFlow(false)
    val settingsLoaded: StateFlow<Boolean> = _settingsLoaded.asStateFlow()

    private val _roombaState = MutableStateFlow(simulator.currentState())
    val roombaState: StateFlow<RoombaState> = _roombaState.asStateFlow()

    private val _cleaningLogs = MutableStateFlow(simulator.currentLogs())
    val cleaningLogs: StateFlow<List<CleaningLogEntry>> = _cleaningLogs.asStateFlow()

    private val _statusBannerMessage = MutableStateFlow<String?>(null)
    val statusBannerMessage: StateFlow<String?> = _statusBannerMessage.asStateFlow()

    private val _isTestingConnection = MutableStateFlow(false)
    val isTestingConnection: StateFlow<Boolean> = _isTestingConnection.asStateFlow()

    private val _connectionTestResult = MutableStateFlow<String?>(null)
    val connectionTestResult: StateFlow<String?> = _connectionTestResult.asStateFlow()

    private val _manualSpeedMmSec = MutableStateFlow(220)
    val manualSpeedMmSec: StateFlow<Int> = _manualSpeedMmSec.asStateFlow()

    private val _cloudEmail = MutableStateFlow(cloudRepository.currentEmail)
    val cloudEmail: StateFlow<String?> = _cloudEmail.asStateFlow()
    val cloudConfigured: Boolean = cloudRepository.isConfigured

    private val _syncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _syncing.asStateFlow()
    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage.asStateFlow()

    private val _checkingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _checkingUpdate.asStateFlow()
    private val _updateInfo = MutableStateFlow<AppUpdateInfo?>(null)
    val updateInfo: StateFlow<AppUpdateInfo?> = _updateInfo.asStateFlow()
    private val _updateMessage = MutableStateFlow<String?>(null)
    val updateMessage: StateFlow<String?> = _updateMessage.asStateFlow()

    init {
        viewModelScope.launch {
            settingsRepository.settingsFlow.collectLatest { current ->
                _settingsLoaded.value = true
                _manualSpeedMmSec.value = current.manualSpeedMmSec
                HistorySyncScheduler.schedule(app, current.autoSyncMinutes)
            }
        }
        viewModelScope.launch {
            cycleRepository.logs.collectLatest { stored ->
                if (!settings.value.demoMode) _cleaningLogs.value = stored
            }
        }
        viewModelScope.launch {
            cloudEmail.collectLatest { email ->
                if (email != null && cloudConfigured) {
                    cloudRepository.observeRemoteCycles()
                        .catch { failure ->
                            _syncMessage.value = "Écoute cloud interrompue : ${failure.localizedMessage}"
                        }
                        .collectLatest { remoteEntries ->
                            cycleRepository.mergeRemote(remoteEntries)
                        }
                }
            }
        }
        if (_cloudEmail.value != null && cloudConfigured) syncHistory()
        viewModelScope.launch {
            for ((velocity, radius) in driveCommands) {
                val currentSettings = settings.value
                if (currentSettings.demoMode) {
                    if (velocity == 0) showFeedback("Télécommande : arrêt")
                } else {
                    apiClient.sendDrive(currentSettings, velocity, radius)
                        .onFailure { showFeedback("Erreur pilotage : ${it.message}") }
                }
            }
        }
        startPollingLoop()
    }

    private fun startPollingLoop() {
        viewModelScope.launch {
            settings.collectLatest { currentSettings ->
                while (true) {
                    if (currentSettings.demoMode) {
                        _roombaState.value = simulator.tick(currentSettings.pollingIntervalSec).copy(
                            espIp = "${currentSettings.espHost} (Démo)",
                            espPort = currentSettings.espPort,
                            isDemo = true
                        )
                        _cleaningLogs.value = simulator.currentLogs()
                    } else {
                        pollRealEsp32(currentSettings)
                    }
                    delay(currentSettings.pollingIntervalSec * 1000L)
                }
            }
        }
    }

    private suspend fun pollRealEsp32(currentSettings: AppSettings) {
        apiClient.fetchStatus(currentSettings)
            .onSuccess { fetched ->
                _roombaState.value = fetched
                recordHardwareHistory(fetched)
            }
            .onFailure { err ->
                val previous = _roombaState.value
                _roombaState.value = previous.copy(
                    status = RoombaStatus.OFFLINE,
                    isDemo = false,
                    espIp = currentSettings.espHost,
                    espPort = currentSettings.espPort,
                    latencyMs = null,
                    wifiRssi = 0,
                    mainBrushOn = false,
                    sideBrushOn = false,
                    vacuumOn = false,
                    errorMessage = err.message ?: "Impossible de joindre l'ESP32"
                )
            }
    }

    private fun recordHardwareHistory(state: RoombaState) {
        val records = buildList {
            state.lastCycleId?.let { cycleId ->
                add(
                    CleaningLogEntry(
                        id = "esp32-cycle-$cycleId",
                        timestampLabel = "Nouveau cycle",
                        modeLabel = "Cycle Roomba",
                        durationSec = state.lastCycleDurationSec,
                        areaM2 = state.lastCycleAreaM2,
                        batteryDelta = state.lastCycleBatteryDelta,
                        statusLabel = state.lastCycleStatus,
                        isSuccess = state.lastCycleError.isNullOrBlank(),
                        errorMessage = state.lastCycleError
                    )
                )
            }
            if (state.lastErrorEventId > 0 && !state.lastErrorMessage.isNullOrBlank()) {
                add(
                    CleaningLogEntry(
                        id = "esp32-error-${state.lastErrorEventId}",
                        timestampLabel = "Erreur détectée",
                        modeLabel = "Diagnostic OI",
                        durationSec = 0,
                        areaM2 = 0f,
                        batteryDelta = 0,
                        statusLabel = if (state.status == RoombaStatus.ERROR) "Erreur active" else "Erreur signalée",
                        isSuccess = false,
                        errorMessage = state.lastErrorMessage
                    )
                )
            }
        }
        if (records.isEmpty()) return
        viewModelScope.launch {
            var insertedNewRecord = false
            records.forEach { entry ->
                insertedNewRecord = cycleRepository.addIfMissing(entry) || insertedNewRecord
            }
            if (insertedNewRecord && cloudRepository.currentEmail != null) {
                if (_syncing.value) HistorySyncScheduler.syncSoon(app) else syncHistoryNow()
            }
        }
    }

    fun refreshNow() {
        viewModelScope.launch {
            val current = settings.value
            if (current.demoMode) {
                _roombaState.value = simulator.tick(1).copy(
                    espIp = "${current.espHost} (Démo)",
                    espPort = current.espPort
                )
            } else pollRealEsp32(current)
        }
    }

    fun startClean() = sendRoombaCommand("clean")
    fun startSpot() = sendRoombaCommand("spot")

    fun togglePauseResume() {
        sendRoombaCommand(if (_roombaState.value.status == RoombaStatus.PAUSED) "resume" else "pause")
    }

    fun returnToDock() = sendRoombaCommand("dock")

    fun stopAndSleep() {
        val command = if (_roombaState.value.status in setOf(RoombaStatus.CLEANING, RoombaStatus.PAUSED)) "stop" else "sleep"
        sendRoombaCommand(command)
    }

    fun wakeUp() = sendRoombaCommand("wake")
    fun locateRoomba() = sendRoombaCommand("locate")
    fun rebootEsp32() = sendRoombaCommand("reboot_esp")

    fun toggleVacuum() {
        val state = _roombaState.value
        updateMotors(state.mainBrushOn, state.sideBrushOn, !state.vacuumOn)
    }

    fun toggleMainBrush() {
        val state = _roombaState.value
        updateMotors(!state.mainBrushOn, state.sideBrushOn, state.vacuumOn)
    }

    fun toggleSideBrush() {
        val state = _roombaState.value
        updateMotors(state.mainBrushOn, !state.sideBrushOn, state.vacuumOn)
    }

    private fun updateMotors(mainBrush: Boolean, sideBrush: Boolean, vacuumOn: Boolean) {
        viewModelScope.launch {
            val current = settings.value
            if (current.demoMode) {
                _roombaState.value = simulator.setMotors(mainBrush, sideBrush, vacuumOn)
            } else {
                apiClient.sendMotors(current, mainBrush, sideBrush, vacuumOn)
                    .onSuccess {
                        _roombaState.value = _roombaState.value.copy(
                            mainBrushOn = mainBrush,
                            sideBrushOn = sideBrush,
                            vacuumOn = vacuumOn
                        )
                    }
                    .onFailure { showFeedback("Erreur moteurs : ${it.message}") }
            }
        }
    }

    private fun sendRoombaCommand(command: String) {
        viewModelScope.launch {
            val current = settings.value
            if (current.demoMode) {
                if (current.autoWakeBeforeClean &&
                    (command == "clean" || command == "spot") &&
                    _roombaState.value.status == RoombaStatus.IDLE
                ) simulator.applyCommand("wake")
                val (updated, feedback) = simulator.applyCommand(command)
                _roombaState.value = updated.copy(
                    espIp = "${current.espHost} (Démo)",
                    espPort = current.espPort
                )
                _cleaningLogs.value = simulator.currentLogs()
                showFeedback(feedback)
            } else {
                if (current.autoWakeBeforeClean &&
                    (command == "clean" || command == "spot") &&
                    _roombaState.value.status == RoombaStatus.IDLE
                ) {
                    apiClient.sendCommand(current, "wake")
                    delay(200)
                }
                apiClient.sendCommand(current, command)
                    .onSuccess { message ->
                        showFeedback("ESP32 : $message")
                        pollRealEsp32(current)
                    }
                    .onFailure { error -> showFeedback("Erreur ESP32 : ${error.message}") }
            }
        }
    }

    fun updateManualSpeed(speedMmSec: Int) {
        val bounded = speedMmSec.coerceIn(80, 450)
        _manualSpeedMmSec.value = bounded
        speedSaveJob?.cancel()
        speedSaveJob = viewModelScope.launch {
            delay(350)
            settingsRepository.updateManualSpeed(bounded)
        }
    }

    fun updateDriveControlMode(mode: DriveControlMode) {
        viewModelScope.launch { settingsRepository.updateDriveControlMode(mode) }
    }

    fun manualDrive(velocityMmPerSec: Int, radiusMm: Int) {
        driveCommands.trySend(velocityMmPerSec.coerceIn(-500, 500) to radiusMm)
    }

    fun simulateStatus(status: RoombaStatus) {
        if (!settings.value.demoMode) return
        _roombaState.value = simulator.forceStatus(status).copy(
            espIp = "${settings.value.espHost} (Démo)",
            espPort = settings.value.espPort
        )
        showFeedback("État simulé : ${status.label}")
    }

    fun testConnection() {
        viewModelScope.launch {
            _isTestingConnection.value = true
            _connectionTestResult.value = null
            val current = settings.value
            if (current.demoMode) {
                delay(400)
                _connectionTestResult.value = "Mode Démo actif — simulation OK (12 ms)"
            } else {
                apiClient.ping(current)
                    .onSuccess { latency ->
                        _connectionTestResult.value = "ESP32 joignable sur ${current.baseUrl} (${latency} ms)"
                        pollRealEsp32(current)
                    }
                    .onFailure { error -> _connectionTestResult.value = "Échec de connexion : ${error.message}" }
            }
            _isTestingConnection.value = false
        }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsRepository.updateThemeMode(mode) }

    fun saveEspConnection(host: String, portText: String, token: String) {
        viewModelScope.launch {
            val port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: 80
            settingsRepository.updateEspConnection(host, port, token)
            showFeedback("Configuration ESP32 enregistrée")
        }
    }

    fun setDemoMode(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateDemoMode(enabled)
            _connectionTestResult.value = null
            showFeedback(if (enabled) "Mode Démo activé" else "Connexion ESP32 réelle activée")
        }
    }

    fun setPollingInterval(seconds: Int) = viewModelScope.launch { settingsRepository.updatePollingInterval(seconds) }
    fun setHapticEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepository.updateHapticEnabled(enabled) }
    fun setAutoWake(enabled: Boolean) = viewModelScope.launch { settingsRepository.updateAutoWake(enabled) }
    fun setKeepScreenOn(enabled: Boolean) = viewModelScope.launch { settingsRepository.updateKeepScreenOn(enabled) }

    fun setAutoSyncMinutes(minutes: Int) {
        viewModelScope.launch {
            settingsRepository.updateAutoSyncMinutes(minutes)
            HistorySyncScheduler.schedule(app, minutes)
        }
    }

    fun signIn(email: String, password: String) {
        viewModelScope.launch {
            if (_syncing.value) return@launch
            _syncing.value = true
            try {
                val result = cloudRepository.signIn(email, password)
                val signedInAs = result.getOrNull()
                if (signedInAs != null) {
                    _cloudEmail.value = signedInAs
                    _syncMessage.value = "Connecté : $signedInAs"
                    _syncing.value = false
                    syncHistoryNow()
                } else {
                    _syncMessage.value = "Connexion impossible : ${result.exceptionOrNull()?.localizedMessage}"
                }
            } finally {
                _syncing.value = false
            }
        }
    }

    fun createSyncAccount(email: String, password: String) {
        viewModelScope.launch {
            if (_syncing.value) return@launch
            _syncing.value = true
            try {
                val result = cloudRepository.createAccount(email, password)
                val signedInAs = result.getOrNull()
                if (signedInAs != null) {
                    _cloudEmail.value = signedInAs
                    _syncMessage.value = "Compte créé : $signedInAs"
                    _syncing.value = false
                    syncHistoryNow()
                } else {
                    _syncMessage.value = "Création impossible : ${result.exceptionOrNull()?.localizedMessage}"
                }
            } finally {
                _syncing.value = false
            }
        }
    }

    fun signOutCloud() {
        cloudRepository.signOut()
        _cloudEmail.value = null
        _syncMessage.value = "Déconnecté du compte cloud"
    }

    fun syncHistory() {
        viewModelScope.launch { syncHistoryNow() }
    }

    private suspend fun syncHistoryNow() {
        if (_syncing.value) return
        _syncing.value = true
        try {
            val result: CycleSyncResult = cloudRepository.sync()
            _syncMessage.value = result.message
        } finally {
            _syncing.value = false
        }
    }

    fun checkForUpdates() {
        viewModelScope.launch {
            _checkingUpdate.value = true
            _updateMessage.value = null
            updateRepository.check()
                .onSuccess { info ->
                    _updateInfo.value = info
                    _updateMessage.value = when {
                        info == null -> "Aucune version n’a été publiée sur GitHub."
                        info.isNewer -> "Version ${info.versionName} disponible."
                        else -> "L’application est à jour (${com.roomba.roombaapk.BuildConfig.VERSION_NAME})."
                    }
                }
                .onFailure { _updateMessage.value = "Vérification impossible : ${it.localizedMessage}" }
            _checkingUpdate.value = false
        }
    }

    fun installUpdate() {
        val info = _updateInfo.value
        val url = info?.apkUrl
        if (url.isNullOrBlank() || info == null) {
            showFeedback("Aucun APK n’est joint à cette release.")
            return
        }
        viewModelScope.launch {
            _updateMessage.value = "Téléchargement de la mise à jour…"
            updateRepository.downloadAndOpenInstaller(url, info.versionName)
                .onSuccess { _updateMessage.value = "Ouverture de l’installateur Android." }
                .onFailure { _updateMessage.value = it.localizedMessage ?: "Téléchargement impossible." }
        }
    }

    fun addSchedule(hour: Int, minute: Int, days: Set<Int>, mode: CleanMode) {
        viewModelScope.launch {
            val updated = schedules.value + CleaningSchedule(
                id = "sched-${System.currentTimeMillis()}",
                hour = hour,
                minute = minute,
                days = if (days.isEmpty()) setOf(1, 2, 3, 4, 5) else days,
                mode = mode,
                suctionPower = SuctionPower.STANDARD,
                enabled = true
            )
            settingsRepository.saveSchedules(updated)
            showFeedback("Programme ajouté")
        }
    }

    fun toggleSchedule(id: String) {
        viewModelScope.launch {
            settingsRepository.saveSchedules(schedules.value.map {
                if (it.id == id) it.copy(enabled = !it.enabled) else it
            })
        }
    }

    fun deleteSchedule(id: String) {
        viewModelScope.launch {
            settingsRepository.saveSchedules(schedules.value.filterNot { it.id == id })
            showFeedback("Programme supprimé")
        }
    }

    fun resetStatistics() {
        viewModelScope.launch {
            simulator.resetStats()
            cycleRepository.clearAll()
            _cleaningLogs.value = emptyList()
            _roombaState.value = simulator.currentState()
            showFeedback("Historique local effacé")
        }
    }

    fun resetAllSettings() {
        viewModelScope.launch {
            settingsRepository.resetToDefaults()
            showFeedback("Paramètres réinitialisés")
        }
    }

    fun clearBanner() {
        _statusBannerMessage.value = null
    }

    private fun showFeedback(message: String) {
        _statusBannerMessage.value = message
    }
}
