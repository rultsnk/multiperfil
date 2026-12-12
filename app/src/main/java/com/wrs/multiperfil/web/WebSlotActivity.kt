package com.wrs.multiperfil.web

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.wrs.multiperfil.Profile
import com.wrs.multiperfil.ProfileStore
import com.wrs.multiperfil.R
import com.wrs.multiperfil.SlotState
import java.io.File
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executor

/**
 * Navegador de un perfil. Cada subclase corre en su propio proceso Android
 * (android:process=":webN"), y ese proceso usa un directorio de datos de
 * WebView propio: cookies, localStorage, caché e historial quedan aislados
 * por perfil, y el proxy se aplica solo a este proceso.
 */
abstract class WebSlotActivity : AppCompatActivity() {

    abstract val slotIndex: Int

    protected lateinit var profile: Profile
    private lateinit var webView: WebView
    private lateinit var urlInput: EditText
    private lateinit var progressBar: ProgressBar
    private var bridge: LocalProxyBridge? = null

    // El locale del perfil debe aplicarse antes de crear el contexto.
    override fun attachBaseContext(newBase: Context) {
        var base = newBase
        try {
            val pid = SlotState.readSlotProfile(newBase, slotIndex)
            if (pid != null) {
                ProfileStore.init(newBase)
                val p = ProfileStore.load().firstOrNull { it.id == pid }
                if (p != null) {
                    val config = android.content.res.Configuration(
                        newBase.resources.configuration
                    )
                    config.setLocale(Locale.forLanguageTag(p.fingerprint.locale))
                    base = newBase.createConfigurationContext(config)
                }
            }
        } catch (e: Exception) {
        }
        super.attachBaseContext(base)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1) Aislar los datos de WebView de este proceso ANTES de crear cualquier WebView.
        WebView.setDataDirectorySuffix("slot$slotIndex")

        ProfileStore.init(this)
        val pid = intent.getStringExtra(SlotState.EXTRA_PROFILE_ID)
            ?: SlotState.readSlotProfile(this, slotIndex)
        profile = ProfileStore.load().firstOrNull { it.id == pid } ?: run { finish(); return }

        // 2) Si el slot lo usó otro perfil antes, borrar por completo sus datos.
        val previous = SlotState.readSlotProfile(this, slotIndex)
        val needsWipe = previous != null && previous != profile.id
        SlotState.writeSlotProfile(this, slotIndex, profile.id)
        if (needsWipe) wipeSlotFiles()

        // 3) Zona horaria e idioma del proceso = los del perfil.
        TimeZone.setDefault(TimeZone.getTimeZone(profile.fingerprint.timezone))
        Locale.setDefault(Locale.forLanguageTag(profile.fingerprint.locale))

        setContentView(R.layout.activity_web)

        urlInput = findViewById(R.id.editUrl)
        progressBar = findViewById(R.id.progress)
        webView = findViewById(R.id.webView)
        setupWebView()

        if (needsWipe) wipeWebViewData()

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
        findViewById<ImageButton>(R.id.btnGo).setOnClickListener { loadFromBar() }
        findViewById<ImageButton>(R.id.btnMenu).setOnClickListener { showMenu(it) }
        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                loadFromBar()
                true
            } else false
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })

        applyProxy {
            webView.loadUrl(profile.startUrl.ifEmpty { "https://www.google.com" })
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val fp = profile.fingerprint
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            userAgentString = fp.userAgent
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            loadWithOverviewMode = true
            useWideViewPort = true
            allowFileAccess = false
            setGeolocationEnabled(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url
                return if (url.scheme == "http" || url.scheme == "https") {
                    false // cargar dentro del perfil
                } else {
                    try { startActivity(Intent(Intent.ACTION_VIEW, url)) } catch (e: Exception) {}
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                urlInput.setText(url)
                injectSpoof()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                injectSpoof()
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.progress = newProgress
                progressBar.isVisible = newProgress < 100
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                callback?.invoke(origin, false, false)
            }
        }
    }

    private fun injectSpoof() {
        try {
            webView.evaluateJavascript(SpoofScript.build(profile), null)
        } catch (e: Exception) {
        }
    }

    private fun applyProxy(onReady: () -> Unit) {
        val p = profile.proxy
        if (p == null) {
            onReady()
            return
        }
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            Toast.makeText(this, R.string.proxy_unsupported, Toast.LENGTH_LONG).show()
            onReady()
            return
        }
        Thread {
            val b = LocalProxyBridge(
                p.host, p.port, p.user, p.pass,
                p.type.equals("socks5", true)
            )
            try {
                b.start()
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, R.string.proxy_error, Toast.LENGTH_LONG).show()
                    onReady()
                }
                return@Thread
            }
            bridge = b
            val config = ProxyConfig.Builder()
                .addProxyRule("127.0.0.1:${b.port}")
                .build()
            ProxyController.getInstance().setProxyOverride(config, Executor { it.run() }) {
                runOnUiThread { onReady() }
            }
        }.start()
    }

    private fun loadFromBar() {
        var text = urlInput.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        if (!text.startsWith("http://") && !text.startsWith("https://")) {
            text = "https://$text"
        }
        webView.loadUrl(text)
        val imm = getSystemService(InputMethodManager::class.java)
        imm.hideSoftInputFromWindow(urlInput.windowToken, 0)
    }

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, getString(R.string.reload))
        popup.menu.add(0, 2, 0, getString(R.string.wipe_data))
        popup.menu.add(0, 3, 0, getString(R.string.close_profile))
        popup.setOnMenuItemClickListener { mi ->
            when (mi.itemId) {
                1 -> webView.reload()
                2 -> { wipeWebViewData(); webView.reload() }
                3 -> finish()
            }
            true
        }
        popup.show()
    }

    /** Borra los archivos del directorio de datos de WebView de este slot. */
    private fun wipeSlotFiles() {
        try {
            val dataDir = filesDir.parentFile ?: return
            File(dataDir, "app_webview_slot$slotIndex").deleteRecursively()
            File(File(dataDir, "app_webview"), "slot$slotIndex").deleteRecursively()
        } catch (e: Exception) {
        }
    }

    /** Limpieza vía API: cookies, storage, caché, formularios e historial. */
    private fun wipeWebViewData() {
        try {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.removeSessionCookies(null)
            cm.flush()
            WebStorage.getInstance().deleteAllData()
            webView.clearCache(true)
            webView.clearFormData()
            webView.clearHistory()
        } catch (e: Exception) {
        }
    }

    override fun onDestroy() {
        bridge?.stop()
        webView.destroy()
        super.onDestroy()
    }
}
