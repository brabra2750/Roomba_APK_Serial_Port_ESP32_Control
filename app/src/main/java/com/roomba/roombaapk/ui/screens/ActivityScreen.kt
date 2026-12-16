package com.roomba.roombaapk.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.roomba.roombaapk.data.model.CleanMode
import com.roomba.roombaapk.data.model.CleaningLogEntry
import com.roomba.roombaapk.data.model.CleaningSchedule
import com.roomba.roombaapk.data.model.RoombaState
import com.roomba.roombaapk.ui.components.formatDuration
import java.util.Locale
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dayLabels = listOf(
    1 to "Lun",
    2 to "Mar",
    3 to "Mer",
    4 to "Jeu",
    5 to "Ven",
    6 to "Sam",
    7 to "Dim"
)

@Composable
fun ActivityScreen(
    state: RoombaState,
    schedules: List<CleaningSchedule>,
    logs: List<CleaningLogEntry>,
    automaticSchedulesEnabled: Boolean,
    onAddSchedule: (hour: Int, minute: Int, days: Set<Int>, mode: CleanMode) -> Unit,
    onToggleSchedule: (String) -> Unit,
    onDeleteSchedule: (String) -> Unit,
    onAutomaticSchedulesEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Activité & Planning",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        // Summary Stats
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatCard(
                modifier = Modifier.weight(1f),
                value = "${state.totalCleanRuns}",
                label = "Cycles"
            )
            StatCard(
                modifier = Modifier.weight(1f),
                value = "${state.totalCleanAreaM2} m²",
                label = "Nettoyés"
            )
            StatCard(
                modifier = Modifier.weight(1f),
                value = String.format(Locale.FRANCE, "%.1f h", state.totalCleanHours),
                label = "Temps total"
            )
        }

        WeeklyCycleChart(logs)

        // Schedules Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Programmation",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Button(
                onClick = { showAddDialog = true },
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(imageVector = Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Ajouter")
            }
        }

        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Exécuter les programmes", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (automaticSchedulesEnabled) "Les horaires activés peuvent démarrer le Roomba automatiquement."
                            else "Désactivé par défaut : activez cette option après avoir vérifié vos horaires.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = automaticSchedulesEnabled,
                        onCheckedChange = onAutomaticSchedulesEnabledChange
                    )
                }
                if (automaticSchedulesEnabled) {
                    Text(
                        "Android peut retarder un horaire. S’il arrive avec plus de 15 minutes de retard, il est ignoré.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (schedules.isEmpty()) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Text(
                    text = "Aucun nettoyage programmé. Ajoutez un horaire automatique pour votre Roomba.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                schedules.forEach { schedule ->
                    ScheduleItemCard(
                        schedule = schedule,
                        onToggle = { onToggleSchedule(schedule.id) },
                        onDelete = { onDeleteSchedule(schedule.id) }
                    )
                }
            }
        }

        // Cleaning History Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Historique des cycles",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (logs.isEmpty()) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Text(
                    text = "Aucun cycle enregistré pour le moment.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                logs.forEach { entry ->
                    LogItemCard(entry = entry)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }

    if (showAddDialog) {
        AddScheduleDialog(
            onConfirm = { h, m, days, mode ->
                onAddSchedule(h, m, days, mode)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false }
        )
    }
}

@Composable
private fun WeeklyCycleChart(logs: List<CleaningLogEntry>) {
    val days = remember(logs) {
        val today = LocalDate.now()
        (6 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            val minutes = logs.asSequence()
                .filter { entry ->
                    entry.durationSec > 0 &&
                        Instant.ofEpochMilli(entry.timestampMillis)
                            .atZone(ZoneId.systemDefault()).toLocalDate() == date
                }
                .sumOf { it.durationSec } / 60
            date to minutes
        }
    }
    val maxMinutes = days.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    val dayFormatter = remember { DateTimeFormatter.ofPattern("EEE d", Locale.FRANCE) }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Temps de nettoyage • 7 jours", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (days.none { it.second > 0 }) {
                Text("Aucun cycle enregistré cette semaine.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                days.forEach { (date, minutes) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(date.format(dayFormatter), modifier = Modifier.width(48.dp), style = MaterialTheme.typography.labelSmall)
                        LinearProgressIndicator(
                            progress = { minutes.toFloat() / maxMinutes },
                            modifier = Modifier.weight(1f).height(8.dp)
                        )
                        Text("$minutes min", modifier = Modifier.width(54.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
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
private fun ScheduleItemCard(
    schedule: CleaningSchedule,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val timeText = String.format(Locale.FRANCE, "%02d:%02d", schedule.hour, schedule.minute)
    val daysText = dayLabels
        .filter { it.first in schedule.days }
        .joinToString(" • ") { it.second }
        .ifEmpty { "Tous les jours" }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                tint = if (schedule.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = daysText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = schedule.mode.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Switch(
                checked = schedule.enabled,
                onCheckedChange = { onToggle() }
            )
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "Supprimer",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LogItemCard(entry: CleaningLogEntry) {
    val statusColor = if (entry.isSuccess) Color(0xFF10B981) else Color(0xFFF59E0B)
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (entry.isSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.timestampLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (!entry.errorMessage.isNullOrBlank()) {
                    Text(
                        text = entry.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text(
                        text = "${entry.modeLabel} • ${formatDuration(entry.durationSec)} • ${
                            String.format(Locale.FRANCE, "%.1f m²", entry.areaM2)
                        }",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = statusColor.copy(alpha = 0.14f)
            ) {
                Text(
                    text = entry.statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun AddScheduleDialog(
    onConfirm: (hour: Int, minute: Int, days: Set<Int>, mode: CleanMode) -> Unit,
    onDismiss: () -> Unit
) {
    var hour by remember { mutableIntStateOf(10) }
    var minute by remember { mutableIntStateOf(0) }
    var selectedDays by remember { mutableStateOf(setOf(1, 3, 5)) }
    var mode by remember { mutableStateOf(CleanMode.CLEAN) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nouveau programme") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Time stepper
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FilledTonalIconButton(onClick = { hour = (hour + 1) % 24 }) { Text("+") }
                        Text(
                            text = hour.toString().padStart(2, '0'),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        FilledTonalIconButton(onClick = { hour = (hour + 23) % 24 }) { Text("-") }
                    }
                    Text(
                        text = ":",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FilledTonalIconButton(onClick = { minute = (minute + 15) % 60 }) { Text("+") }
                        Text(
                            text = minute.toString().padStart(2, '0'),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        FilledTonalIconButton(onClick = { minute = (minute + 45) % 60 }) { Text("-") }
                    }
                }

                Text("Jours", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    dayLabels.forEach { (id, label) ->
                        val selected = id in selectedDays
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedDays = if (selected) selectedDays - id else selectedDays + id
                            },
                            label = { Text(label.take(1)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text("Mode & Aspiration", style = MaterialTheme.typography.labelMedium)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    CleanMode.entries.forEachIndexed { idx, item ->
                        SegmentedButton(
                            selected = mode == item,
                            onClick = { mode = item },
                            shape = SegmentedButtonDefaults.itemShape(idx, CleanMode.entries.size)
                        ) {
                            Text(item.label)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(hour, minute, selectedDays, mode) }) {
                Text("Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuler")
            }
        }
    )
}
