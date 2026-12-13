package com.roomba.roombaapk.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateLeft
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.roomba.roombaapk.data.model.DriveControlMode
import com.roomba.roombaapk.data.model.RoombaSensors
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualControlSheet(
    speedMmSec: Int,
    controlMode: DriveControlMode,
    sensors: RoombaSensors,
    hapticEnabled: Boolean,
    keepScreenOn: Boolean,
    onSpeedChange: (Int) -> Unit,
    onControlModeChange: (DriveControlMode) -> Unit,
    onDrive: (velocity: Int, radius: Int) -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val view = LocalView.current

    if (keepScreenOn) {
        DisposableEffect(view) {
            val previous = view.keepScreenOn
            view.keepScreenOn = true
            onDispose {
                view.keepScreenOn = previous
                onStop()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Télécommande manuelle", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                text = "Le Roomba s’arrête au relâchement ou si la connexion est perdue.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(16.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                DriveControlMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = controlMode == mode,
                        onClick = { onControlModeChange(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, DriveControlMode.entries.size)
                    ) { Text(mode.label) }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
            ) {
                SensorAlertBadge("Choc", sensors.anyBumper)
                SensorAlertBadge("Vide", sensors.anyCliff)
                SensorAlertBadge("Roues", sensors.anyWheelDrop)
                SensorAlertBadge("Moteur", sensors.anyOvercurrent)
            }

            Spacer(Modifier.height(18.dp))
            if (controlMode == DriveControlMode.DPAD) {
                DPad(hapticEnabled = hapticEnabled, speedMmSec = speedMmSec, onDrive = onDrive, onStop = onStop)
            } else {
                JoystickControl(speedMmSec = speedMmSec, onDrive = onDrive, onStop = onStop)
            }

            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Vitesse de déplacement", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "$speedMmSec mm/s",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = speedMmSec.toFloat(),
                    onValueChange = { onSpeedChange(it.roundToInt()) },
                    valueRange = 80f..450f,
                    steps = 6
                )
            }
        }
    }
}

@Composable
private fun DPad(
    hapticEnabled: Boolean,
    speedMmSec: Int,
    onDrive: (Int, Int) -> Unit,
    onStop: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HoldDriveButton(Icons.Rounded.ArrowUpward, "Avancer", hapticEnabled, { onDrive(speedMmSec, 32768) }, onStop)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            HoldDriveButton(Icons.AutoMirrored.Rounded.RotateLeft, "Tourner à gauche", hapticEnabled, { onDrive(speedMmSec, 1) }, onStop)
            Surface(
                onClick = onStop,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(68.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Stop, contentDescription = "Arrêt d'urgence", modifier = Modifier.size(32.dp))
                }
            }
            HoldDriveButton(Icons.AutoMirrored.Rounded.RotateRight, "Tourner à droite", hapticEnabled, { onDrive(speedMmSec, -1) }, onStop)
        }
        HoldDriveButton(Icons.Rounded.ArrowDownward, "Reculer", hapticEnabled, { onDrive(-speedMmSec, 32768) }, onStop)
    }
}

@Composable
private fun HoldDriveButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    hapticEnabled: Boolean,
    command: () -> Unit,
    onRelease: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val currentCommand by rememberUpdatedState(command)
    val currentOnRelease by rememberUpdatedState(onRelease)
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (pressed) {
            while (true) {
                currentCommand()
                delay(300)
            }
        }
    }

    Box(
        modifier = Modifier.size(72.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (pressed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer)
            .pointerInput(hapticEnabled) {
                detectTapGestures(onPress = {
                    pressed = true
                    if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    tryAwaitRelease()
                    pressed = false
                    currentOnRelease()
                })
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (pressed) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(34.dp)
        )
    }
}

@Composable
private fun JoystickControl(
    speedMmSec: Int,
    onDrive: (Int, Int) -> Unit,
    onStop: () -> Unit
) {
    var stickOffset by remember { mutableStateOf(Offset.Zero) }
    var joystickInput by remember { mutableStateOf(Offset.Zero) }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val handleColor = MaterialTheme.colorScheme.primaryContainer
    val centerColor = MaterialTheme.colorScheme.primary

    LaunchedEffect(joystickInput, speedMmSec) {
        val active = joystickDriveCommand(joystickInput, speedMmSec)
        if (active == null) {
            onStop()
        } else {
            while (true) {
                onDrive(active.first, active.second)
                delay(300)
            }
        }
    }

    Canvas(
        modifier = Modifier.size(224.dp)
            .pointerInput(Unit) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxRadius = minOf(size.width, size.height) * 0.34f
                fun updateCommand(point: Offset) {
                    val delta = point - center
                    val length = hypot(delta.x, delta.y)
                    val scale = if (length > maxRadius) maxRadius / length else 1f
                    val bounded = delta * scale
                    stickOffset = bounded
                    joystickInput = Offset(
                        x = (bounded.x / maxRadius).coerceIn(-1f, 1f),
                        y = (-bounded.y / maxRadius).coerceIn(-1f, 1f)
                    )
                }
                detectDragGestures(
                    onDragStart = ::updateCommand,
                    onDragEnd = {
                        stickOffset = Offset.Zero
                        joystickInput = Offset.Zero
                    },
                    onDragCancel = {
                        stickOffset = Offset.Zero
                        joystickInput = Offset.Zero
                    }
                ) { change, _ ->
                    change.consume()
                    updateCommand(change.position)
                }
            }
    ) {
        val radius = size.minDimension * 0.42f
        drawCircle(trackColor, radius)
        drawCircle(outlineColor, radius, style = Stroke(width = 3.dp.toPx()))
        drawCircle(handleColor, radius * 0.36f, center = center + stickOffset)
        drawCircle(centerColor, radius * 0.2f, center = center + stickOffset)
    }
}

private fun joystickDriveCommand(input: Offset, speedMmSec: Int): Pair<Int, Int>? {
    val horizontal = input.x
    val vertical = input.y
    val rawVelocity = (vertical * speedMmSec).roundToInt()
    val turningInPlace = abs(rawVelocity) < 8 && abs(horizontal) >= 0.08f
    val velocity = if (turningInPlace) speedMmSec.coerceAtMost(180) else rawVelocity
    if (abs(velocity) < 8 && abs(horizontal) < 0.08f) return null
    val radius = when {
        abs(horizontal) < 0.08f -> 32768
        turningInPlace -> if (horizontal > 0) -1 else 1
        else -> (500f / abs(horizontal)).roundToInt().coerceIn(500, 2000) *
            if (horizontal > 0) -1 else 1
    }
    return velocity to radius
}

@Composable
private fun SensorAlertBadge(label: String, active: Boolean) {
    val background = if (active) Color(0xFFEF4444).copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant
    val foreground = if (active) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = RoundedCornerShape(50), color = background) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (active) {
                Icon(Icons.Rounded.Warning, contentDescription = null, tint = foreground, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(3.dp))
            }
            Text(
                text = if (active) "$label !" else "$label OK",
                style = MaterialTheme.typography.labelSmall,
                color = foreground,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}
