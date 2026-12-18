package com.roomba.roombaapk.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.roomba.roombaapk.BuildConfig
import com.roomba.roombaapk.data.model.AppSettings
import com.roomba.roombaapk.data.model.RoombaState
import com.roomba.roombaapk.data.model.RoombaStatus
import com.roomba.roombaapk.data.model.ThemeMode
import com.roomba.roombaapk.ui.screens.ActivityScreen
import com.roomba.roombaapk.ui.screens.FirstUseAuthScreen
import com.roomba.roombaapk.ui.screens.InfoScreen
import com.roomba.roombaapk.ui.screens.RoombaScreen
import com.roomba.roombaapk.ui.screens.SettingsScreen
import com.roomba.roombaapk.ui.theme.RoombaAPKTheme
import kotlinx.coroutines.delay

enum class AppDestination(val label: String, val icon: ImageVector) {
    ROOMBA("Roomba", Icons.Rounded.SmartToy),
    ACTIVITY("Activité", Icons.AutoMirrored.Rounded.EventNote),
    SETTINGS("Paramètres", Icons.Rounded.Settings),
    INFO("Infos", Icons.Rounded.Info)
}

@Composable
fun RoombaApp(viewModel: RoombaViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val settingsLoaded by viewModel.settingsLoaded.collectAsStateWithLifecycle()
    val roombaState by viewModel.roombaState.collectAsStateWithLifecycle()
    val schedules by viewModel.schedules.collectAsStateWithLifecycle()
    val logs by viewModel.cleaningLogs.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.statusBannerMessage.collectAsStateWithLifecycle()
    val isTesting by viewModel.isTestingConnection.collectAsStateWithLifecycle()
    val testResult by viewModel.connectionTestResult.collectAsStateWithLifecycle()
    val manualSpeed by viewModel.manualSpeedMmSec.collectAsStateWithLifecycle()
    val cloudEmail by viewModel.cloudEmail.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val syncMessage by viewModel.syncMessage.collectAsStateWithLifecycle()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
    val updateInfo by viewModel.updateInfo.collectAsStateWithLifecycle()
    val updateMessage by viewModel.updateMessage.collectAsStateWithLifecycle()
    val isCheckingEsp32Firmware by viewModel.isCheckingEsp32Firmware.collectAsStateWithLifecycle()
    val esp32FirmwareUpdate by viewModel.esp32FirmwareUpdate.collectAsStateWithLifecycle()
    val esp32FirmwareMessage by viewModel.esp32FirmwareMessage.collectAsStateWithLifecycle()
    val isInstallingEsp32Firmware by viewModel.isInstallingEsp32Firmware.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var currentTab by rememberSaveable { mutableStateOf(AppDestination.ROOMBA) }
    var showSplash by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val notificationsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(settingsLoaded, showSplash, settings.hasCompletedFirstUse, cloudEmail) {
        if (settingsLoaded &&
            (settings.hasCompletedFirstUse || cloudEmail != null) &&
            settings.notificationsEnabled &&
            !showSplash &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            val permissionGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            val preferences = context.getSharedPreferences("roomba_permissions", 0)
            if (!permissionGranted && !preferences.getBoolean("notifications_prompted", false)) {
                preferences.edit().putBoolean("notifications_prompted", true).apply()
                notificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(settingsLoaded) {
        if (settingsLoaded && showSplash) {
            delay(950)
            showSplash = false
        }
    }
    LaunchedEffect(cloudEmail, settings.hasCompletedFirstUse) {
        if (cloudEmail != null && !settings.hasCompletedFirstUse) {
            viewModel.completeFirstUse()
        }
    }

    LaunchedEffect(bannerMessage) {
        val message = bannerMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearBanner()
        }
    }

    RoombaAPKTheme(themeMode = settings.themeMode) {
        if (showSplash) {
            RoombaLaunchAnimation()
        } else if (!settings.hasCompletedFirstUse && cloudEmail == null) {
            FirstUseAuthScreen(
                cloudConfigured = viewModel.cloudConfigured,
                cloudEmail = cloudEmail,
                isSyncing = isSyncing,
                message = syncMessage,
                onSignIn = viewModel::signIn,
                onCreateAccount = viewModel::createSyncAccount,
                onContinueWithoutAccount = viewModel::completeFirstUse
            )
        } else {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        AppDestination.entries.forEach { destination ->
                            NavigationBarItem(
                                selected = currentTab == destination,
                                onClick = { currentTab = destination },
                                icon = { Icon(destination.icon, contentDescription = destination.label) },
                                label = { Text(destination.label) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(Modifier.fillMaxSize().padding(innerPadding)) {
                    Crossfade(targetState = currentTab, label = "tabCrossfade") { tab ->
                        when (tab) {
                            AppDestination.ROOMBA -> RoombaScreen(
                                state = roombaState,
                                settings = settings,
                                manualSpeedMmSec = manualSpeed,
                                controlMode = settings.driveControlMode,
                                onRefresh = viewModel::refreshNow,
                                onPrimaryAction = {
                                    when (roombaState.status) {
                                        RoombaStatus.CLEANING, RoombaStatus.PAUSED -> viewModel.togglePauseResume()
                                        else -> viewModel.startClean()
                                    }
                                },
                                onDock = viewModel::returnToDock,
                                onSpot = viewModel::startSpot,
                                onStopOrSleep = viewModel::stopAndSleep,
                                onWake = viewModel::wakeUp,
                                onLocate = viewModel::locateRoomba,
                                onToggleVacuum = viewModel::toggleVacuum,
                                onToggleMainBrush = viewModel::toggleMainBrush,
                                onToggleSideBrush = viewModel::toggleSideBrush,
                                onControlModeChange = viewModel::updateDriveControlMode,
                                onManualSpeedChange = viewModel::updateManualSpeed,
                                onManualDrive = viewModel::manualDrive,
                                onManualStop = { viewModel.manualDrive(0, 0) }
                            )

                            AppDestination.ACTIVITY -> ActivityScreen(
                                state = roombaState,
                                schedules = schedules,
                                logs = logs,
                                automaticSchedulesEnabled = settings.automaticSchedulesEnabled,
                                onAddSchedule = viewModel::addSchedule,
                                onToggleSchedule = viewModel::toggleSchedule,
                                onDeleteSchedule = viewModel::deleteSchedule,
                                onAutomaticSchedulesEnabledChange = viewModel::setAutomaticSchedulesEnabled
                            )

                            AppDestination.SETTINGS -> SettingsScreen(
                                settings = settings,
                                isTestingConnection = isTesting,
                                connectionTestResult = testResult,
                                cloudConfigured = viewModel.cloudConfigured,
                                cloudEmail = cloudEmail,
                                isSyncing = isSyncing,
                                syncMessage = syncMessage,
                                isCheckingUpdate = isCheckingUpdate,
                                updateMessage = updateMessage,
                                updateInfo = updateInfo,
                                espFirmware = roombaState.espFirmware,
                                espFirmwareOnline = roombaState.status != RoombaStatus.OFFLINE && roombaState.lastUpdatedMillis > 0L,
                                espFirmwareOtaEnabled = roombaState.otaEnabled,
                                espFirmwareReady = roombaState.status in setOf(
                                    RoombaStatus.ONLINE,
                                    RoombaStatus.IDLE,
                                    RoombaStatus.CHARGING
                                ),
                                isCheckingEsp32Firmware = isCheckingEsp32Firmware,
                                esp32FirmwareUpdate = esp32FirmwareUpdate,
                                esp32FirmwareMessage = esp32FirmwareMessage,
                                isInstallingEsp32Firmware = isInstallingEsp32Firmware,
                                onCheckEsp32Firmware = viewModel::checkEsp32FirmwareUpdate,
                                onInstallEsp32Firmware = viewModel::installEsp32FirmwareUpdate,
                                onThemeModeChange = viewModel::setThemeMode,
                                onSaveEspConnection = viewModel::saveEspConnection,
                                onTestConnection = viewModel::testConnection,
                                onPollingIntervalChange = viewModel::setPollingInterval,
                                onHapticChange = viewModel::setHapticEnabled,
                                onAutoWakeChange = viewModel::setAutoWake,
                                onKeepScreenOnChange = viewModel::setKeepScreenOn,
                                onNotificationsEnabledChange = viewModel::setNotificationsEnabled,
                                onShowNotificationsWhileAppOpenChange = viewModel::setShowNotificationsWhileAppOpen,
                                onLowBatteryAlertChange = viewModel::setLowBatteryAlertEnabled,
                                onLowBatteryThresholdChange = viewModel::setLowBatteryThreshold,
                                onBackgroundMonitoringChange = viewModel::setBackgroundMonitoringEnabled,
                                onSignIn = viewModel::signIn,
                                onCreateAccount = viewModel::createSyncAccount,
                                onSignOut = viewModel::signOutCloud,
                                onManualSync = viewModel::syncHistory,
                                onSyncIntervalChange = viewModel::setAutoSyncMinutes,
                                onCheckUpdates = viewModel::checkForUpdates,
                                onInstallUpdate = viewModel::installUpdate,
                                onResetStats = viewModel::resetStatistics,
                                onResetAllSettings = viewModel::resetAllSettings
                            )

                            AppDestination.INFO -> InfoScreen(
                                state = roombaState,
                                isTestingConnection = isTesting,
                                connectionTestResult = testResult,
                                appVersion = BuildConfig.VERSION_NAME,
                                onTestConnection = viewModel::testConnection,
                                onRebootEsp32 = viewModel::rebootEsp32
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoombaLaunchAnimation() {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val scale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.72f,
        animationSpec = tween(850),
        label = "launchScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(650),
        label = "launchAlpha"
    )
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.SmartToy,
            contentDescription = "Roomba",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(112.dp).scale(scale).alpha(alpha)
        )
        Spacer(Modifier.height(18.dp))
        Text(
            "Roomba",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.alpha(alpha)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Prêt à nettoyer",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alpha(alpha)
        )
        Spacer(Modifier.height(22.dp))
        CircularProgressIndicator(
            modifier = Modifier.size(24.dp).alpha(alpha),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Preview(name = "Roomba Screen Light", showSystemUi = true)
@Composable
private fun RoombaScreenLightPreview() {
    RoombaAPKTheme(themeMode = ThemeMode.LIGHT) {
        RoombaScreen(
            state = RoombaState(status = RoombaStatus.CLEANING, batteryPercent = 78, wifiRssi = -54),
            settings = AppSettings(),
            manualSpeedMmSec = 220,
            controlMode = com.roomba.roombaapk.data.model.DriveControlMode.DPAD,
            onRefresh = {},
            onPrimaryAction = {},
            onDock = {},
            onSpot = {},
            onStopOrSleep = {},
            onWake = {},
            onLocate = {},
            onToggleVacuum = {},
            onToggleMainBrush = {},
            onToggleSideBrush = {},
            onControlModeChange = {},
            onManualSpeedChange = {},
            onManualDrive = { _, _ -> },
            onManualStop = {}
        )
    }
}

@Preview(name = "Roomba Screen Dark", showSystemUi = true)
@Composable
private fun RoombaScreenDarkPreview() {
    RoombaAPKTheme(themeMode = ThemeMode.DARK) {
        RoombaScreen(
            state = RoombaState(status = RoombaStatus.OFFLINE),
            settings = AppSettings(),
            manualSpeedMmSec = 220,
            controlMode = com.roomba.roombaapk.data.model.DriveControlMode.JOYSTICK,
            onRefresh = {},
            onPrimaryAction = {},
            onDock = {},
            onSpot = {},
            onStopOrSleep = {},
            onWake = {},
            onLocate = {},
            onToggleVacuum = {},
            onToggleMainBrush = {},
            onToggleSideBrush = {},
            onControlModeChange = {},
            onManualSpeedChange = {},
            onManualDrive = { _, _ -> },
            onManualStop = {}
        )
    }
}
