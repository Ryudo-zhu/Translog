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
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {

    /** Naik setiap onResume / perubahan data supaya layar membaca ulang database. */
    private var refreshTick by mutableIntStateOf(0)
    private var tab by mutableIntStateOf(TAB_HOME)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = intent.getIntExtra(EXTRA_TAB, TAB_HOME)
        ReviewReminder.schedule(this)
        setContent {
            TranslogTheme {
                AppScaffold(
                    tab = tab,
                    onTab = { tab = it },
                    tick = refreshTick,
                    refresh = { refreshTick++ },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra(EXTRA_TAB)) tab = intent.getIntExtra(EXTRA_TAB, TAB_HOME)
        refreshTick++
    }

    override fun onResume() {
        super.onResume()
        refreshTick++
    }

    companion object {
        const val EXTRA_TAB = "open_tab"
        const val TAB_HOME = 0
        const val TAB_REVIEW = 1
        const val TAB_COLLECTION = 2
        const val TAB_SETTINGS = 3
    }
}

@Composable
private fun TranslogTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) {
        darkColorScheme(primary = Color(0xFF93C5FD))
    } else {
        lightColorScheme(primary = Color(0xFF2563EB))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

private data class TabItem(val label: String, val icon: ImageVector)

@Composable
private fun AppScaffold(tab: Int, onTab: (Int) -> Unit, tick: Int, refresh: () -> Unit) {
    val context = LocalContext.current

    // Isi arti yang masih kosong (mis. kata dari Fase 0) secara diam-diam.
    LaunchedEffect(Unit) {
        val repo = CardRepository.get(context)
        var changed = false
        for (card in repo.missingMeaning()) {
            try {
                val r = TranslateEngine.translate(card.term)
                repo.updateMeaning(card.id, r.meaning, r.pinyin)
                changed = true
            } catch (e: Exception) {
                break
            }
        }
        if (changed) refresh()
    }

    val tabs = listOf(
        TabItem("Home", Icons.Filled.Home),
        TabItem("Review", Icons.Filled.PlayArrow),
        TabItem("Koleksi", Icons.AutoMirrored.Filled.List),
        TabItem("Settings", Icons.Filled.Settings),
    )

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, item ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = {
                            onTab(index)
                            refresh()
                        },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (tab) {
                MainActivity.TAB_REVIEW -> ReviewTab(tick = tick, refresh = refresh, onTab = onTab)
                MainActivity.TAB_COLLECTION -> CollectionTab(tick = tick, refresh = refresh)
                MainActivity.TAB_SETTINGS -> SettingsTab(tick = tick, refresh = refresh)
                else -> HomeTab(tick = tick, refresh = refresh, onTab = onTab)
            }
        }
    }
}

// ---------------------------------------------------------------- izin & util

fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(PowerManager::class.java)
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

fun openOverlaySettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
    )
}

@SuppressLint("BatteryLife")
fun requestIgnoreBatteryOptimizations(context: Context) {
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

fun startBubble(context: Context) {
    ContextCompat.startForegroundService(context, Intent(context, BubbleService::class.java))
}

fun stopBubble(context: Context) {
    context.stopService(Intent(context, BubbleService::class.java))
}
