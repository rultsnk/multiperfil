package com.wrs.multiperfil

import android.content.Context
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import java.io.File
import java.util.UUID

/** Huella digital simulada del perfil. Persistente: no cambia entre sesiones. */
data class Fingerprint(
    val userAgent: String,
    val platform: String,
    val locale: String,
    val languages: List<String>,
    val screenW: Int,
    val screenH: Int,
    val dpr: Double,
    val timezone: String,
    val webglVendor: String,
    val webglRenderer: String,
    val hardwareConcurrency: Int,
    val deviceMemory: Int,
    val maxTouchPoints: Int,
    val canvasSeed: Int,
    val blockWebRtc: Boolean
)

/** Proxy del perfil: "http" o "socks5", con autenticación opcional. */
data class ProxyConfig(
    val type: String,
    val host: String,
    val port: Int,
    val user: String = "",
    val pass: String = ""
)

data class Profile(
    val id: String = UUID.randomUUID().toString(),
    var name: String,
    var notes: String = "",
    var startUrl: String = "https://www.whatismyip.com",
    var proxy: ProxyConfig? = null,
    var fingerprint: Fingerprint,
    val createdAt: Long = System.currentTimeMillis()
)

object ProfileStore {
    private lateinit var file: File
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

    fun init(context: Context) {
        if (!this::file.isInitialized) {
            file = File(context.filesDir, "profiles.json")
        }
    }

    @Synchronized
    fun load(): MutableList<Profile> {
        if (!this::file.isInitialized || !file.exists()) return mutableListOf()
        return try {
            val list = gson.fromJson(file.readText(), Array<Profile>::class.java)
            list?.toMutableList() ?: mutableListOf()
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    @Synchronized
    fun save(profiles: List<Profile>) {
        if (this::file.isInitialized) {
            file.writeText(gson.toJson(profiles))
        }
    }
}

/**
 * Estado de los 6 "slots" (procesos de navegación).
 * El archivo slot_i.profile registra qué perfil usó el slot por última vez,
 * para poder borrar sus datos si el slot se reutiliza con otro perfil.
 */
object SlotState {
    const val NUM_SLOTS = 6
    const val EXTRA_PROFILE_ID = "profileId"

    private fun slotFile(context: Context, i: Int): File =
        File(context.filesDir, "slot_$i.profile")

    fun readSlotProfile(context: Context, i: Int): String? =
        slotFile(context, i).takeIf { it.exists() }?.readText()?.trim()

    fun writeSlotProfile(context: Context, i: Int, profileId: String) {
        slotFile(context, i).writeText(profileId)
    }
}
