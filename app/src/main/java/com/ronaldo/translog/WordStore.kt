package com.ronaldo.translog

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** Satu kata yang dicatat dari popup. Fase 1 akan memindahkan ini ke Room + FSRS. */
data class SavedWord(
    val term: String,
    val context: String,
    val title: String,
    val createdAt: Long,
)

/**
 * Penyimpanan sementara untuk Fase 0 (SharedPreferences + JSON).
 * Cukup untuk menguji alur tangkap kata; bukan penyimpanan final.
 */
class WordStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("translog_fase0", Context.MODE_PRIVATE)

    fun all(): List<SavedWord> {
        val raw = prefs.getString(KEY_WORDS, "[]") ?: "[]"
        val array = try {
            JSONArray(raw)
        } catch (e: Exception) {
            JSONArray()
        }
        val result = ArrayList<SavedWord>(array.length())
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            result.add(
                SavedWord(
                    term = o.optString("term"),
                    context = o.optString("context"),
                    title = o.optString("title"),
                    createdAt = o.optLong("createdAt"),
                )
            )
        }
        return result.sortedByDescending { it.createdAt }
    }

    fun add(term: String, context: String, title: String) {
        val raw = prefs.getString(KEY_WORDS, "[]") ?: "[]"
        val array = try {
            JSONArray(raw)
        } catch (e: Exception) {
            JSONArray()
        }
        val o = JSONObject()
            .put("term", term)
            .put("context", context)
            .put("title", title)
            .put("createdAt", System.currentTimeMillis())
        array.put(o)
        prefs.edit()
            .putString(KEY_WORDS, array.toString())
            .putString(KEY_LAST_TITLE, title)
            .apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_WORDS).apply()
    }

    fun lastTitle(): String = prefs.getString(KEY_LAST_TITLE, "") ?: ""

    fun saveLastTitle(title: String) {
        prefs.edit().putString(KEY_LAST_TITLE, title).apply()
    }

    fun countToday(): Int {
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return all().count { it.createdAt >= start }
    }

    fun bubblePosition(): Pair<Int, Int>? {
        if (!prefs.contains(KEY_BUBBLE_X)) return null
        return prefs.getInt(KEY_BUBBLE_X, 0) to prefs.getInt(KEY_BUBBLE_Y, 0)
    }

    fun saveBubblePosition(x: Int, y: Int) {
        prefs.edit().putInt(KEY_BUBBLE_X, x).putInt(KEY_BUBBLE_Y, y).apply()
    }

    private companion object {
        const val KEY_WORDS = "words"
        const val KEY_LAST_TITLE = "last_title"
        const val KEY_BUBBLE_X = "bubble_x"
        const val KEY_BUBBLE_Y = "bubble_y"
    }
}
