package com.ronaldo.translog

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    /** Naik setiap onResume supaya status izin dan daftar kata dibaca ulang. */
    private var refreshTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val brand = Color(0xFF2563EB)
            val scheme = if (isSystemInDarkTheme()) {
                darkColorScheme(primary = Color(0xFF93C5FD))
            } else {
                lightColorScheme(primary = brand)
            }
            MaterialTheme(colorScheme = scheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HomeScreen(tick = refreshTick, refresh = { refreshTick++ })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshTick++
    }
}

@Composable
private fun HomeScreen(tick: Int, refresh: () -> Unit) {
    val context = LocalContext.current
    val store = remember { WordStore(context) }

    val canOverlay = remember(tick) { Settings.canDrawOverlays(context) }
    val notifGranted = remember(tick) { hasNotificationPermission(context) }
    val batteryOk = remember(tick) { isIgnoringBatteryOptimizations(context) }
    val words = remember(tick) { store.all() }
    var running by remember(tick) { mutableStateOf(BubbleService.isRunning) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refresh() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                Text(
                    text = "Translog",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Fase 0 · uji bubble dan popup di atas aplikasi video",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Izin", style = MaterialTheme.typography.titleMedium)

                    PermissionRow(
                        label = "Tampil di atas aplikasi lain",
                        granted = canOverlay,
                        actionLabel = "Beri izin",
                    ) {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}"),
                            )
                        )
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        PermissionRow(
                            label = "Notifikasi (kontrol bubble)",
                            granted = notifGranted,
                            actionLabel = "Izinkan",
                        ) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }

                    PermissionRow(
                        label = "Tanpa batasan baterai (disarankan)",
                        granted = batteryOk,
                        actionLabel = "Atur",
                    ) {
                        requestIgnoreBatteryOptimizations(context)
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = if (running) "Bubble aktif" else "Bubble mati",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Buka aplikasi video, lalu tap bubble \"T\" untuk mencatat kata. " +
                            "Geser bubble untuk memindahkannya.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (running) {
                        OutlinedButton(
                            onClick = {
                                context.stopService(Intent(context, BubbleService::class.java))
                                running = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Matikan bubble") }
                    } else {
                        Button(
                            onClick = {
                                ContextCompat.startForegroundService(
                                    context,
                                    Intent(context, BubbleService::class.java),
                                )
                                running = true
                            },
                            enabled = canOverlay,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Nyalakan bubble") }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Kata tersimpan (${words.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (words.isNotEmpty()) {
                    TextButton(onClick = {
                        store.clear()
                        refresh()
                    }) { Text("Hapus semua") }
                }
            }
        }

        if (words.isEmpty()) {
            item {
                Text(
                    text = "Belum ada kata. Coba catat satu kata dari bubble saat menonton.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        items(words, key = { it.createdAt }) { word ->
            WordRow(word)
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    actionLabel: String,
    onRequest: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = (if (granted) "✓ " else "• ") + label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        if (!granted) {
            TextButton(onClick = onRequest) { Text(actionLabel) }
        }
    }
}

@Composable
private fun WordRow(word: SavedWord) {
    val time = remember(word.createdAt) {
        SimpleDateFormat("d MMM, HH:mm", Locale("id", "ID")).format(Date(word.createdAt))
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = word.term,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (word.context.isNotBlank()) {
                Text(
                    text = "“${word.context}”",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            val meta = listOf(word.title, time).filter { it.isNotBlank() }.joinToString(" · ")
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(PowerManager::class.java)
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

@SuppressLint("BatteryLife")
private fun requestIgnoreBatteryOptimizations(context: Context) {
    val intent = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}"),
    )
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
}
