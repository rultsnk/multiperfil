package com.wrs.multiperfil

import android.app.ActivityManager
import android.content.Context
import android.webkit.WebSettings
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.util.TimeZone
import java.util.UUID

/** Huella digital simulada del perfil. Persistente: no cambia entre sesiones. */
data class Fingerprint(
    val userAgent: String = "",
    val platform: String = "",
    val locale: String = "en-US",
    val languages: List<String> = listOf("en-US", "en"),
    val screenW: Int = 393,
    val screenH: Int = 851,
    val dpr: Double = 2.75,
    val timezone: String = "America/Argentina/Buenos_Aires",
    val webglVendor: String = "GPU real del dispositivo",
    val webglRenderer: String = "GPU real del dispositivo",
    val hardwareConcurrency: Int = 8,
    val deviceMemory: Int = 4,
    val maxTouchPoints: Int = 5,
    val canvasSeed: Int = 123456,
    val blockWebRtc: Boolean = true,
    // Datos del celular elegido y del estado/provincia (perfiles nuevos).
    val deviceBrand: String? = null,
    val deviceModel: String? = null,
    val state: String? = null,
    // País elegido al crear el perfil (perfiles viejos: null).
    val country: String? = null,
    // Ubicación simulada (geolocalización coherente con el país).
    val geoLat: Double = 0.0,
    val geoLon: Double = 0.0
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

/** ¿La zona horaria existe de verdad en la base de Android? */
private fun validTimezone(tz: String?): Boolean {
    if (tz.isNullOrBlank()) return false
    return try {
        TimeZone.getAvailableIDs().any { it.equals(tz, ignoreCase = false) }
    } catch (e: Exception) {
        false
    }
}

/** ¿La huella tiene todo lo mínimo como para no romper la app? */
private fun Fingerprint.isSane(): Boolean =
    userAgent.contains("Mozilla/5.0") &&
        userAgent.contains("Mobile") &&
        !userAgent.contains("wv") &&
        locale.isNotBlank() &&
        languages.isNotEmpty() && languages.first() == locale &&
        screenW in 200..2000 && screenH in 200..4000 &&
        dpr >= 1.0 && dpr <= 5.0 &&
        validTimezone(timezone) &&
        webglVendor.isNotBlank() && webglRenderer.isNotBlank() &&
        hardwareConcurrency in 1..64 &&
        deviceMemory in 1..32 &&
        maxTouchPoints in 1..10 &&
        canvasSeed > 0 &&
        geoLat in -90.0..90.0 && geoLon in -180.0..180.0 &&
        !(geoLat == 0.0 && geoLon == 0.0)

object ProfileStore {
    private lateinit var file: File
    @Volatile private var appContext: Context? = null
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

    fun init(context: Context) {
        if (!this::file.isInitialized) {
            file = File(context.filesDir, "profiles.json")
        }
        if (appContext == null) {
            appContext = context.applicationContext
        }
    }

    /**
     * Carga tolerante: los perfiles guardados por versiones viejas pueden
     * tener campos nulos o incompletos (esa mezcla era la que hacía cerrar
     * la app al abrir un perfil). Todo perfil dañado se repara acá, ANTES
     * de que lo toque cualquier otra pantalla.
     */
    @Synchronized
    fun load(): MutableList<Profile> {
        if (!this::file.isInitialized || !file.exists()) return mutableListOf()
        return try {
            val text = file.readText()
            if (text.isBlank()) return mutableListOf()
            val arr = JsonParser.parseString(text).asJsonArray
            arr.mapNotNull { repairProfile(it as? JsonObject) }.toMutableList()
        } catch (e: Exception) {
            try { file.renameTo(File(file.parentFile, file.name + ".corrupt")) } catch (e2: Exception) {}
            mutableListOf()
        }
    }

    /** Escritura atómica: si falla a mitad, el archivo bueno queda intacto. */
    @Synchronized
    fun save(profiles: List<Profile>) {
        if (!this::file.isInitialized) return
        try {
            val json = gson.toJson(profiles)
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json)
            if (!tmp.renameTo(file)) {
                file.writeText(json)
                tmp.delete()
            }
        } catch (e: Exception) {
        }
    }

    @Synchronized
    fun findById(id: String?): Profile? {
        if (id.isNullOrBlank()) return null
        return load().firstOrNull { it.id == id }
    }

    /** Inserta o reemplaza por id, sin duplicar. */
    @Synchronized
    fun upsert(profile: Profile) {
        val list = load()
        val i = list.indexOfFirst { it.id == profile.id }
        if (i >= 0) list[i] = profile else list.add(profile)
        save(list)
    }

    @Synchronized
    fun delete(id: String) {
        val list = load()
        if (list.removeAll { it.id == id }) save(list)
    }

    // ------------------------------------------------------------------ reparación

    private fun JsonObject.str(key: String): String? = try {
        get(key)?.takeIf { !it.isJsonNull }?.asString
    } catch (e: Exception) {
        null
    }

    private fun repairProfile(o: JsonObject?): Profile? {
        if (o == null) return null
        val id = o.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val name = o.str("name")?.takeIf { it.isNotBlank() } ?: "Perfil"
        val notes = o.str("notes") ?: ""
        val startUrl = o.str("startUrl")?.takeIf { it.isNotBlank() }
            ?: "https://www.whatismyip.com"
        val proxy = (o.get("proxy") as? JsonObject)?.let { po ->
            val host = po.str("host")?.takeIf { it.isNotBlank() }
            val port = try {
                po.get("port")?.takeIf { !it.isJsonNull }?.asInt ?: 0
            } catch (e: Exception) {
                0
            }
            if (host == null || port <= 0 || port > 65535) null else ProxyConfig(
                type = po.str("type")?.takeIf { it.isNotBlank() } ?: "http",
                host = host,
                port = port,
                user = po.str("user") ?: "",
                pass = po.str("pass") ?: ""
            )
        }
        val fp = repairFingerprint(o.get("fingerprint") as? JsonObject)
        val createdAt = try {
            o.get("createdAt")?.takeIf { !it.isJsonNull }?.asLong ?: System.currentTimeMillis()
        } catch (e: Exception) {
            System.currentTimeMillis()
        }
        return Profile(id, name, notes, startUrl, proxy, fp, createdAt)
    }

    /**
     * Si la huella está incompleta o dañada, se genera una nueva coherente.
     * Lo que sí sirve de la huella vieja (país, estado, celular, semilla de
     * canvas y preferencia de WebRTC) se conserva.
     */
    private fun repairFingerprint(fo: JsonObject?): Fingerprint {
        val fp = fo?.let {
            try {
                gson.fromJson(it, Fingerprint::class.java)
            } catch (e: Exception) {
                null
            }
        }
        if (fp != null && fp.isSane()) {
            // Perfiles con la etiqueta de un estado pero la zona horaria de
            // otro (bug del sorteo de 200 intentos): se alinean al cargar.
            val tz = FingerprintGenerator.timezoneOf(fp.country, fp.state)
            return if (tz != null && tz != fp.timezone) fp.copy(timezone = tz) else fp
        }
        val fresh = regenerateFingerprint(fp?.country)
        if (fp == null) return fresh
        return fresh.copy(
            state = fp.state?.takeIf { it.isNotBlank() } ?: fresh.state,
            deviceBrand = fp.deviceBrand?.takeIf { it.isNotBlank() } ?: fresh.deviceBrand,
            deviceModel = fp.deviceModel?.takeIf { it.isNotBlank() } ?: fresh.deviceModel,
            blockWebRtc = fp.blockWebRtc,
            canvasSeed = fp.canvasSeed.takeIf { it != 0 } ?: fresh.canvasSeed,
            geoLat = fp.geoLat.takeIf { it != 0.0 } ?: fresh.geoLat,
            geoLon = fp.geoLon.takeIf { it != 0.0 } ?: fresh.geoLon
        )
    }

    /** Huella nueva con los valores reales del dispositivo actual. */
    private fun regenerateFingerprint(country: String? = null): Fingerprint {
        val ctx = appContext ?: return FingerprintGenerator.fallback()
        return try {
            val dm = ctx.resources.displayMetrics
            val density = dm.density.takeIf { it > 0f } ?: 1f
            val ram = Runtime.getRuntime().maxMemory().coerceAtLeast(1L)
            FingerprintGenerator.generate(
                blockWebRtc = true,
                realUserAgent = WebSettings.getDefaultUserAgent(ctx),
                screenW = (dm.widthPixels / density).toInt().coerceAtLeast(1),
                screenH = (dm.heightPixels / density).toInt().coerceAtLeast(1),
                dpr = density.toDouble(),
                realCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
                realRamBytes = ram,
                country = country
            )
        } catch (e: Exception) {
            FingerprintGenerator.fallback()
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
        try {
            slotFile(context, i).writeText(profileId)
        } catch (e: Exception) {
        }
    }

    fun clearSlotProfile(context: Context, i: Int) {
        try {
            slotFile(context, i).delete()
        } catch (e: Exception) {
        }
    }
}
