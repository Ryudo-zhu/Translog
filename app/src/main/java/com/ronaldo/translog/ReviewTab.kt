package com.ronaldo.translog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun ReviewTab(tick: Int, refresh: () -> Unit, onTab: (Int) -> Unit) {
    val context = LocalContext.current
    val repo = remember { CardRepository.get(context) }
    val settings = remember { AppSettings(context) }
    val progress = remember { Progress(context) }

    var card by remember(tick) {
        mutableStateOf(repo.nextForReview(System.currentTimeMillis(), settings.newPerDay))
    }
    var showAnswer by remember(tick) { mutableStateOf(false) }
    var sessionCount by remember { mutableIntStateOf(0) }
    var sessionXp by remember { mutableIntStateOf(0) }
    var dayBonus by remember { mutableStateOf(false) }

    fun answer(c: Card, rating: Int) {
        val now = System.currentTimeMillis()
        val outcome = Fsrs.preview(c, now, settings.retention.toDouble()).getValue(rating)
        repo.applyReview(c, rating, outcome, now)
        val gained = Progress.xpForRating(rating)
        progress.addXp(gained)
        sessionXp += gained
        sessionCount++
        showAnswer = false
        val next = repo.nextForReview(now, settings.newPerDay)
        if (next == null && progress.markDayComplete()) {
            sessionXp += Progress.XP_DAY_COMPLETE
            dayBonus = true
        }
        card = next
    }

    val current = card
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Review",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = "Sesi ini: $sessionCount kartu · +$sessionXp XP",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (current == null) {
            DoneView(
                sessionCount = sessionCount,
                dayBonus = dayBonus,
                streak = progress.streak,
                onHome = { onTab(MainActivity.TAB_HOME) },
            )
        } else {
            ReviewCardView(
                current = current,
                showAnswer = showAnswer,
                retention = settings.retention.toDouble(),
                onShow = { showAnswer = true },
                onAnswer = { rating -> answer(current, rating) },
            )
        }
    }
}

@Composable
private fun ReviewCardView(
    current: Card,
    showAnswer: Boolean,
    retention: Double,
    onShow: () -> Unit,
    onAnswer: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "${if (current.lang == "zh") "Chinese" else current.lang.uppercase()} · ${stateLabel(current)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = current.term,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (!current.context.isNullOrBlank()) {
                    Text(
                        text = "“${cloze(current.context, current.term)}”",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }

                if (showAnswer) {
                    HorizontalDivider()
                    if (!current.pinyin.isNullOrBlank()) {
                        Text(
                            text = current.pinyin,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = current.meaning.ifBlank { "(belum ada arti, isi di Koleksi)" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (!current.explanation.isNullOrBlank()) {
                        Text(
                            text = buildString {
                                if (!current.wordType.isNullOrBlank()) append("[${current.wordType}] ")
                                append(current.explanation)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (!current.sourceTitle.isNullOrBlank()) {
                        Text(
                            text = "Dari: ${current.sourceTitle}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (!showAnswer) {
            Button(onClick = onShow, modifier = Modifier.fillMaxWidth()) {
                Text("Tampilkan jawaban")
            }
        } else {
            val now = remember(current.id) { System.currentTimeMillis() }
            val preview = remember(current.id) { Fsrs.preview(current, now, retention) }
            val labels = listOf("Lupa", "Sulit", "Bisa", "Mudah")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (rating in 1..4) {
                    val span = formatSpan(preview.getValue(rating).due - now)
                    val content: @Composable () -> Unit = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(labels[rating - 1], fontWeight = FontWeight.SemiBold)
                            Text(span, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (rating <= 2) {
                        OutlinedButton(
                            onClick = { onAnswer(rating) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                        ) { content() }
                    } else {
                        Button(
                            onClick = { onAnswer(rating) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                            colors = if (rating == 4) {
                                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary)
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                        ) { content() }
                    }
                }
            }
            Text(
                text = "Lupa/Sulit: +${Progress.XP_FORGOT} XP · Bisa/Mudah: +${Progress.XP_RECALL} XP",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun DoneView(sessionCount: Int, dayBonus: Boolean, streak: Int, onHome: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = if (sessionCount > 0) "Selesai untuk sekarang" else "Tidak ada kartu untuk di-review",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            if (dayBonus) {
                Text("Semua review hari ini beres: +${Progress.XP_DAY_COMPLETE} XP bonus.")
            }
            if (streak > 0) Text("Streak: $streak hari")
            Text(
                text = "Kartu berikutnya akan muncul sesuai jadwal. Tangkap kata baru saat menonton!",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = onHome, modifier = Modifier.fillMaxWidth()) { Text("Kembali ke Home") }
        }
    }
}

/** Ganti kata di kalimat konteks dengan garis kosong. */
fun cloze(context: String, term: String): String {
    if (term.isBlank()) return context
    return Regex(Regex.escape(term), RegexOption.IGNORE_CASE).replace(context, "_____")
}
