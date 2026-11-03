package com.ronaldo.translog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionTab(tick: Int, refresh: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { CardRepository.get(context) }
    val all = remember(tick) { repo.all() }

    var query by rememberSaveable { mutableStateOf("") }
    var langFilter by rememberSaveable { mutableStateOf("all") }
    var typeFilter by rememberSaveable { mutableStateOf("") }
    var editingId by rememberSaveable { mutableStateOf(-1L) }

    val types = remember(all) { all.mapNotNull { it.wordType?.takeIf { t -> t.isNotBlank() } }.distinct().sorted() }
    val filtered = all.filter { c ->
        (langFilter == "all" || c.lang == langFilter) &&
            (typeFilter.isBlank() || c.wordType == typeFilter) &&
            (
                query.isBlank() || listOf(c.term, c.meaning, c.pinyin ?: "", c.sourceTitle ?: "")
                    .any { it.contains(query.trim(), ignoreCase = true) }
                )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                text = "Koleksi (${all.size})",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Cari kata, arti, atau judul") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(selected = langFilter == "all", onClick = { langFilter = "all" }, label = { Text("Semua") })
                }
                item {
                    FilterChip(selected = langFilter == "en", onClick = { langFilter = "en" }, label = { Text("Inggris") })
                }
                item {
                    FilterChip(selected = langFilter == "zh", onClick = { langFilter = "zh" }, label = { Text("Chinese") })
                }
                items(types) { t ->
                    FilterChip(
                        selected = typeFilter == t,
                        onClick = { typeFilter = if (typeFilter == t) "" else t },
                        label = { Text(t) },
                    )
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                Text(
                    text = if (all.isEmpty()) "Belum ada kata tersimpan." else "Tidak ada yang cocok.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        items(filtered, key = { it.id }) { c ->
            CardRow(c) { editingId = c.id }
        }
        item { Text("", modifier = Modifier.padding(bottom = 8.dp)) }
    }

    val editing = all.firstOrNull { it.id == editingId }
    if (editing != null) {
        EditDialog(
            card = editing,
            onDismiss = { editingId = -1L },
            onChanged = {
                editingId = -1L
                refresh()
            },
        )
    }
}

@Composable
private fun CardRow(card: Card, onClick: () -> Unit) {
    val now = System.currentTimeMillis()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = card.term,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                val due = if (card.state == Card.STATE_NEW) "" else if (card.due <= now) " · sekarang" else " · ${formatSpan(card.due - now)}"
                Text(
                    text = stateLabel(card) + due,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!card.pinyin.isNullOrBlank()) {
                Text(card.pinyin, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(
                text = card.meaning.ifBlank { "(belum ada arti)" },
                style = MaterialTheme.typography.bodyMedium,
            )
            val meta = listOfNotNull(card.wordType?.takeIf { it.isNotBlank() }, card.sourceTitle?.takeIf { it.isNotBlank() })
            if (meta.isNotEmpty()) {
                Text(
                    text = meta.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EditDialog(card: Card, onDismiss: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { CardRepository.get(context) }
    val settings = remember { AppSettings(context) }
    val scope = rememberCoroutineScope()

    var meaning by remember(card.id) { mutableStateOf(card.meaning) }
    var pinyin by remember(card.id) { mutableStateOf(card.pinyin ?: "") }
    var ctx by remember(card.id) { mutableStateOf(card.context ?: "") }
    var title by remember(card.id) { mutableStateOf(card.sourceTitle ?: "") }
    var explanation by remember(card.id) { mutableStateOf(card.explanation ?: "") }
    var status by remember(card.id) { mutableStateOf("") }
    var confirmDelete by remember(card.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(card.term) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(value = meaning, onValueChange = { meaning = it }, label = { Text("Arti") })
                if (card.lang == "zh") {
                    OutlinedTextField(value = pinyin, onValueChange = { pinyin = it }, label = { Text("Pinyin") })
                }
                OutlinedTextField(value = ctx, onValueChange = { ctx = it }, label = { Text("Kalimat konteks") })
                OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true, label = { Text("Judul film") })
                if (explanation.isNotBlank()) {
                    Text(explanation, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = {
                    val key = settings.geminiKey
                    if (key.isBlank()) {
                        status = "Isi Gemini API key di Settings dulu."
                    } else {
                        status = "Meminta penjelasan Gemini…"
                        scope.launch {
                            try {
                                val ex = GeminiClient(key, settings.geminiModel).explain(
                                    term = card.term,
                                    lang = card.lang,
                                    context = ctx.ifBlank { null },
                                    title = title.ifBlank { null },
                                )
                                explanation = (if (ex.wordType.isNotBlank()) "[${ex.wordType}] " else "") + ex.asText()
                                if (ex.meaning.isNotBlank()) meaning = ex.meaning
                                val py = ex.pinyin
                                if (!py.isNullOrBlank()) pinyin = py
                                repo.updateExplanation(card.id, ex.asText(), ex.wordType, null, null)
                                status = ""
                            } catch (e: Exception) {
                                status = "Gagal: ${e.message}"
                            }
                        }
                    }
                }) { Text("Jelaskan dengan Gemini") }
                if (status.isNotBlank()) {
                    Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                repo.updateContent(
                    id = card.id,
                    meaning = meaning.trim(),
                    pinyin = pinyin.trim().ifBlank { null },
                    context = ctx.trim().ifBlank { null },
                    sourceTitle = title.trim().ifBlank { null },
                )
                onChanged()
            }) { Text("Simpan") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    if (confirmDelete) {
                        repo.delete(card.id)
                        onChanged()
                    } else {
                        confirmDelete = true
                    }
                }) {
                    Text(
                        text = if (confirmDelete) "Yakin hapus?" else "Hapus",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                TextButton(onClick = onDismiss) { Text("Batal") }
            }
        },
    )
}
