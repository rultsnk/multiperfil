package com.wrs.multiperfil.web

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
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
    private lateinit var btnDownload: ImageButton
    private var bridge: LocalProxyBridge? = null
    private var activeDownloads = 0
    private var downloadsDone = false
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    // Selector de archivos del sistema para subir (ej: foto de perfil)
    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = filePathCallback
        filePathCallback = null
        cb?.onReceiveValue(
            WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        )
    }

    // Aviso del sistema cuando termina una descarga
    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (DownloadManager.ACTION_DOWNLOAD_COMPLETE == intent.action) {
                activeDownloads = (activeDownloads - 1).coerceAtLeast(0)
                if (activeDownloads == 0) downloadsDone = true
                updateDownloadIcon()
            }
        }
    }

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
        setupDownloads()

        if (needsWipe) wipeWebViewData()

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
        findViewById<ImageButton>(R.id.btnGo).setOnClickListener { loadFromBar() }

        // Botón rojo: borrar este perfil y todos sus datos
        findViewById<ImageButton>(R.id.btnDelete).apply {
            imageTintList = ColorStateList.valueOf(Color.parseColor("#F44336"))
            setOnClickListener { confirmDeleteProfile() }
        }

        // Flechita de descargas: gris = nada, verde = descargando, azul = lista
        btnDownload = findViewById(R.id.btnDownload)
        btnDownload.setOnClickListener {
            try { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) } catch (e: Exception) {}
        }
        updateDownloadIcon()

        ContextCompat.registerReceiver(
            this, downloadReceiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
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

            override fun onShowFileChooser(
                view: WebView?,
                cb: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                filePathCallback = cb
                return try {
                    fileChooserLauncher.launch(params.createIntent())
                    true
                } catch (e: Exception) {
                    filePathCallback = null
                    false
                }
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

    private fun confirmDeleteProfile() {
        AlertDialog.Builder(this)
            .setTitle(profile.name)
            .setMessage(getString(R.string.delete_profile_confirm))
            .setPositiveButton(R.string.delete) { _, _ ->
                wipeWebViewData()
                val profiles = ProfileStore.load()
                profiles.removeAll { it.id == profile.id }
                ProfileStore.save(profiles)
                Toast.makeText(this, R.string.profile_deleted, Toast.LENGTH_SHORT).show()
                finish()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun updateDownloadIcon() {
        val color = when {
            activeDownloads > 0 -> Color.parseColor("#4CAF50")   // descargando
            downloadsDone -> Color.parseColor("#2196F3")          // descarga lista
            else -> Color.parseColor("#9E9E9E")                   // inactivo
        }
        btnDownload.imageTintList = ColorStateList.valueOf(color)
    }

    /** Descargas a la carpeta Download del sistema, sin permisos de almacenamiento. */
    private fun setupDownloads() {
        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            if (!url.startsWith("http")) {
                Toast.makeText(this, R.string.download_not_supported, Toast.LENGTH_SHORT).show()
                return@setDownloadListener
            }
            try {
                val name = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val request = DownloadManager.Request(Uri.parse(url))
                    .setMimeType(mimeType)
                    .setTitle(name)
                    .setNotificationVisibility(
                        DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                    )
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                request.addRequestHeader("User-Agent", userAgent)
                val cookies = CookieManager.getInstance().getCookie(url)
                if (cookies != null) request.addRequestHeader("Cookie", cookies)
                getSystemService(DownloadManager::class.java).enqueue(request)
                activeDownloads++
                downloadsDone = false
                updateDownloadIcon()
            } catch (e: Exception) {
                Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
            }
        }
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
        try { unregisterReceiver(downloadReceiver) } catch (e: Exception) {}
        bridge?.stop()
        webView.destroy()
        super.onDestroy()
    }
}
