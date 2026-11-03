package com.ronaldo.translog

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await
import net.sourceforge.pinyin4j.PinyinHelper
import net.sourceforge.pinyin4j.format.HanyuPinyinCaseType
import net.sourceforge.pinyin4j.format.HanyuPinyinOutputFormat
import net.sourceforge.pinyin4j.format.HanyuPinyinToneType
import net.sourceforge.pinyin4j.format.HanyuPinyinVCharType

/** Hasil terjemahan cepat (offline). */
data class TranslationResult(
    val term: String,
    val lang: String,
    val pinyin: String?,
    val meaning: String,
)

/**
 * Translasi offline dengan ML Kit: deteksi bahasa → terjemahan ke Bahasa Indonesia.
 * Untuk Chinese juga menghasilkan pinyin bertanda nada (pinyin4j).
 */
object TranslateEngine {

    private const val TARGET = TranslateLanguage.INDONESIAN

    private val languageId by lazy { LanguageIdentification.getClient() }
    private val translators = HashMap<String, Translator>()
    private val readyModels = HashSet<String>()

    /** Kode bahasa sumber yang didukung (mis. "en", "zh"). Default "en". */
    suspend fun detect(text: String): String {
        if (containsHan(text)) return TranslateLanguage.CHINESE
        val tag = try {
            languageId.identifyLanguage(text).await()
        } catch (e: Exception) {
            "und"
        }
        val supported = TranslateLanguage.fromLanguageTag(tag)
        return if (tag == "und" || supported == null || supported == TARGET) {
            TranslateLanguage.ENGLISH
        } else {
            supported
        }
    }

    /**
     * Terjemahkan satu kata/istilah.
     * @param onDownloading dipanggil jika model bahasa perlu diunduh dulu (sekali saja).
     */
    suspend fun translate(term: String, onDownloading: () -> Unit = {}): TranslationResult {
        val lang = detect(term)
        val translator = translatorFor(lang)
        if (!readyModels.contains(lang)) {
            onDownloading()
            translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
            readyModels.add(lang)
        }
        val meaning = translator.translate(term).await()
        val pinyin = if (lang == TranslateLanguage.CHINESE) pinyinOf(term) else null
        return TranslationResult(term = term, lang = lang, pinyin = pinyin, meaning = meaning)
    }

    private fun translatorFor(lang: String): Translator =
        synchronized(translators) {
            translators.getOrPut(lang) {
                val options = TranslatorOptions.Builder()
                    .setSourceLanguage(lang)
                    .setTargetLanguage(TARGET)
                    .build()
                Translation.getClient(options)
            }
        }

    /** Pinyin bertanda nada, mis. 学习 → xuéxí. Karakter polifon memakai bacaan pertama. */
    fun pinyinOf(text: String): String {
        val format = HanyuPinyinOutputFormat().apply {
            caseType = HanyuPinyinCaseType.LOWERCASE
            toneType = HanyuPinyinToneType.WITH_TONE_MARK
            vCharType = HanyuPinyinVCharType.WITH_U_UNICODE
        }
        val parts = ArrayList<String>()
        for (ch in text) {
            val readings = try {
                PinyinHelper.toHanyuPinyinStringArray(ch, format)
            } catch (e: Exception) {
                null
            }
            if (readings != null && readings.isNotEmpty()) {
                parts.add(readings[0])
            } else if (!ch.isWhitespace()) {
                parts.add(ch.toString())
            }
        }
        val separator = if (text.length <= 4) "" else " "
        return parts.joinToString(separator)
    }
}
