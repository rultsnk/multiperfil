
package com.wrs.multiperfil

import java.text.Normalizer
import kotlin.random.Random

/**
 * Genera huellas móviles coherentes. El idioma, los idiomas aceptados, la
 * zona horaria y el estado/provincia se eligen SIEMPRE juntos desde una
 * misma "persona" (país). Todos los países son AMERICANOS (Norte, Centro,
 * Caribe y Sur), cada uno con estados/provincias y su UTC correspondiente.
 *
 * El dispositivo generado es SIEMPRE un CELULAR, tomado de una base de
 * datos con más de 100 modelos reales (nunca tablets): el UA se construye
 * con el modelo elegido y con la versión de Chrome REAL del WebView del
 * dispositivo, para que la versión del motor siga siendo coherente.
 */
object FingerprintGenerator {

    /**
     * Estado/provincia del perfil con su zona horaria (IANA) correspondiente.
     * [locale]/[langs] opcionales: para regiones con idioma propio dentro del
     * país (ej. Quebec usa francés aunque Canadá sea mayormente inglés).
     */
    data class Estado(
        val nombre: String,
        val tz: String,
        val locale: String? = null,
        val langs: List<String>? = null
    )

    /** País disponible para elegir al crear un perfil (para el selector). */
    data class Pais(val nombre: String, val iso: String, val bandera: String)

    /** País coherente: locale + idiomas + estados/provincias con su UTC. */
    private data class Persona(
        val country: String,
        val locale: String,
        val langs: List<String>,
        val states: List<Estado>
    )

    private val personas = listOf(
        // ─────────────────── América del Norte ───────────────────
        Persona("Canadá", "en-CA", listOf("en-CA", "en", "fr"), listOf(
            Estado("Ontario", "America/Toronto"),
            Estado("Quebec", "America/Toronto", "fr-CA", listOf("fr-CA", "fr", "en")),
            Estado("Columbia Británica", "America/Vancouver"),
            Estado("Alberta", "America/Edmonton"),
            Estado("Manitoba", "America/Winnipeg"),
            Estado("Nueva Escocia", "America/Halifax"),
            Estado("Saskatchewan", "America/Regina"),
            Estado("Terranova y Labrador", "America/St_Johns")
        )),
        Persona("Estados Unidos", "en-US", listOf("en-US", "en"), listOf(
            Estado("Nueva York", "America/New_York"),
            Estado("California", "America/Los_Angeles"),
            Estado("Texas", "America/Chicago"),
            Estado("Florida", "America/New_York"),
            Estado("Illinois", "America/Chicago"),
            Estado("Arizona", "America/Phoenix"),
            Estado("Colorado", "America/Denver"),
            Estado("Washington", "America/Los_Angeles"),
            Estado("Georgia", "America/New_York"),
            Estado("Massachusetts", "America/New_York")
        )),
        Persona("México", "es-MX", listOf("es-MX", "es", "en"), listOf(
            Estado("CDMX", "America/Mexico_City"),
            Estado("Jalisco", "America/Mexico_City"),
            Estado("Nuevo León", "America/Monterrey"),
            Estado("Puebla", "America/Mexico_City"),
            Estado("Yucatán", "America/Merida"),
            Estado("Baja California", "America/Tijuana"),
            Estado("Sonora", "America/Hermosillo"),
            Estado("Quintana Roo", "America/Cancun"),
            Estado("Sinaloa", "America/Mazatlan")
        )),

        // ─────────────────── América Central ───────────────────
        Persona("Guatemala", "es-GT", listOf("es-GT", "es", "en"), listOf(
            Estado("Guatemala", "America/Guatemala"),
            Estado("Sacatepéquez", "America/Guatemala"),
            Estado("Escuintla", "America/Guatemala"),
            Estado("Quetzaltenango", "America/Guatemala"),
            Estado("Alta Verapaz", "America/Guatemala")
        )),
        Persona("Belice", "en-BZ", listOf("en-BZ", "en", "es"), listOf(
            Estado("Belize District", "America/Belize"),
            Estado("Cayo", "America/Belize"),
            Estado("Corozal", "America/Belize"),
            Estado("Stann Creek", "America/Belize")
        )),
        Persona("Honduras", "es-HN", listOf("es-HN", "es", "en"), listOf(
            Estado("Francisco Morazán", "America/Tegucigalpa"),
            Estado("Cortés", "America/Tegucigalpa"),
            Estado("Atlántida", "America/Tegucigalpa"),
            Estado("Copán", "America/Tegucigalpa")
        )),
        Persona("El Salvador", "es-SV", listOf("es-SV", "es", "en"), listOf(
            Estado("San Salvador", "America/El_Salvador"),
            Estado("La Libertad", "America/El_Salvador"),
            Estado("Santa Ana", "America/El_Salvador"),
            Estado("San Miguel", "America/El_Salvador")
        )),
        Persona("Nicaragua", "es-NI", listOf("es-NI", "es", "en"), listOf(
            Estado("Managua", "America/Managua"),
            Estado("León", "America/Managua"),
            Estado("Masaya", "America/Managua"),
            Estado("Granada", "America/Managua")
        )),
        Persona("Costa Rica", "es-CR", listOf("es-CR", "es", "en"), listOf(
            Estado("San José", "America/Costa_Rica"),
            Estado("Alajuela", "America/Costa_Rica"),
            Estado("Cartago", "America/Costa_Rica"),
            Estado("Heredia", "America/Costa_Rica")
        )),
        Persona("Panamá", "es-PA", listOf("es-PA", "es", "en"), listOf(
            Estado("Panamá", "America/Panama"),
            Estado("Colón", "America/Panama"),
            Estado("Chiriquí", "America/Panama"),
            Estado("Bocas del Toro", "America/Panama")
        )),

        // ─────────────────── Caribe ───────────────────
        Persona("Cuba", "es-CU", listOf("es-CU", "es", "en"), listOf(
            Estado("La Habana", "America/Havana"),
            Estado("Santiago de Cuba", "America/Havana"),
            Estado("Camagüey", "America/Havana"),
            Estado("Holguín", "America/Havana")
        )),
        Persona("República Dominicana", "es-DO", listOf("es-DO", "es", "en"), listOf(
            Estado("Distrito Nacional", "America/Santo_Domingo"),
            Estado("Santiago", "America/Santo_Domingo"),
            Estado("La Altagracia", "America/Santo_Domingo"),
            Estado("Puerto Plata", "America/Santo_Domingo")
        )),
        Persona("Haití", "fr-HT", listOf("fr-HT", "fr", "en"), listOf(
            Estado("Ouest", "America/Port-au-Prince"),
            Estado("Nord", "America/Port-au-Prince"),
            Estado("Sud", "America/Port-au-Prince"),
            Estado("Artibonite", "America/Port-au-Prince")
        )),
        Persona("Jamaica", "en-JM", listOf("en-JM", "en"), listOf(
            Estado("Kingston", "America/Jamaica"),
            Estado("St. Andrew", "America/Jamaica"),
            Estado("St. James", "America/Jamaica"),
            Estado("Clarendon", "America/Jamaica")
        )),
        Persona("Trinidad y Tobago", "en-TT", listOf("en-TT", "en"), listOf(
            Estado("Couva-Tabaquite-Talparo", "America/Port_of_Spain"),
            Estado("San Juan-Laventille", "America/Port_of_Spain"),
            Estado("Tobago", "America/Port_of_Spain"),
            Estado("Chaguanas", "America/Port_of_Spain")
        )),
        Persona("Bahamas", "en-BS", listOf("en-BS", "en"), listOf(
            Estado("New Providence", "America/Nassau"),
            Estado("Grand Bahama", "America/Nassau"),
            Estado("Abaco", "America/Nassau"),
            Estado("Exuma", "America/Nassau")
        )),
        Persona("Barbados", "en-BB", listOf("en-BB", "en"), listOf(
            Estado("Christ Church", "America/Barbados"),
            Estado("St. Michael", "America/Barbados"),
            Estado("St. James", "America/Barbados"),
            Estado("St. Philip", "America/Barbados")
        )),
        Persona("Santa Lucía", "en-LC", listOf("en-LC", "en"), listOf(
            Estado("Castries", "America/St_Lucia"),
            Estado("Gros Islet", "America/St_Lucia"),
            Estado("Soufrière", "America/St_Lucia"),
            Estado("Vieux Fort", "America/St_Lucia")
        )),
        Persona("Granada", "en-GD", listOf("en-GD", "en"), listOf(
            Estado("Saint George", "America/Grenada"),
            Estado("Saint Andrew", "America/Grenada"),
            Estado("Saint David", "America/Grenada"),
            Estado("Saint Patrick", "America/Grenada")
        )),
        Persona("Antigua y Barbuda", "en-AG", listOf("en-AG", "en"), listOf(
            Estado("Saint John", "America/Antigua"),
            Estado("Saint Mary", "America/Antigua"),
            Estado("Saint Paul", "America/Antigua"),
            Estado("Saint Peter", "America/Antigua")
        )),
        Persona("Dominica", "en-DM", listOf("en-DM", "en"), listOf(
            Estado("Roseau", "America/Dominica"),
            Estado("Saint George", "America/Dominica"),
            Estado("Saint Paul", "America/Dominica"),
            Estado("Saint Joseph", "America/Dominica")
        )),
        Persona("San Cristóbal y Nieves", "en-KN", listOf("en-KN", "en"), listOf(
            Estado("Basseterre", "America/St_Kitts"),
            Estado("Saint George", "America/St_Kitts"),
            Estado("Nevis", "America/St_Kitts"),
            Estado("Saint Paul Charlestown", "America/St_Kitts")
        )),
        Persona("San Vicente y las Granadinas", "en-VC", listOf("en-VC", "en"), listOf(
            Estado("Kingstown", "America/St_Vincent"),
            Estado("Saint George", "America/St_Vincent"),
            Estado("Charlotte", "America/St_Vincent"),
            Estado("Grenadines", "America/St_Vincent")
        )),

        // ─────────────────── América del Sur ───────────────────
        Persona("Colombia", "es-CO", listOf("es-CO", "es", "en"), listOf(
            Estado("Bogotá D.C.", "America/Bogota"),
            Estado("Antioquia", "America/Bogota"),
            Estado("Valle del Cauca", "America/Bogota"),
            Estado("Atlántico", "America/Bogota"),
            Estado("Cundinamarca", "America/Bogota"),
            Estado("Santander", "America/Bogota")
        )),
        Persona("Venezuela", "es-VE", listOf("es-VE", "es", "en"), listOf(
            Estado("Distrito Capital", "America/Caracas"),
            Estado("Zulia", "America/Caracas"),
            Estado("Carabobo", "America/Caracas"),
            Estado("Miranda", "America/Caracas"),
            Estado("Lara", "America/Caracas")
        )),
        Persona("Ecuador", "es-EC", listOf("es-EC", "es", "en"), listOf(
            Estado("Pichincha", "America/Guayaquil"),
            Estado("Guayas", "America/Guayaquil"),
            Estado("Azuay", "America/Guayaquil"),
            Estado("Manabí", "America/Guayaquil")
        )),
        Persona("Perú", "es-PE", listOf("es-PE", "es", "en"), listOf(
            Estado("Lima", "America/Lima"),
            Estado("Arequipa", "America/Lima"),
            Estado("La Libertad", "America/Lima"),
            Estado("Cusco", "America/Lima"),
            Estado("Piura", "America/Lima")
        )),
        Persona("Brasil", "pt-BR", listOf("pt-BR", "pt", "en"), listOf(
            Estado("São Paulo", "America/Sao_Paulo"),
            Estado("Río de Janeiro", "America/Sao_Paulo"),
            Estado("Minas Gerais", "America/Sao_Paulo"),
            Estado("Bahía", "America/Bahia"),
            Estado("Paraná", "America/Sao_Paulo"),
            Estado("Pernambuco", "America/Recife"),
            Estado("Ceará", "America/Fortaleza"),
            Estado("Pará", "America/Belem"),
            Estado("Amazonas", "America/Manaus"),
            Estado("Mato Grosso", "America/Cuiaba"),
            Estado("Acre", "America/Rio_Branco")
        )),
        Persona("Bolivia", "es-BO", listOf("es-BO", "es", "en"), listOf(
            Estado("La Paz", "America/La_Paz"),
            Estado("Santa Cruz", "America/La_Paz"),
            Estado("Cochabamba", "America/La_Paz"),
            Estado("Potosí", "America/La_Paz")
        )),
        Persona("Paraguay", "es-PY", listOf("es-PY", "es", "en"), listOf(
            Estado("Asunción", "America/Asuncion"),
            Estado("Central", "America/Asuncion"),
            Estado("Itapúa", "America/Asuncion"),
            Estado("Alto Paraná", "America/Asuncion")
        )),
        Persona("Chile", "es-CL", listOf("es-CL", "es", "en"), listOf(
            Estado("Santiago", "America/Santiago"),
            Estado("Valparaíso", "America/Santiago"),
            Estado("Biobío", "America/Santiago"),
            Estado("Antofagasta", "America/Santiago"),
            Estado("Magallanes", "America/Punta_Arenas")
        )),
        Persona("Argentina", "es-AR", listOf("es-AR", "es", "en"), listOf(
            Estado("Buenos Aires", "America/Argentina/Buenos_Aires"),
            Estado("Córdoba", "America/Argentina/Cordoba"),
            Estado("Santa Fe", "America/Argentina/Cordoba"),
            Estado("Mendoza", "America/Argentina/Mendoza"),
            Estado("Tucumán", "America/Argentina/Tucuman")
        )),
        Persona("Uruguay", "es-UY", listOf("es-UY", "es", "en"), listOf(
            Estado("Montevideo", "America/Montevideo"),
            Estado("Canelones", "America/Montevideo"),
            Estado("Maldonado", "America/Montevideo"),
            Estado("Salto", "America/Montevideo")
        )),
        Persona("Guyana", "en-GY", listOf("en-GY", "en"), listOf(
            Estado("Demerara-Mahaica", "America/Guyana"),
            Estado("Essequibo Islands-West Demerara", "America/Guyana"),
            Estado("East Berbice-Corentyne", "America/Guyana"),
            Estado("Upper Takutu-Upper Essequibo", "America/Guyana")
        )),
        Persona("Surinam", "nl-SR", listOf("nl-SR", "nl", "en"), listOf(
            Estado("Paramaribo", "America/Paramaribo"),
            Estado("Wanica", "America/Paramaribo"),
            Estado("Nickerie", "America/Paramaribo"),
            Estado("Commewijne", "America/Paramaribo")
        ))
    )

    /** Modelo de celular: marca (para mostrar), nombre comercial y código real del UA. */
    data class Phone(val brand: String, val name: String, val code: String, val android: IntRange)

    /** Base de datos de celulares reales, muchas marcas y varias generaciones. NUNCA tablets. */
    private val phones = listOf(
        // Samsung
        Phone("Samsung", "Galaxy S24 Ultra", "SM-S928B", 14..15),
        Phone("Samsung", "Galaxy S24+", "SM-S926B", 14..15),
        Phone("Samsung", "Galaxy S24", "SM-S921B", 14..15),
        Phone("Samsung", "Galaxy S23 Ultra", "SM-S918B", 13..15),
        Phone("Samsung", "Galaxy S23+", "SM-S916B", 13..15),
        Phone("Samsung", "Galaxy S23", "SM-S911B", 13..15),
        Phone("Samsung", "Galaxy S22 Ultra", "SM-S908B", 12..14),
        Phone("Samsung", "Galaxy S22+", "SM-S906B", 12..14),
        Phone("Samsung", "Galaxy S22", "SM-S901B", 12..14),
        Phone("Samsung", "Galaxy S21 Ultra", "SM-G998B", 11..14),
        Phone("Samsung", "Galaxy S21+", "SM-G996B", 11..14),
        Phone("Samsung", "Galaxy S21", "SM-G991B", 11..14),
        Phone("Samsung", "Galaxy Note20 Ultra", "SM-N986B", 11..13),
        Phone("Samsung", "Galaxy Z Fold6", "SM-F956B", 14..15),
        Phone("Samsung", "Galaxy Z Flip6", "SM-F741B", 14..15),
        Phone("Samsung", "Galaxy Z Fold5", "SM-F946B", 13..15),
        Phone("Samsung", "Galaxy Z Flip5", "SM-F731B", 13..15),
        Phone("Samsung", "Galaxy A55", "SM-A556B", 14..15),
        Phone("Samsung", "Galaxy A54", "SM-A546B", 13..15),
        Phone("Samsung", "Galaxy A53", "SM-A536B", 12..14),
        Phone("Samsung", "Galaxy A35", "SM-A356B", 14..15),
        Phone("Samsung", "Galaxy A34", "SM-A346B", 13..15),
        Phone("Samsung", "Galaxy A25", "SM-A256B", 14..15),
        Phone("Samsung", "Galaxy A15", "SM-A156B", 13..15),
        Phone("Samsung", "Galaxy A14", "SM-A146B", 13..14),
        Phone("Samsung", "Galaxy A24", "SM-A245F", 13..14),
        Phone("Samsung", "Galaxy A05", "SM-A055F", 13..14),
        Phone("Samsung", "Galaxy M34", "SM-M346B", 13..14),
        // Xiaomi / Redmi / POCO
        Phone("Xiaomi", "Xiaomi 14", "23127PN0CG", 14..15),
        Phone("Xiaomi", "Xiaomi 13T", "23078PND5G", 13..14),
        Phone("Xiaomi", "Xiaomi 12", "2201123G", 12..14),
        Phone("Xiaomi", "Xiaomi 12 Lite", "2203129G", 12..14),
        Phone("Xiaomi", "Xiaomi 11T", "2112123AG", 11..13),
        Phone("Xiaomi", "Mi 11 Lite", "M2101K6G", 11..13),
        Phone("Xiaomi", "Redmi Note 13 Pro", "2312DRA50G", 13..15),
        Phone("Xiaomi", "Redmi Note 12", "22101316G", 12..14),
        Phone("Xiaomi", "Redmi Note 11", "2201117TY", 11..13),
        Phone("Xiaomi", "Redmi 12", "23053RN02A", 13..14),
        Phone("Xiaomi", "Redmi 10", "21121119SG", 11..13),
        Phone("Xiaomi", "POCO X6 Pro", "2311DRK48G", 14..15),
        Phone("Xiaomi", "POCO F5", "23049PCD8G", 13..14),
        Phone("Xiaomi", "POCO X5", "22111317PG", 12..14),
        Phone("Xiaomi", "POCO M5s", "22071119PG", 12..13),
        // Motorola
        Phone("Motorola", "moto g84 5G", "moto g84 5G", 13..14),
        Phone("Motorola", "moto g54 5G", "moto g54 5G", 13..14),
        Phone("Motorola", "moto g34 5G", "moto g34 5G", 13..14),
        Phone("Motorola", "moto g73 5G", "moto g73 5G", 13..14),
        Phone("Motorola", "moto g23", "moto g23", 12..13),
        Phone("Motorola", "moto g13", "moto g13", 13..13),
        Phone("Motorola", "moto edge 40", "moto edge 40", 13..14),
        Phone("Motorola", "moto edge 30", "moto edge 30", 12..14),
        Phone("Motorola", "moto g(60)", "moto g(60)", 11..12),
        Phone("Motorola", "moto g(30)", "moto g(30)", 11..12),
        // Google
        Phone("Google", "Pixel 9 Pro", "Pixel 9 Pro", 14..15),
        Phone("Google", "Pixel 9", "Pixel 9", 14..15),
        Phone("Google", "Pixel 8 Pro", "Pixel 8 Pro", 14..15),
        Phone("Google", "Pixel 8", "Pixel 8", 13..15),
        Phone("Google", "Pixel 7a", "Pixel 7a", 13..14),
        Phone("Google", "Pixel 7", "Pixel 7", 13..14),
        Phone("Google", "Pixel 6a", "Pixel 6a", 12..14),
        Phone("Google", "Pixel 6", "Pixel 6", 12..14),
        // OnePlus
        Phone("OnePlus", "OnePlus 12", "CPH2573", 14..15),
        Phone("OnePlus", "OnePlus 11", "CPH2449", 13..14),
        Phone("OnePlus", "OnePlus Nord 3", "CPH2493", 13..14),
        Phone("OnePlus", "OnePlus Nord CE 3 Lite", "CPH2467", 13..13),
        Phone("OnePlus", "OnePlus 10 Pro", "NE2210", 12..14),
        Phone("OnePlus", "OnePlus 9 Pro", "LE2123", 12..13),
        // Honor / Huawei
        Phone("Honor", "Honor 90", "ANY-LX1", 13..14),
        Phone("Honor", "Honor 70", "FNE-NX1", 12..13),
        Phone("Honor", "Honor X9b", "ALI-NX1", 13..14),
        Phone("Honor", "Honor Magic5 Lite", "RMO-NX1", 12..13),
        Phone("Huawei", "P30 Pro", "VOG-L29", 10..12),
        Phone("Huawei", "P40 Lite", "JNY-LX1", 10..12),
        Phone("Huawei", "nova 9", "NAM-LX9", 11..12),
        Phone("Huawei", "P50 Pro", "ELS-NX9", 11..12),
        // Oppo / Vivo / Realme
        Phone("Oppo", "Reno8 5G", "CPH2359", 12..14),
        Phone("Oppo", "A78 5G", "CPH2395", 13..13),
        Phone("Oppo", "A54", "CPH2239", 11..13),
        Phone("Oppo", "Find X5 Pro", "CPH2451", 12..14),
        Phone("Oppo", "Reno11 F", "CPH2531", 13..14),
        Phone("Vivo", "vivo Y27", "V2312", 13..13),
        Phone("Vivo", "vivo Y22", "V2249", 12..13),
        Phone("Vivo", "vivo X90", "V2218", 13..14),
        Phone("Vivo", "vivo Y21", "V2109", 11..12),
        Phone("Realme", "realme 11 Pro+", "RMX3771", 13..14),
        Phone("Realme", "realme 12 Pro", "RMX3999", 14..14),
        Phone("Realme", "realme 9 Pro+", "RMX3521", 12..13),
        Phone("Realme", "realme C55", "RMX3661", 13..13),
        Phone("Realme", "realme C25y", "RMX3085", 11..12),
        // Tecno / Infinix
        Phone("Tecno", "Camon 20", "CK6n", 13..13),
        Phone("Tecno", "Spark 10", "KJ6", 13..13),
        Phone("Infinix", "Note 30", "X6831", 13..13),
        Phone("Infinix", "Hot 12", "X6817", 12..12),
        Phone("Infinix", "Note 12", "X6826", 12..13),
        // Sony / TCL / ZTE / Nokia / LG
        Phone("Sony", "Xperia 10 IV", "XQ-CC54", 12..13),
        Phone("Sony", "Xperia 10 V", "XQ-CQ54", 13..14),
        Phone("Sony", "Xperia 1 III", "XQ-BC72", 11..13),
        Phone("TCL", "TCL 40 SE", "TCL 40 SE", 13..13),
        Phone("TCL", "TCL 50 SE", "TCL 50 SE", 14..14),
        Phone("ZTE", "Blade A73", "ZTE Blade A73", 13..13),
        Phone("ZTE", "Axon 30 5G", "A2322", 11..12),
        Phone("Nokia", "Nokia G22", "Nokia G22", 13..13),
        Phone("Nokia", "Nokia C32", "Nokia C32", 13..13),
        Phone("LG", "LG Velvet", "LM-G910", 11..13),
        Phone("LG", "LG K52", "LM-K520", 10..11)
    )

    /** Normaliza para comparar países con o sin tilde y con cualquier mayúscula. */
    private fun normalize(s: String): String =
        Normalizer.normalize(s.trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()

    /** Busca una persona por nombre de país (tolerante a tildes y mayúsculas). */
    private fun personaByName(country: String?): Persona? {
        if (country.isNullOrBlank()) return null
        val q = normalize(country)
        return personas.firstOrNull { normalize(it.country) == q }
            ?: personas.firstOrNull { normalize(it.country).contains(q) }
    }

    /** ¿El país existe en la base de datos? */
    fun isKnownCountry(country: String?): Boolean = personaByName(country) != null

    /** Estados/provincias de un país (vacío si no existe). */
    fun statesOf(country: String?): List<String> =
        personaByName(country)?.states?.map { it.nombre } ?: emptyList()

    /**
     * @param realUserAgent UA real del WebView del dispositivo (solo para
     *        tomarle la versión de Chrome REAL del motor instalado).
     * @param screenW/screenH pantalla real en px CSS (px / densidad).
     * @param dpr densidad real de pantalla.
     * @param realCores núcleos reales del dispositivo.
     * @param realRamBytes RAM total real del dispositivo.
     * @param country país elegido en el selector (nombre de la lista). Si es
     *        null o no existe, se elige un país al azar como antes.
     */
    fun generate(
        blockWebRtc: Boolean,
        realUserAgent: String,
        screenW: Int,
        screenH: Int,
        dpr: Double,
        realCores: Int,
        realRamBytes: Long,
        country: String? = null
    ): Fingerprint {
        val rnd = Random(System.nanoTime())
        val persona = personaByName(country) ?: personas.random(rnd)
        val estado = persona.states.random(rnd)
        val phone = phones.random(rnd)
        val androidVer = phone.android.random(rnd)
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
            userAgent = buildUserAgent(realUserAgent, phone, androidVer),
            platform = "",   // ya no se finge: el valor real es el correcto
            // Idioma SIEMPRE del país elegido (o de su región si tiene propio).
            locale = estado.locale ?: persona.locale,
            languages = estado.langs ?: persona.langs,
            screenW = screenW.coerceAtLeast(1),
            screenH = screenH.coerceAtLeast(1),
            dpr = if (dpr > 0.0) dpr else 1.0,
            timezone = estado.tz,
            webglVendor = "GPU real del dispositivo",
            webglRenderer = "GPU real del dispositivo",
            hardwareConcurrency = realCores.coerceAtLeast(1),
            deviceMemory = deviceMemory,
            maxTouchPoints = 5,
            canvasSeed = rnd.nextInt(1, 999999),
            blockWebRtc = blockWebRtc,
            deviceBrand = phone.brand,
            deviceModel = phone.name,
            state = estado.nombre,
            country = persona.country
        )
    }

    /**
     * UA de CELULAR (nunca "Tablet"): modelo real de la base de datos +
     * versión de Android verosímil del modelo + versión de Chrome REAL del
     * WebView instalado (si no se puede leer, una moderna por defecto).
     */
    fun buildUserAgent(realUserAgent: String, phone: Phone, androidVer: Int): String {
        val chrome = Regex("Chrome/(\\d+)").find(realUserAgent)?.groupValues?.get(1) ?: "124"
        return "Mozilla/5.0 (Linux; Android $androidVer; ${phone.code}) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chrome.0.0.0 Mobile Safari/537.36"
    }

    /** Huella de emergencia para reparar perfiles viejos o dañados. */
    fun fallback(): Fingerprint = Fingerprint(
        userAgent = "Mozilla/5.0 (Linux; Android 13; SM-S911B) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
        platform = "",
        locale = "es-AR",
        languages = listOf("es-AR", "es", "en"),
        screenW = 393,
        screenH = 851,
        dpr = 2.75,
        timezone = "America/Argentina/Buenos_Aires",
        webglVendor = "GPU real del dispositivo",
        webglRenderer = "GPU real del dispositivo",
        hardwareConcurrency = 8,
        deviceMemory = 4,
        maxTouchPoints = 5,
        canvasSeed = 123456,
        blockWebRtc = true,
        deviceBrand = "Samsung",
        deviceModel = "Galaxy S23",
        state = "Buenos Aires",
        country = "Argentina"
    )

    /**
     * Nombre sugerido del perfil: País - Estado/Provincia acorde a la huella.
     * Determinista: si la huella ya trae un estado válido se usa ese, si no
     * se usa el primero del país (antes se sorteaba y podía no coincidir).
     */
    fun nameFor(fp: Fingerprint): String {
        val p = personaFor(fp)
        val state = p.states.firstOrNull { it.nombre == fp.state }?.nombre
            ?: p.states.firstOrNull()?.nombre
            ?: ""
        return if (state.isEmpty()) p.country else p.country + " - " + state
    }

    /** País de la huella (perfiles viejos sin país: se deduce por el idioma). */
    private fun personaFor(fp: Fingerprint): Persona =
        personaByName(fp.country)
            ?: personas.firstOrNull { p ->
                p.locale == fp.locale || p.states.any { it.locale == fp.locale }
            }
            ?: personas.first()

    /** Nombre del país de la huella, para mostrarlo en el resumen. */
    fun countryOf(fp: Fingerprint): String = personaFor(fp).country

    /** Bandera emoji a partir del código ISO de 2 letras (ej. "AR" -> 🇦🇷). */
    private fun flagOf(iso: String): String {
        if (iso.length != 2) return ""
        val base = 0x1F1E6 - 'A'.code
        return String(Character.toChars(base + iso[0].uppercaseChar().code)) +
            String(Character.toChars(base + iso[1].uppercaseChar().code))
    }

    /**
     * Lista COMPLETA de países de la base de datos (los mismos que usa el
     * generador), ordenada alfabéticamente, con su bandera.
     */
    fun countries(): List<Pais> = personas
        .map { p ->
            val iso = p.locale.substringAfter('-', "")
            Pais(p.country, iso, flagOf(iso))
        }
        .sortedWith(compareBy(java.text.Collator.getInstance(java.util.Locale("es"))) { it.nombre })
}
