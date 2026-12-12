package com.wrs.multiperfil

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.wrs.multiperfil.web.WebSlot0Activity
import com.wrs.multiperfil.web.WebSlot1Activity
import com.wrs.multiperfil.web.WebSlot2Activity
import com.wrs.multiperfil.web.WebSlot3Activity
import com.wrs.multiperfil.web.WebSlot4Activity
import com.wrs.multiperfil.web.WebSlot5Activity

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: ProfileAdapter
    private val openSlots = mutableMapOf<Int, String>()   // slot -> profileId
    private var pendingSlot = -1

    private val launcher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (pendingSlot >= 0) openSlots.remove(pendingSlot)
        pendingSlot = -1
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProfileStore.init(this)
        setContentView(R.layout.activity_main)

        val recycler = findViewById<RecyclerView>(R.id.recycler)
        adapter = ProfileAdapter(
            ProfileStore.load(),
            onClick = { openProfile(it) },
            onLongClick = { p, anchor -> showMenu(p, anchor) }
        )
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        findViewById<FloatingActionButton>(R.id.fab).setOnClickListener { openEditor(null) }

        // Botón rojo "Gracias 🎁": apoya a los creadores, abre el navegador externo.
        findViewById<View>(R.id.btnThanks).setOnClickListener { openThanksLink() }

        showWelcomeIfNeeded()
    }

    /**
     * Abre el enlace de apoyo en el navegador EXTERNO del dispositivo
     * (nunca dentro de un WebView de la app).
     */
    private fun openThanksLink() {
        try {
            val intent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://asiafilm.org/4/2c04224e78503d7950f73edaf25e1867")
            )
            startActivity(intent)
        } catch (e: android.content.ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_browser, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    /**
     * Cartel de bienvenida: solo la PRIMERA vez que se usa la app
     * (si se borran los datos de la app, vuelve a aparecer).
     * Bordes violetas, interior gris y botón "Entendido" verde abajo.
     */
    private fun showWelcomeIfNeeded() {
        val prefs = getSharedPreferences("mp_prefs", MODE_PRIVATE)
        if (prefs.getBoolean("welcomed", false)) return

        val density = resources.displayMetrics.density
        val pad = (18 * density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.welcome_bg)
            setPadding(pad, pad, pad, (12 * density).toInt())
        }
        // OJO: la variable se llama tvMsg (no "text") para no taparle el
        // nombre a la propiedad text dentro del apply.
        val tvMsg = TextView(this).apply {
            text = getString(R.string.welcome_msg)
            setTextColor(Color.WHITE)
            textSize = 15f
            setLineSpacing(0f, 1.15f)
        }
        val btnOk = Button(this).apply {
            text = getString(R.string.welcome_ok)
            setTextColor(Color.WHITE)
            isAllCaps = false
            textSize = 16f
            setBackgroundResource(R.drawable.btn_ok_bg)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (48 * density).toInt()
            ).apply { topMargin = (16 * density).toInt() }
        }
        root.addView(tvMsg)
        root.addView(btnOk)

        val dialog = AlertDialog.Builder(this).create().apply {
            setView(root)
            setCancelable(false)
        }
        btnOk.setOnClickListener {
            prefs.edit().putBoolean("welcomed", true).apply()
            dialog.dismiss()
        }
        dialog.show()
        // Ancho adaptado a la pantalla, sin tocar los bordes.
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val maxW = (resources.displayMetrics.widthPixels * 0.86f).toInt()
        dialog.window?.setLayout(maxW, WindowManager.LayoutParams.WRAP_CONTENT)
    }

    private fun refresh() {
        val profiles = ProfileStore.load()
        adapter.update(profiles)
        findViewById<TextView>(R.id.empty).isVisible = profiles.isEmpty()
    }

    private fun openEditor(profileId: String?) {
        val intent = Intent(this, EditProfileActivity::class.java)
        if (profileId != null) intent.putExtra(SlotState.EXTRA_PROFILE_ID, profileId)
        startActivity(intent)
    }

    private fun showMenu(profile: Profile, anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, getString(R.string.edit))
        popup.menu.add(0, 2, 0, getString(R.string.delete))
        popup.setOnMenuItemClickListener { mi ->
            when (mi.itemId) {
                1 -> openEditor(profile.id)
                2 -> confirmDelete(profile)
            }
            true
        }
        popup.show()
    }

    private fun confirmDelete(profile: Profile) {
        AlertDialog.Builder(this)
            .setTitle(profile.name)
            .setMessage(getString(R.string.delete_confirm))
            .setPositiveButton(R.string.delete) { _, _ ->
                val profiles = ProfileStore.load()
                profiles.removeAll { it.id == profile.id }
                ProfileStore.save(profiles)
                refresh()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun slotActivityClass(slot: Int): Class<*> = when (slot) {
        0 -> WebSlot0Activity::class.java
        1 -> WebSlot1Activity::class.java
        2 -> WebSlot2Activity::class.java
        3 -> WebSlot3Activity::class.java
        4 -> WebSlot4Activity::class.java
        else -> WebSlot5Activity::class.java
    }

    private fun openProfile(profile: Profile) {
        if (openSlots.values.contains(profile.id)) {
            Toast.makeText(this, R.string.already_open, Toast.LENGTH_SHORT).show()
            return
        }
        val slot = (0 until SlotState.NUM_SLOTS).firstOrNull { it !in openSlots.keys }
            ?: run {
                Toast.makeText(this, R.string.no_free_slots, Toast.LENGTH_LONG).show()
                return
            }
        SlotState.writeSlotProfile(this, slot, profile.id)
        openSlots[slot] = profile.id
        pendingSlot = slot
        val intent = Intent(this, slotActivityClass(slot))
            .putExtra(SlotState.EXTRA_PROFILE_ID, profile.id)
        launcher.launch(intent)
    }
}
