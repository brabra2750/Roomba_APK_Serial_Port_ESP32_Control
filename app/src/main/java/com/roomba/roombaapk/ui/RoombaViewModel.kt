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
import com.roomba.roombaapk.data.network.Esp32FirmwareRelease
import com.roomba.roombaapk.data.network.Esp32FirmwareUpdateRepository
import com.roomba.roombaapk.data.network.GitHubUpdateRepository
import com.roomba.roombaapk.data.repository.CycleSyncResult
import com.roomba.roombaapk.data.repository.CleaningScheduleScheduler
import com.roomba.roombaapk.data.repository.FirebaseCycleSyncRepository
import com.roomba.roombaapk.data.repository.HistorySyncScheduler
import com.roomba.roombaapk.data.repository.SettingsRepository
import com.roomba.roombaapk.service.RoombaMonitoringService
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RoombaViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val settingsRepository = SettingsRepository(application)
    private val apiClient = Esp32ApiClient()
    private val esp32FirmwareRepository = Esp32FirmwareUpdateRepository()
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

    private val _roombaState = MutableStateFlow(RoombaState())
    val roombaState: StateFlow<RoombaState> = _roombaState.asStateFlow()

    private val _cleaningLogs = MutableStateFlow<List<CleaningLogEntry>>(emptyList())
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

    private val _checkingEsp32Firmware = MutableStateFlow(false)
    val isCheckingEsp32Firmware: StateFlow<Boolean> = _checkingEsp32Firmware.asStateFlow()
    private val _esp32FirmwareUpdate = MutableStateFlow<Esp32FirmwareRelease?>(null)
    val esp32FirmwareUpdate: StateFlow<Esp32FirmwareRelease?> = _esp32FirmwareUpdate.asStateFlow()
    private val _esp32FirmwareMessage = MutableStateFlow<String?>(null)
    val esp32FirmwareMessage: StateFlow<String?> = _esp32FirmwareMessage.asStateFlow()
    private val _installingEsp32Firmware = MutableStateFlow(false)
    val isInstallingEsp32Firmware: StateFlow<Boolean> = _installingEsp32Firmware.asStateFlow()

    init {
        viewModelScope.launch {
            var previousRealState: RoombaState? = null
            var lowBatteryAlertSent = false
            roombaState.collect { current ->
                val currentSettings = settings.value
                val hasCurrentTelemetry =
                    current.status != RoombaStatus.OFFLINE && current.lastUpdatedMillis > 0L
                val belowBatteryThreshold =
                    hasCurrentTelemetry &&
                    !current.isCharging &&
                    !current.isDocked &&
                    current.batteryPercent <= currentSettings.lowBatteryThresholdPercent

                if (!currentSettings.backgroundMonitoringEnabled && currentSettings.notificationsEnabled && currentSettings.lowBatteryAlertEnabled &&
                    belowBatteryThreshold && !lowBatteryAlertSent
                ) {
                    com.roomba.roombaapk.notifications.RoombaStatusNotifications.showLowBattery(
                        app,
                        current,
                        currentSettings.lowBatteryThresholdPercent,
                        currentSettings.showNotificationsWhileAppOpen
                    )
                    lowBatteryAlertSent = true
                }
                if (!belowBatteryThreshold ||
                    current.batteryPercent >= currentSettings.lowBatteryThresholdPercent + 5
                ) {
                    lowBatteryAlertSent = false
                }

                val previous = previousRealState
                val newCycleArchived = previous != null &&
                    current.lastCycleId != null &&
                    current.lastCycleId != previous.lastCycleId
                if (previous?.status == RoombaStatus.CLEANING &&
                    current.status !in setOf(RoombaStatus.CLEANING, RoombaStatus.PAUSED, RoombaStatus.RETURNING)
                ) {
                    val stopMessage = when {
                        current.status == RoombaStatus.ERROR ->
                            "Le Roomba a interrompu son cycle : ${current.errorMessage ?: current.lastErrorMessage ?: "une erreur a été détectée"}"
                        current.status == RoombaStatus.OFFLINE ->
                            "La connexion au Roomba a été perdue pendant le cycle."
                        newCycleArchived && current.lastCycleStatus.equals("Arrêté", ignoreCase = true) ->
                            "Le Roomba a arrêté son cycle après ${current.lastCycleDurationSec / 60} min."
                        newCycleArchived && !current.lastCycleError.isNullOrBlank() ->
                            "Le cycle a été interrompu : ${current.lastCycleError}"
                        newCycleArchived -> "Le cycle de nettoyage est terminé."
                        else -> "Le Roomba a quitté le mode nettoyage avant la fin du cycle."
                    }
                    showFeedback(stopMessage)
                }
                if (!currentSettings.backgroundMonitoringEnabled && currentSettings.notificationsEnabled &&
                    previous != null && !newCycleArchived &&
                    (current.status != previous.status ||
                        (current.status in setOf(RoombaStatus.ERROR, RoombaStatus.OFFLINE) &&
                            current.errorMessage != previous.errorMessage))
                ) {
                    com.roomba.roombaapk.notifications.RoombaStatusNotifications.show(
                        app,
                        current,
                        currentSettings.showNotificationsWhileAppOpen
                    )
                }
                previousRealState = current
            }
        }
        var previousBackgroundMonitoringEnabled: Boolean? = null
        viewModelScope.launch {
            settingsRepository.settingsFlow.collectLatest { current ->
                _settingsLoaded.value = true
                _manualSpeedMmSec.value = current.manualSpeedMmSec
                HistorySyncScheduler.schedule(app, current.autoSyncMinutes)
                if (previousBackgroundMonitoringEnabled != current.backgroundMonitoringEnabled) {
                    if (current.backgroundMonitoringEnabled) RoombaMonitoringService.start(app)
                    else RoombaMonitoringService.stop(app)
                    previousBackgroundMonitoringEnabled = current.backgroundMonitoringEnabled
                }
            }
        }
        viewModelScope.launch {
            combine(
                settingsRepository.schedulesFlow,
                settingsRepository.settingsFlow
            ) { schedules, currentSettings ->
                schedules to currentSettings.automaticSchedulesEnabled
            }
                .distinctUntilChanged()
                .collectLatest { (currentSchedules, enabled) ->
                    CleaningScheduleScheduler.replaceAll(app, currentSchedules, enabled)
                }
        }
        viewModelScope.launch {
            cycleRepository.logs.collectLatest { stored ->
                _cleaningLogs.value = stored
            }
        }
        viewModelScope.launch {
            cloudEmail.collectLatest { email ->
                if (email != null && cloudConfigured) {
                    cloudRepository.observeRemoteCycles()
                        .catch { failure ->
                            _syncMessage.value = "Écoute cloud interrompue : ${failure.localizedMessage}"
                        }
                        .collectLatest { remoteSnapshot ->
                            cycleRepository.replaceSyncedRemote(
                                remoteSnapshot.entries,
                                remoteSnapshot.resetAtMillis
                            )
                        }
                }
            }
        }
        if (_cloudEmail.value != null && cloudConfigured) syncHistory()
        viewModelScope.launch {
            for ((velocity, radius) in driveCommands) {
                val currentSettings = settings.value
                apiClient.sendDrive(currentSettings, velocity, radius)
                    .onFailure { showFeedback("Erreur pilotage : ${it.message}") }
            }
        }
        startPollingLoop()
    }

    private fun startPollingLoop() {
        viewModelScope.launch {
            settings.collectLatest { currentSettings ->
                while (true) {
                    pollEsp32(currentSettings)
                    delay(currentSettings.pollingIntervalSec * 1000L)
                }
            }
        }
    }

    private suspend fun pollEsp32(currentSettings: AppSettings) {
        apiClient.fetchStatus(currentSettings)
            .onSuccess { fetched ->
                _roombaState.value = fetched
                recordHardwareHistory(fetched)
            }
            .onFailure { err ->
                val previous = _roombaState.value
                _roombaState.value = previous.copy(
                    status = RoombaStatus.OFFLINE,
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
            var insertedCycleRecord = false
            records.forEach { entry ->
                val inserted = cycleRepository.addIfMissing(entry)
                insertedNewRecord = inserted || insertedNewRecord
                if (entry.id.startsWith("esp32-cycle-")) insertedCycleRecord = inserted
            }
            val notificationSettings = settings.value
            if (insertedCycleRecord && notificationSettings.notificationsEnabled &&
                !notificationSettings.backgroundMonitoringEnabled
            ) {
                com.roomba.roombaapk.notifications.RoombaStatusNotifications.showCycleSummary(
                    app,
                    state,
                    notificationSettings.showNotificationsWhileAppOpen
                )
            }
            if (insertedNewRecord && cloudRepository.currentEmail != null) {
                if (_syncing.value) HistorySyncScheduler.syncSoon(app) else syncHistoryNow()
            }
        }
    }

    fun refreshNow() {
        viewModelScope.launch { pollEsp32(settings.value) }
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

    private fun sendRoombaCommand(command: String) {
        viewModelScope.launch {
            val current = settings.value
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
                    pollEsp32(current)
                }
                .onFailure { error -> showFeedback("Erreur ESP32 : ${error.message}") }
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

    fun testConnection() {
        viewModelScope.launch {
            _isTestingConnection.value = true
            _connectionTestResult.value = null
            val current = settings.value
            apiClient.ping(current)
                .onSuccess { latency ->
                    _connectionTestResult.value = "ESP32 joignable sur ${current.baseUrl} (${latency} ms)"
                    pollEsp32(current)
                }
                .onFailure { error ->
                    _connectionTestResult.value = "Échec de connexion : ${error.message}"
                }
            _isTestingConnection.value = false
        }
    }

    fun completeFirstUse() {
        viewModelScope.launch { settingsRepository.updateFirstUseCompleted() }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsRepository.updateThemeMode(mode) }

    fun saveEspConnection(host: String, portText: String, token: String) {
        viewModelScope.launch {
            val port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: 80
            settingsRepository.updateEspConnection(host, port, token)
            showFeedback("Configuration ESP32 enregistrée")
        }
    }

    fun setPollingInterval(seconds: Int) = viewModelScope.launch { settingsRepository.updatePollingInterval(seconds) }
    fun setHapticEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepository.updateHapticEnabled(enabled) }
    fun setAutoWake(enabled: Boolean) = viewModelScope.launch { settingsRepository.updateAutoWake(enabled) }
    fun setKeepScreenOn(enabled: Boolean) = viewModelScope.launch { settingsRepository.updateKeepScreenOn(enabled) }
    fun setNotificationsEnabled(enabled: Boolean) =
        viewModelScope.launch { settingsRepository.updateNotificationsEnabled(enabled) }
    fun setShowNotificationsWhileAppOpen(enabled: Boolean) =
        viewModelScope.launch { settingsRepository.updateShowNotificationsWhileAppOpen(enabled) }
    fun setLowBatteryAlertEnabled(enabled: Boolean) =
        viewModelScope.launch { settingsRepository.updateLowBatteryAlertEnabled(enabled) }
    fun setLowBatteryThreshold(percent: Int) =
        viewModelScope.launch { settingsRepository.updateLowBatteryThreshold(percent) }
    fun setAutomaticSchedulesEnabled(enabled: Boolean) =
        viewModelScope.launch { settingsRepository.updateAutomaticSchedulesEnabled(enabled) }
    fun setBackgroundMonitoringEnabled(enabled: Boolean) =
        viewModelScope.launch { settingsRepository.updateBackgroundMonitoringEnabled(enabled) }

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

    fun checkEsp32FirmwareUpdate() {
        viewModelScope.launch {
            val current = _roombaState.value
            if (current.lastUpdatedMillis == 0L || current.status == RoombaStatus.OFFLINE) {
                _esp32FirmwareMessage.value = "Connecte l’ESP32 pour vérifier sa version."
                return@launch
            }
            _checkingEsp32Firmware.value = true
            _esp32FirmwareUpdate.value = null
            _esp32FirmwareMessage.value = "Recherche d’un firmware sur GitHub…"
            try {
                val result = esp32FirmwareRepository.findLatest(current.espFirmware)
                val release = result.getOrNull()
                when {
                    result.isFailure -> {
                        _esp32FirmwareMessage.value =
                            "Vérification impossible : ${result.exceptionOrNull()?.localizedMessage ?: "erreur réseau"}"
                    }
                    release == null -> {
                        _esp32FirmwareMessage.value =
                            "Aucun fichier roomba-esp32-vX.Y.Z.bin trouvé dans les releases GitHub."
                    }
                    else -> {
                        _esp32FirmwareUpdate.value = release
                        _esp32FirmwareMessage.value = if (release.isNewer) {
                            "Version ${release.versionName} disponible."
                        } else {
                            "Le firmware est à jour (${current.espFirmware})."
                        }
                    }
                }
            } finally {
                _checkingEsp32Firmware.value = false
            }
        }
    }

    fun installEsp32FirmwareUpdate() {
        val release = _esp32FirmwareUpdate.value
        if (release == null || !release.isNewer) {
            _esp32FirmwareMessage.value = "Aucune mise à jour ESP32 disponible."
            return
        }
        val current = _roombaState.value
        if (current.status !in setOf(RoombaStatus.ONLINE, RoombaStatus.IDLE, RoombaStatus.CHARGING)) {
            _esp32FirmwareMessage.value = "Arrête le nettoyage et place le Roomba à l’arrêt ou sur sa base avant la mise à jour."
            return
        }
        if (!current.otaEnabled) {
            _esp32FirmwareMessage.value = "Configure le même jeton API dans le firmware ESP32 et dans les paramètres de l’application."
            return
        }

        viewModelScope.launch {
            _installingEsp32Firmware.value = true
            var downloadedFile: java.io.File? = null
            try {
                _esp32FirmwareMessage.value = "Téléchargement du firmware ${release.versionName}…"
                val download = esp32FirmwareRepository.download(release, app.cacheDir)
                downloadedFile = download.getOrNull()
                if (downloadedFile == null) {
                    _esp32FirmwareMessage.value =
                        "Téléchargement impossible : ${download.exceptionOrNull()?.localizedMessage ?: "fichier invalide"}"
                    return@launch
                }

                _esp32FirmwareMessage.value = "Transfert OTA vers l’ESP32…"
                val upload = apiClient.uploadFirmware(settings.value, downloadedFile)
                if (upload.isFailure) {
                    _esp32FirmwareMessage.value =
                        "Échec OTA : ${upload.exceptionOrNull()?.localizedMessage ?: "erreur réseau"}"
                    return@launch
                }

                _esp32FirmwareMessage.value = "Transfert terminé. L’ESP32 redémarre…"
                delay(7000)
                apiClient.fetchStatus(settings.value).onSuccess { updated ->
                    _roombaState.value = updated
                    _esp32FirmwareMessage.value = "Version détectée après redémarrage : ${updated.espFirmware}"
                }.onFailure {
                    _esp32FirmwareMessage.value =
                        "Transfert accepté. L’ESP32 redémarre ; sa version sera actualisée à la reconnexion."
                }
            } finally {
                downloadedFile?.delete()
                _installingEsp32Firmware.value = false
            }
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
            apiClient.resetStatistics(settings.value)
                .onFailure { error ->
                    showFeedback("ESP32 inaccessible : impossible d’effacer les compteurs (${error.message})")
                    return@launch
                }

            val cloudAccountConnected = cloudRepository.currentEmail != null
            if (cloudAccountConnected) {
                val cloudReset = cloudRepository.clearRemoteCycles()
                if (cloudReset.isFailure) {
                    showFeedback(
                        "Compteurs ESP32 effacés, mais Firebase a refusé la suppression : " +
                            (cloudReset.exceptionOrNull()?.localizedMessage ?: "erreur inconnue")
                    )
                    return@launch
                }
            }

            cycleRepository.clearAll()
            _cleaningLogs.value = emptyList()
            pollEsp32(settings.value)
            showFeedback(
                if (cloudAccountConnected) {
                    "Historique et compteurs effacés sur l’ESP32, ce téléphone et Firebase"
                } else {
                    "Historique et compteurs effacés sur l’ESP32 et ce téléphone ; Firebase non connecté"
                }
            )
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
