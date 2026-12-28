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
import android.view.View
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
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.wrs.multiperfil.FloatingNotes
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
 * - Arriba: link (píldora) + tacho rojo (borrar perfil) + menú ⋮ con
 *   atrás, adelante, cerrar pestaña, descargas, recargar e historial.
 *   El ⋮ se pinta verde/azul según el estado de las descargas.
 * - Abajo: pestañas del grupo (tocar para cambiar) + botón "+" (pestaña nueva).
 * - Las pestañas NUNCA se recargan al cambiar: todas viven en el contenedor
 *   y solo se muestra la activa; las demás siguen corriendo (sesiones y
 *   trabajos abiertos se mantienen).
 */
abstract class WebSlotActivity : AppCompatActivity() {

    abstract val slotIndex: Int

    protected lateinit var profile: Profile
    private lateinit var urlInput: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var tabContainer: FrameLayout
    private lateinit var tabBar: LinearLayout
    private lateinit var btnMenu: ImageButton
    private var bridge: LocalProxyBridge? = null
    private var activeDownloads = 0
    private var downloadsDone = false
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    // HOME nueva (pasos previos) + block de notas general
    private lateinit var homeScreen: View
    private lateinit var notes: FloatingNotes
    private var protonDone = false
    private var gmailDone = false
    private var homeDismissed = false
    private var proxyReady = false
    private var pendingStart = false

    // Puente blob: existe SOLO mientras dura una descarga blob.
    // Si el WebView no acepta la interfaz en la página actual, se vuelve
    // persistente (fallback) para que las descargas sigan funcionando.
    private var blobWv: WebView? = null
    private var pendingBlobs = 0
    private var blobBridgePersistent = false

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
                blobBridgeDone()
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

    // NOTA: no se sobrescribe attachBaseContext con el locale del perfil.
    // El idioma de la interfaz sigue al del dispositivo (carpetas values-XX);
    // el idioma del perfil se finge solo dentro de las páginas web
    // (SpoofScript en JS) y en el header Accept-Language (Locale.setDefault
    // en onCreate, antes de crear cualquier WebView).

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
        btnMenu = findViewById(R.id.btnMenu)
        homeScreen = findViewById(R.id.homeScreen)

        // Estado de los pasos: se reinicia con cada perfil nuevo que se abre
        // (solo se conserva si Android recrea esta misma pantalla).
        protonDone = savedInstanceState?.getBoolean(KEY_PROTON) ?: false
        gmailDone = savedInstanceState?.getBoolean(KEY_GMAIL) ?: false
        homeDismissed = savedInstanceState?.getBoolean(KEY_HOME_DONE) ?: false
        setupHome()

        // Menú de 3 puntitos: atrás, adelante, cerrar pestaña, descargas,
        // recargar e historial. El puntito hace de indicador: gris = nada,
        // verde = descargando, azul = lista.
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
            setOnClickListener {
                if (tabs.isEmpty()) startBrowsing(homeUrl()) else newTab(homeUrl())
            }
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

        // Ya NO se abre la URL directo: primero se muestra la HOME con los
        // pasos. La URL por defecto se abre al tocar "Comenzar".
        applyProxy {
            proxyReady = true
            if (homeDismissed || pendingStart) {
                pendingStart = false
                startBrowsing(homeUrl())
            }
        }

        // Block de notas general flotante 🗒️ (misma nota en todos los perfiles)
        notes = FloatingNotes.attach(this)
    }

    override fun onResume() {
        super.onResume()
        if (::notes.isInitialized) notes.onResume()
    }

    override fun onPause() {
        super.onPause()
        if (::notes.isInitialized) notes.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PROTON, protonDone)
        outState.putBoolean(KEY_GMAIL, gmailDone)
        outState.putBoolean(KEY_HOME_DONE, homeDismissed)
    }

    // ---------------------------------------------------------------- HOME

    private fun setupHome() {
        findViewById<android.widget.TextView>(R.id.homeUrl).text = homeUrl()
        homeScreen.isVisible = !homeDismissed

        val botonAbrirProton = findViewById<Button>(R.id.btnAbrirProton)
        val btnAbrirGmail = findViewById<Button>(R.id.btnAbrirGmail)
        val btnComenzar = findViewById<Button>(R.id.btnComenzar)
        paintStep(botonAbrirProton, protonDone)
        paintStep(btnAbrirGmail, gmailDone)
        btnComenzar.background = pill(Color.WHITE, Color.parseColor("#FDE68A"))

        // 1. Abrir la app Proton Mail ya instalada
        botonAbrirProton.setOnClickListener {
            val protonPackage = "ch.protonmail.android"
            val launchIntent = packageManager.getLaunchIntentForPackage(protonPackage)

            if (launchIntent != null) {
                protonDone = true
                paintStep(botonAbrirProton, true)
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launchIntent)
            } else {
                Toast.makeText(this, R.string.proton_not_installed, Toast.LENGTH_SHORT).show()
            }
        }

        // 2. Abrir Gmail para la verificación
        btnAbrirGmail.setOnClickListener {
            val gmailPackage = "com.google.android.gm"
            val launchIntent = packageManager.getLaunchIntentForPackage(gmailPackage)

            if (launchIntent != null) {
                gmailDone = true
                paintStep(btnAbrirGmail, true)
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launchIntent)
            } else {
                Toast.makeText(this, R.string.gmail_not_installed, Toast.LENGTH_SHORT).show()
            }
        }

        // Comenzar: abre la pestaña con la URL por defecto del perfil.
        // Los pasos 1 y 2 son opcionales.
        btnComenzar.setOnClickListener { startBrowsing(homeUrl()) }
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

    private fun pill(fill: Int, stroke: Int) = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = 100 * resources.displayMetrics.density
        setColor(fill)
        setStroke((2 * resources.displayMetrics.density).toInt(), stroke)
    }

    /** Oculta la HOME y abre la primera pestaña (espera al proxy si hace falta). */
    private fun startBrowsing(url: String) {
        homeDismissed = true
        homeScreen.isVisible = false
        if (!proxyReady) {
            pendingStart = true
            pendingUrl = url
            return
        }
        if (tabs.isEmpty()) newTab(pendingUrl ?: url) else activeWebView()?.loadUrl(url)
        pendingUrl = null
    }

    private var pendingUrl: String? = null

    // ---------------------------------------------------------------- pestañas

    companion object {
        private const val KEY_PROTON = "home_proton"
        private const val KEY_GMAIL = "home_gmail"
        private const val KEY_HOME_DONE = "home_done"
    }

    private fun homeUrl(): String =
        profile.startUrl.ifEmpty { "https://www.whatismyip.com" }

    private fun activeWebView(): WebView? = tabs.getOrNull(activeTab)?.webView

    private fun newTab(url: String) {
        val wv = createTabWebView()
        tabs.add(Tab(wv, ""))
        tabContainer.addView(wv)
        switchTab(tabs.size - 1)
        wv.loadUrl(url)
    }

    private fun switchTab(index: Int) {
        if (index < 0 || index >= tabs.size) return
        activeTab = index
        // Sin recargas: todas las pestañas viven en el contenedor y solo
        // se muestra la activa. Las demás siguen corriendo (JS, sesiones,
        // formularios a mitad de cargar: todo se conserva tal cual).
        tabs.forEachIndexed { i, tab ->
            tab.webView.visibility = if (i == index) View.VISIBLE else View.GONE
        }
        urlInput.setText(tabs[index].webView.url ?: "")
        rebuildTabBar()
    }

    /** Cierra la pestaña actual. Si era la última, abre una nueva (el perfil sigue vivo). */
    private fun closeActiveTab() {
        if (activeTab < 0 || activeTab >= tabs.size) return
        tabs[activeTab].webView.apply {
            stopLoading()
            tabContainer.removeView(this)
            destroy()
        }
        tabs.removeAt(activeTab)
        if (tabs.isEmpty()) {
            newTab(homeUrl())
        } else {
            switchTab(minOf(activeTab, tabs.size - 1))
        }
    }

    /**
     * Menú de 3 puntitos: atrás, adelante (según el historial de la pestaña
     * activa), cerrar pestaña, descargas (Mis Archivos), recargar e historial.
     */
    private fun showMenu() {
        val popup = PopupMenu(this, btnMenu)
        val mBack = popup.menu.add(0, 4, 0, getString(R.string.back))
            .setIcon(R.drawable.ic_back)
        val mFwd = popup.menu.add(0, 5, 1, getString(R.string.forward))
            .setIcon(R.drawable.ic_forward)
        popup.menu.add(0, 1, 2, getString(R.string.close_tab))
            .setIcon(R.drawable.ic_close)
        popup.menu.add(0, 2, 3, getString(R.string.open_downloads))
            .setIcon(R.drawable.ic_download)
        popup.menu.add(0, 3, 4, getString(R.string.reload))
            .setIcon(R.drawable.ic_refresh)
        popup.menu.add(0, 6, 5, getString(R.string.history))

        // Sin historial para atrás/adelante: opciones atenuadas.
        val wv = activeWebView()
        mBack.isEnabled = wv?.canGoBack() == true
        mFwd.isEnabled = wv?.canGoForward() == true

        // Truco interno de Android para que el menú muestre los íconos.
        try {
            val field = PopupMenu::class.java.getDeclaredField("mPopup")
            field.isAccessible = true
            val helper = field.get(popup)
            val cls = Class.forName("com.android.internal.view.menu.MenuPopupHelper")
            cls.getDeclaredMethod(
                "setOptionalIconsVisible",
                Boolean::class.javaPrimitiveType
            ).invoke(helper, true)
        } catch (e: Exception) {
        }

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                4 -> { activeWebView()?.goBack(); true }
                5 -> { activeWebView()?.goForward(); true }
                1 -> { closeActiveTab(); true }
                2 -> { openFilesApp(); true }
                3 -> { activeWebView()?.reload(); true }
                6 -> { showHistory(); true }
                else -> false
            }
        }
        popup.show()
    }

    /**
     * Historial del perfil: páginas visitadas por la pestaña activa, en orden.
     * Tocar una entrada vuelve a ella; el WebView conserva el estado de la página.
     */
    private fun showHistory() {
        val wv = activeWebView()
        val list = wv?.copyBackForwardList()
        val entries = ArrayList<Pair<Int, String>>()   // índice interno -> etiqueta
        if (list != null) {
            for (i in 0 until list.size) {
                val item = list.getItemAtIndex(i)
                val title = item.title?.takeIf { it.isNotBlank() } ?: item.url
                entries.add(i to (title + "\n" + item.url))
            }
        }
        if (wv == null || list == null || entries.isEmpty()) {
            Toast.makeText(this, R.string.history_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val current = list.currentIndex
        val labels = entries.map { it.second }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.history))
            .setItems(labels) { _, which ->
                wv.goBackOrForward(entries[which].first - current)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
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
            // Tope de ancho: los títulos largos se cortan con "..." (ej: "Yutu...")
            btn.maxWidth = (160 * density).toInt()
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
        // OJO: MpFileSaver ya NO se agrega acá. Un objeto puente Java visible
        // en todas las páginas es una señal de automatización clarísima:
        // ahora se agrega SOLO mientras dura una descarga blob (ver downloadBlob).

        // Huella inyectada ANTES de que corra cualquier script de la página
        // (y también en cada iframe). Si el WebView no lo soporta, queda el
        // fallback de onPageStarted/onPageFinished.
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(
                    wv, SpoofScript.build(profile), setOf("*")
                )
            }
        } catch (e: Exception) {
        }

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
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (view === activeWebView()) {
                    urlInput.setText(url)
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

    /**
     * Rescata un blob: con fetch + FileReader y lo pasa a BlobSaver como data: URL.
     * El puente MpFileSaver se agrega recién AHORA y se quita al terminar:
     * mientras se navega, ninguna página ve un objeto Java sospechoso.
     */
    private fun downloadBlob(wv: WebView, blobUrl: String) {
        blobWv = wv
        pendingBlobs++
        if (!blobBridgePersistent) wv.addJavascriptInterface(BlobSaver(), "MpFileSaver")
        // ¿El puente quedó visible en la página actual?
        wv.evaluateJavascript(
            "(function(){try{return typeof MpFileSaver!=='undefined';}catch(e){return false;}})()"
        ) { visible ->
            if (visible == "true") {
                wv.evaluateJavascript(blobJs(blobUrl), null)
            } else {
                // Este WebView no inyecta la interfaz en la página actual:
                // dejarla persistente (vale desde la próxima página) y avisar.
                blobBridgePersistent = true
                blobBridgeDone()
                downloadFinished()
                toastDownloadFailed()
            }
        }
    }

    private fun blobJs(blobUrl: String): String = """
        (function(){
          try {
            fetch('$blobUrl').then(function(r){ return r.blob(); }).then(function(b){
              var fr = new FileReader();
              fr.onload = function(){ try { MpFileSaver.onBlob(fr.result); } catch (e) {} };
              fr.onerror = function(){ try { MpFileSaver.onBlob(''); } catch (e) {} };
              fr.readAsDataURL(b);
            }).catch(function(){ try { MpFileSaver.onBlob(''); } catch (e) {} });
          } catch (e) { try { MpFileSaver.onBlob(''); } catch (e) {} }
        })();
    """.trimIndent()

    /** Saca el puente MpFileSaver cuando no quedan descargas blob pendientes. */
    private fun blobBridgeDone() {
        pendingBlobs = (pendingBlobs - 1).coerceAtLeast(0)
        if (pendingBlobs == 0 && !blobBridgePersistent) {
            try { blobWv?.removeJavascriptInterface("MpFileSaver") } catch (e: Exception) {}
            blobWv = null
        }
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
        if (tabs.isEmpty()) startBrowsing(target) else activeWebView()?.loadUrl(target)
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
