package com.ronaldo.translog

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await
import net.sourceforge.pinyin4j.PinyinHelper
import net.sourceforge.pinyin4j.format.HanyuPinyinCaseType
import net.sourceforge.pinyin4j.format.HanyuPinyinOutputFormat
import net.sourceforge.pinyin4j.format.HanyuPinyinToneType
import net.sourceforge.pinyin4j.format.HanyuPinyinVCharType

/** Result of an on-device translation. */
data class TranslationResult(
    val term: String,
    val lang: String,
    val pinyin: String?,
    val meaning: String,
)

/**
 * On-device translation with ML Kit: detect the language, then translate into the target.
 * Chinese also gets tone-marked pinyin (pinyin4j).
 */
object TranslateEngine {

    private val TARGETS = mapOf(
        "id" to TranslateLanguage.INDONESIAN,
        "en" to TranslateLanguage.ENGLISH,
        "ms" to TranslateLanguage.MALAY,
        "vi" to TranslateLanguage.VIETNAMESE,
        "th" to TranslateLanguage.THAI,
        "tl" to TranslateLanguage.TAGALOG,
    )

    fun languageName(target: String): String = when (target) {
        "en" -> "English"
        "ms" -> "Malay"
        "vi" -> "Vietnamese"
        "th" -> "Thai"
        "tl" -> "Filipino"
        else -> "Indonesian"
    }

    private val translators = HashMap<String, Translator>()
    private val readyModels = HashSet<String>()

    /** Source language. Translog studies English and Chinese, so any Han character means Chinese. */
    fun detect(text: String): String =
        if (containsHan(text)) TranslateLanguage.CHINESE else TranslateLanguage.ENGLISH

    /**
     * Translate one word or phrase.
     * @param onDownloading called when a language pack has to be downloaded first (once per language).
     */
    suspend fun translate(term: String, targetCode: String = "id", onDownloading: () -> Unit = {}): TranslationResult {
        val target = TARGETS[targetCode] ?: TranslateLanguage.INDONESIAN
        val lang = detect(term)
        if (lang == target) {
            return TranslationResult(term = term, lang = lang, pinyin = null, meaning = term)
        }
        val translator = translatorFor(lang, target)
        val modelKey = "$lang>$target"
        if (!readyModels.contains(modelKey)) {
            val manager = RemoteModelManager.getInstance()
            val missing = listOf(lang, target).filter { it != TranslateLanguage.ENGLISH }.any {
                !manager.isModelDownloaded(TranslateRemoteModel.Builder(it).build()).await()
            }
            if (missing) onDownloading()
            translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
            readyModels.add(modelKey)
        }
        val meaning = translator.translate(term).await()
        val pinyin = if (lang == TranslateLanguage.CHINESE) pinyinOf(term) else null
        return TranslationResult(term = term, lang = lang, pinyin = pinyin, meaning = meaning)
    }

    private fun translatorFor(lang: String, target: String): Translator =
        synchronized(translators) {
            translators.getOrPut("$lang>$target") {
                val options = TranslatorOptions.Builder()
                    .setSourceLanguage(lang)
                    .setTargetLanguage(target)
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
