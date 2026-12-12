package com.wrs.multiperfil

import kotlin.random.Random

/**
 * Genera huellas móviles coherentes (UA + pantalla + GPU + zona horaria + idioma).
 * El idioma, los idiomas aceptados y la zona horaria se eligen SIEMPRE juntos
 * desde una misma "persona" (país), así nunca queda una huella del estilo
 * "America/Bogota + idioma ruso" que delata ante Cloudflare o Turnstile.
 */
object FingerprintGenerator {

    private val userAgents = listOf(
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/127.0.6533.120 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 13; Pixel 6a) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.6613.84 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 13; SM-A536B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.6422.165 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 14; 2201123G) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/127.0.6533.120 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 13; moto g(60)) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.6367.82 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 14; CPH2451) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.6613.84 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 12; Infinix X6817) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.6312.40 Mobile Safari/537.36"
    )

    private val screens = listOf(
        Triple(360, 800, 2.0), Triple(393, 873, 2.75), Triple(412, 915, 2.625),
        Triple(360, 780, 3.0), Triple(392, 851, 3.5), Triple(414, 896, 3.0),
        Triple(384, 854, 2.0), Triple(393, 851, 2.0)
    )

    /** País coherente: locale + idiomas + zona horaria siempre coinciden. */
    private data class Persona(
        val locale: String,
        val langs: List<String>,
        val tz: String
    )

    private val personas = listOf(
        Persona("es-AR", listOf("es-AR", "es", "en"), "America/Argentina/Buenos_Aires"),
        Persona("es-MX", listOf("es-MX", "es", "en"), "America/Mexico_City"),
        Persona("es-CO", listOf("es-CO", "es", "en"), "America/Bogota"),
        Persona("es-PE", listOf("es-PE", "es", "en"), "America/Lima"),
        Persona("es-CL", listOf("es-CL", "es", "en"), "America/Santiago"),
        Persona("es-ES", listOf("es-ES", "es", "en"), "Europe/Madrid"),
        Persona("pt-BR", listOf("pt-BR", "pt", "en"), "America/Sao_Paulo"),
        Persona("en-US", listOf("en-US", "en"), "America/New_York"),
        Persona("en-GB", listOf("en-GB", "en"), "Europe/London"),
        Persona("fr-FR", listOf("fr-FR", "fr", "en"), "Europe/Paris"),
        Persona("de-DE", listOf("de-DE", "de", "en"), "Europe/Berlin"),
        Persona("it-IT", listOf("it-IT", "it", "en"), "Europe/Rome"),
        Persona("ru-RU", listOf("ru-RU", "ru", "en"), "Europe/Moscow")
    )

    private val gpus = listOf(
        "Qualcomm" to "Adreno (TM) 740",
        "Qualcomm" to "Adreno (TM) 730",
        "ARM" to "Mali-G710-Immortalis MC11",
        "ARM" to "Mali-G78 MC10",
        "Qualcomm" to "Adreno (TM) 660",
        "ARM" to "Mali-G68 MC4"
    )

    fun generate(blockWebRtc: Boolean = true): Fingerprint {
        val rnd = Random(System.nanoTime())
        val scr = screens.random(rnd)
        val persona = personas.random(rnd)
        val gpu = gpus.random(rnd)
        return Fingerprint(
            userAgent = userAgents.random(rnd),
            platform = "Linux armv8l",
            locale = persona.locale,
            languages = persona.langs,
            screenW = scr.first,
            screenH = scr.second,
            dpr = scr.third,
            timezone = persona.tz,
            webglVendor = gpu.first,
            webglRenderer = gpu.second,
            hardwareConcurrency = listOf(6, 8).random(rnd),
            deviceMemory = listOf(4, 6, 8).random(rnd),
            maxTouchPoints = 5,
            canvasSeed = rnd.nextInt(1, 999999),
            blockWebRtc = blockWebRtc
        )
    }
}
