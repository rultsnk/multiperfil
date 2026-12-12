package com.wrs.multiperfil

import android.content.Intent
import android.os.Bundle
import android.view.View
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
    }

    override fun onResume() {
        super.onResume()
        refresh()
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
