package com.ronaldo.translog

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Methods the page calls as `TL.*`. Async calls take a request id and answer with
 * `__tl.done(id, json)`; failures carry `{ok:false, code}`.
 */
class Bridge(private val activity: WebActivity) {

    private val app: Context = activity.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val settings = AppSettings(app)
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: Pair<String, String>? = null

    fun release() {
        scope.cancel()
        tts?.shutdown()
        tts = null
    }

    private fun done(id: Int, json: JSONObject) {
        activity.js("__tl.done($id,${JSONObject.quote(json.toString())})")
    }

    private fun fail(id: Int, code: String, msg: String = "") =
        done(id, JSONObject().put("ok", false).put("code", code).put("msg", msg.take(300)))

    private fun online(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    @JavascriptInterface
    fun config(): String {
        val version = try {
            app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
        return JSONObject()
            .put("dark", activity.isDark)
            .put("hasKey", settings.geminiKey.isNotBlank())
            .put("model", settings.geminiModel)
            .put("version", version)
            .put("legacy", Legacy.pending(app))
            .toString()
    }

    // ------------------------------------------------------------ translation

    @JavascriptInterface
    fun translate(id: Int, term: String, target: String) {
        scope.launch {
            try {
                val r = TranslateEngine.translate(term, target) {
                    activity.js("__tl.note($id,'downloading')")
                }
                done(
                    id,
                    JSONObject().put("ok", true).put("lang", r.lang).put("arti", r.meaning).put("pinyin", r.pinyin ?: ""),
                )
            } catch (e: Exception) {
                fail(id, if (!online()) "offline" else "failed")
            }
        }
    }

    @JavascriptInterface
    fun explain(id: Int, term: String, lang: String, context: String, title: String, target: String) {
        val key = settings.geminiKey
        if (key.isBlank()) {
            fail(id, "no_key")
            return
        }
        scope.launch {
            try {
                val v = GeminiClient(key, settings.geminiModel).explain(
                    term = term,
                    lang = lang,
                    context = context.ifBlank { null },
                    title = title.ifBlank { null },
                    targetLanguage = TranslateEngine.languageName(target),
                )
                done(
                    id,
                    JSONObject().put("ok", true).put("arti", v.meaning).put("penjelasan", v.explanation)
                        .put("jenis", v.wordType).put("pinyin", v.pinyin ?: "").put("contoh", v.example)
                        .put("alt", JSONArray(v.alternatives)),
                )
            } catch (e: GeminiException) {
                fail(id, e.code, e.message ?: "")
            } catch (e: Exception) {
                fail(id, if (!online()) "offline" else "failed", "${e.javaClass.simpleName}: ${e.message ?: ""}")
            }
        }
    }

    @JavascriptInterface
    fun setGemini(key: String, model: String) {
        val k = key.trim()
        if (k == "-") settings.geminiKey = "" else if (k.isNotEmpty()) settings.geminiKey = k
        settings.geminiModel = model.trim()
    }

    // ------------------------------------------------------------ speech

    @JavascriptInterface
    fun speak(text: String, lang: String) {
        activity.runOnUiThread {
            if (tts == null) {
                pendingSpeech = text to lang
                tts = TextToSpeech(app) { status ->
                    ttsReady = status == TextToSpeech.SUCCESS
                    if (!ttsReady) {
                        activity.js("__tl.msg(${JSONObject.quote("Text-to-speech is not available on this phone.")})")
                    }
                    pendingSpeech?.let { (t, l) -> say(t, l) }
                    pendingSpeech = null
                }
            } else if (ttsReady) {
                say(text, lang)
            } else {
                pendingSpeech = text to lang
            }
        }
    }

    private fun say(text: String, lang: String) {
        val engine = tts ?: return
        if (!ttsReady) return
        val locale = when (lang) {
            "zh" -> Locale.SIMPLIFIED_CHINESE
            "en" -> Locale.US
            else -> Locale.forLanguageTag(lang)
        }
        val r = engine.setLanguage(locale)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            val name = locale.getDisplayLanguage(Locale.ENGLISH)
            activity.js("__tl.msg(${JSONObject.quote("No $name voice on this phone. Add one in Android settings, under Text-to-speech.")})")
            return
        }
        engine.setSpeechRate(0.9f)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "translog")
    }

    // ------------------------------------------------------------ files, reminders, window

    @JavascriptInterface
    fun saveFile(name: String, mime: String, content: String) {
        activity.runOnUiThread { activity.saveDocument(name, mime, content) }
    }

    /** The page sends what the reminder needs: due times, new-word counts and the chosen hour. */
    @JavascriptInterface
    fun sync(json: String) {
        try {
            JSONObject(json)
        } catch (e: Exception) {
            return
        }
        app.getSharedPreferences(ReviewReminder.PREFS, Context.MODE_PRIVATE).edit().putString("data", json).apply()
        ReviewReminder.schedule(app)
    }

    @JavascriptInterface
    fun askNotify() {
        activity.runOnUiThread { activity.requestNotifications() }
    }

    @JavascriptInterface
    fun showKeyboard() {
        activity.runOnUiThread { activity.showKeyboard() }
    }

    @JavascriptInterface
    fun close() {
        activity.runOnUiThread { activity.finish() }
    }

    // ------------------------------------------------------------ previous version

    @JavascriptInterface
    fun legacyCards(): String = Legacy.export(app)

    @JavascriptInterface
    fun legacyDone() = Legacy.markDone(app)
}

/** Words saved by the earlier Compose version (SQLite), moved into the new app once. */
object Legacy {
    private const val PREFS = "translog_migration"

    fun pending(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("web_done", false)) return false
        val db = context.getDatabasePath("translog.db")
        val fase0 = File(context.applicationInfo.dataDir, "shared_prefs/translog_fase0.xml")
        return db.exists() || fase0.exists()
    }

    fun export(context: Context): String {
        if (!pending(context)) return "[]"
        val arr = JSONArray()
        try {
            for (c in CardRepository.get(context).all()) {
                arr.put(
                    JSONObject()
                        .put("term", c.term).put("lang", c.lang).put("meaning", c.meaning)
                        .put("pinyin", c.pinyin ?: "").put("type", c.wordType ?: "")
                        .put("exp", c.explanation ?: "").put("ctx", c.context ?: "")
                        .put("title", c.sourceTitle ?: "").put("created", c.createdAt).put("due", c.due)
                        .put("s", c.stability).put("d", c.difficulty).put("reps", c.reps)
                        .put("state", c.state).put("last", c.lastReview),
                )
            }
        } catch (e: Exception) {
            // Unreadable old data: start fresh rather than crash.
        }
        return arr.toString()
    }

    fun markDone(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("web_done", true).apply()
    }
}
