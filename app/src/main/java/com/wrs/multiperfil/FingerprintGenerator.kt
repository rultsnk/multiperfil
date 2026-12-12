package com.wrs.multiperfil

import kotlin.random.Random

/** Genera huellas móviles coherentes (UA + pantalla + GPU + zona horaria + idioma). */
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

    private val timezones = listOf(
        "America/Argentina/Buenos_Aires", "America/Sao_Paulo", "America/Mexico_City",
        "America/Bogota", "America/Lima", "America/Santiago",
        "America/New_York", "Europe/Madrid", "Europe/London", "UTC"
    )

    private val locales = listOf("es-AR", "es-MX", "es-ES", "pt-BR", "en-US", "en-GB")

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
        val locale = locales.random(rnd)
        val gpu = gpus.random(rnd)
        val langs = mutableListOf(locale)
        if (locale.startsWith("es")) langs.add("en-US") else langs.add("es-419")
        return Fingerprint(
            userAgent = userAgents.random(rnd),
            platform = "Linux armv8l",
            locale = locale,
            languages = langs.distinct(),
            screenW = scr.first,
            screenH = scr.second,
            dpr = scr.third,
            timezone = timezones.random(rnd),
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
