package com.wrs.multiperfil

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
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
    private lateinit var notes: FloatingNotes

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

        // Botón "+": primero se elige el país y con él se genera el perfil.
        // Antes aparece SIEMPRE el cartel recordatorio (borrar caché de Proton).
        findViewById<FloatingActionButton>(R.id.fab).setOnClickListener { showCacheReminder() }

        // Botón rojo "Gracias 🎁": apoya a los creadores, abre el navegador externo.
        findViewById<View>(R.id.btnThanks).setOnClickListener { openThanksLink() }

        // Block de notas general flotante 🗒️ (el mismo en toda la app)
        notes = FloatingNotes.attach(this)
    }

    override fun onPause() {
        super.onPause()
        notes.onPause()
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
        notes.onResume()
    }

    /**
     * Cartel recordatorio del botón "+": aparece SIEMPRE (sin "no volver a
     * mostrar"), dibujado con Canvas (ColorfulCardLayout). Tiene el botón
     * "ir a configuración⚙️" (ajustes de Proton para borrar el caché) y "✅"
     * abajo para cerrarlo; al cerrarlo se muestra la lista de países.
     */
    private fun showCacheReminder() {
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val card = ColorfulCardLayout(this).apply {
            setPadding(dp(22), dp(24), dp(22), dp(14))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val tvMsg = TextView(this).apply {
            text = getString(R.string.cache_reminder_msg)
            setTextColor(Color.WHITE)
            textSize = 17f
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.2f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setShadowLayer(4f, 0f, 2f, Color.parseColor("#66000000"))
        }
        val botonBorrarCache = Button(this).apply {
            text = getString(R.string.go_to_settings)
            setTextColor(Color.parseColor("#6D28D9"))
            isAllCaps = false
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(Color.WHITE)
            }
            stateListAnimator = null
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50)
            ).apply { topMargin = dp(20) }
        }
        val btnOk = Button(this).apply {
            text = "\u2705"   // ✅
            textSize = 24f
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.parseColor("#33FFFFFF"))
                setStroke(dp(2), Color.WHITE)
            }
            stateListAnimator = null
            contentDescription = getString(R.string.close)
            layoutParams = LinearLayout.LayoutParams(dp(60), dp(60)).apply {
                topMargin = dp(16)
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        card.addView(tvMsg)
        card.addView(botonBorrarCache)
        card.addView(btnOk)

        val dialog = AlertDialog.Builder(this).create().apply {
            setView(card)
            setCancelable(false)
        }

        botonBorrarCache.setOnClickListener {
            val protonPackageName = "ch.protonmail.android"

            // Si Proton no está instalado: aviso y no se abre nada.
            if (!isPackageInstalled(protonPackageName)) {
                Toast.makeText(this, R.string.app_not_installed, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            try {
                // Abre la configuración específica de Proton Mail
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", protonPackageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            } catch (e: Exception) {
                // Si no se pudo abrir, abre la lista general de aplicaciones
                Toast.makeText(this, R.string.app_not_installed, Toast.LENGTH_SHORT).show()
                try {
                    val fallbackIntent = Intent(Settings.ACTION_APPLICATION_SETTINGS)
                    startActivity(fallbackIntent)
                } catch (e2: Exception) {
                }
            }
        }
        btnOk.setOnClickListener {
            dialog.dismiss()
            showCountryPicker()
        }
        dialog.show()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val maxW = (resources.displayMetrics.widthPixels * 0.88f).toInt()
        dialog.window?.setLayout(maxW, WindowManager.LayoutParams.WRAP_CONTENT)
    }

    private fun isPackageInstalled(pkg: String): Boolean = try {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            packageManager.getPackageInfo(pkg, android.content.pm.PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(pkg, 0)
        }
        true
    } catch (e: Exception) {
        false
    }

    /**
     * Selector de país al crear un perfil: borde violeta (borde violeta, interior gris), con buscador y la lista
     * COMPLETA de países de la base de datos del generador. La primera
     * opción es "Aleatorio" (comportamiento anterior).
     */
    private fun showCountryPicker() {
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val all = FingerprintGenerator.countries()
        val randomLabel = "\uD83C\uDFB2  " + getString(R.string.random_country)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.welcome_bg)
            setPadding(dp(18), dp(18), dp(18), dp(12))
        }
        val tvTitle = TextView(this).apply {
            text = getString(R.string.choose_country)
            setTextColor(Color.WHITE)
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val search = EditText(this).apply {
            hint = getString(R.string.search_country)
            setHintTextColor(Color.parseColor("#9E9E9E"))
            setTextColor(Color.WHITE)
            textSize = 15f
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        // Filas visibles: randomRow = "Aleatorio"; el resto son países.
        val randomRow = FingerprintGenerator.Pais("", "", "")
        val rows = mutableListOf<FingerprintGenerator.Pais>()
        val listAdapter = object : ArrayAdapter<FingerprintGenerator.Pais>(
            this, android.R.layout.simple_list_item_1, rows
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                val item = getItem(position)
                v.text = if (item == null || item === randomRow) randomLabel else item.bandera + "  " + item.nombre
                v.setTextColor(Color.WHITE)
                v.textSize = 16f
                return v
            }
        }
        fun applyFilter(q: String) {
            val query = java.text.Normalizer.normalize(q.trim(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "").lowercase()
            rows.clear()
            if (query.isEmpty()) rows.add(randomRow)
            rows.addAll(all.filter {
                java.text.Normalizer.normalize(it.nombre, java.text.Normalizer.Form.NFD)
                    .replace(Regex("\\p{M}+"), "").lowercase().contains(query)
            })
            listAdapter.notifyDataSetChanged()
        }
        applyFilter("")

        val list = ListView(this).apply {
            adapter = listAdapter
            divider = ColorDrawable(Color.parseColor("#555555"))
            dividerHeight = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.5f).toInt()
            ).apply { topMargin = dp(6) }
        }
        val btnCancel = Button(this).apply {
            text = getString(android.R.string.cancel)
            setTextColor(Color.WHITE)
            isAllCaps = false
            textSize = 15f
            setBackgroundColor(Color.TRANSPARENT)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply { topMargin = dp(6) }
        }
        root.addView(tvTitle)
        root.addView(search)
        root.addView(list)
        root.addView(btnCancel)

        val dialog = AlertDialog.Builder(this).create().apply { setView(root) }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { applyFilter(s?.toString().orEmpty()) }
        })
        list.setOnItemClickListener { _, _, position, _ ->
            val chosen = rows.getOrNull(position)?.takeIf { it !== randomRow }
            dialog.dismiss()
            openEditor(null, chosen?.nombre)
        }
        btnCancel.setOnClickListener { dialog.dismiss() }
        dialog.show()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val maxW = (resources.displayMetrics.widthPixels * 0.86f).toInt()
        dialog.window?.setLayout(maxW, WindowManager.LayoutParams.WRAP_CONTENT)
    }

    private fun refresh() {
        val profiles = ProfileStore.load()
        adapter.update(profiles)
        findViewById<TextView>(R.id.empty).isVisible = profiles.isEmpty()
    }

    private fun openEditor(profileId: String?, country: String? = null) {
        val intent = Intent(this, EditProfileActivity::class.java)
        if (profileId != null) intent.putExtra(SlotState.EXTRA_PROFILE_ID, profileId)
        if (country != null) intent.putExtra(EditProfileActivity.EXTRA_COUNTRY, country)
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
