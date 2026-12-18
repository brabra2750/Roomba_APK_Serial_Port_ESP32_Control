package com.roomba.roombaapk.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.style.TextAlign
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
    onWake: () -> Unit,
    onLocate: () -> Unit,
    onToggleVacuum: () -> Unit,
    onToggleMainBrush: () -> Unit,
    onToggleSideBrush: () -> Unit,
    controlMode: DriveControlMode,
    onControlModeChange: (DriveControlMode) -> Unit,
    onManualSpeedChange: (Int) -> Unit,
    onManualDrive: (Int, Int) -> Unit,
    onManualStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var showManualSheet by remember { mutableStateOf(false) }

    if (state.status == RoombaStatus.OFFLINE || state.status == RoombaStatus.IDLE) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                RoombaStatusGif(status = state.status)
                Text(
                    text = state.status.label,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (state.status == RoombaStatus.IDLE) {
                        "Le Roomba est en veille. Réveillez-le pour actualiser ses informations."
                    } else {
                        state.errorMessage ?: "Le Roomba ne répond pas. Vérifiez les paramètres de connexion, le Roomba et l’ESP32."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onWake,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Réveiller le Roomba")
                }
            }
        }
        return
    }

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
                                    state.status == RoombaStatus.CLEANING ->
                                        "Durée : ${formatDuration(state.activeCleanSeconds)} • ${
                                            String.format(Locale.FRANCE, "%.1f m²", state.activeCleanAreaM2)
                                        }"
                                    state.lastCycleId != null && state.lastCycleStatus.equals("Arrêté", ignoreCase = true) ->
                                        "Dernier cycle arrêté après ${formatDuration(state.lastCycleDurationSec)}"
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
                    state.batteryPercent <= 20 -> Color(0xFFEF4444)
                    state.isCharging -> Color(0xFF22C55E)
                    else -> MaterialTheme.colorScheme.primary
                },
                label = "Batterie",
                value = "${state.batteryPercent}%"
            )

            TelemetryTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.DeleteOutline,
                iconTint = if (state.binFull) Color(0xFFF59E0B) else MaterialTheme.colorScheme.secondary,
                label = "Bac",
                value = if (state.binFull) "Plein" else "OK"
            )

            TelemetryTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Wifi,
                iconTint = MaterialTheme.colorScheme.primary,
                label = "Wi-Fi",
                value = "${state.wifiRssi} dBm"
            )
        }

        // Primary CTA Button
        val (primaryLabel, primaryIcon) = when (state.status) {
            RoombaStatus.CLEANING -> "Mettre en pause" to Icons.Rounded.Pause
            RoombaStatus.PAUSED -> "Reprendre le nettoyage" to Icons.Rounded.PlayArrow
            else -> "Démarrer le nettoyage" to Icons.Rounded.CleaningServices
        }

        Button(
            onClick = {
                performHaptic()
                onPrimaryAction()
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
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionTileButton(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Home,
                    label = "Retour Base",
                    onClick = {
                        performHaptic()
                        onDock()
                    }
                )
                ActionTileButton(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Adjust,
                    label = "Zone (Spot)",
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
                    onClick = {
                        performHaptic()
                        onStopOrSleep()
                    }
                )
                ActionTileButton(
                    modifier = Modifier.weight(1f),
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    label = "Localiser (Bip)",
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
                        enabled = true,
                        label = { Text("Aspiration", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = state.mainBrushOn,
                        onClick = { performHaptic(); onToggleMainBrush() },
                        enabled = true,
                        label = { Text("Brosse princ.", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = state.sideBrushOn,
                        onClick = { performHaptic(); onToggleSideBrush() },
                        enabled = true,
                        label = { Text("Brosse lat.", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedButton(
                    onClick = {
                        performHaptic()
                        showManualSheet = true
                    },
                    enabled = true,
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
    val bg = Color(0xFFD1FAE5)
    val fg = Color(0xFF065F46)
    val label = state.latencyMs?.let { "${it} ms" } ?: "ESP32 OK"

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
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilledTonalButton(
        onClick = onClick,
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
