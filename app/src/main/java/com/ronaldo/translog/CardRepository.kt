package com.ronaldo.translog

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Database lokal (SQLite). Satu instance untuk seluruh aplikasi. */
class CardRepository private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "translog.db", null, 1) {

    private val appContext = context.applicationContext

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE card (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                term TEXT NOT NULL,
                lang TEXT NOT NULL,
                pinyin TEXT,
                meaning TEXT NOT NULL DEFAULT '',
                explanation TEXT,
                word_type TEXT,
                context TEXT,
                source_title TEXT,
                created_at INTEGER NOT NULL,
                due INTEGER NOT NULL,
                stability REAL NOT NULL DEFAULT 0,
                difficulty REAL NOT NULL DEFAULT 0,
                reps INTEGER NOT NULL DEFAULT 0,
                lapses INTEGER NOT NULL DEFAULT 0,
                state INTEGER NOT NULL DEFAULT 0,
                last_review INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_card_due ON card(due)")
        db.execSQL(
            """
            CREATE TABLE review_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                card_id INTEGER NOT NULL,
                reviewed_at INTEGER NOT NULL,
                rating INTEGER NOT NULL,
                state_before INTEGER NOT NULL,
                due_before INTEGER NOT NULL,
                due_after INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Belum ada migrasi; versi 1 adalah skema pertama.
    }

    // ------------------------------------------------------------ baca

    fun all(): List<Card> = query("SELECT * FROM card ORDER BY created_at DESC")

    fun get(id: Long): Card? = query("SELECT * FROM card WHERE id = ?", id.toString()).firstOrNull()

    fun findByTerm(term: String, lang: String): Card? = query(
        "SELECT * FROM card WHERE lang = ? AND term = ? COLLATE NOCASE LIMIT 1",
        lang, term,
    ).firstOrNull()

    fun missingMeaning(): List<Card> = query("SELECT * FROM card WHERE meaning = '' LIMIT 50")

    fun countDue(now: Long): Int =
        count("SELECT COUNT(*) FROM card WHERE state != ${Card.STATE_NEW} AND due <= ?", now.toString())

    fun countNew(): Int = count("SELECT COUNT(*) FROM card WHERE state = ${Card.STATE_NEW}")

    fun countNewReviewedToday(): Int = count(
        "SELECT COUNT(DISTINCT card_id) FROM review_log WHERE state_before = ${Card.STATE_NEW} AND reviewed_at >= ?",
        startOfToday().toString(),
    )

    fun countReviewedToday(): Int =
        count("SELECT COUNT(*) FROM review_log WHERE reviewed_at >= ?", startOfToday().toString())

    fun countCreatedSince(since: Long): Int =
        count("SELECT COUNT(*) FROM card WHERE created_at >= ?", since.toString())

    fun countTotal(): Int = count("SELECT COUNT(*) FROM card")

    fun countMastered(): Int = count(
        "SELECT COUNT(*) FROM card WHERE state = ${Card.STATE_REVIEW} AND (due - last_review) >= ?",
        (21L * Card.DAY_MS).toString(),
    )

    /** Kartu baru yang masih boleh dibuka hari ini. */
    fun newRemainingToday(newPerDay: Int): Int =
        (newPerDay - countNewReviewedToday()).coerceAtLeast(0)

    /** Jumlah kartu yang menunggu sekarang (jatuh tempo + kartu baru dalam batas harian). */
    fun countWaiting(now: Long, newPerDay: Int): Int =
        countDue(now) + minOf(countNew(), newRemainingToday(newPerDay))

    /**
     * Kartu berikutnya untuk sesi review:
     * 1) kartu yang sudah jatuh tempo, 2) kartu baru dalam batas harian,
     * 3) kartu "Lupa/Sulit" yang jatuh tempo dalam 20 menit ke depan.
     */
    fun nextForReview(now: Long, newPerDay: Int): Card? {
        query(
            "SELECT * FROM card WHERE state != ${Card.STATE_NEW} AND due <= ? ORDER BY due ASC LIMIT 1",
            now.toString(),
        ).firstOrNull()?.let { return it }

        if (newRemainingToday(newPerDay) > 0) {
            query("SELECT * FROM card WHERE state = ${Card.STATE_NEW} ORDER BY created_at ASC LIMIT 1")
                .firstOrNull()?.let { return it }
        }

        return query(
            "SELECT * FROM card WHERE state IN (${Card.STATE_LEARNING}, ${Card.STATE_RELEARNING}) " +
                "AND due <= ? ORDER BY due ASC LIMIT 1",
            (now + 20 * Card.MINUTE_MS).toString(),
        ).firstOrNull()
    }

    // ------------------------------------------------------------ tulis

    /**
     * Simpan kata baru, atau gabungkan dengan kartu lama jika kata yang sama sudah ada.
     * @return pasangan (id kartu, true jika kartu baru dibuat).
     */
    fun addOrMerge(
        term: String,
        lang: String,
        pinyin: String?,
        meaning: String,
        context: String?,
        sourceTitle: String?,
        explanation: String? = null,
        wordType: String? = null,
        createdAt: Long = System.currentTimeMillis(),
    ): Pair<Long, Boolean> {
        val existing = findByTerm(term, lang)
        if (existing != null) {
            val v = ContentValues()
            if (existing.meaning.isBlank() && meaning.isNotBlank()) v.put("meaning", meaning)
            if (existing.pinyin.isNullOrBlank() && !pinyin.isNullOrBlank()) v.put("pinyin", pinyin)
            if (existing.context.isNullOrBlank() && !context.isNullOrBlank()) v.put("context", context)
            if (existing.sourceTitle.isNullOrBlank() && !sourceTitle.isNullOrBlank()) v.put("source_title", sourceTitle)
            if (!explanation.isNullOrBlank()) v.put("explanation", explanation)
            if (!wordType.isNullOrBlank()) v.put("word_type", wordType)
            if (v.size() > 0) writableDatabase.update("card", v, "id = ?", arrayOf(existing.id.toString()))
            return existing.id to false
        }
        val v = ContentValues().apply {
            put("term", term)
            put("lang", lang)
            put("pinyin", pinyin)
            put("meaning", meaning)
            put("explanation", explanation)
            put("word_type", wordType)
            put("context", context)
            put("source_title", sourceTitle)
            put("created_at", createdAt)
            put("due", createdAt)
            put("state", Card.STATE_NEW)
        }
        val id = writableDatabase.insert("card", null, v)
        return id to true
    }

    fun updateContent(
        id: Long,
        meaning: String,
        pinyin: String?,
        context: String?,
        sourceTitle: String?,
    ) {
        val v = ContentValues().apply {
            put("meaning", meaning)
            put("pinyin", pinyin)
            put("context", context)
            put("source_title", sourceTitle)
        }
        writableDatabase.update("card", v, "id = ?", arrayOf(id.toString()))
    }

    fun updateMeaning(id: Long, meaning: String, pinyin: String?) {
        val v = ContentValues().apply {
            put("meaning", meaning)
            if (pinyin != null) put("pinyin", pinyin)
        }
        writableDatabase.update("card", v, "id = ?", arrayOf(id.toString()))
    }

    fun updateExplanation(id: Long, explanation: String, wordType: String?, meaning: String?, pinyin: String?) {
        val v = ContentValues().apply {
            put("explanation", explanation)
            if (!wordType.isNullOrBlank()) put("word_type", wordType)
            if (!meaning.isNullOrBlank()) put("meaning", meaning)
            if (!pinyin.isNullOrBlank()) put("pinyin", pinyin)
        }
        writableDatabase.update("card", v, "id = ?", arrayOf(id.toString()))
    }

    /** Terapkan hasil FSRS dan catat ke review_log dalam satu transaksi. */
    fun applyReview(card: Card, rating: Int, outcome: Fsrs.Outcome, now: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val v = ContentValues().apply {
                put("stability", outcome.stability)
                put("difficulty", outcome.difficulty)
                put("state", outcome.state)
                put("due", outcome.due)
                put("last_review", now)
                put("reps", card.reps + 1)
                put("lapses", if (rating == 1 && card.state == Card.STATE_REVIEW) card.lapses + 1 else card.lapses)
            }
            db.update("card", v, "id = ?", arrayOf(card.id.toString()))
            val log = ContentValues().apply {
                put("card_id", card.id)
                put("reviewed_at", now)
                put("rating", rating)
                put("state_before", card.state)
                put("due_before", card.due)
                put("due_after", outcome.due)
            }
            db.insert("review_log", null, log)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun delete(id: Long) {
        val db = writableDatabase
        db.delete("card", "id = ?", arrayOf(id.toString()))
        db.delete("review_log", "card_id = ?", arrayOf(id.toString()))
    }

    // ------------------------------------------------------------ util

    private fun query(sql: String, vararg args: String): List<Card> {
        val result = ArrayList<Card>()
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) result.add(c.toCard())
        }
        return result
    }

    private fun count(sql: String, vararg args: String): Int =
        readableDatabase.rawQuery(sql, args).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    private fun Cursor.str(name: String): String? {
        val i = getColumnIndexOrThrow(name)
        return if (isNull(i)) null else getString(i)
    }

    private fun Cursor.toCard(): Card = Card(
        id = getLong(getColumnIndexOrThrow("id")),
        term = str("term") ?: "",
        lang = str("lang") ?: "en",
        pinyin = str("pinyin"),
        meaning = str("meaning") ?: "",
        explanation = str("explanation"),
        wordType = str("word_type"),
        context = str("context"),
        sourceTitle = str("source_title"),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
        due = getLong(getColumnIndexOrThrow("due")),
        stability = getDouble(getColumnIndexOrThrow("stability")),
        difficulty = getDouble(getColumnIndexOrThrow("difficulty")),
        reps = getInt(getColumnIndexOrThrow("reps")),
        lapses = getInt(getColumnIndexOrThrow("lapses")),
        state = getInt(getColumnIndexOrThrow("state")),
        lastReview = getLong(getColumnIndexOrThrow("last_review")),
    )

    /** Pindahkan kata yang tersimpan di Fase 0 (SharedPreferences) ke database, sekali saja. */
    private fun migrateFase0() {
        val prefs = appContext.getSharedPreferences("translog_migration", Context.MODE_PRIVATE)
        if (prefs.getBoolean("fase0_done", false)) return
        val old = WordStore(appContext).all()
        for (w in old) {
            addOrMerge(
                term = w.term,
                lang = if (containsHan(w.term)) "zh" else "en",
                pinyin = null,
                meaning = "",
                context = w.context.ifBlank { null },
                sourceTitle = w.title.ifBlank { null },
                createdAt = w.createdAt,
            )
        }
        prefs.edit().putBoolean("fase0_done", true).apply()
    }

    companion object {
        @Volatile
        private var instance: CardRepository? = null

        fun get(context: Context): CardRepository =
            instance ?: synchronized(this) {
                instance ?: CardRepository(context).also {
                    it.migrateFase0()
                    instance = it
                }
            }
    }
}
