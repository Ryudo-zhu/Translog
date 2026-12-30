package com.ronaldo.translog

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewFeature
import org.json.JSONObject

/**
 * Hosts the Translog UI (assets/web/app.html) in a WebView.
 * [MainActivity] shows the full app; [CaptureActivity] opens straight to Capture word
 * and is meant to be launched from the phone's smart sidebar as a small floating window.
 */
abstract class WebActivity : ComponentActivity() {

    /** "app" for the full app, "capture" for the compact Capture word window. */
    protected abstract fun wantedMode(): String

    var mode: String = "app"
        private set

    lateinit var web: WebView
        private set
    private lateinit var root: FrameLayout
    private lateinit var bridge: Bridge
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingSave: Pair<String, String>? = null // file name to content

    private val pickFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uri = res.data?.data
        fileCallback?.onReceiveValue(if (res.resultCode == RESULT_OK && uri != null) arrayOf(uri) else null)
        fileCallback = null
    }

    private val createFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val save = pendingSave
        pendingSave = null
        val uri = res.data?.data
        if (save == null || res.resultCode != RESULT_OK || uri == null) {
            js("__tl.saved(false,${JSONObject.quote("Export cancelled.")})")
            return@registerForActivityResult
        }
        val ok = try {
            contentResolver.openOutputStream(uri, "wt")?.use { it.write(save.second.toByteArray(Charsets.UTF_8)) } != null
        } catch (e: Exception) {
            false
        }
        val msg = if (ok) "${save.first} saved." else "Could not write the file. Try another folder."
        js("__tl.saved($ok,${JSONObject.quote(msg)})")
    }

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) js("__tl.msg(${JSONObject.quote("Notifications are off. You can turn them on in Android settings.")})")
    }

    val isDark: Boolean
        get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        root = FrameLayout(this)
        web = WebView(this)
        mode = wantedMode()
        root.addView(web, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(root)
        applyColors()

        // Keep the page clear of the status bar, navigation bar, cutout and keyboard.
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
            )
            v.setPadding(b.left, b.top, b.right, b.bottom)
            WindowInsetsCompat.CONSUMED
        }

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = true
        }
        // Follow the system text size; the page is laid out in rem units.
        web.settings.textZoom = (resources.configuration.fontScale * 100).toInt().coerceIn(85, 200)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(web.settings, false)
        }
        web.setBackgroundColor(Color.TRANSPARENT)
        web.overScrollMode = View.OVER_SCROLL_NEVER

        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.host == ASSET_HOST) return false
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, url))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(this@WebActivity, "No app can open this link", Toast.LENGTH_SHORT).show()
                }
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams,
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
                return try {
                    pickFile.launch(intent)
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCallback = null
                    false
                }
            }
        }

        bridge = Bridge(this)
        web.addJavascriptInterface(bridge, "TL")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                web.evaluateJavascript("window.__tl ? String(__tl.back()) : 'false'") { r ->
                    if (r?.trim('"') != "true") {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        })

        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState)
        }
        if (web.url == null) loadPage(intent.getStringExtra(EXTRA_TAB))
        ReviewReminder.schedule(this)
    }

    private fun loadPage(tab: String? = null) {
        mode = wantedMode()
        applyColors()
        web.loadUrl("https://$ASSET_HOST/assets/web/app.html?mode=$mode" + (tab?.let { "&tab=$it" } ?: ""))
    }

    /** Opened from the smart sidebar as a small window: switch to the compact Capture layout, and back. */
    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        if (wantedMode() != mode) loadPage()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_TAB)?.let { js("__tl.open(${JSONObject.quote(it)})") }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
        js("__tl.resume()")
    }

    override fun onPause() {
        web.onPause()
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyColors()
        web.settings.textZoom = (newConfig.fontScale * 100).toInt().coerceIn(85, 200)
        js("__tl.theme($isDark)")
    }

    override fun onDestroy() {
        bridge.release()
        web.destroy()
        super.onDestroy()
    }

    /** Window background shows behind the system bars, so it matches the page. */
    private fun applyColors() {
        val dark = isDark
        val bg = when {
            mode == "capture" && dark -> 0xFF211A24.toInt()
            mode == "capture" -> 0xFFFFFFFF.toInt()
            dark -> 0xFF17121A.toInt()
            else -> 0xFFF6F2EC.toInt()
        }
        root.setBackgroundColor(bg)
        window.decorView.setBackgroundColor(bg)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    /** Run a snippet in the page. Safe to call from any thread. */
    fun js(code: String) {
        runOnUiThread {
            if (!isDestroyed) web.evaluateJavascript("window.__tl && (function(){ $code })()", null)
        }
    }

    fun saveDocument(name: String, mime: String, content: String) {
        pendingSave = name to content
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(mime)
            .putExtra(Intent.EXTRA_TITLE, name)
        try {
            createFile.launch(intent)
        } catch (e: ActivityNotFoundException) {
            pendingSave = null
            js("__tl.saved(false,${JSONObject.quote("This phone has no file picker.")})")
        }
    }

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun showKeyboard() {
        web.requestFocus()
        val imm = getSystemService(InputMethodManager::class.java)
        web.postDelayed({ imm?.showSoftInput(web, InputMethodManager.SHOW_IMPLICIT) }, 120)
    }

    companion object {
        const val ASSET_HOST = "appassets.androidplatform.net"
        const val EXTRA_TAB = "tab"
        const val TAB_REVIEW = "review"
    }
}

/**
 * The full app: Today, Review, Library, Settings.
 * In a floating or split-screen window (smart sidebar) it shows the compact Capture word layout instead.
 */
class MainActivity : WebActivity() {
    override fun wantedMode() = if (isInMultiWindowMode) "capture" else "app"
}

/** Always the compact Capture word layout. Reached from the "Capture word" shortcut. */
class CaptureActivity : WebActivity() {
    override fun wantedMode() = "capture"
}
