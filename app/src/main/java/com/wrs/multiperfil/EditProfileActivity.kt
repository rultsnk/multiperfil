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

class EditProfileActivity : AppCompatActivity() {

    private var profileId: String? = null
    private lateinit var fingerprint: Fingerprint
    private var suggestedName = ""

    private lateinit var editName: TextInputEditText
    private lateinit var editUrl: TextInputEditText
    private lateinit var switchWebRtc: MaterialSwitch
    private lateinit var txtFp: TextView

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
    }

    /** Huella nueva con los valores REALES del dispositivo (UA, pantalla, núcleos, RAM). */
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
            realRamBytes = mi.totalMem
        )
    }

    private fun updateSummary() {
        val fp = fingerprint
        txtFp.text = "UA: ${fp.userAgent}\n" +
            "Pantalla: ${fp.screenW}x${fp.screenH} @${fp.dpr}x\n" +
            "Zona horaria: ${fp.timezone}\n" +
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
