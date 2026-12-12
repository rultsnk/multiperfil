package com.wrs.multiperfil

import kotlin.random.Random

/**
 * Genera huellas móviles coherentes. El idioma, los idiomas aceptados y la
 * zona horaria se eligen SIEMPRE juntos desde una misma "persona" (país).
 * El UA, la pantalla, la GPU y los núcleos se toman REALES del dispositivo:
 * fingirlos era la principal señal de bot (contradecían a innerWidth y a
 * las capacidades reales del motor WebView).
 */
object FingerprintGenerator {

    /** País coherente: locale + idiomas + zona horaria + nombre para el perfil. */
    private data class Persona(
        val locale: String,
        val langs: List<String>,
        val tz: String,
        val country: String,
        val states: List<String>
    )

    private val personas = listOf(
        Persona("es-AR", listOf("es-AR", "es", "en"), "America/Argentina/Buenos_Aires",
            "Argentina", listOf("Buenos Aires", "Córdoba", "Santa Fe", "Mendoza")),
        Persona("es-MX", listOf("es-MX", "es", "en"), "America/Mexico_City",
            "México", listOf("CDMX", "Jalisco", "Nuevo León", "Puebla")),
        Persona("es-CO", listOf("es-CO", "es", "en"), "America/Bogota",
            "Colombia", listOf("Bogotá D.C.", "Antioquia", "Valle del Cauca", "Atlántico")),
        Persona("es-PE", listOf("es-PE", "es", "en"), "America/Lima",
            "Perú", listOf("Lima", "Arequipa", "La Libertad", "Cusco")),
        Persona("es-CL", listOf("es-CL", "es", "en"), "America/Santiago",
            "Chile", listOf("Santiago", "Valparaíso", "Biobío", "Antofagasta")),
        Persona("es-ES", listOf("es-ES", "es", "en"), "Europe/Madrid",
            "España", listOf("Madrid", "Cataluña", "Andalucía", "Valencia")),
        Persona("pt-BR", listOf("pt-BR", "pt", "en"), "America/Sao_Paulo",
            "Brasil", listOf("São Paulo", "Río de Janeiro", "Minas Gerais", "Bahía")),
        Persona("en-US", listOf("en-US", "en"), "America/New_York",
            "Estados Unidos", listOf("Nueva York", "Florida", "Massachusetts", "Virginia")),
        Persona("en-GB", listOf("en-GB", "en"), "Europe/London",
            "Reino Unido", listOf("Inglaterra", "Escocia", "Gales", "Irlanda del Norte")),
        Persona("fr-FR", listOf("fr-FR", "fr", "en"), "Europe/Paris",
            "Francia", listOf("Isla de Francia", "Provenza", "Normandía", "Occitania")),
        Persona("de-DE", listOf("de-DE", "de", "en"), "Europe/Berlin",
            "Alemania", listOf("Baviera", "Berlín", "Hesse", "Sajonia")),
        Persona("it-IT", listOf("it-IT", "it", "en"), "Europe/Rome",
            "Italia", listOf("Lacio", "Lombardía", "Toscana", "Sicilia")),
        Persona("ru-RU", listOf("ru-RU", "ru", "en"), "Europe/Moscow",
            "Rusia", listOf("Moscú", "San Petersburgo", "Tatarstán", "Novosibirsk"))
    )

    /**
     * @param realUserAgent UA real del WebView del dispositivo.
     * @param screenW/screenH pantalla real en px CSS (px / densidad).
     * @param dpr densidad real de pantalla.
     * @param realCores núcleos reales del dispositivo.
     * @param realRamBytes RAM total real del dispositivo.
     */
    fun generate(
        blockWebRtc: Boolean,
        realUserAgent: String,
        screenW: Int,
        screenH: Int,
        dpr: Double,
        realCores: Int,
        realRamBytes: Long
    ): Fingerprint {
        val rnd = Random(System.nanoTime())
        val persona = personas.random(rnd)
        // deviceMemory: Chrome solo reporta cubos potencias de 2
        // (0.25/0.5/1/2/4/8). Reportar "6 GB" es imposible en Chrome real
        // y delata el parche: se reporta el cubo real del dispositivo.
        val gb = realRamBytes / (1024.0 * 1024 * 1024)
        val deviceMemory = when {
            gb >= 8 -> 8
            gb >= 4 -> 4
            gb >= 2 -> 2
            else -> 1
        }
        return Fingerprint(
            userAgent = realUserAgent,
            platform = "",   // ya no se finge: el valor real es el correcto
            locale = persona.locale,
            languages = persona.langs,
            screenW = screenW,
            screenH = screenH,
            dpr = dpr,
            timezone = persona.tz,
            webglVendor = "GPU real del dispositivo",
            webglRenderer = "GPU real del dispositivo",
            hardwareConcurrency = realCores,
            deviceMemory = deviceMemory,
            maxTouchPoints = 5,
            canvasSeed = rnd.nextInt(1, 999999),
            blockWebRtc = blockWebRtc
        )
    }

    /** Nombre sugerido del perfil: País - Estado/Provincia acorde a la huella. */
    fun nameFor(fp: Fingerprint): String {
        val p = personas.firstOrNull { it.locale == fp.locale } ?: personas.first()
        val state = p.states.random(Random(System.nanoTime()))
        return p.country + " - " + state
    }
}
