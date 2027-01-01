package com.wrs.multiperfil

import android.app.ActivityManager
import android.content.Context
import android.os.Bundle
import android.webkit.WebSettings
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible

class EditProfileActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_ID = "profileId"
    }

    private var existing: Profile? = null
    private var countries: List<FingerprintGenerator.Pais> = emptyList()

    private lateinit var nameEt: EditText
    private lateinit var notesEt: EditText
    private lateinit var urlEt: EditText
    private lateinit var proxyType: Spinner
    private lateinit var proxyBox: LinearLayout
    private lateinit var hostEt: EditText
    private lateinit var portEt: EditText
    private lateinit var userEt: EditText
    private lateinit var passEt: EditText
    private lateinit var countrySp: Spinner
    private lateinit var stateSp: Spinner
    private lateinit var deviceTv: TextView
    private lateinit var webrtc: Switch

    /** Huella en edición: se rearma si cambia el país/estado o se regenera. */
    private var fingerprint: Fingerprint? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProfileStore.init(this)
        setContentView(R.layout.activity_edit_profile)

        nameEt = findViewById(R.id.name)
        notesEt = findViewById(R.id.notes)
        urlEt = findViewById(R.id.startUrl)
        proxyType = findViewById(R.id.proxyType)
        proxyBox = findViewById(R.id.proxyFields)
        hostEt = findViewById(R.id.proxyHost)
        portEt = findViewById(R.id.proxyPort)
        userEt = findViewById(R.id.proxyUser)
        passEt = findViewById(R.id.proxyPass)
        countrySp = findViewById(R.id.country)
        stateSp = findViewById(R.id.state)
        deviceTv = findViewById(R.id.deviceInfo)
        webrtc = findViewById(R.id.blockWebRtc)

        countries = FingerprintGenerator.countries()
        countrySp.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_item,
            countries.map { "${it.bandera} ${it.nombre}" }
        ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }

        proxyType.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_item,
            listOf("Sin proxy", "HTTP", "SOCKS5")
        ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }

        proxyType.onItemSelectedListener = SimpleSelect { pos ->
            proxyBox.isVisible = pos > 0
        }
        countrySp.onItemSelectedListener = SimpleSelect { pos ->
            fillStates(countries.getOrNull(pos)?.nombre)
        }

        val id = intent.getStringExtra(EXTRA_ID)
        val p = ProfileStore.findById(id)
        if (!id.isNullOrBlank() && p == null) {
            finish()
            return
        }
        existing = p
        if (p != null) {
            title = "Editar perfil"
            nameEt.setText(p.name)
            notesEt.setText(p.notes)
            urlEt.setText(p.startUrl)
            val fp = p.fingerprint
            fingerprint = fp
            webrtc.isChecked = fp.blockWebRtc
            val country = fp.country?.let { c -> countries.indexOfFirst { it.nombre == c } }
                ?: -1
            if (country >= 0) {
                countrySp.setSelection(country)
                fillStates(countries[country].nombre)
                val st = stateSp.adapter?.let { a ->
                    (0 until a.count).firstOrNull { a.getItem(it) == fp.state }
                } ?: -1
                if (st >= 0) stateSp.setSelection(st)
            }
            showDevice(fp)
        } else {
            title = "Nuevo perfil"
            urlEt.setText("https://www.whatismyip.com")
            countrySp.setSelection(0)
            fillStates(countries.firstOrNull()?.nombre)
            regenerate()
        }

        findViewById<Button>(R.id.regenerate).setOnClickListener { regenerate() }
        findViewById<Button>(R.id.save).setOnClickListener { save() }
        findViewById<Button>(R.id.cancel).setOnClickListener { finish() }
    }

    private fun fillStates(country: String?) {
        val states = FingerprintGenerator.statesOf(country)
        stateSp.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_item, states
        ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        if (states.isNotEmpty()) stateSp.setSelection(0)
    }

    private fun selectedCountry(): String? =
        countries.getOrNull(countrySp.selectedItemPosition)?.nombre

    private fun selectedState(): String? = stateSp.selectedItem?.toString()

    private fun showDevice(fp: Fingerprint) {
        deviceTv.text = listOfNotNull(fp.deviceBrand, fp.deviceModel)
            .joinToString(" ") + " · " + (fp.state ?: "") + " · " + fp.timezone
    }

    private fun regenerate() {
        val country = selectedCountry() ?: return
        val state = selectedState()
        fingerprint = buildFingerprint(country, state, existing?.fingerprint)
        fingerprint?.let { showDevice(it) }
    }

    /**
     * Genera una huella del país/estado pedidos. Como el generador sortea el
     * estado, se reintenta hasta acertar el elegido (los estados son pocos,
     * así que corta enseguida) y así la zona horaria, el idioma y el estado
     * quedan SIEMPRE del mismo lugar.
     */
    private fun buildFingerprint(country: String, state: String?, base: Fingerprint?): Fingerprint {
        // El estado se pide DIRECTO al generador. Antes se sorteaba hasta 200
        // veces y si no salía se cambiaba solo la etiqueta: quedaba un perfil
        // con el estado de un país y la zona horaria de otro.
        val fp = generate(country, state)
        return fp.copy(
            blockWebRtc = webrtc.isChecked,
            canvasSeed = base?.canvasSeed?.takeIf { it != 0 } ?: fp.canvasSeed
        )
    }

    private fun generate(country: String, state: String? = null): Fingerprint {
        val dm = resources.displayMetrics
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        var ram = 3L * 1024 * 1024 * 1024
        if (am != null) {
            am.getMemoryInfo(mi)
            if (mi.totalMem > 0) ram = mi.totalMem
        }
        val ua = try {
            WebSettings.getDefaultUserAgent(this)
        } catch (e: Exception) {
            ""
        }
        val density = dm.density.takeIf { it > 0f } ?: 1f
        return FingerprintGenerator.generate(
            blockWebRtc = webrtc.isChecked,
            realUserAgent = ua,
            screenW = (dm.widthPixels / density).toInt().coerceAtLeast(1),
            screenH = (dm.heightPixels / density).toInt().coerceAtLeast(1),
            dpr = density.toDouble(),
            realCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            realRamBytes = ram,
            country = country,
            state = state
        )
    }

    private fun save() {
        // Nombre OPCIONAL: si se deja vacío se usa "País - Estado" de la
        // huella generada, como en las primeras versiones.
        val typedName = nameEt.text.toString().trim()
        val country = selectedCountry()
        if (country == null) return

        val url = normalizeUrl(urlEt.text.toString().trim())
        if (url.isEmpty()) {
            urlEt.error = "Poné una URL"
            return
        }

        val type = when (proxyType.selectedItemPosition) {
            1 -> "http"
            2 -> "socks5"
            else -> null
        }
        var proxy: ProxyConfig? = null
        if (type != null) {
            val host = hostEt.text.toString().trim()
            val port = portEt.text.toString().trim().toIntOrNull() ?: 0
            if (host.isEmpty()) {
                hostEt.error = "Falta el host"
                return
            }
            if (port !in 1..65535) {
                portEt.error = "Puerto inválido"
                return
            }
            proxy = ProxyConfig(
                type = type,
                host = host,
                port = port,
                user = userEt.text.toString().trim(),
                pass = passEt.text.toString()
            )
        }

        val state = selectedState()
        val old = existing
        val oldFp = old?.fingerprint
        // Si no cambió el lugar se conserva la huella: el perfil mantiene su
        // identidad entre sesiones. Solo se regenera si cambió país/estado.
        val fp = if (oldFp != null && oldFp.country == country && oldFp.state == state) {
            oldFp.copy(blockWebRtc = webrtc.isChecked)
        } else {
            buildFingerprint(country, state, oldFp)
        }

        val name = typedName.ifBlank { FingerprintGenerator.nameFor(fp) }

        val profile = if (old != null) {
            old.copy(
                name = name,
                notes = notesEt.text.toString().trim(),
                startUrl = url,
                proxy = proxy,
                fingerprint = fp
            )
        } else {
            Profile(
                name = name,
                notes = notesEt.text.toString().trim(),
                startUrl = url,
                proxy = proxy,
                fingerprint = fp
            )
        }
        ProfileStore.upsert(profile)
        setResult(RESULT_OK)
        finish()
    }

    private fun normalizeUrl(raw: String): String {
        if (raw.isEmpty()) return ""
        val lower = raw.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://") ||
            lower.startsWith("about:") || lower.startsWith("file:")
        ) {
            return raw
        }
        return "https://$raw"
    }

    /** Listener de spinner sin el boilerplate de los 3 métodos. */
    private class SimpleSelect(val onPick: (Int) -> Unit) :
        android.widget.AdapterView.OnItemSelectedListener {
        override fun onItemSelected(
            parent: android.widget.AdapterView<*>?,
            view: android.view.View?,
            position: Int,
            id: Long
        ) = onPick(position)

        override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
    }
}
