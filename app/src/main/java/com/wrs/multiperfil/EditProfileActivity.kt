package com.wrs.multiperfil

import android.app.ActivityManager
import android.content.Context
import android.os.Bundle
import android.webkit.WebSettings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import java.util.TimeZone

class EditProfileActivity : AppCompatActivity() {

    companion object {
        /** País elegido en el selector del botón "+" (null = aleatorio). */
        const val EXTRA_COUNTRY = "country"
    }

    /** País fijo del perfil: "Regenerar huella" se mantiene dentro de él. */
    private var country: String? = null

    private var profileId: String? = null
    private lateinit var fingerprint: Fingerprint
    private var suggestedName = ""

    private lateinit var editName: TextInputEditText
    private lateinit var editUrl: TextInputEditText
    private lateinit var switchWebRtc: MaterialSwitch
    private lateinit var txtFp: TextView
    private lateinit var notes: FloatingNotes

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProfileStore.init(this)
        setContentView(R.layout.activity_edit_profile)

        editName = findViewById(R.id.editName)
        editUrl = findViewById(R.id.editUrl)
        switchWebRtc = findViewById(R.id.switchWebRtc)
        txtFp = findViewById(R.id.txtFp)

        val existing = intent.getStringExtra(SlotState.EXTRA_PROFILE_ID)
            ?.let { id -> ProfileStore.load().firstOrNull { it.id == id } }
        profileId = existing?.id
        country = if (existing != null) {
            // Perfil ya creado: al regenerar se respeta su país.
            existing.fingerprint.country ?: FingerprintGenerator.countryOf(existing.fingerprint)
        } else {
            intent.getStringExtra(EXTRA_COUNTRY)
        }
        fingerprint = existing?.fingerprint ?: newFingerprint()

        // Nombre sugerido: País - Estado/Provincia acorde a la huella generada.
        // Si el usuario no quiere poner nombre, se usa la sugerencia tal cual.
        suggestedName = if (existing == null) FingerprintGenerator.nameFor(fingerprint) else ""
        editName.setText(existing?.name ?: suggestedName)
        editUrl.setText(existing?.startUrl ?: "https://www.whatismyip.com")
        switchWebRtc.isChecked = fingerprint.blockWebRtc

        findViewById<Button>(R.id.btnRegen).setOnClickListener {
            fingerprint = newFingerprint()
            // Si el usuario no puso nombre propio, seguir la nueva sugerencia.
            val typed = editName.text?.toString()?.trim().orEmpty()
            if (typed.isEmpty() || typed == suggestedName) {
                suggestedName = FingerprintGenerator.nameFor(fingerprint)
                editName.setText(suggestedName)
            }
            updateSummary()
        }
        findViewById<Button>(R.id.btnSave).setOnClickListener { save() }
        updateSummary()

        // Block de notas general flotante 🗒️
        notes = FloatingNotes.attach(this)
    }

    override fun onResume() {
        super.onResume()
        notes.onResume()
    }

    override fun onPause() {
        super.onPause()
        notes.onPause()
    }

    /** Huella nueva: celular real de la base de datos + valores REALES del dispositivo. */
    private fun newFingerprint(): Fingerprint {
        val dm = resources.displayMetrics
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return FingerprintGenerator.generate(
            blockWebRtc = switchWebRtc.isChecked,
            realUserAgent = WebSettings.getDefaultUserAgent(this),
            screenW = (dm.widthPixels / dm.density).toInt(),
            screenH = (dm.heightPixels / dm.density).toInt(),
            dpr = dm.density.toDouble(),
            realCores = Runtime.getRuntime().availableProcessors(),
            realRamBytes = mi.totalMem,
            country = country
        )
    }

    /** UTC (con horario de verano si corresponde) de la zona horaria del perfil. */
    private fun utcLabel(timezone: String): String {
        val offMin = TimeZone.getTimeZone(timezone)
            .getOffset(System.currentTimeMillis()) / 60000
        val ao = Math.abs(offMin)
        val hh = (ao / 60).toString().padStart(2, '0')
        val mm = (ao % 60).toString().padStart(2, '0')
        return "UTC" + (if (offMin >= 0) "+" else "-") + hh + ":" + mm
    }

    private fun updateSummary() {
        val fp = fingerprint
        val device = listOfNotNull(fp.deviceBrand, fp.deviceModel)
            .joinToString(" ").ifEmpty { "Celular del dispositivo real" }
        val state = fp.state?.let { "Estado/Provincia: $it\n" } ?: ""
        txtFp.text = "País: ${FingerprintGenerator.countryOf(fp)}\n" +
            "Equipo: $device\n" +
            "UA: ${fp.userAgent}\n" +
            "Pantalla: ${fp.screenW}x${fp.screenH} @${fp.dpr}x\n" +
            "Zona horaria: ${fp.timezone} (${utcLabel(fp.timezone)})\n" +
            state +
            "Idioma: ${fp.locale}\n" +
            "GPU: ${fp.webglVendor} ${fp.webglRenderer}\n" +
            "Núcleos: ${fp.hardwareConcurrency} · RAM: ${fp.deviceMemory} GB"
    }

    private fun save() {
        // El nombre ya no es obligatorio: si quedó vacío se usa la sugerencia
        // (País - Estado/Provincia de la huella generada).
        val name = editName.text?.toString()?.trim().orEmpty()
            .ifEmpty { suggestedName.ifEmpty { FingerprintGenerator.nameFor(fingerprint) } }
        fingerprint = fingerprint.copy(blockWebRtc = switchWebRtc.isChecked)

        val startUrl = editUrl.text?.toString()?.trim().orEmpty()
            .ifEmpty { "https://www.whatismyip.com" }

        val profiles = ProfileStore.load()
        val existing = profiles.firstOrNull { it.id == profileId }
        if (existing == null) {
            profiles.add(Profile(name = name, startUrl = startUrl, fingerprint = fingerprint))
        } else {
            existing.name = name
            existing.startUrl = startUrl
            existing.fingerprint = fingerprint
        }
        ProfileStore.save(profiles)
        finish()
    }
}
