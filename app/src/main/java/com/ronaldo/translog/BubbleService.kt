package com.ronaldo.translog

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/**
 * Fase 0: foreground service yang menampilkan bubble mengambang dan popup input
 * di atas aplikasi lain (FluxTV, Re:Anime, browser, dll).
 */
class BubbleService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var store: WordStore
    private lateinit var repo: CardRepository
    private lateinit var settings: AppSettings
    private lateinit var progress: Progress
    private val scope = MainScope()

    private var bubbleView: TextView? = null
    private var popupView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        store = WordStore(this)
        repo = CardRepository.get(this)
        settings = AppSettings(this)
        progress = Progress(this)
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()

        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izin tampil di atas aplikasi belum diberikan", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        if (bubbleView == null) showBubble()
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        hidePopup()
        bubbleView?.let { safeRemove(it) }
        bubbleView = null
        isRunning = false
        super.onDestroy()
    }

    // ---------------------------------------------------------------- notifikasi

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            )
        )

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, BubbleService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_translog)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(openApp)
            .addAction(0, getString(R.string.notif_stop), stop)
            .setOngoing(true)
            .build()

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIF_ID, notification, type)
    }

    // ---------------------------------------------------------------- bubble

    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    private fun showBubble() {
        val size = dp(52)
        val metrics = resources.displayMetrics

        val view = TextView(this).apply {
            text = "T"
            textSize = 20f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = ContextCompat.getDrawable(this@BubbleService, R.drawable.bubble_bg)
            alpha = 0.92f
        }

        val saved = store.bubblePosition()
        val params = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = saved?.first ?: (metrics.widthPixels - size)
            y = saved?.second ?: (metrics.heightPixels / 3)
        }

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragging = false

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) dragging = true
                    if (dragging) {
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        windowManager.updateViewLayout(view, params)
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        // Tempel ke tepi kiri/kanan terdekat supaya tidak menutupi video
                        val width = resources.displayMetrics.widthPixels
                        params.x = if (params.x + size / 2 < width / 2) 0 else width - size
                        params.y = params.y.coerceAtLeast(0)
                        windowManager.updateViewLayout(view, params)
                        store.saveBubblePosition(params.x, params.y)
                    } else {
                        togglePopup()
                    }
                    dragging = false
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    true
                }

                else -> false
            }
        }

        windowManager.addView(view, params)
        bubbleView = view
    }

    // ---------------------------------------------------------------- popup

    private fun togglePopup() {
        if (popupView == null) showPopup() else hidePopup()
    }

    private fun showPopup() {
        val themed = ContextThemeWrapper(this, R.style.Theme_Translog)
        val root = PopupRoot(themed) { hidePopup() }
        root.setPadding(0, dp(4), 0, dp(10))
        LayoutInflater.from(themed).inflate(R.layout.popup_translate, root, true)

        val inputTerm = root.findViewById<EditText>(R.id.input_term)
        val inputContext = root.findViewById<EditText>(R.id.input_context)
        val inputTitle = root.findViewById<EditText>(R.id.input_title)
        val btnContext = root.findViewById<TextView>(R.id.btn_context)
        val btnSave = root.findViewById<TextView>(R.id.btn_save)
        val btnClose = root.findViewById<TextView>(R.id.btn_close)
        val btnExplain = root.findViewById<TextView>(R.id.btn_explain)
        val textStatus = root.findViewById<TextView>(R.id.text_status)
        val textMeaning = root.findViewById<TextView>(R.id.text_meaning)
        val textPinyin = root.findViewById<TextView>(R.id.text_pinyin)
        val textExplain = root.findViewById<TextView>(R.id.text_explain)

        val colorPrimary = ContextCompat.getColor(this, R.color.text_primary)
        val colorSecondary = ContextCompat.getColor(this, R.color.text_secondary)

        inputTitle.setText(store.lastTitle())
        textStatus.text = statusText()

        var translateJob: Job? = null
        var result: TranslationResult? = null
        var explanation: Explanation? = null

        fun showHint(message: String) {
            textMeaning.text = message
            textMeaning.setTextColor(colorSecondary)
            textMeaning.textSize = 13f
        }

        fun render(r: TranslationResult) {
            val shown = explanation?.meaning?.takeIf { it.isNotBlank() } ?: r.meaning
            textMeaning.text = shown
            textMeaning.setTextColor(colorPrimary)
            textMeaning.textSize = 17f
            val py = explanation?.pinyin ?: r.pinyin
            textPinyin.visibility = if (py.isNullOrBlank()) View.GONE else View.VISIBLE
            textPinyin.text = py ?: ""
        }

        fun startTranslate() {
            translateJob?.cancel()
            result = null
            explanation = null
            textExplain.visibility = View.GONE
            textPinyin.visibility = View.GONE
            val term = inputTerm.text.toString().trim()
            if (term.isEmpty()) {
                showHint(getString(R.string.popup_placeholder))
                return
            }
            showHint("Menerjemahkan…")
            translateJob = scope.launch {
                delay(450)
                try {
                    val r = TranslateEngine.translate(term) {
                        showHint("Mengunduh model bahasa (sekali saja)…")
                    }
                    result = r
                    render(r)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    showHint("Gagal menerjemahkan: ${e.message ?: "cek koneksi"}")
                }
            }
        }

        inputTerm.doAfterTextChanged { startTranslate() }

        btnContext.setOnClickListener {
            val show = inputContext.visibility != View.VISIBLE
            inputContext.visibility = if (show) View.VISIBLE else View.GONE
            btnContext.setText(if (show) R.string.popup_hide_context else R.string.popup_add_context)
            if (show) inputContext.requestFocus()
        }

        btnExplain.setOnClickListener {
            val term = inputTerm.text.toString().trim()
            if (term.isEmpty()) return@setOnClickListener
            val key = settings.geminiKey
            if (key.isBlank()) {
                Toast.makeText(this, "Isi Gemini API key di Settings Translog dulu", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            textExplain.visibility = View.VISIBLE
            textExplain.setTextColor(colorSecondary)
            textExplain.text = "Meminta penjelasan Gemini…"
            scope.launch {
                translateJob?.join()
                val lang = result?.lang ?: if (containsHan(term)) "zh" else "en"
                try {
                    val ex = GeminiClient(key, settings.geminiModel).explain(
                        term = term,
                        lang = lang,
                        context = inputContext.text.toString().trim().ifBlank { null },
                        title = inputTitle.text.toString().trim().ifBlank { null },
                    )
                    explanation = ex
                    textExplain.setTextColor(colorPrimary)
                    textExplain.text = buildString {
                        if (ex.wordType.isNotBlank()) append("[").append(ex.wordType).append("] ")
                        append(ex.asText())
                    }
                    result?.let { render(it) } ?: run {
                        textMeaning.text = ex.meaning
                        textMeaning.setTextColor(colorPrimary)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    textExplain.setTextColor(colorSecondary)
                    textExplain.text = "Gagal: ${e.message}"
                }
            }
        }

        fun save() {
            val term = inputTerm.text.toString().trim()
            if (term.isEmpty()) {
                inputTerm.error = "Kata masih kosong"
                return
            }
            val contextText = inputContext.text.toString().trim().ifBlank { null }
            val title = inputTitle.text.toString().trim()
            btnSave.isEnabled = false
            scope.launch {
                // Tunggu terjemahan yang sedang berjalan (maks 4 detik) supaya arti ikut tersimpan.
                withTimeoutOrNull(4_000) { translateJob?.join() }
                if (result == null) {
                    result = withTimeoutOrNull(4_000) {
                        try {
                            TranslateEngine.translate(term)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                    }
                }
                val r = result
                val ex = explanation
                val lang = r?.lang ?: if (containsHan(term)) "zh" else "en"
                val (_, created) = repo.addOrMerge(
                    term = term,
                    lang = lang,
                    pinyin = ex?.pinyin ?: r?.pinyin,
                    meaning = ex?.meaning?.takeIf { it.isNotBlank() } ?: r?.meaning ?: "",
                    context = contextText,
                    sourceTitle = title.ifBlank { null },
                    explanation = ex?.asText(),
                    wordType = ex?.wordType,
                )
                store.saveLastTitle(title)
                val message = if (created) {
                    progress.addXp(Progress.XP_NEW_WORD)
                    "Tersimpan: $term  +${Progress.XP_NEW_WORD} XP"
                } else {
                    "Sudah ada di koleksi: $term"
                }
                Toast.makeText(this@BubbleService, message, Toast.LENGTH_SHORT).show()
                hidePopup()
            }
        }

        btnSave.setOnClickListener { save() }
        btnClose.setOnClickListener { hidePopup() }
        inputTerm.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                save()
                true
            } else {
                false
            }
        }

        // Tanpa FLAG_NOT_FOCUSABLE supaya window bisa menerima keyboard.
        // FLAG_NOT_TOUCH_MODAL: sentuhan di luar popup tetap diteruskan ke aplikasi video.
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP
            y = dp(28)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        }

        windowManager.addView(root, params)
        popupView = root

        inputTerm.requestFocus()
        inputTerm.postDelayed({
            val imm = getSystemService(InputMethodManager::class.java)
            imm.showSoftInput(inputTerm, InputMethodManager.SHOW_IMPLICIT)
        }, 200)
    }

    private fun hidePopup() {
        val view = popupView ?: return
        popupView = null
        val imm = getSystemService(InputMethodManager::class.java)
        imm.hideSoftInputFromWindow(view.windowToken, 0)
        safeRemove(view)
    }

    // ---------------------------------------------------------------- util

    private fun statusText(): String =
        "Hari ini: ${repo.countCreatedSince(startOfToday())} kata · Lv ${progress.level}"

    private fun safeRemove(view: View) {
        try {
            windowManager.removeView(view)
        } catch (e: IllegalArgumentException) {
            // View sudah tidak terpasang; abaikan.
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val ACTION_STOP = "com.ronaldo.translog.action.STOP"
        private const val CHANNEL_ID = "translog_bubble"
        private const val NOTIF_ID = 1

        /** Dibaca MainActivity untuk menampilkan status bubble. */
        @Volatile
        var isRunning: Boolean = false
            private set
    }
}

/** Root popup yang menutup popup saat tombol Back ditekan. */
private class PopupRoot(
    context: Context,
    private val onBack: () -> Unit,
) : FrameLayout(context) {

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) post { onBack() }
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
