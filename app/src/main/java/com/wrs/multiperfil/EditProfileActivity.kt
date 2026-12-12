package com.wrs.multiperfil

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText

class EditProfileActivity : AppCompatActivity() {

    private var profileId: String? = null
    private lateinit var fingerprint: Fingerprint

    private lateinit var editName: TextInputEditText
    private lateinit var editUrl: TextInputEditText
    private lateinit var spinnerProxy: Spinner
    private lateinit var layoutProxy: View
    private lateinit var editHost: TextInputEditText
    private lateinit var editPort: TextInputEditText
    private lateinit var editUser: TextInputEditText
    private lateinit var editPass: TextInputEditText
    private lateinit var switchWebRtc: MaterialSwitch
    private lateinit var txtFp: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProfileStore.init(this)
        setContentView(R.layout.activity_edit_profile)

        editName = findViewById(R.id.editName)
        editUrl = findViewById(R.id.editUrl)
        spinnerProxy = findViewById(R.id.spinnerProxy)
        layoutProxy = findViewById(R.id.layoutProxy)
        editHost = findViewById(R.id.editHost)
        editPort = findViewById(R.id.editPort)
        editUser = findViewById(R.id.editUser)
        editPass = findViewById(R.id.editPass)
        switchWebRtc = findViewById(R.id.switchWebRtc)
        txtFp = findViewById(R.id.txtFp)

        val existing = intent.getStringExtra(SlotState.EXTRA_PROFILE_ID)
            ?.let { id -> ProfileStore.load().firstOrNull { it.id == id } }
        profileId = existing?.id
        fingerprint = existing?.fingerprint ?: FingerprintGenerator.generate()

        spinnerProxy.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            listOf("Ninguno", "HTTP", "SOCKS5")
        )
        existing?.proxy?.let { p ->
            spinnerProxy.setSelection(if (p.type.equals("socks5", true)) 2 else 1)
            editHost.setText(p.host)
            editPort.setText(p.port.toString())
            editUser.setText(p.user)
            editPass.setText(p.pass)
        }
        spinnerProxy.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                layoutProxy.isVisible = pos != 0
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        editName.setText(existing?.name ?: "")
        editUrl.setText(existing?.startUrl ?: "https://www.google.com")
        switchWebRtc.isChecked = fingerprint.blockWebRtc

        findViewById<Button>(R.id.btnRegen).setOnClickListener {
            fingerprint = FingerprintGenerator.generate(switchWebRtc.isChecked)
            updateSummary()
        }
        findViewById<Button>(R.id.btnSave).setOnClickListener { save() }
        updateSummary()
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
        val name = editName.text?.toString()?.trim().orEmpty()
        if (name.isEmpty()) {
            editName.error = getString(R.string.err_name)
            return
        }
        val pos = spinnerProxy.selectedItemPosition
        var proxy: ProxyConfig? = null
        if (pos != 0) {
            val host = editHost.text?.toString()?.trim().orEmpty()
            val port = editPort.text?.toString()?.trim()?.toIntOrNull()
            if (host.isEmpty() || port == null || port !in 1..65535) {
                Toast.makeText(this, R.string.err_proxy, Toast.LENGTH_SHORT).show()
                return
            }
            proxy = ProxyConfig(
                type = if (pos == 2) "socks5" else "http",
                host = host,
                port = port,
                user = editUser.text?.toString().orEmpty(),
                pass = editPass.text?.toString().orEmpty()
            )
        }
        fingerprint = fingerprint.copy(blockWebRtc = switchWebRtc.isChecked)

        val startUrl = editUrl.text?.toString()?.trim().orEmpty()
            .ifEmpty { "https://www.google.com" }

        val profiles = ProfileStore.load()
        val existing = profiles.firstOrNull { it.id == profileId }
        if (existing == null) {
            profiles.add(Profile(name = name, startUrl = startUrl, proxy = proxy, fingerprint = fingerprint))
        } else {
            existing.name = name
            existing.startUrl = startUrl
            existing.proxy = proxy
            existing.fingerprint = fingerprint
        }
        ProfileStore.save(profiles)
        finish()
    }
}
