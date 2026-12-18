package com.roomba.roombaapk.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.roomba.roombaapk.data.model.RoombaState
import com.roomba.roombaapk.data.model.RoombaStatus
import com.roomba.roombaapk.ui.components.formatUptime
import java.util.Locale

private const val ESP32_API_JSON_SAMPLE = """{
  "status": "online",
  "battery": 86,
  "charging": false,
  "docked": false,
  "voltage_mv": 15840,
  "current_ma": -180,
  "temperature_c": 26,
  "capacity_mah": 2580,
  "wifi_rssi": -54,
  "uptime_sec": 14820,
  "firmware": "ESP32-WROOM-32UE v1.5",
  "ota_enabled": true,
  "model": "iRobot Roomba 675",
  "bin_full": false,
  "error_code": 0,
  "error_event_id": 0,
  "error_message": "",
  "last_error_event_id": 0,
  "last_error_code": 0,
  "last_error_message": "",
  "vacuum_on": false,
  "main_brush": false,
  "side_brush": false,
  "sensors": {
    "bumper_left": false,
    "bumper_right": false,
    "cliff_left": false,
    "cliff_front_left": false,
    "cliff_front_right": false,
    "cliff_right": false,
    "wheel_drop_left": false,
    "wheel_drop_right": false,
    "dirt_detect": false,
    "left_wheel_overcurrent": false,
    "right_wheel_overcurrent": false,
    "main_brush_overcurrent": false,
    "side_brush_overcurrent": false
  }
}"""

@Composable
fun InfoScreen(
    state: RoombaState,
    isTestingConnection: Boolean,
    connectionTestResult: String?,
    appVersion: String,
    onTestConnection: () -> Unit,
    onRebootEsp32: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showApiGuide by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }
    var showChangelog by remember { mutableStateOf(false) }
    var changelogText by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Infos & Diagnostics",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        // ESP32 Module Card
        InfoSectionCard(
            title = "Passerelle ESP32",
            icon = Icons.Rounded.Memory
        ) {
            InfoRow("Adresse IP", "${state.espIp}:${state.espPort}")
            InfoRow("Firmware", state.espFirmware)
            InfoRow("Uptime ESP32", if (state.status == RoombaStatus.OFFLINE) "--" else formatUptime(state.espUptimeSec))
            InfoRow(
                "Latence HTTP",
                state.latencyMs?.let { "${it} ms" } ?: "Injoignable"
            )

            // Wi-Fi Signal Bar
            val wifiQuality = if (state.status == RoombaStatus.OFFLINE) {
                0f
            } else {
                ((state.wifiRssi + 100).coerceIn(0, 60)) / 60f
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Qualité Wi-Fi",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (state.status == RoombaStatus.OFFLINE) "Hors-ligne" else "${state.wifiRssi} dBm",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                LinearProgressIndicator(
                    progress = { wifiQuality },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    color = when {
                        wifiQuality > 0.65f -> Color(0xFF10B981)
                        wifiQuality > 0.35f -> Color(0xFFF59E0B)
                        else -> Color(0xFFEF4444)
                    }
                )
            }

            if (connectionTestResult != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = connectionTestResult,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onTestConnection,
                    enabled = !isTestingConnection,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isTestingConnection) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Tester")
                }

                OutlinedButton(
                    onClick = onRebootEsp32,
                    enabled = state.status != RoombaStatus.OFFLINE,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reboot ESP")
                }
            }
        }

        if (state.status !in setOf(RoombaStatus.OFFLINE, RoombaStatus.IDLE)) {
        // Roomba Battery & Hardware Card
        InfoSectionCard(
            title = "Batterie & Matériel Roomba",
            icon = Icons.Rounded.BatteryFull
        ) {
            InfoRow("Modèle", state.roombaModel)
            InfoRow("Statut actuel", state.status.label)
            InfoRow("Niveau de charge", "${state.batteryPercent} %")
            InfoRow("Tension", String.format(Locale.FRANCE, "%.2f V", state.voltageMv / 1000f))
            InfoRow("Courant instantané", "${state.currentMa} mA")
            InfoRow("Température batterie", "${state.temperatureC} °C")
            InfoRow("Capacité restante", "${state.capacityMah} mAh")
            InfoRow("Station d'accueil", if (state.isDocked) "Sur la base" else "Détaché")
        }

        // Real-time Sensors Card
        InfoSectionCard(
            title = "Capteurs Open Interface",
            icon = Icons.Rounded.Sensors
        ) {
            SensorLine("Pare-chocs gauche", state.sensors.bumperLeft)
            SensorLine("Pare-chocs droit", state.sensors.bumperRight)
            SensorLine("Capteur de vide (Cliff)", state.sensors.anyCliff)
            SensorLine("Chute de roue", state.sensors.anyWheelDrop)
            SensorLine("Détection de saleté", state.sensors.dirtDetect, activeIsGood = true)
            SensorLine("Bac à poussière plein", state.binFull)
        }

        // ESP32 API Documentation Card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Protocole API ESP32",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Endpoints REST attendus par l'app",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = { showApiGuide = !showApiGuide },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (showApiGuide) "Masquer" else "Voir")
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = if (showApiGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = showApiGuide) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HorizontalDivider()
                        Text(
                            text = "• GET /api/ping -> 200 OK\n" +
                                "• GET /api/status -> JSON télémétrie Roomba\n" +
                                "• POST /api/command -> {\"cmd\":\"clean|spot|dock|pause|resume|stop|wake|sleep|locate|reboot_esp\"}\n" +
                                "• POST /api/drive -> {\"velocity\":-500..500, \"radius\":int}\n" +
                                "• POST /api/motors -> {\"main_brush\":bool, \"side_brush\":bool, \"vacuum_on\":bool}\n" +
                                "• POST /api/stats/reset -> efface les compteurs persistants et le dernier cycle",
                            style = MaterialTheme.typography.bodySmall
                        )

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = ESP32_API_JSON_SAMPLE,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.padding(12.dp)
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(
                                    ClipData.newPlainText("ESP32 Roomba JSON", ESP32_API_JSON_SAMPLE)
                                )
                                copiedNotice = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (copiedNotice) "JSON copié dans le presse-papiers !" else "Copier l'exemple JSON /api/status")
                        }
                    }
                }
            }
        }

        }

        InfoSectionCard(
            title = "Application",
            icon = Icons.Rounded.SystemUpdate
        ) {
            InfoRow("Version", appVersion)
            Text(
                "Notes de version",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = {
                    changelogText = runCatching {
                        context.assets.open("CHANGELOG.md").bufferedReader().use { it.readText() }
                    }.getOrDefault("Aucun changelog disponible.")
                    showChangelog = true
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Afficher le changelog") }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }

    if (showChangelog) {
        AlertDialog(
            onDismissRequest = { showChangelog = false },
            title = { Text("Changelog Roomba") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    MarkdownChangelog(changelogText)
                }
            },
            confirmButton = { TextButton(onClick = { showChangelog = false }) { Text("Fermer") } }
        )
    }
}

@Composable
private fun MarkdownChangelog(markdown: String) {
    val lines = markdown.lines()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line.isEmpty() -> Spacer(Modifier.height(4.dp))
                line.startsWith("#") -> {
                    val level = line.takeWhile { it == '#' }.length.coerceIn(1, 6)
                    val heading = line.dropWhile { it == '#' }.trim()
                    val style = when (level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    }
                    Text(
                        text = markdownInline(heading),
                        style = style,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                line.startsWith("- ") || line.startsWith("* ") || line.startsWith("+ ") ->
                    Text(
                        text = markdownInline("•  " + line.drop(2)),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                line.matches(Regex("""^\d+\.\s+.*""")) ->
                    Text(markdownInline(line), style = MaterialTheme.typography.bodySmall)
                line.startsWith("> ") ->
                    Text(
                        markdownInline(line.drop(2)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                else -> Text(markdownInline(line), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun markdownInline(source: String) = buildAnnotatedString {
    val tokenPattern = Regex("""(\*\*.+?\*\*|`.+?`|\*.+?\*)""")
    var cursor = 0
    tokenPattern.findAll(source).forEach { match ->
        append(source.substring(cursor, match.range.first))
        val token = match.value
        when {
            token.startsWith("**") -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(token.removePrefix("**").removeSuffix("**"))
            }
            token.startsWith("`") -> withStyle(
                SpanStyle(fontFamily = FontFamily.Monospace, background = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                append(token.removePrefix("`").removeSuffix("`"))
            }
            else -> withStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) {
                append(token.removePrefix("*").removeSuffix("*"))
            }
        }
        cursor = match.range.last + 1
    }
    append(source.substring(cursor))
}

@Composable
private fun InfoSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SensorLine(label: String, active: Boolean, activeIsGood: Boolean = false) {
    val activeColor = if (activeIsGood) Color(0xFF06B6D4) else Color(0xFFEF4444)
    val badgeBg = if (active) activeColor.copy(alpha = 0.15f) else Color(0xFF10B981).copy(alpha = 0.14f)
    val badgeFg = if (active) activeColor else Color(0xFF10B981)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium
        )
        Surface(
            shape = RoundedCornerShape(50),
            color = badgeBg
        ) {
            Text(
                text = if (active) "Détecté" else "Normal",
                style = MaterialTheme.typography.labelSmall,
                color = badgeFg,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}
