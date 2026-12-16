package com.roomba.roombaapk.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.Notifications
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.roomba.roombaapk.BuildConfig
import com.roomba.roombaapk.data.model.AppSettings
import com.roomba.roombaapk.data.model.ThemeMode
import com.roomba.roombaapk.data.network.AppUpdateInfo
import com.roomba.roombaapk.data.network.Esp32FirmwareRelease

@Composable
fun SettingsScreen(
    settings: AppSettings,
    isTestingConnection: Boolean,
    connectionTestResult: String?,
    cloudConfigured: Boolean,
    cloudEmail: String?,
    isSyncing: Boolean,
    syncMessage: String?,
    isCheckingUpdate: Boolean,
    updateMessage: String?,
    updateInfo: AppUpdateInfo?,
    espFirmware: String,
    espFirmwareOnline: Boolean,
    espFirmwareOtaEnabled: Boolean,
    espFirmwareReady: Boolean,
    isCheckingEsp32Firmware: Boolean,
    esp32FirmwareUpdate: Esp32FirmwareRelease?,
    esp32FirmwareMessage: String?,
    isInstallingEsp32Firmware: Boolean,
    onCheckEsp32Firmware: () -> Unit,
    onInstallEsp32Firmware: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onSaveEspConnection: (host: String, port: String, token: String) -> Unit,
    onTestConnection: () -> Unit,
    onPollingIntervalChange: (Int) -> Unit,
    onHapticChange: (Boolean) -> Unit,
    onAutoWakeChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onNotificationsEnabledChange: (Boolean) -> Unit,
    onShowNotificationsWhileAppOpenChange: (Boolean) -> Unit,
    onLowBatteryAlertChange: (Boolean) -> Unit,
    onLowBatteryThresholdChange: (Int) -> Unit,
    onBackgroundMonitoringChange: (Boolean) -> Unit,
    onSignIn: (String, String) -> Unit,
    onCreateAccount: (String, String) -> Unit,
    onSignOut: () -> Unit,
    onManualSync: () -> Unit,
    onSyncIntervalChange: (Int) -> Unit,
    onCheckUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
    onResetStats: () -> Unit,
    onResetAllSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var hostInput by remember(settings.espHost) { mutableStateOf(settings.espHost) }
    var portInput by remember(settings.espPort) { mutableStateOf(settings.espPort.toString()) }
    var tokenInput by remember(settings.apiToken) { mutableStateOf(settings.apiToken) }
    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var confirmEspFirmwareDialog by remember { mutableStateOf(false) }
    var confirmResetStatsDialog by remember { mutableStateOf(false) }
    var confirmResetDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Paramètres", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        SettingsSectionCard("Apparence & Thème", Icons.Rounded.Palette) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    val icon = when (mode) {
                        ThemeMode.AUTO -> Icons.Rounded.BrightnessAuto
                        ThemeMode.LIGHT -> Icons.Rounded.LightMode
                        ThemeMode.DARK -> Icons.Rounded.DarkMode
                    }
                    SegmentedButton(
                        selected = settings.themeMode == mode,
                        onClick = { onThemeModeChange(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    ) { Text(mode.label) }
                }
            }
            Text(settings.themeMode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        SettingsSectionCard("Connexion ESP32", Icons.Rounded.Router) {
            OutlinedTextField(
                value = hostInput, onValueChange = { hostInput = it },
                label = { Text("Adresse IP ou hôte mDNS") },
                placeholder = { Text("192.168.1.50 ou roomba.local") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = portInput, onValueChange = { portInput = it.filter(Char::isDigit) },
                label = { Text("Port HTTP") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = tokenInput, onValueChange = { tokenInput = it },
                label = { Text("Jeton Bearer (optionnel)") }, singleLine = true,
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showToken = !showToken }) {
                        Icon(if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Afficher ou masquer le jeton")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { onSaveEspConnection(hostInput, portInput, tokenInput) },
                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Save, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Enregistrer")
                }
                FilledTonalButton(
                    onClick = {
                        onSaveEspConnection(hostInput, portInput, tokenInput)
                        onTestConnection()
                    },
                    enabled = !isTestingConnection,
                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)
                ) {
                    if (isTestingConnection) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Rounded.NetworkCheck, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tester")
                }
            }
            connectionTestResult?.let { StatusMessage(it) }

            Text("Intervalle de rafraîchissement du Roomba", style = MaterialTheme.typography.labelLarge)
            IntervalSelector(
                values = listOf(1, 2, 5, 10),
                selected = settings.pollingIntervalSec,
                labels = listOf("1s", "2s", "5s", "10s"),
                onSelected = onPollingIntervalChange
            )
        }

        SettingsSectionCard("Synchronisation de l’historique", Icons.Rounded.CloudSync) {
            if (!cloudConfigured) {
                Text(
                    "Firebase n’est pas configuré. Ajoute app/google-services.json après avoir créé le projet Firebase. Les étapes sont dans FIREBASE_SETUP.md.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (cloudEmail == null) {
                Text(
                    "Crée un compte ou connecte-toi avec le même e-mail sur chaque téléphone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = emailInput, onValueChange = { emailInput = it },
                    label = { Text("E-mail") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = passwordInput, onValueChange = { passwordInput = it },
                    label = { Text("Mot de passe") }, singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Afficher ou masquer le mot de passe")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onSignIn(emailInput, passwordInput) },
                        enabled = !isSyncing && emailInput.isNotBlank() && passwordInput.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) { Text("Connexion") }
                    Button(
                        onClick = { onCreateAccount(emailInput, passwordInput) },
                        enabled = !isSyncing && emailInput.isNotBlank() && passwordInput.length >= 6,
                        modifier = Modifier.weight(1f)
                    ) { Text("Créer un compte") }
                }
            } else {
                Text("Compte connecté : $cloudEmail", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onManualSync,
                        enabled = !isSyncing,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isSyncing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.CloudSync, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Synchroniser")
                    }
                    OutlinedButton(onClick = onSignOut) { Text("Déconnexion") }
                }
            }
            Text("Synchronisation automatique", style = MaterialTheme.typography.labelLarge)
            IntervalSelector(
                values = listOf(15, 30, 60, 360),
                selected = settings.autoSyncMinutes,
                labels = listOf("15 min", "30 min", "1 h", "6 h"),
                onSelected = onSyncIntervalChange
            )
            Text(
                "Les changements sont partagés en direct dans l’app. En arrière-plan, Android peut retarder les mises à jour pour économiser la batterie.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            syncMessage?.let { StatusMessage(it) }
        }

        SettingsSectionCard("Comportement & Confort", Icons.Rounded.Tune) {
            SwitchSettingRow("Retour haptique", "Vibrations légères lors de l'appui", settings.hapticEnabled, onHapticChange)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SwitchSettingRow("Réveil automatique", "Réveille le Roomba avant un cycle", settings.autoWakeBeforeClean, onAutoWakeChange)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SwitchSettingRow("Écran actif en télécommande", "Empêche la mise en veille pendant le pilotage", settings.keepScreenOnManual, onKeepScreenOnChange)
        }

        SettingsSectionCard("Notifications & alertes", Icons.Rounded.Notifications) {
            SwitchSettingRow(
                "Notifications d’état",
                "Alertes de connexion, nettoyage, retour à la base et diagnostics",
                settings.notificationsEnabled,
                onNotificationsEnabledChange
            )
            if (settings.notificationsEnabled) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchSettingRow(
                    "Afficher les notifications dans l’application",
                    "Désactivé : les alertes système apparaissent uniquement quand l’application est hors écran. La notification permanente de surveillance reste affichée si le suivi en arrière-plan est activé.",
                    settings.showNotificationsWhileAppOpen,
                    onShowNotificationsWhileAppOpenChange
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchSettingRow(
                    "Alerte de batterie faible",
                    "Préviens quand le Roomba passe sous le seuil choisi",
                    settings.lowBatteryAlertEnabled,
                    onLowBatteryAlertChange
                )
                if (settings.lowBatteryAlertEnabled) {
                    Text("Seuil de batterie", style = MaterialTheme.typography.labelLarge)
                    IntervalSelector(
                        values = listOf(10, 15, 20, 25, 30),
                        selected = settings.lowBatteryThresholdPercent,
                        labels = listOf("10 %", "15 %", "20 %", "25 %", "30 %"),
                        onSelected = onLowBatteryThresholdChange
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SwitchSettingRow(
                "Surveillance en arrière-plan",
                "Continue le suivi quand l’application est masquée. Une notification permanente indique que la surveillance est active.",
                settings.backgroundMonitoringEnabled,
                onBackgroundMonitoringChange
            )
            Text(
                "Les autorisations Android se gèrent aussi depuis les réglages système.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Notifications, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Gérer les notifications Android")
            }
        }

        SettingsSectionCard("Maintenance", Icons.Rounded.DeleteSweep) {
            Text(
                if (cloudEmail != null) {
                    "Efface les compteurs de l’ESP32, l’historique local et les cycles Firebase. L’ESP32 doit être joignable."
                } else {
                    "Efface les compteurs de l’ESP32 et l’historique local. Connectez un compte pour effacer aussi Firebase."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = { confirmResetStatsDialog = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Effacer l’historique et les compteurs") }
            OutlinedButton(
                onClick = { confirmResetDialog = true },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text("Réinitialiser tous les paramètres") }
        }

        SettingsSectionCard("Mises à jour de l’application et de l’ESP32", Icons.Rounded.SystemUpdate) {
            Text("Version installée : ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
            Button(
                onClick = onCheckUpdates,
                enabled = !isCheckingUpdate,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isCheckingUpdate) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Vérifier si l’app est à jour")
            }
            updateMessage?.let { StatusMessage(it) }
            updateInfo?.takeIf { it.isNewer && it.apkUrl != null }?.let { info ->
                Text("Version ${info.versionName}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Button(onClick = onInstallUpdate, modifier = Modifier.fillMaxWidth()) {
                    Text("Télécharger et installer")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                "Version du programme ESP32 : ${espFirmware.ifBlank { "Inconnue" }}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            if (!espFirmwareOnline) {
                Text(
                    "Connecte l’ESP32 pour lire sa version et vérifier les mises à jour.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (!espFirmwareOtaEnabled) {
                Text(
                    "Pour autoriser l’OTA, définis le même jeton API dans le programme ESP32 et dans les paramètres de l’application.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (!espFirmwareReady) {
                Text(
                    "La mise à jour est disponible lorsque le Roomba est à l’arrêt ou sur sa base.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onCheckEsp32Firmware,
                enabled = espFirmwareOnline && !isCheckingEsp32Firmware && !isInstallingEsp32Firmware,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isCheckingEsp32Firmware) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Vérifier le firmware ESP32")
            }
            esp32FirmwareMessage?.let { StatusMessage(it) }
            esp32FirmwareUpdate?.takeIf { it.isNewer }?.let { firmware ->
                Text(
                    "Version ${firmware.versionName} disponible",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Button(
                    onClick = { confirmEspFirmwareDialog = true },
                    enabled = espFirmwareOnline && espFirmwareOtaEnabled && espFirmwareReady && !isInstallingEsp32Firmware,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isInstallingEsp32Firmware) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isInstallingEsp32Firmware) "Mise à jour en cours…" else "Télécharger et installer le firmware")
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }

    if (confirmEspFirmwareDialog) {
        AlertDialog(
            onDismissRequest = { confirmEspFirmwareDialog = false },
            title = { Text("Mettre à jour le firmware ESP32 ?") },
            text = {
                Text(
                    "Le Roomba doit rester à l’arrêt ou sur sa base. Garde l’ESP32 alimenté et le téléphone connecté au même réseau Wi-Fi jusqu’à son redémarrage."
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirmEspFirmwareDialog = false
                    onInstallEsp32Firmware()
                }) {
                    Text("Lancer la mise à jour")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEspFirmwareDialog = false }) { Text("Annuler") }
            }
        )
    }

    if (confirmResetStatsDialog) {
        AlertDialog(
            onDismissRequest = { confirmResetStatsDialog = false },
            title = { Text("Effacer toutes les données de nettoyage ?") },
            text = {
                Text(
                    if (cloudEmail != null) {
                        "Cette action supprimera les cycles du téléphone et de Firebase, ainsi que les compteurs persistés sur l’ESP32."
                    } else {
                        "Cette action supprimera les cycles locaux et les compteurs persistés sur l’ESP32. Firebase ne sera pas modifié sans compte connecté."
                    }
                )
            },
            confirmButton = {
                Button(onClick = { confirmResetStatsDialog = false; onResetStats() }) {
                    Text("Tout effacer")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetStatsDialog = false }) { Text("Annuler") }
            }
        )
    }

    if (confirmResetDialog) {
        AlertDialog(
            onDismissRequest = { confirmResetDialog = false },
            title = { Text("Réinitialiser les paramètres ?") },
            text = { Text("L’adresse IP ESP32, le thème, les programmes et les préférences reviendront aux valeurs par défaut.") },
            confirmButton = {
                Button(
                    onClick = { confirmResetDialog = false; onResetAllSettings() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Réinitialiser") }
            },
            dismissButton = { TextButton(onClick = { confirmResetDialog = false }) { Text("Annuler") } }
        )
    }
}

@Composable
private fun IntervalSelector(
    values: List<Int>,
    selected: Int,
    labels: List<String>,
    onSelected: (Int) -> Unit
) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        values.forEachIndexed { index, value ->
            SegmentedButton(
                selected = selected == value,
                onClick = { onSelected(value) },
                shape = SegmentedButtonDefaults.itemShape(index, values.size)
            ) { Text(labels[index], maxLines = 1) }
        }
    }
}

@Composable
private fun StatusMessage(message: String) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            content()
        }
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
