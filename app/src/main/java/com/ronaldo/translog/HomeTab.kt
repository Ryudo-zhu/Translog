package com.ronaldo.translog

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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HomeTab(tick: Int, refresh: () -> Unit, onTab: (Int) -> Unit) {
    val context = LocalContext.current
    val repo = remember { CardRepository.get(context) }
    val settings = remember { AppSettings(context) }
    val progress = remember { Progress(context) }

    val now = remember(tick) { System.currentTimeMillis() }
    val waiting = remember(tick) { repo.countWaiting(now, settings.newPerDay) }
    val weekCount = remember(tick) { repo.countCreatedSince(now - 7 * Card.DAY_MS) }
    val total = remember(tick) { repo.countTotal() }
    val mastered = remember(tick) { repo.countMastered() }
    val reviewedToday = remember(tick) { repo.countReviewedToday() }
    val level = remember(tick) { progress.level }
    val xp = remember(tick) { progress.xp }
    val levelProgress = remember(tick) { progress.levelProgress() }
    val streak = remember(tick) { progress.streak }
    val overlayOk = remember(tick) { canDrawOverlays(context) }
    var running by remember(tick) { mutableStateOf(BubbleService.isRunning) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Translog",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )

        // Review hari ini
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (waiting > 0) "$waiting kartu menunggu" else "Tidak ada review sekarang",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (waiting > 0) {
                        "Review sekarang supaya kata-kata ini menempel."
                    } else if (total == 0) {
                        "Belum ada kata. Nyalakan bubble lalu catat kata saat menonton."
                    } else {
                        "Sudah ${reviewedToday}x review hari ini. Tangkap kata baru saat menonton!"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (waiting > 0) {
                    Button(onClick = { onTab(MainActivity.TAB_REVIEW) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Mulai review")
                    }
                }
            }
        }

        // Statistik
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            StatCard("Streak", "$streak hari", "terbaik ${progress.bestStreak}", Modifier.weight(1f))
            StatCard("Minggu ini", "$weekCount kata", "total $total", Modifier.weight(1f))
            StatCard("Dikuasai", "$mastered", "interval ≥ 21 hari", Modifier.weight(1f))
        }

        // Level
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Level $level",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(text = "$xp XP", style = MaterialTheme.typography.bodyMedium)
                }
                LinearProgressIndicator(
                    progress = { levelProgress.first },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "${levelProgress.second} XP lagi ke Level ${level + 1}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Bubble
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (running) "Bubble aktif" else "Bubble mati",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "Tap bubble \"T\" saat menonton untuk mencatat kata. Arti muncul otomatis; " +
                        "tombol Jelaskan memakai Gemini.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                when {
                    !overlayOk -> OutlinedButton(
                        onClick = { onTab(MainActivity.TAB_SETTINGS) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Atur izin di Settings") }

                    running -> OutlinedButton(
                        onClick = {
                            stopBubble(context)
                            running = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Matikan bubble") }

                    else -> Button(
                        onClick = {
                            startBubble(context)
                            running = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Nyalakan bubble") }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun StatCard(title: String, value: String, caption: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
