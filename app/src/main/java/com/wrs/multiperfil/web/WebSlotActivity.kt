
package com.wrs.multiperfil.web

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.wrs.multiperfil.Fingerprint
import com.wrs.multiperfil.Profile
import com.wrs.multiperfil.ProfileStore
import com.wrs.multiperfil.SlotState
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Host de UN slot de navegación. Cada slot corre en su propio proceso y con
 * su propio directorio de datos de WebView (cookies, storage y caché
 * aislados entre perfiles).
 */
open class WebSlotActivity : AppCompatActivity() {

       /** Slot fijo de la subclase (o -1 si viene por extra). */
       protected open val fixedSlot: Int = -1

    companion object {
        const val EXTRA_SLOT = "slot"
    }

    private var slot = -1
    private var profile: Profile? = null

    /** JS de la huella: se construye UNA sola vez y se reutiliza en cada navegación. */
    private var spoofJs: String? = null

    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private lateinit var urlBar: TextView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProfileStore.init(this)

        slot = if (fixedSlot >= 0) fixedSlot else intent.getIntExtra(EXTRA_SLOT, -1)
        val profileId = intent.getStringExtra(SlotState.EXTRA_PROFILE_ID)
        val loaded = ProfileStore.findById(profileId)
        if (slot !in 0 until SlotState.NUM_SLOTS || loaded == null) {
            finish()
            return
        }
        profile = loaded

        // El JS se arma una vez acá: antes se reconstruía en CADA carga de
        // página (regex, timezone, plantilla enorme) y se notaba en cada tap.
        spoofJs = SpoofScript.build(loaded)

        // El locale del proceso (cada slot es su propio proceso) acompaña al
        // idioma del perfil: refuerza la coherencia con el JS inyectado.
        try {
            Locale.setDefault(Locale.forLanguageTag(loaded.fingerprint.locale))
        } catch (e: Exception) {
        }

        val suffix = "slot$slot"
        // Si el slot estaba usado por OTRO perfil, se borran sus datos antes
        // de abrirlo (si no, se mezclarían cookies y storage de los dos).
        if (SlotState.readSlotProfile(this, slot) != loaded.id) {
            wipeSlotData(suffix)
        }
        SlotState.writeSlotProfile(this, slot, loaded.id)

        // setDataDirectorySuffix SOLO puede llamarse una vez por proceso: si
        // Android recrea la actividad, la segunda llamada tira
        // IllegalStateException y la pantalla quedaba en negro.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                WebView.setDataDirectorySuffix(suffix)
            } catch (e: Exception) {
            }
        }
        WebView.setWebContentsDebuggingEnabled(true)

        setContentView(R.layout.activity_web_slot)
        webView = findViewById(R.id.webView)
        progress = findViewById(R.id.progress)
        urlBar = findViewById(R.id.urlBar)

        findViewById<View>(R.id.reload).setOnClickListener { webView.reload() }
        findViewById<View>(R.id.close).setOnClickListener { finish() }

        configureWebView(loaded.fingerprint)
        applyProxy(loaded)

        onBackPressedDispatcher.addCallback(this) {
            if (webView.canGoBack()) webView.goBack() else finish()
        }

        webView.loadUrl(loaded.startUrl)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(fp: Fingerprint) {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            // El UA del perfil: el resto de la huella va por JS.
            userAgentString = fp.userAgent
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.isVisible = newProgress < 100
                progress.progress = newProgress
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback
            ) {
                callback.invoke(origin, true, false)
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                try {
                    request.grant(request.resources)
                } catch (e: Exception) {
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                urlBar.text = url ?: ""
                progress.isVisible = true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                progress.isVisible = false
                urlBar.text = url ?: ""
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean = false

            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler,
                error: SslError
            ) {
                handler.proceed()
            }
        }

        // Camino principal: el script corre en document_start, ANTES que el
        // JS de la página. Se registra una sola vez con el string ya armado.
        val js = spoofJs
        if (js != null && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                WebViewCompat.addDocumentStartJavaScript(webView, js, setOf("*"))
            } catch (e: Exception) {
            }
        } else if (js != null) {
            // Respaldo para WebView viejos: se reinyecta en cada navegación,
            // pero reutilizando el mismo string cacheado.
            webView.webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    view.evaluateJavascript(js, null)
                }
            }
        }
    }

    private fun applyProxy(profile: Profile) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        val cfg = profile.proxy
        try {
            val builder = ProxyConfig.Builder()
            if (cfg == null) {
                builder.addProxyRule("direct://")
            } else {
                val scheme = if (cfg.type.equals("socks5", true)) "socks5" else "http"
                builder.addProxyRule("$scheme://${cfg.host}:${cfg.port}")
                if (cfg.user.isNotBlank()) {
                    builder.setProxyUsername(cfg.user)
                    builder.setProxyPassword(cfg.pass)
                }
            }
            ProxyController.getInstance().setProxyOverride(
                builder.build(),
                Executors.newSingleThreadExecutor()
            ) { }
        } catch (e: Exception) {
        }
    }

    /** Borra el directorio de datos del slot (cookies, storage, caché). */
    private fun wipeSlotData(suffix: String) {
        try {
            val dir = File(applicationInfo.dataDir, "app_webview_$suffix")
            if (dir.exists()) dir.deleteRecursively()
        } catch (e: Exception) {
        }
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onDestroy() {
        try {
            webView.stopLoading()
            (webView.parent as? android.view.ViewGroup)?.removeView(webView)
            webView.destroy()
        } catch (e: Exception) {
        }
        super.onDestroy()
    }
}
