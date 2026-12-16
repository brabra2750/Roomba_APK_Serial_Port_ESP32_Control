package com.roomba.roombaapk.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.roomba.roombaapk.MainActivity
import com.roomba.roombaapk.R
import com.roomba.roombaapk.data.model.RoombaState
import com.roomba.roombaapk.data.model.RoombaStatus
import com.roomba.roombaapk.data.network.Esp32ApiClient
import com.roomba.roombaapk.data.repository.SettingsRepository
import com.roomba.roombaapk.notifications.RoombaStatusNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class RoombaMonitoringService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val apiClient = Esp32ApiClient()
    private var monitoringJob: Job? = null
    private var previousState: RoombaState? = null
    private var lowBatteryAlertSent = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val initialNotification = buildOngoingNotification("Connexion à l’ESP32…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                ONGOING_NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(ONGOING_NOTIFICATION_ID, initialNotification)
        }
        monitoringJob = serviceScope.launch {
            SettingsRepository(applicationContext).settingsFlow.collectLatest { settings ->
                if (!settings.backgroundMonitoringEnabled) {
                    stopSelf()
                    return@collectLatest
                }
                while (isActive) {
                    val result = apiClient.fetchStatus(settings)
                    result.onSuccess { state ->
                        reportStateChange(
                            notificationsEnabled = settings.notificationsEnabled,
                            showWhileInForeground = settings.showNotificationsWhileAppOpen,
                            lowBatteryEnabled = settings.lowBatteryAlertEnabled,
                            lowBatteryThreshold = settings.lowBatteryThresholdPercent,
                            state = state
                        )
                        val detail = when (state.status) {
                            RoombaStatus.ERROR -> state.errorMessage ?: state.status.label
                            else -> "${state.status.label} • Batterie ${state.batteryPercent} %"
                        }
                        getSystemService(NotificationManager::class.java)
                            .notify(ONGOING_NOTIFICATION_ID, buildOngoingNotification(detail))
                    }.onFailure { error ->
                        val offline = (previousState ?: RoombaState()).copy(
                            status = RoombaStatus.OFFLINE,
                            lastUpdatedMillis = 0L,
                            errorMessage = error.localizedMessage ?: "ESP32 inaccessible"
                        )
                        if (settings.notificationsEnabled && previousState?.status != RoombaStatus.OFFLINE) {
                            RoombaStatusNotifications.show(
                                applicationContext,
                                offline,
                                settings.showNotificationsWhileAppOpen
                            )
                        }
                        previousState = offline
                        getSystemService(NotificationManager::class.java).notify(
                            ONGOING_NOTIFICATION_ID,
                            buildOngoingNotification("Hors ligne • Vérifiez l’ESP32")
                        )
                    }
                    delay(settings.pollingIntervalSec.coerceIn(2, 30) * 1000L)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    private fun reportStateChange(
        notificationsEnabled: Boolean,
        showWhileInForeground: Boolean,
        lowBatteryEnabled: Boolean,
        lowBatteryThreshold: Int,
        state: RoombaState
    ) {
        val previous = previousState
        val newCycleArchived = previous != null &&
            state.lastCycleId != null && state.lastCycleId != previous.lastCycleId
        if (notificationsEnabled && previous != null) {
            when {
                newCycleArchived ->
                    RoombaStatusNotifications.showCycleSummary(applicationContext, state, showWhileInForeground)
                state.status != previous.status ||
                    (state.status in setOf(RoombaStatus.ERROR, RoombaStatus.OFFLINE) &&
                        state.errorMessage != previous.errorMessage) ->
                    RoombaStatusNotifications.show(applicationContext, state, showWhileInForeground)
            }
        }

        val hasCurrentTelemetry = state.status != RoombaStatus.OFFLINE && state.lastUpdatedMillis > 0L
        val belowThreshold = hasCurrentTelemetry && !state.isCharging && !state.isDocked &&
            state.batteryPercent <= lowBatteryThreshold
        if (notificationsEnabled && lowBatteryEnabled && belowThreshold && !lowBatteryAlertSent) {
            RoombaStatusNotifications.showLowBattery(
                applicationContext,
                state,
                lowBatteryThreshold,
                showWhileInForeground
            )
            lowBatteryAlertSent = true
        }
        if (!belowThreshold || state.batteryPercent >= lowBatteryThreshold + 5) {
            lowBatteryAlertSent = false
        }
        previousState = state
    }

    private fun buildOngoingNotification(detail: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_roomba_foreground)
            .setContentTitle("Surveillance Roomba active")
            .setContentText(detail)
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Surveillance en arrière-plan",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Indique que l’application surveille le Roomba même en arrière-plan."
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        monitoringJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "roomba_background_monitoring"
        private const val ONGOING_NOTIFICATION_ID = 7001

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context.applicationContext,
                Intent(context.applicationContext, RoombaMonitoringService::class.java)
            )
        }

        fun stop(context: Context) {
            context.applicationContext.stopService(
                Intent(context.applicationContext, RoombaMonitoringService::class.java)
            )
        }
    }
}
