package com.ronaldo.translog

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Context-aware explanation from Gemini for the Explain button. */
data class Explanation(
    val meaning: String,
    val explanation: String,
    val wordType: String,
    val pinyin: String?,
    val example: String,
    val alternatives: List<String>,
)

/** A Gemini failure the page can explain: bad_key, quota or failed. */
class GeminiException(val code: String, message: String) : IOException(message)

/** Small REST client for the Gemini API (generateContent). */
class GeminiClient(private val apiKey: String, private val model: String) {

    suspend fun explain(
        term: String,
        lang: String,
        context: String?,
        title: String?,
        targetLanguage: String,
    ): Explanation = withContext(Dispatchers.IO) {
        val langName = when (lang) {
            "zh" -> "Chinese (Simplified)"
            "en" -> "English"
            else -> lang
        }
        val prompt = buildString {
            appendLine("You are a translator and dictionary for a language learner whose own language is $targetLanguage. They are watching a film or series with subtitles.")
            appendLine("Word or phrase: \"$term\" (language: $langName). The learner may have misspelled it; if so, explain the most likely intended word.")
            if (!context.isNullOrBlank()) appendLine("Subtitle line where it appeared: \"$context\".")
            if (!title.isNullOrBlank()) appendLine("Film or series: \"$title\".")
            appendLine("Reply with ONLY a JSON object with these keys:")
            appendLine("- \"arti\": the meaning in natural, everyday $targetLanguage as a native speaker would say it in film dialogue, fitting the context if given (at most 8 words). Translate idioms and slang by meaning, never word by word.")
            appendLine("- \"alt\": an array of up to 3 other common meanings in $targetLanguage, different from arti; empty if there are none")
            appendLine("- \"penjelasan\": an explanation in $targetLanguage, at most 40 words; say if it is slang, an idiom or vulgar")
            appendLine("- \"jenis\": one of common, slang, idiom, formal, term, vulgar")
            appendLine("- \"pinyin\": tone-marked pinyin if the word is Chinese, otherwise an empty string")
            appendLine("- \"contoh\": one example sentence in the original language, followed by its $targetLanguage translation in parentheses")
        }

        val m = model.removePrefix("models/")
        // Keep thinking short: a dictionary lookup needs speed, not deep reasoning.
        val thinking = when {
            m.startsWith("gemini-2.5-flash") -> JSONObject().put("thinkingBudget", 0)
            m.startsWith("gemini-3") && !m.contains("pro") -> JSONObject().put("thinkingLevel", "low")
            else -> null
        }
        var (code, raw) = post(m, prompt, thinking)
        if (code == 400 && thinking != null && raw.contains("thinking", ignoreCase = true)) {
            val retry = post(m, prompt, null)
            code = retry.first
            raw = retry.second
        }
        when {
            code == 400 && raw.contains("API_KEY", ignoreCase = true) -> throw GeminiException("bad_key", errorMessage(raw))
            code == 401 || code == 403 -> throw GeminiException("bad_key", errorMessage(raw))
            code == 429 -> throw GeminiException("quota", errorMessage(raw))
            code !in 200..299 -> throw GeminiException("failed", "Gemini error $code: ${errorMessage(raw)}")
        }
        val json = JSONObject(stripFences(extractText(raw)))
        Explanation(
                meaning = json.optString("arti").trim(),
                explanation = json.optString("penjelasan").trim(),
                wordType = json.optString("jenis").trim().lowercase(),
                pinyin = json.optString("pinyin").trim().ifBlank { null },
                example = json.optString("contoh").trim(),
                alternatives = json.optJSONArray("alt")?.let { a ->
                    (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotEmpty() }.take(3)
                } ?: emptyList(),
            )
    }

    private fun post(model: String, prompt: String, thinking: JSONObject?): Pair<Int, String> {
        val gen = JSONObject().put("responseMimeType", "application/json").put("temperature", 0.2)
        if (thinking != null) gen.put("thinkingConfig", thinking)
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", gen)
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/${URLEncoder.encode(model, "UTF-8")}:generateContent")
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("x-goog-api-key", apiKey)
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            return code to (stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "")
        } catch (e: java.net.SocketTimeoutException) {
            throw GeminiException("timeout", "Gemini took longer than 20 seconds")
        } finally {
            conn.disconnect()
        }
    }

    private fun extractText(raw: String): String {
        val root = JSONObject(raw)
        val candidates = root.optJSONArray("candidates")
            ?: throw GeminiException("failed", "Gemini returned no answer")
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
