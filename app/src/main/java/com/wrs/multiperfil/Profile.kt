package com.wrs.multiperfil

import android.app.ActivityManager
import android.content.Context
import android.webkit.WebSettings
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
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
    val blockWebRtc: Boolean,
    // Datos del celular elegido y del estado/provincia (perfiles nuevos).
    val deviceBrand: String? = null,
    val deviceModel: String? = null,
    val state: String? = null,
    // País elegido al crear el perfil (perfiles viejos: null).
    val country: String? = null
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
            val arr = JsonParser.parseString(file.readText()).asJsonArray
            arr.mapNotNull { repairProfile(it as? JsonObject) }.toMutableList()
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
            if (host == null || port <= 0) null else ProxyConfig(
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

    /** Si la huella está incompleta o dañada, se genera una nueva coherente. */
    private fun repairFingerprint(fo: JsonObject?): Fingerprint {
        val fp = fo?.let {
            try { gson.fromJson(it, Fingerprint::class.java) } catch (e: Exception) { null }
        }
        val ok = fp != null &&
            !fp.userAgent.isNullOrBlank() &&
            !fp.timezone.isNullOrBlank() &&
            !fp.locale.isNullOrBlank() &&
            !fp.languages.isNullOrEmpty() &&
            fp.screenW > 0 && fp.screenH > 0 && fp.dpr > 0.0 &&
            fp.hardwareConcurrency > 0 && fp.deviceMemory > 0
        if (fp != null && ok) return fp
        return regenerateFingerprint()
    }

    /** Huella nueva con los valores reales del dispositivo actual. */
    private fun regenerateFingerprint(): Fingerprint {
        val ctx = appContext
        if (ctx != null) {
            val dm = ctx.resources.displayMetrics
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val mi = ActivityManager.MemoryInfo()
            var ram = 3L * 1024 * 1024 * 1024
            if (am != null) {
                am.getMemoryInfo(mi)
                if (mi.totalMem > 0) ram = mi.totalMem
            }
            val realUa = try {
                WebSettings.getDefaultUserAgent(ctx)
            } catch (e: Exception) {
                ""
            }
            return FingerprintGenerator.generate(
                blockWebRtc = true,
                realUserAgent = realUa,
                screenW = (dm.widthPixels / dm.density).toInt(),
                screenH = (dm.heightPixels / dm.density).toInt(),
                dpr = dm.density.toDouble(),
                realCores = Runtime.getRuntime().availableProcessors(),
                realRamBytes = ram
            )
        }
        return FingerprintGenerator.fallback()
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
