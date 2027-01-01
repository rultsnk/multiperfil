package com.wrs.multiperfil

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.wrs.multiperfil.web.Slot0Activity
import com.wrs.multiperfil.web.Slot1Activity
import com.wrs.multiperfil.web.Slot2Activity
import com.wrs.multiperfil.web.Slot3Activity
import com.wrs.multiperfil.web.Slot4Activity
import com.wrs.multiperfil.web.Slot5Activity
import com.wrs.multiperfil.web.WebSlotActivity

class MainActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var empty: View
    private val adapter = ProfileAdapter()
    private var notes: FloatingNotes? = null

    /** Banderas por país, para el subtítulo de cada fila. */
    private val flags: Map<String, String> by lazy {
        FingerprintGenerator.countries().associate { it.nombre to it.bandera }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProfileStore.init(this)
        setContentView(R.layout.activity_main)

        recycler = findViewById(R.id.recycler)
        empty = findViewById(R.id.empty)
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        // Botón "+": primero aparece el CARTEL RECORDATORIO (borrar caché de
        // Proton antes de crear un perfil), como en la versión anterior.
        findViewById<View>(R.id.fab).setOnClickListener { showCacheReminder() }

        // Botón 🌐 (abajo a la izquierda): acceso directo a la app de VPN.
        findViewById<View>(R.id.fabVpn).setOnClickListener { openVpnApp() }

        // Block de notas general flotante (el mismo en toda la app).
        notes = FloatingNotes.attach(this)
    }

    override fun onResume() {
        super.onResume()
        notes?.onResume()
        reload()
    }

    override fun onPause() {
        super.onPause()
        notes?.onPause()
    }

    private fun reload() {
        val list = ProfileStore.load()
        adapter.submit(list)
        empty.isVisible = list.isEmpty()
        recycler.isVisible = list.isNotEmpty()
    }

    // ------------------------------------------------------------------ cartel recordatorio

    /**
     * Cartel recordatorio del botón "+": aparece SIEMPRE, dibujado con
     * Canvas (ColorfulCardLayout). Tiene el botón "ir a configuración⚙️"
     * (ajustes de Proton Mail para borrar el caché) y "✅" abajo para
     * cerrarlo y seguir a la creación del perfil.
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
                Toast.makeText(this, R.string.app_not_installed, Toast.LENGTH_SHORT).show()
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_SETTINGS))
                } catch (e2: Exception) {
                }
            }
        }
        btnOk.setOnClickListener {
            dialog.dismiss()
            startActivity(Intent(this, EditProfileActivity::class.java))
        }
        dialog.show()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val maxW = (resources.displayMetrics.widthPixels * 0.88f).toInt()
        dialog.window?.setLayout(maxW, WindowManager.LayoutParams.WRAP_CONTENT)
    }

    /** Abre la app externa de VPN ya instalada. */
    private fun openVpnApp() {
        val pkg = "com.freeandroidvpn.openvpn"
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i != null) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } else {
            Toast.makeText(this, R.string.app_not_installed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun isPackageInstalled(pkg: String): Boolean = try {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            packageManager.getPackageInfo(
                pkg, android.content.pm.PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(pkg, 0)
        }
        true
    } catch (e: Exception) {
        false
    }

    // ------------------------------------------------------------------ perfiles

    private fun subtitleFor(p: Profile): String {
        val fp = p.fingerprint
        val country = fp.country?.let { flags[it]?.let { f -> "$f $it" } ?: it }
            ?: FingerprintGenerator.countryOf(fp)
        val parts = mutableListOf<String>()
        if (country.isNotBlank()) parts.add(country)
        fp.state?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        val device = listOfNotNull(fp.deviceBrand, fp.deviceModel)
            .filter { it.isNotBlank() }.joinToString(" ")
        if (device.isNotBlank()) parts.add(device)
        return parts.joinToString(" · ")
    }

    /**
     * Abre el perfil SIN elegir espacio (como en las primeras versiones):
     * reusa su propio espacio si ya está en uno (conserva sus cookies y su
     * sesión) y si no entra en el primero libre. Solo si los 6 espacios
     * están ocupados pregunta cuál reemplazar.
     */
    private fun openProfile(p: Profile) {
        for (i in 0 until SlotState.NUM_SLOTS) {
            if (SlotState.readSlotProfile(this, i) == p.id) {
                launch(i, p)
                return
            }
        }
        val free = (0 until SlotState.NUM_SLOTS).firstOrNull { i ->
            ProfileStore.findById(SlotState.readSlotProfile(this, i)) == null
        }
        if (free != null) {
            launch(free, p)
            return
        }
        val items = (0 until SlotState.NUM_SLOTS).map { i ->
            ProfileStore.findById(SlotState.readSlotProfile(this, i))?.name
                ?: "Espacio ${i + 1}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Los 6 espacios están en uso")
            .setMessage("¿Cuál reemplazas con «${p.name}»? Se borran sus cookies y su sesión.")
            .setItems(items) { _, which -> launch(which, p) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private val slotClasses = arrayOf(
        Slot0Activity::class.java, Slot1Activity::class.java, Slot2Activity::class.java,
        Slot3Activity::class.java, Slot4Activity::class.java, Slot5Activity::class.java
    )

    private fun launch(slot: Int, p: Profile) {
        startActivity(
            Intent(this, slotClasses[slot])
                .putExtra(SlotState.EXTRA_PROFILE_ID, p.id)
        )
    }

    private fun showOptions(p: Profile) {
        val items = arrayOf("Editar", "Duplicar", "Borrar")
        AlertDialog.Builder(this)
            .setTitle(p.name)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> startActivity(
                        Intent(this, EditProfileActivity::class.java)
                            .putExtra(EditProfileActivity.EXTRA_ID, p.id)
                    )
                    1 -> duplicate(p)
                    2 -> confirmDelete(p)
                }
            }
            .show()
    }

    /** Duplica el perfil con una huella NUEVA del mismo país (otro "celular"). */
    private fun duplicate(p: Profile) {
        ProfileStore.upsert(
            p.copy(
                id = java.util.UUID.randomUUID().toString(),
                name = "${p.name} (copia)",
                fingerprint = FingerprintGenerator.reseed(p.fingerprint),
                createdAt = System.currentTimeMillis()
            )
        )
        reload()
    }

    private fun confirmDelete(p: Profile) {
        AlertDialog.Builder(this)
            .setTitle("Borrar perfil")
            .setMessage("¿Borrar «${p.name}»? No se puede deshacer.")
            .setPositiveButton("Borrar") { _, _ ->
                ProfileStore.delete(p.id)
                reload()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private inner class ProfileAdapter : RecyclerView.Adapter<ProfileAdapter.VH>() {
        private val items = mutableListOf<Profile>()

        fun submit(list: List<Profile>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_profile, parent, false))

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val p = items[position]
            holder.name.text = p.name
            holder.subtitle.text = subtitleFor(p)
            holder.notes.isVisible = p.notes.isNotBlank()
            holder.notes.text = p.notes
            holder.proxyBadge.isVisible = p.proxy != null
            holder.itemView.setOnClickListener { openProfile(p) }
            holder.itemView.setOnLongClickListener { showOptions(p); true }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val name: TextView = v.findViewById(R.id.name)
            val subtitle: TextView = v.findViewById(R.id.subtitle)
            val notes: TextView = v.findViewById(R.id.notes)
            val proxyBadge: TextView = v.findViewById(R.id.proxyBadge)
        }
    }
}
