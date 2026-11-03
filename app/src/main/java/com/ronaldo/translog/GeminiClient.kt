package com.ronaldo.translog

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Penjelasan kontekstual dari Gemini untuk tombol "Jelaskan". */
data class Explanation(
    val meaning: String,
    val explanation: String,
    val wordType: String,
    val pinyin: String?,
    val example: String,
) {
    /** Teks yang disimpan di kartu. */
    fun asText(): String = buildString {
        append(explanation.trim())
        if (example.isNotBlank()) {
            if (isNotEmpty()) append("\n")
            append("Contoh: ").append(example.trim())
        }
    }
}

/** Klien REST sederhana untuk Gemini API (generateContent). */
class GeminiClient(private val apiKey: String, private val model: String) {

    suspend fun explain(term: String, lang: String, context: String?, title: String?): Explanation =
        withContext(Dispatchers.IO) {
            val langName = if (lang == "zh") "Chinese (Simplified)" else if (lang == "en") "Inggris" else lang
            val prompt = buildString {
                appendLine("Kamu adalah kamus untuk pelajar bahasa asing yang berbahasa Indonesia.")
                appendLine("Kata/istilah: \"$term\" (bahasa: $langName).")
                if (!context.isNullOrBlank()) appendLine("Kalimat subtitle tempat kata ini muncul: \"$context\".")
                if (!title.isNullOrBlank()) appendLine("Judul film/series: \"$title\".")
                appendLine("Jawab HANYA dengan objek JSON berisi kunci berikut:")
                appendLine("- \"arti\": arti singkat dalam Bahasa Indonesia yang sesuai konteks (maksimal 8 kata)")
                appendLine("- \"penjelasan\": penjelasan dalam Bahasa Indonesia, maksimal 40 kata; sebutkan jika slang, idiom, atau kasar")
                appendLine("- \"jenis\": salah satu dari umum, slang, idiom, formal, istilah, kasar")
                appendLine("- \"pinyin\": pinyin bertanda nada jika kata Chinese, selain itu string kosong")
                appendLine("- \"contoh\": satu contoh kalimat dalam bahasa aslinya, diikuti terjemahan Indonesia dalam kurung")
            }

            val body = JSONObject()
                .put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                    ),
                )
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("responseMimeType", "application/json")
                        .put("temperature", 0.3),
                )

            val safeModel = URLEncoder.encode(model.removePrefix("models/"), "UTF-8")
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$safeModel:generateContent")
            val conn = url.openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "POST"
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.setRequestProperty("x-goog-api-key", apiKey)
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                if (code !in 200..299) throw IOException("Gemini error $code: ${errorMessage(raw)}")

                val text = extractText(raw)
                val json = JSONObject(stripFences(text))
                Explanation(
                    meaning = json.optString("arti").trim(),
                    explanation = json.optString("penjelasan").trim(),
                    wordType = json.optString("jenis").trim().lowercase(),
                    pinyin = json.optString("pinyin").trim().ifBlank { null },
                    example = json.optString("contoh").trim(),
                )
            } finally {
                conn.disconnect()
            }
        }

    private fun extractText(raw: String): String {
        val root = JSONObject(raw)
        val candidates = root.optJSONArray("candidates")
            ?: throw IOException("Gemini tidak mengembalikan jawaban")
        val parts = candidates.getJSONObject(0).getJSONObject("content").getJSONArray("parts")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val p = parts.getJSONObject(i)
            if (p.optBoolean("thought", false)) continue
            sb.append(p.optString("text"))
        }
        return sb.toString()
    }

    private fun stripFences(text: String): String {
        val t = text.trim()
        if (!t.startsWith("```")) return t
        return t.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    }

    private fun errorMessage(raw: String): String = try {
        JSONObject(raw).getJSONObject("error").optString("message", raw)
    } catch (e: Exception) {
        raw.take(200)
    }
}
