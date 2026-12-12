package com.wrs.multiperfil.web

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.TextUtils
import android.util.Base64
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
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
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executor

/**
 * Navegador de un perfil con PESTAÑAS EN GRUPO.
 * Cada subclase corre en su propio proceso Android (android:process=":webN"),
 * con su directorio de datos de WebView propio: cookies, localStorage, caché
 * e historial quedan aislados por perfil. Todas las pestañas del grupo
 * comparten esa identidad (mismas cookies y misma huella).
 *
 * Barras:
 * - Arriba (fila 1, como Chrome): atrás + adelante + menú de 3 puntitos
 *   (cerrar pestaña, descargas, recargar). El puntito se pinta verde/azul
 *   según el estado de las descargas.
 * - Arriba (fila 2): link + tacho rojo (borrar perfil).
 * - Abajo: pestañas del grupo (tocar para cambiar) + botón "+" (pestaña nueva).
 */
abstract class WebSlotActivity : AppCompatActivity() {

    abstract val slotIndex: Int

    protected lateinit var profile: Profile
    private lateinit var urlInput: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var tabContainer: FrameLayout
    private lateinit var tabBar: LinearLayout
    private lateinit var btnBack: ImageButton
    private lateinit var btnForward: ImageButton
    private lateinit var btnMenu: ImageButton
    private var bridge: LocalProxyBridge? = null
    private var activeDownloads = 0
    private var downloadsDone = false
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    private class Tab(val webView: WebView, var title: String)

    private val tabs = mutableListOf<Tab>()
    private var activeTab = -1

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

    // Aviso del sistema cuando termina una descarga de DownloadManager
    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (DownloadManager.ACTION_DOWNLOAD_COMPLETE == intent.action) {
                downloadFinished()
            }
        }
    }

    /** Recibe archivos blob: (los que WebView no puede bajar solo) desde JavaScript. */
    inner class BlobSaver {
        @JavascriptInterface
        fun onBlob(dataUrl: String) {
            runOnUiThread {
                if (dataUrl.startsWith("data:")) {
                    Thread {
                        val ok = saveDataUrl(dataUrl)
                        runOnUiThread {
                            downloadFinished()
                            if (!ok) toastDownloadFailed()
                        }
                    }.start()
                } else {
                    downloadFinished()
                    toastDownloadFailed()
                }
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
        tabContainer = findViewById(R.id.tabContainer)
        tabBar = findViewById(R.id.tabBar)
        btnBack = findViewById(R.id.btnBack)
        btnForward = findViewById(R.id.btnForward)
        btnMenu = findViewById(R.id.btnMenu)

        // Fila de arriba (como Chrome): atrás y adelante del historial
        btnBack.setOnClickListener { activeWebView()?.goBack() }
        btnForward.setOnClickListener { activeWebView()?.goForward() }
        updateNavButtons()

        // Menú de 3 puntitos: cerrar pestaña, descargas y recargar.
        // El puntito hace de indicador: gris = nada, verde = descargando, azul = lista.
        btnMenu.setOnClickListener { showMenu() }
        updateDownloadIcon()

        // Tacho rojo: borrar el perfil con todos sus datos
        findViewById<ImageButton>(R.id.btnDelete).apply {
            imageTintList = ColorStateList.valueOf(Color.parseColor("#F44336"))
            setOnClickListener { confirmDeleteProfile() }
        }

        // +: abrir una pestaña nueva del grupo
        findViewById<ImageButton>(R.id.btnNewTab).apply {
            imageTintList = ColorStateList.valueOf(Color.parseColor("#4F6DF5"))
            setOnClickListener { newTab(homeUrl()) }
        }

        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                loadFromBar()
                true
            } else false
        }

        ContextCompat.registerReceiver(
            this, downloadReceiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val wv = activeWebView()
                if (wv != null && wv.canGoBack()) wv.goBack() else finish()
            }
        })

        applyProxy {
            newTab(homeUrl())
        }
    }

    // ---------------------------------------------------------------- pestañas

    private fun homeUrl(): String =
        profile.startUrl.ifEmpty { "https://www.whatismyip.com" }

    private fun activeWebView(): WebView? = tabs.getOrNull(activeTab)?.webView

    private fun newTab(url: String) {
        val wv = createTabWebView()
        tabs.add(Tab(wv, ""))
        switchTab(tabs.size - 1)
        wv.loadUrl(url)
    }

    private fun switchTab(index: Int) {
        if (index < 0 || index >= tabs.size) return
        activeTab = index
        tabContainer.removeAllViews()
        tabContainer.addView(tabs[index].webView)
        urlInput.setText(tabs[index].webView.url ?: "")
        rebuildTabBar()
        updateNavButtons()
    }

    /** Cierra la pestaña actual. Si era la última, abre una nueva (el perfil sigue vivo). */
    private fun closeActiveTab() {
        if (activeTab < 0 || activeTab >= tabs.size) return
        tabs[activeTab].webView.apply { stopLoading(); destroy() }
        tabs.removeAt(activeTab)
        if (tabs.isEmpty()) {
            newTab(homeUrl())
        } else {
            switchTab(minOf(activeTab, tabs.size - 1))
        }
    }

    /** Menú de 3 puntitos: cerrar pestaña, descargas (Mis Archivos) y recargar. */
    private fun showMenu() {
        val popup = PopupMenu(this, btnMenu)
        popup.menu.add(0, 1, 0, getString(R.string.close_tab))
        popup.menu.add(0, 2, 1, getString(R.string.open_downloads))
        popup.menu.add(0, 3, 2, getString(R.string.reload))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> { closeActiveTab(); true }
                2 -> { openFilesApp(); true }
                3 -> { activeWebView()?.reload(); true }
                else -> false
            }
        }
        popup.show()
    }

    /** Prende/apaga los botones de atrás y adelante según el historial de la pestaña activa. */
    private fun updateNavButtons() {
        val wv = activeWebView()
        btnBack.isEnabled = wv?.canGoBack() == true
        btnForward.isEnabled = wv?.canGoForward() == true
        btnBack.alpha = if (btnBack.isEnabled) 1f else 0.35f
        btnForward.alpha = if (btnForward.isEnabled) 1f else 0.35f
    }

    /** Botones de pestañas: grandes, con el título de la página. Sin X: se cierran desde arriba. */
    private fun rebuildTabBar() {
        tabBar.removeAllViews()
        val density = resources.displayMetrics.density
        tabs.forEachIndexed { i, tab ->
            val btn = Button(this)
            btn.text = tab.title.ifEmpty { "Pestaña ${i + 1}" }
            btn.isAllCaps = false
            btn.textSize = 13f
            btn.maxLines = 1
            btn.ellipsize = TextUtils.TruncateAt.END
            btn.setTextColor(
                if (i == activeTab) Color.WHITE else Color.parseColor("#616161")
            )
            btn.setBackgroundResource(
                if (i == activeTab) R.drawable.tab_bg_active else R.drawable.tab_bg_inactive
            )
            btn.setPadding((12 * density).toInt(), 0, (12 * density).toInt(), 0)
            btn.minWidth = (88 * density).toInt()
            btn.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                (44 * density).toInt()
            ).apply { marginEnd = (6 * density).toInt() }
            btn.setOnClickListener { switchTab(i) }
            tabBar.addView(btn)
        }
    }

    // ---------------------------------------------------------------- webview

    private fun createTabWebView(): WebView {
        val wv = WebView(this)
        wv.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        val fp = profile.fingerprint
        wv.settings.apply {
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
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        wv.addJavascriptInterface(BlobSaver(), "MpFileSaver")

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url
                return if (url.scheme == "http" || url.scheme == "https") {
                    false // cargar dentro de la pestaña
                } else {
                    try { startActivity(Intent(Intent.ACTION_VIEW, url)) } catch (e: Exception) {}
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (view === activeWebView()) urlInput.setText(url)
                injectSpoof(view)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                injectSpoof(view)
                if (view === activeWebView()) updateNavButtons()
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (view === activeWebView()) {
                    urlInput.setText(url)
                    updateNavButtons()
                }
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (view === activeWebView()) {
                    progressBar.progress = newProgress
                    progressBar.isVisible = newProgress < 100
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                val idx = tabs.indexOfFirst { it.webView === view }
                if (idx >= 0 && !title.isNullOrBlank()) {
                    tabs[idx].title = title
                    rebuildTabBar()
                }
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
        setupDownloads(wv)
        return wv
    }

    private fun injectSpoof(view: WebView?) {
        try {
            view?.evaluateJavascript(SpoofScript.build(profile), null)
        } catch (e: Exception) {
        }
    }

    // ---------------------------------------------------------------- descargas

    private fun downloadStarted() {
        activeDownloads++
        downloadsDone = false
        updateDownloadIcon()
    }

    private fun downloadFinished() {
        activeDownloads = (activeDownloads - 1).coerceAtLeast(0)
        if (activeDownloads == 0) downloadsDone = true
        updateDownloadIcon()
    }

    private fun toastDownloadFailed() {
        Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
    }

    /**
     * Descargas de TODO tipo:
     * - http/https: por DownloadManager (con notificación del sistema).
     * - data: (ej: imágenes generadas): decodificado directo.
     * - blob: (ej: perchance.org y muchas webs modernas): se rescata vía JavaScript.
     */
    private fun setupDownloads(wv: WebView) {
        wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            when {
                url.startsWith("http") ->
                    downloadViaManager(url, userAgent, contentDisposition, mimeType)
                url.startsWith("data:") -> {
                    downloadStarted()
                    Thread {
                        val ok = saveDataUrl(url)
                        runOnUiThread {
                            downloadFinished()
                            if (!ok) toastDownloadFailed()
                        }
                    }.start()
                }
                url.startsWith("blob:") -> {
                    downloadStarted()
                    downloadBlob(wv, url)
                }
                else -> toastDownloadFailed()
            }
        }
    }

    private fun downloadViaManager(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String
    ) {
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
            downloadStarted()
        } catch (e: Exception) {
            toastDownloadFailed()
        }
    }

    /** Rescata un blob: con fetch + FileReader y lo pasa a BlobSaver como data: URL. */
    private fun downloadBlob(wv: WebView, blobUrl: String) {
        val js = """
        (function(){
          try {
            fetch('$blobUrl').then(function(r){ return r.blob(); }).then(function(b){
              var fr = new FileReader();
              fr.onload = function(){ MpFileSaver.onBlob(fr.result); };
              fr.onerror = function(){ MpFileSaver.onBlob(''); };
              fr.readAsDataURL(b);
            }).catch(function(){ MpFileSaver.onBlob(''); });
          } catch (e) { MpFileSaver.onBlob(''); }
        })();
        """.trimIndent()
        wv.evaluateJavascript(js, null)
    }

    /** Decodifica un data: URL y lo guarda en Download. */
    private fun saveDataUrl(dataUrl: String): Boolean {
        return try {
            val comma = dataUrl.indexOf(',')
            if (comma < 0) return false
            val meta = dataUrl.substring(5, comma)
            val parts = meta.split(";")
            val mime = parts.firstOrNull { it.contains("/") } ?: "application/octet-stream"
            val isBase64 = parts.any { it.equals("base64", true) }
            val payload = dataUrl.substring(comma + 1)
            val bytes = if (isBase64) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                payload.toByteArray(Charsets.ISO_8859_1)
            }
            val name = "descarga_" + System.currentTimeMillis() + "." + extFor(mime)
            saveBytesToDownloads(name, mime, bytes)
        } catch (e: Exception) {
            false
        }
    }

    /** Guarda bytes en la carpeta Download pública (sin permisos: MediaStore). */
    private fun saveBytesToDownloads(name: String, mime: String, bytes: ByteArray): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                ) ?: return false
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return false
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                contentResolver.update(uri, done, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS
                )
                dir.mkdirs()
                FileOutputStream(File(dir, name)).use { it.write(bytes) }
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun extFor(mime: String): String = when {
        mime.contains("jpeg") || mime.contains("jpg") -> "jpg"
        mime.contains("png") -> "png"
        mime.contains("gif") -> "gif"
        mime.contains("webp") -> "webp"
        mime.contains("svg") -> "svg"
        mime.contains("bmp") -> "bmp"
        mime.contains("mp4") -> "mp4"
        mime.contains("webm") -> "webm"
        mime.contains("quicktime") -> "mov"
        mime.contains("mp3") || mime.contains("mpeg") -> "mp3"
        mime.contains("ogg") -> "ogg"
        mime.contains("wav") -> "wav"
        mime.contains("aac") -> "aac"
        mime.contains("pdf") -> "pdf"
        mime.contains("zip") -> "zip"
        mime.contains("rar") -> "rar"
        mime.contains("json") -> "json"
        mime.contains("csv") -> "csv"
        mime.contains("excel") || mime.contains("spreadsheet") -> "xlsx"
        mime.contains("word") || mime.contains("document") -> "docx"
        mime.contains("html") -> "html"
        mime.contains("plain") -> "txt"
        else -> "bin"
    }

    /** Abre la app de archivos del sistema ("Mis Archivos" en Samsung, etc.). */
    private fun openFilesApp() {
        val gestores = listOf(
            "com.sec.android.app.myfiles",        // Samsung "Mis archivos"
            "com.google.android.apps.nbu.files",  // Files by Google
            "com.android.fileexplorer",            // Xiaomi
            "com.huawei.hidisk",                   // Huawei
            "com.coloros.filemanager"              // OPPO
        )
        for (pkg in gestores) {
            val intent = packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                startActivity(intent)
                return
            }
        }
        try {
            startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
        } catch (e: Exception) {
        }
    }

    // ---------------------------------------------------------------- varios

    /** Buscador por defecto: Yandex. Si tiene punto y sin espacios, se trata como URL. */
    private fun loadFromBar() {
        val text = urlInput.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        val target = if (text.startsWith("http://") || text.startsWith("https://")) {
            text
        } else if (text.contains(".") && !text.contains(" ")) {
            "https://$text"
        } else {
            "https://yandex.com/search/?text=" + URLEncoder.encode(text, "UTF-8")
        }
        activeWebView()?.loadUrl(target)
        val imm = getSystemService(InputMethodManager::class.java)
        imm.hideSoftInputFromWindow(urlInput.windowToken, 0)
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
        btnMenu.imageTintList = ColorStateList.valueOf(color)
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

    /** Limpieza vía API: cookies, storage, caché, formularios e historial de todas las pestañas. */
    private fun wipeWebViewData() {
        try {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.removeSessionCookies(null)
            cm.flush()
            WebStorage.getInstance().deleteAllData()
            tabs.forEach { t ->
                t.webView.clearCache(true)
                t.webView.clearFormData()
                t.webView.clearHistory()
            }
        } catch (e: Exception) {
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(downloadReceiver) } catch (e: Exception) {}
        bridge?.stop()
        tabs.forEach { try { it.webView.destroy() } catch (e: Exception) {} }
        super.onDestroy()
    }
}
