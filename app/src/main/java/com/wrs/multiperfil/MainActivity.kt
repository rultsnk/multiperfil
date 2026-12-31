package com.wrs.multiperfil

import com.wrs.multiperfil.web.Slot0Activity
   import com.wrs.multiperfil.web.Slot1Activity
   import com.wrs.multiperfil.web.Slot2Activity
   import com.wrs.multiperfil.web.Slot3Activity
   import com.wrs.multiperfil.web.Slot4Activity
   import com.wrs.multiperfil.web.Slot5Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.wrs.multiperfil.web.WebSlotActivity

class MainActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var empty: View
    private val adapter = ProfileAdapter()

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

        findViewById<View>(R.id.fab).setOnClickListener {
            startActivity(Intent(this, EditProfileActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        val list = ProfileStore.load()
        adapter.submit(list)
        empty.isVisible = list.isEmpty()
        recycler.isVisible = list.isNotEmpty()
    }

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

    private fun chooseSlot(p: Profile) {
        val items = (0 until SlotState.NUM_SLOTS).map { i ->
            val occupant = ProfileStore.findById(SlotState.readSlotProfile(this, i))
            val head = "Slot ${i + 1}"
            if (occupant == null) "$head — libre" else "$head — ${occupant.name}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Abrir «${p.name}» en…")
            .setItems(items) { _, which -> openSlot(which, p) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun openSlot(slot: Int, p: Profile) {
        val current = SlotState.readSlotProfile(this, slot)
        if (!current.isNullOrBlank() && current != p.id) {
            val other = ProfileStore.findById(current)
            AlertDialog.Builder(this)
                .setTitle("Slot ${slot + 1} ocupado")
                .setMessage(
                    "Ahí está «${other?.name ?: current}». Se van a borrar sus " +
                        "cookies y su sesión para abrir «${p.name}»."
                )
                .setPositiveButton("Continuar") { _, _ -> launch(slot, p) }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        } else {
            launch(slot, p)
        }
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

    private fun duplicate(p: Profile) {
        ProfileStore.upsert(
            p.copy(
                id = java.util.UUID.randomUUID().toString(),
                name = "${p.name} (copia)",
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
            holder.itemView.setOnClickListener { chooseSlot(p) }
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
