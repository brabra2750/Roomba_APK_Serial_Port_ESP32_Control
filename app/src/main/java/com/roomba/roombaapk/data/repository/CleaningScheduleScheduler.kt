package com.roomba.roombaapk.data.repository

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.roomba.roombaapk.data.model.CleaningSchedule
import com.roomba.roombaapk.data.model.RoombaStatus
import com.roomba.roombaapk.data.network.Esp32ApiClient
import com.roomba.roombaapk.notifications.RoombaStatusNotifications
import kotlinx.coroutines.flow.first
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object CleaningScheduleScheduler {
    private const val TAG = "roomba_cleaning_schedule"
    private const val KEY_SCHEDULE_ID = "schedule_id"
    private const val KEY_SCHEDULED_AT = "scheduled_at"

    fun replaceAll(context: Context, schedules: List<CleaningSchedule>, enabled: Boolean) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelAllWorkByTag(TAG)
        if (!enabled) return
        schedules.filter { it.enabled && it.days.isNotEmpty() }.forEach { schedule ->
            scheduleNext(context, schedule)
        }
    }

    internal fun scheduleNext(context: Context, schedule: CleaningSchedule) {
        if (!schedule.enabled || schedule.days.isEmpty()) return
        val now = ZonedDateTime.now()
        val next = (0L..7L)
            .map { dayOffset ->
                now.toLocalDate().plusDays(dayOffset)
                    .atTime(schedule.hour, schedule.minute)
                    .atZone(now.zone)
            }
            .firstOrNull { it.isAfter(now) && schedule.days.contains(it.dayOfWeek.value) }
            ?: return
        val scheduledAt = next.toInstant().toEpochMilli()
        val delayMillis = (scheduledAt - System.currentTimeMillis()).coerceAtLeast(1L)
        val uniqueName = "$TAG-${schedule.id}"
        val request = OneTimeWorkRequestBuilder<ScheduledCleaningWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setInputData(
                workDataOf(
                    KEY_SCHEDULE_ID to schedule.id,
                    KEY_SCHEDULED_AT to scheduledAt
                )
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .addTag(TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueName,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    internal const val SCHEDULE_ID_KEY = KEY_SCHEDULE_ID
    internal const val SCHEDULED_AT_KEY = KEY_SCHEDULED_AT
}

class ScheduledCleaningWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val scheduleId = inputData.getString(CleaningScheduleScheduler.SCHEDULE_ID_KEY)
            ?: return Result.failure()
        val repository = SettingsRepository(applicationContext)
        val settings = repository.settingsFlow.first()
        val schedule = repository.schedulesFlow.first()
            .firstOrNull { it.id == scheduleId && it.enabled }

        if (!settings.automaticSchedulesEnabled || schedule == null) return Result.success()

        val scheduledAt = inputData.getLong(CleaningScheduleScheduler.SCHEDULED_AT_KEY, 0L)
        val lateByMillis = System.currentTimeMillis() - scheduledAt
        val maxLatenessMillis = TimeUnit.MINUTES.toMillis(15)
        if (scheduledAt > 0L && lateByMillis > maxLatenessMillis) {
            if (settings.notificationsEnabled) {
                RoombaStatusNotifications.showScheduledCleaningResult(
                    applicationContext,
                    success = false,
                    detail = "Horaire ignoré : Android a rétabli le réseau trop tard.",
                    showWhileInForeground = settings.showNotificationsWhileAppOpen
                )
            }
            CleaningScheduleScheduler.scheduleNext(applicationContext, schedule)
            return Result.success()
        }

        val apiClient = Esp32ApiClient()
        val currentStateResult = apiClient.fetchStatus(settings)
        val currentState = currentStateResult.getOrNull()
        val safeToStart = currentState != null && currentState.status in setOf(
            RoombaStatus.ONLINE,
            RoombaStatus.IDLE,
            RoombaStatus.CHARGING
        )
        val commandResult = if (safeToStart) apiClient.sendCommand(settings, schedule.mode.apiValue) else null
        val resultMessage = when {
            commandResult?.isSuccess == true -> commandResult?.getOrNull().orEmpty()
            commandResult != null -> commandResult.exceptionOrNull()?.localizedMessage ?: "Commande refusée par l’ESP32."
            currentStateResult.isFailure -> currentStateResult.exceptionOrNull()?.localizedMessage ?: "ESP32 inaccessible."
            else -> "Le Roomba est occupé, hors ligne ou en erreur."
        }
        if (settings.notificationsEnabled) {
            RoombaStatusNotifications.showScheduledCleaningResult(
                applicationContext,
                success = commandResult?.isSuccess == true,
                detail = resultMessage,
                showWhileInForeground = settings.showNotificationsWhileAppOpen
            )
        }
        CleaningScheduleScheduler.scheduleNext(applicationContext, schedule)
        return Result.success()
    }
}
