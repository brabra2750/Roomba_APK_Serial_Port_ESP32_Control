package com.roomba.roombaapk.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.roomba.roombaapk.MainActivity
import com.roomba.roombaapk.R
import com.roomba.roombaapk.data.model.RoombaState
import com.roomba.roombaapk.data.model.RoombaStatus
import java.util.concurrent.atomic.AtomicInteger

object RoombaAppVisibility {
    @Volatile
    var isForeground: Boolean = false
}

object RoombaStatusNotifications {
    private const val CHANNEL_ID = "roomba_status"
    private const val CHANNEL_NAME = "État du Roomba"
    private val nextNotificationId = AtomicInteger(1)
    private val notificationLock = Any()
    private var lastNotificationSignature: String? = null

    fun show(context: Context, state: RoombaState, showWhileInForeground: Boolean = true) {
        val detail = when (state.status) {
            RoombaStatus.ERROR -> state.errorMessage ?: state.lastErrorMessage ?: "Une intervention est requise."
            RoombaStatus.OFFLINE -> state.errorMessage ?: "Vérifiez la connexion Wi-Fi et l’ESP32."
            RoombaStatus.CLEANING -> buildString {
                append("Cycle en cours")
                if (state.activeCleanSeconds > 0) {
                    append(" • ")
                    append(state.activeCleanSeconds / 60)
                    append(" min")
                }
                append(" • Batterie ")
                append(state.batteryPercent)
                append(" %")
            }
            RoombaStatus.CHARGING -> "Batterie : ${state.batteryPercent} %"
            else -> state.lastActionFeedback?.takeIf(String::isNotBlank)
                ?: state.status.defaultSubtitle
        }
        post(context, "Roomba • ${state.status.label}", detail, showWhileInForeground)
    }

    fun showLowBattery(
        context: Context,
        state: RoombaState,
        thresholdPercent: Int,
        showWhileInForeground: Boolean = true
    ) {
        val detail = "Batterie à ${state.batteryPercent} %, seuil réglé à $thresholdPercent %. " +
            "Le Roomba n’est pas sur sa station."
        post(context, "Batterie faible • Roomba", detail, showWhileInForeground)
    }

    fun showCycleSummary(
        context: Context,
        state: RoombaState,
        showWhileInForeground: Boolean = true
    ) {
        val minutes = state.lastCycleDurationSec / 60
        val seconds = state.lastCycleDurationSec % 60
        val detail = buildString {
            append("Durée : %d min %02d s".format(minutes, seconds))
            append(" • Surface : ")
            append("%.1f".format(java.util.Locale.FRANCE, state.lastCycleAreaM2))
            append(" m² • Batterie : ")
            append(state.lastCycleBatteryDelta)
            append(" %")
            append(" • ")
            append(state.lastCycleStatus)
            state.lastCycleError?.takeIf(String::isNotBlank)?.let {
                append(" • ")
                append(it)
            }
        }
        val title = when {
            !state.lastCycleError.isNullOrBlank() -> "Nettoyage interrompu"
            state.lastCycleStatus.equals("Arrêté", ignoreCase = true) -> "Cycle arrêté"
            else -> "Nettoyage terminé"
        }
        post(context, title, detail, showWhileInForeground)
    }

    fun showScheduledCleaningResult(
        context: Context,
        success: Boolean,
        detail: String,
        showWhileInForeground: Boolean = true
    ) {
        post(
            context,
            if (success) "Nettoyage programmé lancé" else "Nettoyage programmé non lancé",
            detail,
            showWhileInForeground
        )
    }

    @SuppressLint("MissingPermission")
    private fun post(context: Context, title: String, detail: String, showWhileInForeground: Boolean) {
        if (!showWhileInForeground && RoombaAppVisibility.isForeground) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(CHANNEL_ID) == null
        ) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Changements d’état, diagnostics et alertes de batterie"
                }
            )
        }

        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_roomba_foreground)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        val signature = "$title\u0000$detail"
        synchronized(notificationLock) {
            if (signature == lastNotificationSignature) return
            NotificationManagerCompat.from(context).notify(nextNotificationId.getAndIncrement(), notification)
            lastNotificationSignature = signature
        }
    }
}
