package com.roomba.roombaapk.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Adjust
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.roomba.roombaapk.data.model.AppSettings
import com.roomba.roombaapk.data.model.RoombaState
import com.roomba.roombaapk.data.model.RoombaStatus
import com.roomba.roombaapk.data.model.DriveControlMode
import com.roomba.roombaapk.ui.components.ManualControlSheet
import com.roomba.roombaapk.ui.components.RoombaStatusGif
import com.roomba.roombaapk.ui.components.formatDuration
import java.util.Locale

@Composable
fun RoombaScreen(
    state: RoombaState,
    settings: AppSettings,
    manualSpeedMmSec: Int,
    onRefresh: () -> Unit,
    onPrimaryAction: () -> Unit,
    onDock: () -> Unit,
    onSpot: () -> Unit,
    onStopOrSleep: () -> Unit,
    onLocate: () -> Unit,
    onToggleVacuum: () -> Unit,
    onToggleMainBrush: () -> Unit,
    onToggleSideBrush: () -> Unit,
    onSimulateStatus: (RoombaStatus) -> Unit,
    controlMode: DriveControlMode,
    onControlModeChange: (DriveControlMode) -> Unit,
    onManualSpeedChange: (Int) -> Unit,
    onManualDrive: (Int, Int) -> Unit,
    onManualStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var showManualSheet by remember { mutableStateOf(false) }

    fun performHaptic() {
        if (settings.hapticEnabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top Header with connection pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Roomba ESP32",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = state.roombaModel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                ConnectionBadge(state = state)
                IconButton(onClick = {
                    performHaptic()
                    onRefresh()
                }) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Actualiser"
                    )
                }
            }
        }

        // Hero Card with GIF Animation
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RoombaStatusGif(status = state.status)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(state.status.accentColor)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = state.status.label,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when {
                                    state.status == RoombaStatus.ERROR && !state.errorMessage.isNullOrBlank() ->
                                        state.errorMessage
                                    state.status == RoombaStatus.OFFLINE && !state.errorMessage.isNullOrBlank() ->
                                        state.errorMessage
                                    state.status == RoombaStatus.CLEANING ->
                                        "Durée : ${formatDuration(state.activeCleanSeconds)} • ${
                                            String.format(Locale.FRANCE, "%.1f m²", state.activeCleanAreaM2)
                                        }"
                                    else -> state.status.defaultSubtitle
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.status == RoombaStatus.ERROR) {
                                    Color(0xFFEF4444)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Demo status simulator bar (visible when demoMode is enabled)
        if (state.isDemo) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Aperçu des animations GIF (Mode Démo)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 4.dp)
                ) {
                    items(RoombaStatus.entries) { statusItem ->
                        FilterChip(
                            selected = state.status == statusItem,
                            onClick = {
                                performHaptic()
                                onSimulateStatus(statusItem)
                            },
                            label = { Text(statusItem.label) }
                        )
                    }
                }
            }
        }

        // Quick Telemetry Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TelemetryTile(
                modifier = Modifier.weight(1f),
                icon = when {
                    state.isCharging -> Icons.Rounded.BatteryChargingFull
                    state.batteryPercent >= 70 -> Icons.Rounded.BatteryFull
                    else -> Icons.Rounded.BatteryStd
                },
                iconTint = when {
                    state.status == RoombaStatus.OFFLINE -> MaterialTheme.colorScheme.onSurfaceVariant
                    state.batteryPercent <= 20 -> Color(0xFFEF4444)
                    state.isCharging -> Color(0xFF22C55E)
                    else -> MaterialTheme.colorScheme.primary
                },
                label = "Batterie",
                value = if (state.status == RoombaStatus.OFFLINE) "--%" else "${state.batteryPercent}%"
            )

            TelemetryTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.DeleteOutline,
                iconTint = if (state.binFull) Color(0xFFF59E0B) else MaterialTheme.colorScheme.secondary,
                label = "Bac",
                value = when {
                    state.status == RoombaStatus.OFFLINE -> "--"
                    state.binFull -> "Plein"
                    else -> "OK"
                }
            )

            TelemetryTile(
                modifier = Modifier.weight(1f),
                icon = if (state.status == RoombaStatus.OFFLINE) Icons.Rounded.WifiOff else Icons.Rounded.Wifi,
                iconTint = if (state.status == RoombaStatus.OFFLINE) Color(0xFFEF4444) else MaterialTheme.colorScheme.primary,
                label = "Wi-Fi",
                value = if (state.status == RoombaStatus.OFFLINE) "Hors-ligne" else "${state.wifiRssi} dBm"
            )
        }

        // Primary CTA Button
        val (primaryLabel, primaryIcon) = when (state.status) {
            RoombaStatus.CLEANING -> "Mettre en pause" to Icons.Rounded.Pause
            RoombaStatus.PAUSED -> "Reprendre le nettoyage" to Icons.Rounded.PlayArrow
            RoombaStatus.OFFLINE -> "Rechercher le Roomba" to Icons.Rounded.Refresh
            RoombaStatus.IDLE -> "Réveiller & Nettoyer" to Icons.Rounded.CleaningServices
            else -> "Démarrer le nettoyage" to Icons.Rounded.CleaningServices
        }

        Button(
            onClick = {
                performHaptic()
                if (state.status == RoombaStatus.OFFLINE) onRefresh() else onPrimaryAction()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.status == RoombaStatus.CLEANING) {
                    Color(0xFFB45309)
                } else {
                    MaterialTheme.colorScheme.primary
                },
                contentColor = if (state.status == RoombaStatus.CLEANING) {
                    Color.White
                } else {
                    MaterialTheme.colorScheme.onPrimary
                }
            )
        ) {
            Icon(imageVector = primaryIcon, contentDescription = null)
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = primaryLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        // Secondary 2x2 Control Grid
        val isOnline = state.status != RoombaStatus.OFFLINE
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionTileButton(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Home,
                    label = "Retour Base",
                    enabled = isOnline,
                    onClick = {
                        performHaptic()
                        onDock()
                    }
                )
                ActionTileButton(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Adjust,
                    label = "Zone (Spot)",
                    enabled = isOnline,
                    onClick = {
                        performHaptic()
                        onSpot()
                    }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val isRunning = state.status == RoombaStatus.CLEANING || state.status == RoombaStatus.PAUSED
                ActionTileButton(
                    modifier = Modifier.weight(1f),
                    icon = if (isRunning) Icons.Rounded.StopCircle else Icons.Rounded.Bedtime,
                    label = if (isRunning) "Stopper" else "Mettre en veille",
                    enabled = isOnline,
                    onClick = {
                        performHaptic()
                        onStopOrSleep()
                    }
                )
                ActionTileButton(
                    modifier = Modifier.weight(1f),
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    label = "Localiser (Bip)",
                    enabled = isOnline,
                    onClick = {
                        performHaptic()
                        onLocate()
                    }
                )
            }
        }

        // Suction Power & Brushes + Manual Control
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Aspiration & Accessoires",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = state.vacuumOn,
                        onClick = { performHaptic(); onToggleVacuum() },
                        enabled = isOnline,
                        label = { Text("Aspiration", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = state.mainBrushOn,
                        onClick = { performHaptic(); onToggleMainBrush() },
                        enabled = isOnline,
                        label = { Text("Brosse princ.", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = state.sideBrushOn,
                        onClick = { performHaptic(); onToggleSideBrush() },
                        enabled = isOnline,
                        label = { Text("Brosse lat.", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedButton(
                    onClick = {
                        performHaptic()
                        showManualSheet = true
                    },
                    enabled = isOnline,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(imageVector = Icons.Rounded.Gamepad, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ouvrir la télécommande manuelle")
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }

    if (showManualSheet) {
        ManualControlSheet(
            speedMmSec = manualSpeedMmSec,
            controlMode = controlMode,
            sensors = state.sensors,
            hapticEnabled = settings.hapticEnabled,
            keepScreenOn = settings.keepScreenOnManual,
            onSpeedChange = onManualSpeedChange,
            onControlModeChange = onControlModeChange,
            onDrive = onManualDrive,
            onStop = onManualStop,
            onDismiss = { showManualSheet = false }
        )
    }
}

@Composable
private fun ConnectionBadge(state: RoombaState) {
    val (bg, fg, label) = when {
        state.isDemo -> Triple(
            Color(0xFFFEF3C7),
            Color(0xFF92400E),
            "DÉMO"
        )
        state.status == RoombaStatus.OFFLINE -> Triple(
            Color(0xFFFEE2E2),
            Color(0xFFB91C1C),
            "HORS-LIGNE"
        )
        else -> Triple(
            Color(0xFFD1FAE5),
            Color(0xFF065F46),
            state.latencyMs?.let { "${it} ms" } ?: "ESP32 OK"
        )
    }

    Surface(
        shape = RoundedCornerShape(50),
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(fg)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun TelemetryTile(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ActionTileButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(54.dp),
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 12.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge
        )
    }
}
