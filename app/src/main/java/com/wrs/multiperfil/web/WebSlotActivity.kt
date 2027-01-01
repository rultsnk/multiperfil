package com.wrs.multiperfil.web

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.wrs.multiperfil.Fingerprint
import com.wrs.multiperfil.FloatingNotes
import com.wrs.multiperfil.Profile
import com.wrs.multiperfil.ProfileStore
import com.wrs.multiperfil.R
import com.wrs.multiperfil.SlotState
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Host de UN slot de navegación. Cada slot corre en su propio proceso y con
 * su propio directorio de datos de WebView (cookies, storage y caché
 * aislados entre perfiles; el sufijo lo fija App.onCreate).
 *
 * Además del navegador, este slot:
 *  - muestra la GUIA HOME antes de navegar: pasos para abrir Proton Mail,
 *    Gmail (verificación) y recién ahí "Comenzar" con la URL del perfil;
 *  - redirige a OTRAS APLICACIONES: los enlaces intent:// y los esquemas
 *    no web (whatsapp:, mailto:, mercadoLibre app, etc.) abren la app
 *    externa correspondiente en vez de morir dentro del WebView;
 *  - enruta TODO el tráfico por el proxy del perfil (vía LocalProxyBridge,
 *    que agrega la autenticación que el proxy de WebView no soporta);
 *  - descarga archivos (mp4, PDF, etiquetas, documentos) saliendo por el
 *    MISMO proxy y con las MISMAS cookies del perfil;
 *  - sube fotos de producto (galería o cámara) desde el mismo perfil.
 */
open class WebSlotActivity : AppCompatActivity() {

    /** Slot fijo de la subclase (o -1 si viene por extra). */
    protected open val fixedSlot: Int = -1

    companion object {
        const val EXTRA_SLOT = "slot"
        private val WEB_SCHEMES = setOf(
            "http", "https", "about", "file", "data", "blob", "javascript", "chrome"
        )
        private const val KEY_PROTON = "home_proton"
        private const val KEY_GMAIL = "home_gmail"
        private const val KEY_HOME_DONE = "home_done"
    }

    private var slot = -1
    private var profile: Profile? = null

    /** JS de la huella: se construye UNA sola vez y se reutiliza en cada navegación. */
    private var spoofJs: String? = null

    /** Puente local hacia el proxy upstream del perfil (con usuario/contraseña). */
    private var bridge: LocalProxyBridge? = null

    private var notes: FloatingNotes? = null

    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private lateinit var urlBar: EditText
    private lateinit var homeScreen: View

    // Estado de la guía HOME (se conserva si Android recrea la pantalla).
    private var protonDone = false
    private var gmailDone = false
    private var homeDismissed = false
    private var proxyReady = false
    private var pendingStart = false
    private var pendingUrl: String? = null

    /** Callback del <input type="file"> de la página. */
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private lateinit var pickerLauncher: ActivityResultLauncher<Intent>
    private lateinit var cameraLauncher: ActivityResultLauncher<Intent>
    private var cameraUri: Uri? = null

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

        // Estado de la guía HOME tras una recreación de la pantalla.
        protonDone = savedInstanceState?.getBoolean(KEY_PROTON) ?: false
        gmailDone = savedInstanceState?.getBoolean(KEY_GMAIL) ?: false
        homeDismissed = savedInstanceState?.getBoolean(KEY_HOME_DONE) ?: false

        // El JS se arma una sola vez acá: antes se reconstruía en CADA carga
        // de página (regex, timezone, plantilla enorme) y se notaba en cada tap.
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

        WebView.setWebContentsDebuggingEnabled(true)

        setContentView(R.layout.activity_web_slot)
        webView = findViewById(R.id.webView)
        progress = findViewById(R.id.progress)
        urlBar = findViewById(R.id.urlBar)
        homeScreen = findViewById(R.id.homeScreen)

        pickerLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            deliverFileResult(
                WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            )
        }
        cameraLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == RESULT_OK && cameraUri != null) {
                deliverFileResult(arrayOf(cameraUri!!))
            } else {
                deliverFileResult(null)
            }
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            if (webView.canGoBack()) webView.goBack()
        }
        findViewById<ImageButton>(R.id.btnForward).setOnClickListener {
            if (webView.canGoForward()) webView.goForward()
        }
        findViewById<ImageButton>(R.id.btnReload).setOnClickListener { webView.reload() }
        findViewById<ImageButton>(R.id.btnDownloads).setOnClickListener { openSystemDownloads() }
        findViewById<ImageButton>(R.id.btnMenu).setOnClickListener { v -> showMenu(v) }
        findViewById<ImageButton>(R.id.btnClose).setOnClickListener { finish() }

        urlBar.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                goFromUrlBar()
                true
            } else {
                false
            }
        }

        configureWebView(loaded.fingerprint)
        applyMetadata(webView.settings, loaded.fingerprint)
        setupHome()

        // La navegación arranca cuando la guía HOME se cierra ("Comenzar" o
        // URL escrita), esperando al proxy si todavía no está listo.
        applyProxy(loaded) {
            if (homeDismissed || pendingStart) {
                pendingStart = false
                val url = pendingUrl ?: loaded.startUrl
                pendingUrl = null
                startBrowsing(url)
            }
        }

        notes = FloatingNotes.attach(this)
        askNotificationPermission()

        onBackPressedDispatcher.addCallback(this) {
            if (homeScreen.isVisible) {
                finish()
            } else if (webView.canGoBack()) {
                webView.goBack()
            } else {
                finish()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PROTON, protonDone)
        outState.putBoolean(KEY_GMAIL, gmailDone)
        outState.putBoolean(KEY_HOME_DONE, homeDismissed)
    }

    // ------------------------------------------------------------------ guía HOME

    /**
     * Guía de pasos previos (como en la versión anterior): abrir Proton Mail
     * (copiar el usuario), abrir Gmail (verificación) y recién ahí
     * "Comenzar" con la URL del perfil. Los pasos 1 y 2 son opcionales.
     */
    private fun setupHome() {
        val p = profile ?: return
        findViewById<android.widget.TextView>(R.id.homeUrl).text = p.startUrl
        homeScreen.isVisible = !homeDismissed

        val btnProton = findViewById<Button>(R.id.btnAbrirProton)
        val btnGmail = findViewById<Button>(R.id.btnAbrirGmail)
        val btnComenzar = findViewById<Button>(R.id.btnComenzar)
        paintStep(btnProton, protonDone)
        paintStep(btnGmail, gmailDone)
        btnComenzar.background = pill(Color.WHITE, Color.parseColor("#FDE68A"))

        // 1. Abrir la app Proton Mail ya instalada
        btnProton.setOnClickListener {
            val i = packageManager.getLaunchIntentForPackage("ch.protonmail.android")
            if (i != null) {
                protonDone = true
                paintStep(btnProton, true)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(i)
            } else {
                Toast.makeText(this, R.string.proton_not_installed, Toast.LENGTH_SHORT).show()
            }
        }

        // 2. Abrir Gmail para la verificación
        btnGmail.setOnClickListener {
            val i = packageManager.getLaunchIntentForPackage("com.google.android.gm")
            if (i != null) {
                gmailDone = true
                paintStep(btnGmail, true)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(i)
            } else {
                Toast.makeText(this, R.string.gmail_not_installed, Toast.LENGTH_SHORT).show()
            }
        }

        // Comenzar: abre la URL por defecto del perfil.
        btnComenzar.setOnClickListener { startBrowsing(p.startUrl) }
    }

    /** Botón de paso: blanco translúcido al inicio, verde cuando ya se tocó. */
    private fun paintStep(btn: Button, done: Boolean) {
        if (done) {
            btn.background = pill(Color.parseColor("#22C55E"), Color.WHITE)
            btn.setTextColor(Color.WHITE)
            val base = btn.text.toString().removePrefix("\u2713 ")
            btn.text = "\u2713 " + base
        } else {
            btn.background = pill(Color.parseColor("#33FFFFFF"), Color.WHITE)
            btn.setTextColor(Color.WHITE)
        }
    }

    private fun pill(fill: Int, stroke: Int) = GradientDrawable().apply {
        cornerRadius = 100 * resources.displayMetrics.density
        setColor(fill)
        setStroke((2 * resources.displayMetrics.density).toInt(), stroke)
    }

    /** Oculta la guía HOME y abre la navegación (espera al proxy si hace falta). */
    private fun startBrowsing(url: String) {
        homeDismissed = true
        homeScreen.isVisible = false
        if (!proxyReady) {
            pendingStart = true
            pendingUrl = url
            return
        }
        webView.loadUrl(url, acceptLanguage())
    }

    /** Header Accept-Language con los idiomas del perfil. */
    private fun acceptLanguage(): Map<String, String> {
        val langs = profile?.fingerprint?.languages ?: return emptyMap()
        return mapOf("Accept-Language" to langs.joinToString(","))
    }

    // ------------------------------------------------------------------ WebView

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

            override fun onShowFileChooser(
                view: WebView?,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean = chooseFile(params, callback)
        }

        val js = spoofJs
        val docStartSupported =
            js != null && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                urlBar.setText(url ?: "")
                progress.isVisible = true
                // Respaldo para WebView viejos sin document-start script:
                // se reinyecta en cada navegación con el mismo string cacheado.
                if (!docStartSupported && js != null) view.evaluateJavascript(js, null)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                progress.isVisible = false
                urlBar.setText(url ?: "")
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                // Redireccionamiento a otras aplicaciones: los esquemas no web
                // (intent://, whatsapp:, mailto:, market://, apps de mercado,
                // etc.) abren la app externa correspondiente.
                val scheme = request.url.scheme?.lowercase(Locale.ROOT) ?: return false
                if (scheme in WEB_SCHEMES) return false
                return try {
                    val raw = request.url.toString()
                    val i = if (scheme == "intent") {
                        Intent.parseUri(raw, Intent.URI_INTENT_SCHEME)
                    } else {
                        Intent(Intent.ACTION_VIEW, request.url)
                    }
                    startActivity(i)
                    true
                } catch (e: Exception) {
                    false
                }
            }

            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler,
                error: SslError
            ) {
                when (error.primaryError) {
                    SslError.SSL_UNTRUSTED, SslError.SSL_EXPIRED, SslError.SSL_IDMISMATCH ->
                        handler.proceed()
                    else -> handler.cancel()
                }
            }
        }
        if (docStartSupported) {
            try {
                WebViewCompat.addDocumentStartJavaScript(webView, js!!, setOf("*"))
            } catch (e: Exception) {
            }
        }

        // Sin esto, WebView NO descarga nada: los links de descarga (mp4,
        // PDF de etiquetas, documentos) no hacían nada.
        webView.setDownloadListener { url, _, contentDisposition, mimetype, _ ->
            startDownload(url, contentDisposition, mimetype)
        }

        // Recibe los blob: que algunas páginas usan para generar descargas.
        try {
            webView.addJavascriptInterface(BlobSaver(), "MPBlob")
        } catch (e: Exception) {
        }
    }

    /**
     * Metadatos UA-CH (userAgentData) del WebView alineados con la huella:
     * el modelo de celular, la versión de Android y las marcas de Chrome
     * que el User-Agent dice tener, para que las webs que consultan la API
     * moderna de Client Hints vean lo mismo que el UA clásico.
     */
    @OptIn(androidx.webkit.ExperimentalWebViewApi::class)
    private fun applyMetadata(settings: WebSettings, fp: Fingerprint) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return
        try {
            val major = Regex("Chrome/(\\d+)").find(fp.userAgent)?.groupValues?.get(1) ?: "131"
            val full = "$major.0.0.0"
            val brands = listOf(
                UserAgentMetadata.BrandVersion.Builder().setBrand("Chromium").setVersion(major).build(),
                UserAgentMetadata.BrandVersion.Builder().setBrand("Google Chrome").setVersion(major).build(),
                UserAgentMetadata.BrandVersion.Builder().setBrand("Not-A.Brand").setVersion("99").build()
            )
            val fulls = listOf(
                UserAgentMetadata.BrandVersion.Builder().setBrand("Chromium").setVersion(full).build(),
                UserAgentMetadata.BrandVersion.Builder().setBrand("Google Chrome").setVersion(full).build(),
                UserAgentMetadata.BrandVersion.Builder().setBrand("Not-A.Brand").setVersion("99.0.0.0").build()
            )
            val android = Regex("Android (\\d+)").find(fp.userAgent)?.groupValues?.get(1) ?: "14"
            val model = Regex("Android \\d+; ([^)]+)\\)").find(fp.userAgent)?.groupValues?.get(1)
                ?: fp.deviceModel
            val meta = UserAgentMetadata.Builder()
                .setBrandVersionList(brands)
                .setFullVersionList(fulls)
                .setPlatform("Android")
                .setPlatformVersion("$android.0.0")
                .setArchitecture("arm")
                .setBitness("64")
                .setModel(model)
                .setMobile(true)
                .setWow64(false)
                .build()
            WebSettingsCompat.setUserAgentMetadata(settings, meta)
        } catch (e: Exception) {
        }
    }

    // ------------------------------------------------------------------ proxy

    /**
     * Arranca el puente local (WebView -> 127.0.0.1 -> proxy upstream con
     * usuario/contraseña) y apunta el proxy del WebView ahí. El proxy de
     * WebView no soporta credenciales: por eso existe el puente.
     */
    private fun applyProxy(p: Profile, onReady: () -> Unit) {
        val cfg = p.proxy
        val proxySupported = WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)

        if (cfg == null) {
            if (proxySupported) {
                try {
                    ProxyController.getInstance().setProxyOverride(
                        ProxyConfig.Builder().addProxyRule("direct://").build(),
                        Executors.newSingleThreadExecutor()
                    ) { runOnUiThread { proxyReady = true; onReady() } }
                } catch (e: Exception) {
                    proxyReady = true
                    onReady()
                }
            } else {
                proxyReady = true
                onReady()
            }
            return
        }

        try {
            val b = LocalProxyBridge(
                cfg.host, cfg.port, cfg.user, cfg.pass,
                cfg.type.equals("socks5", true)
            )
            b.start()
            bridge = b
            if (!proxySupported) {
                Toast.makeText(this, R.string.proxy_unsupported, Toast.LENGTH_LONG).show()
                proxyReady = true
                onReady()
                return
            }
            val rule = "http://127.0.0.1:${b.port}"
            ProxyController.getInstance().setProxyOverride(
                ProxyConfig.Builder().addProxyRule(rule).build(),
                Executors.newSingleThreadExecutor()
            ) { runOnUiThread { proxyReady = true; onReady() } }
        } catch (e: Exception) {
            bridge = null
            Toast.makeText(this, R.string.proxy_error, Toast.LENGTH_LONG).show()
            proxyReady = true
            onReady()
        }
    }

    // ------------------------------------------------------------------ descargas

    private fun startDownload(url: String, contentDisposition: String?, mimetype: String?) {
        val p = profile ?: return
        val name = DownloadEngine.guessFileName(url, contentDisposition, mimetype)
        val port = bridge?.port ?: -1
        if (url.startsWith("blob:", ignoreCase = true)) {
            downloadBlob(url, name)
            return
        }
        if (url.startsWith("data:", ignoreCase = true)) {
            Thread { DownloadEngine.downloadDataUrl(applicationContext, name, url) }.start()
            return
        }
        Thread {
            DownloadEngine.download(
                applicationContext, port, url,
                p.fingerprint.userAgent, contentDisposition, mimetype
            )
        }.start()
        Toast.makeText(this, R.string.download_started, Toast.LENGTH_SHORT).show()
    }

    /** Convierte un blob: en data URL dentro de la página y lo pasa al downloader. */
    @SuppressLint("JavascriptInterface")
    private fun downloadBlob(blobUrl: String, fileName: String) {
        val js = "(function(){" +
            "var u=" + jsQ(blobUrl) + ";" +
            "fetch(u).then(function(r){return r.blob();})" +
            ".then(function(b){return new Promise(function(ok,no){" +
            "var fr=new FileReader();fr.onload=function(){ok(fr.result);};" +
            "fr.onerror=no;fr.readAsDataURL(b);});})" +
            ".then(function(d){" +
            "if(d&&d.length<" + DownloadEngine.MAX_DATA_URL + "){window.MPBlob.save(" +
            jsQ(fileName) + ",d);}" +
            "else{window.MPBlob.save('__MP_ERROR__','');}" +
            "}).catch(function(e){window.MPBlob.save('__MP_ERROR__','');});" +
            "})();"
        webView.evaluateJavascript(js, null)
        Toast.makeText(this, R.string.download_started, Toast.LENGTH_SHORT).show()
    }

    /** Puente JS -> Kotlin para las descargas blob:. */
    inner class BlobSaver {
        @JavascriptInterface
        fun save(name: String, dataUrl: String) {
            if (name == "__MP_ERROR__") {
                runOnUiThread {
                    Toast.makeText(this@WebSlotActivity, R.string.download_failed, Toast.LENGTH_LONG).show()
                }
                return
            }
            Thread {
                DownloadEngine.downloadDataUrl(applicationContext, name, dataUrl)
            }.start()
        }
    }

    // ------------------------------------------------------------------ subida de archivos

    private fun chooseFile(
        params: WebChromeClient.FileChooserParams,
        callback: ValueCallback<Array<Uri>>
    ): Boolean {
        // Si había un chooser pendiente, lo cerramos antes de abrir otro.
        fileCallback?.onReceiveValue(null)
        fileCallback = callback
        val accept = params.acceptTypes.firstOrNull { it.isNotBlank() } ?: "*/*"
        val capture = try {
            params.isCaptureEnabled
        } catch (e: Exception) {
            false
        }
        if (capture && accept.contains("image")) {
            launchCamera()
            return true
        }
        val intent = try {
            params.createIntent()
        } catch (e: Exception) {
            Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
        }
        return try {
            pickerLauncher.launch(intent)
            true
        } catch (e: Exception) {
            fileCallback = null
            false
        }
    }

    private fun launchCamera() {
        try {
            val dir = File(cacheDir, "camera")
            if (!dir.exists()) dir.mkdirs()
            val f = File.createTempFile("mp_", ".jpg", dir)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            cameraUri = uri
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            intent.putExtra(MediaStore.EXTRA_OUTPUT, uri)
            intent.addFlags(
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            cameraLauncher.launch(intent)
        } catch (e: Exception) {
            deliverFileResult(null)
        }
    }

    private fun deliverFileResult(uris: Array<Uri>?) {
        fileCallback?.onReceiveValue(uris)
        fileCallback = null
    }

    // ------------------------------------------------------------------ UI

    private fun goFromUrlBar() {
        val raw = urlBar.text.toString().trim()
        if (raw.isEmpty()) return
        val lower = raw.lowercase(Locale.ROOT)
        val url = if (lower.startsWith("http://") || lower.startsWith("https://") ||
            lower.startsWith("about:") || lower.startsWith("file:")
        ) raw else "https://$raw"
        startBrowsing(url)
        val imm = getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(urlBar.windowToken, 0)
        webView.requestFocus()
    }

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, getString(R.string.reload))
        popup.menu.add(0, 2, 1, getString(R.string.open_downloads))
        popup.menu.add(0, 3, 2, getString(R.string.wipe_data))
        popup.menu.add(0, 5, 3, getString(R.string.history))
        popup.menu.add(0, 4, 4, getString(R.string.close_profile))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> webView.reload()
                2 -> openSystemDownloads()
                3 -> confirmWipe()
                5 -> showHistory()
                4 -> finish()
            }
            true
        }
        popup.show()
    }

    /**
     * Historial del perfil: páginas visitadas, en orden. Tocar una entrada
     * vuelve a ella; el WebView conserva el estado de la página.
     */
    private fun showHistory() {
        val list = try {
            webView.copyBackForwardList()
        } catch (e: Exception) {
            null
        }
        if (list == null || list.size == 0) {
            Toast.makeText(this, R.string.history_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val entries = ArrayList<Pair<Int, String>>()
        for (i in 0 until list.size) {
            val item = list.getItemAtIndex(i)
            val title = item.title?.takeIf { it.isNotBlank() } ?: item.url
            entries.add(i to (title + "\n" + item.url))
        }
        val current = list.currentIndex
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.history))
            .setItems(entries.map { it.second }.toTypedArray()) { _, which ->
                webView.goBackOrForward(entries[which].first - current)
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun openSystemDownloads() {
        try {
            startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
        } catch (e: Exception) {
            Toast.makeText(this, R.string.no_browser, Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmWipe() {
        val p = profile ?: return
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.wipe_data))
            .setMessage(
                "¿Borrar cookies, sesiones y caché de «${p.name}»? " +
                    "El perfil queda como recién creado."
            )
            .setPositiveButton(getString(R.string.delete)) { _, _ -> wipeProfileData() }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun wipeProfileData() {
        try {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            webView.clearCache(true)
            webView.clearHistory()
        } catch (e: Exception) {
        }
        Toast.makeText(this, R.string.profile_deleted, Toast.LENGTH_SHORT).show()
        profile?.let { webView.loadUrl(it.startUrl, acceptLanguage()) }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
    }

    // ------------------------------------------------------------------ ciclo de vida

    override fun onResume() {
        super.onResume()
        notes?.onResume()
    }

    override fun onPause() {
        super.onPause()
        notes?.onPause()
        try {
            CookieManager.getInstance().flush()
        } catch (e: Exception) {
        }
    }

    override fun onDestroy() {
        fileCallback?.onReceiveValue(null)
        fileCallback = null
        try {
            bridge?.stop()
        } catch (e: Exception) {
        }
        try {
            webView.stopLoading()
            (webView.parent as? android.view.ViewGroup)?.removeView(webView)
            webView.destroy()
        } catch (e: Exception) {
        }
        super.onDestroy()
    }

    // ------------------------------------------------------------------ utilidades

    /** Borra el directorio de datos del slot (cookies, storage, caché). */
    private fun wipeSlotData(suffix: String) {
        try {
            val dir = File(applicationInfo.dataDir, "app_webview_$suffix")
            if (dir.exists()) dir.deleteRecursively()
        } catch (e: Exception) {
        }
    }

    private fun jsQ(s: String): String =
        "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "") + "\""
}
