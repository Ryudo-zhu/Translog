package com.ronaldo.translog

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsTab(tick: Int, refresh: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    val scope = rememberCoroutineScope()

    val overlayOk = remember(tick) { canDrawOverlays(context) }
    val notifOk = remember(tick) { hasNotificationPermission(context) }
    val batteryOk = remember(tick) { isIgnoringBatteryOptimizations(context) }
    var running by remember(tick) { mutableStateOf(BubbleService.isRunning) }

    var key by remember { mutableStateOf(settings.geminiKey) }
    var model by remember { mutableStateOf(settings.geminiModel) }
    var geminiStatus by remember { mutableStateOf("") }

    var retention by remember { mutableFloatStateOf(settings.retention) }
    var newPerDay by remember { mutableFloatStateOf(settings.newPerDay.toFloat()) }
    var reminderOn by remember { mutableStateOf(settings.reminderEnabled) }
    var reminderHour by remember { mutableFloatStateOf(settings.reminderHour.toFloat()) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )

        // Izin + bubble
        SettingsCard("Izin & bubble") {
            PermissionRow("Tampil di atas aplikasi lain", overlayOk, "Beri izin") { openOverlaySettings(context) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PermissionRow("Notifikasi (bubble & pengingat)", notifOk, "Izinkan") {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            PermissionRow("Tanpa batasan baterai (disarankan)", batteryOk, "Atur") {
                requestIgnoreBatteryOptimizations(context)
            }
            if (running) {
                OutlinedButton(onClick = {
                    stopBubble(context)
                    running = false
                }, modifier = Modifier.fillMaxWidth()) { Text("Matikan bubble") }
            } else {
                Button(
                    onClick = {
                        startBubble(context)
                        running = true
                    },
                    enabled = overlayOk,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Nyalakan bubble") }
            }
        }

        // Gemini
        SettingsCard("Gemini (tombol Jelaskan)") {
            Text(
                text = "Buat API key gratis di Google AI Studio, lalu tempel di sini. Key hanya disimpan di HP ini.",
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))
                )
            }) { Text("Buka aistudio.google.com/apikey") }
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text("API key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text("Model") },
                supportingText = { Text("Default: ${AppSettings.DEFAULT_MODEL}") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    settings.geminiKey = key
                    settings.geminiModel = model
                    geminiStatus = "Tersimpan."
                }) { Text("Simpan") }
                OutlinedButton(onClick = {
                    settings.geminiKey = key
                    settings.geminiModel = model
                    if (key.isBlank()) {
                        geminiStatus = "API key masih kosong."
                    } else {
                        geminiStatus = "Menguji…"
                        scope.launch {
                            geminiStatus = try {
                                val ex = GeminiClient(key.trim(), settings.geminiModel)
                                    .explain("break a leg", "en", null, null)
                                "Berhasil: \"break a leg\" = ${ex.meaning}"
                            } catch (e: Exception) {
                                "Gagal: ${e.message}"
                            }
                        }
                    }
                }) { Text("Uji koneksi") }
            }
            if (geminiStatus.isNotBlank()) {
                Text(geminiStatus, style = MaterialTheme.typography.bodySmall)
            }
        }

        // Review
        SettingsCard("Review") {
            Text("Target ingatan: ${(retention * 100).roundToInt()}%", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = retention,
                onValueChange = { retention = it },
                onValueChangeFinished = { settings.retention = retention },
                valueRange = 0.80f..0.95f,
                steps = 14,
            )
            Text(
                text = "Lebih tinggi = lebih jarang lupa, tapi review lebih sering.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text("Kartu baru per hari: ${newPerDay.roundToInt()}", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = newPerDay,
                onValueChange = { newPerDay = it },
                onValueChangeFinished = {
                    settings.newPerDay = newPerDay.roundToInt()
                    refresh()
                },
                valueRange = 5f..50f,
                steps = 8,
            )
        }

        // Pengingat
        SettingsCard("Pengingat review harian") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Aktif", modifier = Modifier.weight(1f))
                Switch(checked = reminderOn, onCheckedChange = {
                    reminderOn = it
                    settings.reminderEnabled = it
                    ReviewReminder.schedule(context)
                })
            }
            if (reminderOn) {
                Text("Sekitar jam ${reminderHour.roundToInt()}:00", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = reminderHour,
                    onValueChange = { reminderHour = it },
                    onValueChangeFinished = {
                        settings.reminderHour = reminderHour.roundToInt()
                        ReviewReminder.schedule(context)
                    },
                    valueRange = 6f..23f,
                    steps = 16,
                )
            }
        }

        Text(
            text = "Translog ${BuildConfigInfo.versionName(context)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, actionLabel: String, onRequest: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = (if (granted) "✓ " else "• ") + label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        if (!granted) TextButton(onClick = onRequest) { Text(actionLabel) }
    }
}

object BuildConfigInfo {
    fun versionName(context: android.content.Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }
}
