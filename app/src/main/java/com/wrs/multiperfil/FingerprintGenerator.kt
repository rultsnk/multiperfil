package com.wrs.multiperfil

import java.text.Normalizer
import kotlin.math.abs
import kotlin.random.Random

object FingerprintGenerator {

    data class Estado(
        val nombre: String,
        val tz: String,
        val locale: String? = null,
        val langs: List<String>? = null
    )

    data class Pais(val nombre: String, val iso: String, val bandera: String)

    private data class Persona(
        val country: String,
        val iso: String,
        val locale: String,
        val langs: List<String>,
        val lat: Double,
        val lon: Double,
        val radius: Double,
        val states: List<Estado>
    )

    private val personas = listOf(
        Persona("Albania", "AL", "sq-AL", listOf("sq-AL", "sq", "en"), 41.15, 20.17, 0.6, listOf(
            Estado("Tirana", "Europe/Tirane"), Estado("Durrës", "Europe/Tirane"),
            Estado("Vlorë", "Europe/Tirane"), Estado("Shkodër", "Europe/Tirane"))),
        Persona("Andorra", "AD", "ca-AD", listOf("ca-AD", "ca", "es", "en"), 42.55, 1.58, 0.08, listOf(
            Estado("Andorra la Vella", "Europe/Andorra"), Estado("Escaldes-Engordany", "Europe/Andorra"),
            Estado("Encamp", "Europe/Andorra"), Estado("La Massana", "Europe/Andorra"))),
        Persona("Angola", "AO", "pt-AO", listOf("pt-AO", "pt", "en"), -12.29, 17.54, 2.0, listOf(
            Estado("Luanda", "Africa/Luanda"), Estado("Benguela", "Africa/Luanda"),
            Estado("Huambo", "Africa/Luanda"), Estado("Huíla", "Africa/Luanda"))),
        Persona("Antigua y Barbuda", "AG", "en-AG", listOf("en-AG", "en"), 17.06, -61.80, 0.1, listOf(
            Estado("Saint John", "America/Antigua"), Estado("Saint Mary", "America/Antigua"),
            Estado("Saint Paul", "America/Antigua"), Estado("Saint Peter", "America/Antigua"))),
        Persona("Argentina", "AR", "es-AR", listOf("es-AR", "es", "en"), -34.60, -58.38, 4.0, listOf(
            Estado("Buenos Aires", "America/Argentina/Buenos_Aires"),
            Estado("Córdoba", "America/Argentina/Cordoba"),
            Estado("Santa Fe", "America/Argentina/Cordoba"),
            Estado("Mendoza", "America/Argentina/Mendoza"),
            Estado("Tucumán", "America/Argentina/Tucuman"))),
        Persona("Armenia", "AM", "hy-AM", listOf("hy-AM", "hy", "ru", "en"), 40.07, 45.04, 0.7, listOf(
            Estado("Ereván", "Asia/Yerevan"), Estado("Gyumri", "Asia/Yerevan"),
            Estado("Vanadzor", "Asia/Yerevan"), Estado("Vagharshapat", "Asia/Yerevan"))),
        Persona("Australia", "AU", "en-AU", listOf("en-AU", "en"), -25.27, 133.78, 6.0, listOf(
            Estado("Nueva Gales del Sur", "Australia/Sydney"), Estado("Victoria", "Australia/Melbourne"),
            Estado("Queensland", "Australia/Brisbane"), Estado("Australia Occidental", "Australia/Perth"),
            Estado("Australia Meridional", "Australia/Adelaide"), Estado("Tasmania", "Australia/Hobart"))),
        Persona("Azerbaiyán", "AZ", "az-AZ", listOf("az-AZ", "az", "ru", "en"), 40.14, 47.58, 0.8, listOf(
            Estado("Bakú", "Asia/Baku"), Estado("Ganja", "Asia/Baku"),
            Estado("Sumgait", "Asia/Baku"), Estado("Lankaran", "Asia/Baku"))),
        Persona("Bahamas", "BS", "en-BS", listOf("en-BS", "en"), 25.03, -77.40, 0.9, listOf(
            Estado("New Providence", "America/Nassau"), Estado("Grand Bahama", "America/Nassau"),
            Estado("Abaco", "America/Nassau"), Estado("Exuma", "America/Nassau"))),
        Persona("Barbados", "BB", "en-BB", listOf("en-BB", "en"), 13.19, -59.54, 0.1, listOf(
            Estado("Christ Church", "America/Barbados"), Estado("St. Michael", "America/Barbados"),
            Estado("St. James", "America/Barbados"), Estado("St. Philip", "America/Barbados"))),
        Persona("Belice", "BZ", "en-BZ", listOf("en-BZ", "en", "es"), 17.19, -88.50, 0.7, listOf(
            Estado("Belize", "America/Belize"), Estado("Cayo", "America/Belize"),
            Estado("Corozal", "America/Belize"), Estado("Stann Creek", "America/Belize"))),
        Persona("Bielorrusia", "BY", "be-BY", listOf("be-BY", "be", "ru", "en"), 53.71, 27.95, 1.2, listOf(
            Estado("Minsk", "Europe/Minsk"), Estado("Gómel", "Europe/Minsk"),
            Estado("Brest", "Europe/Minsk"), Estado("Vítebsk", "Europe/Minsk"))),
        Persona("Bolivia", "BO", "es-BO", listOf("es-BO", "es", "en"), -16.29, -63.59, 3.0, listOf(
            Estado("La Paz", "America/La_Paz"), Estado("Santa Cruz", "America/La_Paz"),
            Estado("Cochabamba", "America/La_Paz"), Estado("Potosí", "America/La_Paz"))),
        Persona("Bosnia y Herzegovina", "BA", "bs-BA", listOf("bs-BA", "bs", "hr", "sr", "en"), 43.92, 17.68, 0.8, listOf(
            Estado("Sarajevo", "Europe/Sarajevo"), Estado("Banja Luka", "Europe/Sarajevo"),
            Estado("Tuzla", "Europe/Sarajevo"), Estado("Mostar", "Europe/Sarajevo"))),
        Persona("Brasil", "BR", "pt-BR", listOf("pt-BR", "pt", "en"), -14.24, -51.93, 8.0, listOf(
            Estado("São Paulo", "America/Sao_Paulo"), Estado("Río de Janeiro", "America/Sao_Paulo"),
            Estado("Minas Gerais", "America/Sao_Paulo"), Estado("Bahía", "America/Bahia"),
            Estado("Paraná", "America/Sao_Paulo"), Estado("Pernambuco", "America/Recife"),
            Estado("Ceará", "America/Fortaleza"), Estado("Pará", "America/Belem"),
            Estado("Amazonas", "America/Manaus"), Estado("Mato Grosso", "America/Cuiaba"),
            Estado("Acre", "America/Rio_Branco"))),
        Persona("Brunéi", "BN", "ms-BN", listOf("ms-BN", "ms", "en"), 4.54, 114.73, 0.2, listOf(
            Estado("Brunei-Muara", "Asia/Brunei"), Estado("Belait", "Asia/Brunei"),
            Estado("Tutong", "Asia/Brunei"), Estado("Temburong", "Asia/Brunei"))),
        Persona("Camerún", "CM", "fr-CM", listOf("fr-CM", "fr", "en"), 7.37, 12.35, 2.0, listOf(
            Estado("Litoral", "Africa/Douala"), Estado("Centro", "Africa/Douala"),
            Estado("Oeste", "Africa/Douala"), Estado("Norte", "Africa/Douala"))),
        Persona("Canadá", "CA", "en-CA", listOf("en-CA", "en", "fr"), 56.13, -106.35, 10.0, listOf(
            Estado("Ontario", "America/Toronto"),
            Estado("Quebec", "America/Toronto", "fr-CA", listOf("fr-CA", "fr", "en")),
            Estado("Columbia Británica", "America/Vancouver"), Estado("Alberta", "America/Edmonton"),
            Estado("Manitoba", "America/Winnipeg"), Estado("Nueva Escocia", "America/Halifax"),
            Estado("Saskatchewan", "America/Regina"), Estado("Terranova y Labrador", "America/St_Johns"))),
        Persona("Chad", "TD", "fr-TD", listOf("fr-TD", "fr", "ar", "en"), 15.45, 18.73, 4.0, listOf(
            Estado("N'Djamena", "Africa/Ndjamena"), Estado("Logone Occidental", "Africa/Ndjamena"),
            Estado("Mayo-Kebbi Este", "Africa/Ndjamena"), Estado("Ouaddaï", "Africa/Ndjamena"))),
        Persona("Chile", "CL", "es-CL", listOf("es-CL", "es", "en"), -35.68, -71.54, 4.0, listOf(
            Estado("Santiago", "America/Santiago"), Estado("Valparaíso", "America/Santiago"),
            Estado("Biobío", "America/Santiago"), Estado("Antofagasta", "America/Santiago"),
            Estado("Magallanes", "America/Punta_Arenas"))),
        Persona("Colombia", "CO", "es-CO", listOf("es-CO", "es", "en"), 4.57, -74.30, 3.0, listOf(
            Estado("Bogotá D.C.", "America/Bogota"), Estado("Antioquia", "America/Bogota"),
            Estado("Valle del Cauca", "America/Bogota"), Estado("Atlántico", "America/Bogota"),
            Estado("Cundinamarca", "America/Bogota"), Estado("Santander", "America/Bogota"))),
        Persona("Comoras", "KM", "fr-KM", listOf("fr-KM", "fr", "ar", "en"), -11.65, 43.33, 0.3, listOf(
            Estado("Gran Comora", "Indian/Comoro"), Estado("Anjouan", "Indian/Comoro"),
            Estado("Mohéli", "Indian/Comoro"))),
        Persona("Costa de Marfil", "CI", "fr-CI", listOf("fr-CI", "fr", "en"), 7.54, -5.55, 2.0, listOf(
            Estado("Abiyán", "Africa/Abidjan"), Estado("Bouaké", "Africa/Abidjan"),
            Estado("Daloa", "Africa/Abidjan"), Estado("Yamusukro", "Africa/Abidjan"))),
        Persona("Costa Rica", "CR", "es-CR", listOf("es-CR", "es", "en"), 9.75, -83.75, 0.8, listOf(
            Estado("San José", "America/Costa_Rica"), Estado("Alajuela", "America/Costa_Rica"),
            Estado("Cartago", "America/Costa_Rica"), Estado("Heredia", "America/Costa_Rica"))),
        Persona("Cuba", "CU", "es-CU", listOf("es-CU", "es", "en"), 21.52, -77.78, 1.5, listOf(
            Estado("La Habana", "America/Havana"), Estado("Santiago de Cuba", "America/Havana"),
            Estado("Camagüey", "America/Havana"), Estado("Holguín", "America/Havana"))),
        Persona("Dominica", "DM", "en-DM", listOf("en-DM", "en"), 15.41, -61.37, 0.1, listOf(
            Estado("Roseau", "America/Dominica"), Estado("Saint George", "America/Dominica"),
            Estado("Saint Paul", "America/Dominica"), Estado("Saint Joseph", "America/Dominica"))),
        Persona("Ecuador", "EC", "es-EC", listOf("es-EC", "es", "en"), -1.83, -78.18, 2.0, listOf(
            Estado("Pichincha", "America/Guayaquil"), Estado("Guayas", "America/Guayaquil"),
            Estado("Azuay", "America/Guayaquil"), Estado("Manabí", "America/Guayaquil"))),
        Persona("El Salvador", "SV", "es-SV", listOf("es-SV", "es", "en"), 13.79, -88.90, 0.5, listOf(
            Estado("San Salvador", "America/El_Salvador"), Estado("La Libertad", "America/El_Salvador"),
            Estado("Santa Ana", "America/El_Salvador"), Estado("San Miguel", "America/El_Salvador"))),
        Persona("Estados Unidos", "US", "en-US", listOf("en-US", "en"), 37.09, -95.71, 12.0, listOf(
            Estado("Nueva York", "America/New_York"), Estado("California", "America/Los_Angeles"),
            Estado("Texas", "America/Chicago"), Estado("Florida", "America/New_York"),
            Estado("Illinois", "America/Chicago"), Estado("Arizona", "America/Phoenix"),
            Estado("Colorado", "America/Denver"), Estado("Washington", "America/Los_Angeles"),
            Estado("Georgia", "America/New_York"), Estado("Massachusetts", "America/New_York"))),
        Persona("Filipinas", "PH", "en-PH", listOf("en-PH", "en", "tl"), 12.88, 121.77, 3.0, listOf(
            Estado("Gran Manila", "Asia/Manila"), Estado("Cebú", "Asia/Manila"),
            Estado("Dávao del Sur", "Asia/Manila"), Estado("Pampanga", "Asia/Manila"))),
        Persona("Gabón", "GA", "fr-GA", listOf("fr-GA", "fr", "en"), -0.80, 11.61, 1.5, listOf(
            Estado("Estuaire", "Africa/Libreville"), Estado("Haut-Ogooué", "Africa/Libreville"),
            Estado("Moyen-Ogooué", "Africa/Libreville"), Estado("Ogooué-Maritime", "Africa/Libreville"))),
        Persona("Georgia", "GE", "ka-GE", listOf("ka-GE", "ka", "ru", "en"), 42.32, 43.36, 0.8, listOf(
            Estado("Tiflis", "Asia/Tbilisi"), Estado("Batumi", "Asia/Tbilisi"),
            Estado("Kutaisi", "Asia/Tbilisi"), Estado("Rustavi", "Asia/Tbilisi"))),
        Persona("Ghana", "GH", "en-GH", listOf("en-GH", "en"), 7.95, -1.02, 2.0, listOf(
            Estado("Gran Acra", "Africa/Accra"), Estado("Ashanti", "Africa/Accra"),
            Estado("Occidental", "Africa/Accra"), Estado("Septentrional", "Africa/Accra"))),
        Persona("Granada", "GD", "en-GD", listOf("en-GD", "en"), 12.12, -61.68, 0.1, listOf(
            Estado("Saint George", "America/Grenada"), Estado("Saint Andrew", "America/Grenada"),
            Estado("Saint David", "America/Grenada"), Estado("Saint Patrick", "America/Grenada"))),
        Persona("Groenlandia", "GL", "kl-GL", listOf("kl-GL", "kl", "da", "en"), 71.71, -42.60, 8.0, listOf(
            Estado("Sermersooq", "America/Nuuk"), Estado("Avannaata", "America/Thule"),
            Estado("Qeqqata", "America/Nuuk"), Estado("Kujalleq", "America/Nuuk"))),
        Persona("Guatemala", "GT", "es-GT", listOf("es-GT", "es", "en"), 15.78, -90.23, 1.0, listOf(
            Estado("Guatemala", "America/Guatemala"), Estado("Sacatepéquez", "America/Guatemala"),
            Estado("Escuintla", "America/Guatemala"), Estado("Quetzaltenango", "America/Guatemala"),
            Estado("Alta Verapaz", "America/Guatemala"))),
        Persona("Guinea", "GN", "fr-GN", listOf("fr-GN", "fr", "en"), 9.95, -9.70, 2.5, listOf(
            Estado("Conakry", "Africa/Conakry"), Estado("Kindia", "Africa/Conakry"),
            Estado("Labé", "Africa/Conakry"), Estado("Kankan", "Africa/Conakry"))),
        Persona("Guyana", "GY", "en-GY", listOf("en-GY", "en"), 4.86, -58.93, 2.0, listOf(
            Estado("Demerara-Mahaica", "America/Guyana"),
            Estado("Islas Essequibo-Demerara Occidental", "America/Guyana"),
            Estado("Berbice Oriental-Corentyne", "America/Guyana"),
            Estado("Alto Takutu-Alto Essequibo", "America/Guyana"))),
        Persona("Haití", "HT", "fr-HT", listOf("fr-HT", "fr", "en"), 18.97, -72.29, 0.7, listOf(
            Estado("Ouest", "America/Port-au-Prince"), Estado("Nord", "America/Port-au-Prince"),
            Estado("Sud", "America/Port-au-Prince"), Estado("Artibonite", "America/Port-au-Prince"))),
        Persona("Honduras", "HN", "es-HN", listOf("es-HN", "es", "en"), 15.20, -86.24, 1.2, listOf(
            Estado("Francisco Morazán", "America/Tegucigalpa"), Estado("Cortés", "America/Tegucigalpa"),
            Estado("Atlántida", "America/Tegucigalpa"), Estado("Copán", "America/Tegucigalpa"))),
        Persona("Hong Kong", "HK", "zh-HK", listOf("zh-HK", "zh", "en"), 22.32, 114.17, 0.15, listOf(
            Estado("Central y Oeste", "Asia/Hong_Kong"), Estado("Kowloon", "Asia/Hong_Kong"),
            Estado("Sha Tin", "Asia/Hong_Kong"), Estado("Tsuen Wan", "Asia/Hong_Kong"))),
        Persona("Indonesia", "ID", "id-ID", listOf("id-ID", "id", "en"), -0.79, 113.92, 8.0, listOf(
            Estado("Yakarta", "Asia/Jakarta"), Estado("Java Oriental", "Asia/Jakarta"),
            Estado("Bali", "Asia/Makassar"), Estado("Sumatra Septentrional", "Asia/Jakarta"),
            Estado("Papúa", "Asia/Jayapura"))),
        Persona("Isla de Man", "IM", "en-IM", listOf("en-IM", "en"), 54.24, -4.55, 0.1, listOf(
            Estado("Douglas", "Europe/Isle_of_Man"), Estado("Ramsey", "Europe/Isle_of_Man"),
            Estado("Peel", "Europe/Isle_of_Man"), Estado("Castletown", "Europe/Isle_of_Man"))),
        Persona("Islandia", "IS", "is-IS", listOf("is-IS", "is", "en"), 64.96, -19.02, 1.5, listOf(
            Estado("Reikiavik", "Atlantic/Reykjavik"), Estado("Akureyri", "Atlantic/Reykjavik"),
            Estado("Reikjanes", "Atlantic/Reykjavik"), Estado("Vestfirðir", "Atlantic/Reykjavik"))),
        Persona("Jamaica", "JM", "en-JM", listOf("en-JM", "en"), 18.11, -77.30, 0.5, listOf(
            Estado("Kingston", "America/Jamaica"), Estado("St. Andrew", "America/Jamaica"),
            Estado("St. James", "America/Jamaica"), Estado("Clarendon", "America/Jamaica"))),
        Persona("Kazajistán", "KZ", "kk-KZ", listOf("kk-KZ", "kk", "ru", "en"), 48.02, 66.92, 9.0, listOf(
            Estado("Almatý", "Asia/Almaty"), Estado("Astaná", "Asia/Almaty"),
            Estado("Aktobé", "Asia/Aqtobe"), Estado("Atirau", "Asia/Atyrau"),
            Estado("Karagandá", "Asia/Almaty"))),
        Persona("Kenia", "KE", "en-KE", listOf("en-KE", "sw", "en"), -0.02, 37.91, 3.0, listOf(
            Estado("Nairobi", "Africa/Nairobi"), Estado("Mombasa", "Africa/Nairobi"),
            Estado("Kisumu", "Africa/Nairobi"), Estado("Nakuru", "Africa/Nairobi"))),
        Persona("Kosovo", "XK", "sq-XK", listOf("sq-XK", "sq", "sr", "en"), 42.60, 20.90, 0.4, listOf(
            Estado("Pristina", "Europe/Belgrade"), Estado("Prizren", "Europe/Belgrade"),
            Estado("Peja", "Europe/Belgrade"), Estado("Mitrovica", "Europe/Belgrade"))),
        Persona("Liechtenstein", "LI", "de-LI", listOf("de-LI", "de", "en"), 47.17, 9.56, 0.05, listOf(
            Estado("Vaduz", "Europe/Vaduz"), Estado("Schaan", "Europe/Vaduz"),
            Estado("Balzers", "Europe/Vaduz"), Estado("Triesen", "Europe/Vaduz"))),
        Persona("Macedonia del Norte", "MK", "mk-MK", listOf("mk-MK", "mk", "sq", "en"), 41.61, 21.75, 0.5, listOf(
            Estado("Skopie", "Europe/Skopje"), Estado("Bitola", "Europe/Skopje"),
            Estado("Kumanovo", "Europe/Skopje"), Estado("Tetovo", "Europe/Skopje"))),
        Persona("Malasia", "MY", "ms-MY", listOf("ms-MY", "ms", "en", "zh"), 4.21, 101.98, 4.0, listOf(
            Estado("Kuala Lumpur", "Asia/Kuala_Lumpur"), Estado("Selangor", "Asia/Kuala_Lumpur"),
            Estado("Penang", "Asia/Kuala_Lumpur"), Estado("Sarawak", "Asia/Kuching"),
            Estado("Sabah", "Asia/Kuching"))),
        Persona("Mauricio", "MU", "en-MU", listOf("en-MU", "fr", "en"), -20.35, 57.55, 0.2, listOf(
            Estado("Port Louis", "Indian/Mauritius"), Estado("Pamplemousses", "Indian/Mauritius"),
            Estado("Rivière du Rempart", "Indian/Mauritius"), Estado("Savanne", "Indian/Mauritius"))),
        Persona("México", "MX", "es-MX", listOf("es-MX", "es", "en"), 23.63, -102.55, 8.0, listOf(
            Estado("CDMX", "America/Mexico_City"), Estado("Jalisco", "America/Mexico_City"),
            Estado("Nuevo León", "America/Monterrey"), Estado("Puebla", "America/Mexico_City"),
            Estado("Yucatán", "America/Merida"), Estado("Baja California", "America/Tijuana"),
            Estado("Sonora", "America/Hermosillo"), Estado("Quintana Roo", "America/Cancun"),
            Estado("Sinaloa", "America/Mazatlan"))),
        Persona("Moldavia", "MD", "ro-MD", listOf("ro-MD", "ro", "ru", "en"), 47.41, 28.37, 0.5, listOf(
            Estado("Chisináu", "Europe/Chisinau"), Estado("Bălți", "Europe/Chisinau"),
            Estado("Gagauzia", "Europe/Chisinau"), Estado("Transnistria", "Europe/Chisinau"))),
        Persona("Mónaco", "MC", "fr-MC", listOf("fr-MC", "fr", "en"), 43.74, 7.42, 0.02, listOf(
            Estado("Montecarlo", "Europe/Monaco"), Estado("La Condamine", "Europe/Monaco"),
            Estado("Fontvieille", "Europe/Monaco"), Estado("Mónaco-Ville", "Europe/Monaco"))),
        Persona("Mongolia", "MN", "mn-MN", listOf("mn-MN", "mn", "ru", "en"), 46.86, 103.85, 7.0, listOf(
            Estado("Ulán Bator", "Asia/Ulaanbaatar"), Estado("Erdenet", "Asia/Ulaanbaatar"),
            Estado("Hovd", "Asia/Hovd"), Estado("Choibalsan", "Asia/Choibalsan"))),
        Persona("Montenegro", "ME", "sr-ME", listOf("sr-ME", "sr", "en"), 42.71, 19.37, 0.4, listOf(
            Estado("Podgorica", "Europe/Podgorica"), Estado("Nikšić", "Europe/Podgorica"),
            Estado("Budva", "Europe/Podgorica"), Estado("Bar", "Europe/Podgorica"))),
        Persona("Mozambique", "MZ", "pt-MZ", listOf("pt-MZ", "pt", "en"), -18.67, 35.53, 4.0, listOf(
            Estado("Maputo", "Africa/Maputo"), Estado("Beira", "Africa/Maputo"),
            Estado("Nampula", "Africa/Maputo"), Estado("Matola", "Africa/Maputo"))),
        Persona("Nicaragua", "NI", "es-NI", listOf("es-NI", "es", "en"), 12.87, -85.21, 1.2, listOf(
            Estado("Managua", "America/Managua"), Estado("León", "America/Managua"),
            Estado("Masaya", "America/Managua"), Estado("Granada", "America/Managua"))),
        Persona("Nigeria", "NG", "en-NG", listOf("en-NG", "en", "ha", "yo", "ig"), 9.08, 8.68, 4.0, listOf(
            Estado("Lagos", "Africa/Lagos"), Estado("Abuya", "Africa/Lagos"),
            Estado("Kano", "Africa/Lagos"), Estado("Rivers", "Africa/Lagos"))),
        Persona("Noruega", "NO", "nb-NO", listOf("nb-NO", "nb", "en"), 60.47, 8.47, 4.0, listOf(
            Estado("Oslo", "Europe/Oslo"), Estado("Viken", "Europe/Oslo"),
            Estado("Vestland", "Europe/Oslo"), Estado("Trøndelag", "Europe/Oslo"))),
        Persona("Nueva Zelanda", "NZ", "en-NZ", listOf("en-NZ", "en", "mi"), -40.90, 174.89, 5.0, listOf(
            Estado("Auckland", "Pacific/Auckland"), Estado("Wellington", "Pacific/Auckland"),
            Estado("Canterbury", "Pacific/Auckland"), Estado("Otago", "Pacific/Auckland"),
            Estado("Islas Chatham", "Pacific/Chatham"))),
        Persona("Panamá", "PA", "es-PA", listOf("es-PA", "es", "en"), 8.54, -80.78, 0.7, listOf(
            Estado("Panamá", "America/Panama"), Estado("Colón", "America/Panama"),
            Estado("Chiriquí", "America/Panama"), Estado("Bocas del Toro", "America/Panama"))),
        Persona("Papúa Nueva Guinea", "PG", "en-PG", listOf("en-PG", "en", "tpi"), -6.31, 143.96, 4.0, listOf(
            Estado("Port Moresby", "Pacific/Port_Moresby"), Estado("Lae", "Pacific/Port_Moresby"),
            Estado("Mount Hagen", "Pacific/Port_Moresby"), Estado("Madang", "Pacific/Port_Moresby"))),
        Persona("Paraguay", "PY", "es-PY", listOf("es-PY", "es", "en"), -23.44, -58.44, 2.5, listOf(
            Estado("Asunción", "America/Asuncion"), Estado("Central", "America/Asuncion"),
            Estado("Itapúa", "America/Asuncion"), Estado("Alto Paraná", "America/Asuncion"))),
        Persona("Perú", "PE", "es-PE", listOf("es-PE", "es", "en"), -9.19, -75.02, 4.0, listOf(
            Estado("Lima", "America/Lima"), Estado("Arequipa", "America/Lima"),
            Estado("La Libertad", "America/Lima"), Estado("Cusco", "America/Lima"),
            Estado("Piura", "America/Lima"))),
        Persona("Puerto Rico", "PR", "es-PR", listOf("es-PR", "es", "en"), 18.22, -66.59, 0.3, listOf(
            Estado("San Juan", "America/Puerto_Rico"), Estado("Bayamón", "America/Puerto_Rico"),
            Estado("Ponce", "America/Puerto_Rico"), Estado("Caguas", "America/Puerto_Rico"))),
        Persona("Reino Unido", "GB", "en-GB", listOf("en-GB", "en"), 55.38, -3.44, 3.0, listOf(
            Estado("Inglaterra", "Europe/London"), Estado("Escocia", "Europe/London"),
            Estado("Gales", "Europe/London"), Estado("Irlanda del Norte", "Europe/Belfast"))),
        Persona("R. D. del Congo", "CD", "fr-CD", listOf("fr-CD", "fr", "ln", "en"), -4.04, 21.76, 7.0, listOf(
            Estado("Kinshasa", "Africa/Kinshasa"), Estado("Lubumbashi", "Africa/Lubumbashi"),
            Estado("Goma", "Africa/Lubumbashi"), Estado("Kisangani", "Africa/Lubumbashi"))),
        Persona("República Dominicana", "DO", "es-DO", listOf("es-DO", "es", "en"), 18.74, -70.16, 0.7, listOf(
            Estado("Distrito Nacional", "America/Santo_Domingo"), Estado("Santiago", "America/Santo_Domingo"),
            Estado("La Altagracia", "America/Santo_Domingo"), Estado("Puerto Plata", "America/Santo_Domingo"))),
        Persona("Ruanda", "RW", "rw-RW", listOf("rw-RW", "rw", "fr", "en"), -1.94, 29.87, 0.5, listOf(
            Estado("Kigali", "Africa/Kigali"), Estado("Butare", "Africa/Kigali"),
            Estado("Gisenyi", "Africa/Kigali"), Estado("Ruhengeri", "Africa/Kigali"))),
        Persona("San Cristóbal y Nieves", "KN", "en-KN", listOf("en-KN", "en"), 17.36, -62.78, 0.1, listOf(
            Estado("Basseterre", "America/St_Kitts"), Estado("Saint George", "America/St_Kitts"),
            Estado("Nevis", "America/St_Kitts"), Estado("Saint Paul Charlestown", "America/St_Kitts"))),
        Persona("San Vicente y las Granadinas", "VC", "en-VC", listOf("en-VC", "en"), 13.25, -61.20, 0.1, listOf(
            Estado("Kingstown", "America/St_Vincent"), Estado("Saint George", "America/St_Vincent"),
            Estado("Charlotte", "America/St_Vincent"), Estado("Grenadines", "America/St_Vincent"))),
        Persona("Santa Lucía", "LC", "en-LC", listOf("en-LC", "en"), 13.91, -60.98, 0.1, listOf(
            Estado("Castries", "America/St_Lucia"), Estado("Gros Islet", "America/St_Lucia"),
            Estado("Soufrière", "America/St_Lucia"), Estado("Vieux Fort", "America/St_Lucia"))),
        Persona("Senegal", "SN", "fr-SN", listOf("fr-SN", "fr", "wo", "en"), 14.50, -14.45, 2.0, listOf(
            Estado("Dakar", "Africa/Dakar"), Estado("Thiès", "Africa/Dakar"),
            Estado("Saint-Louis", "Africa/Dakar"), Estado("Kaolack", "Africa/Dakar"))),
        Persona("Serbia", "RS", "sr-RS", listOf("sr-RS", "sr", "en"), 44.02, 21.01, 0.8, listOf(
            Estado("Belgrado", "Europe/Belgrade"), Estado("Novi Sad", "Europe/Belgrade"),
            Estado("Niš", "Europe/Belgrade"), Estado("Kragujevac", "Europe/Belgrade"))),
        Persona("Singapur", "SG", "en-SG", listOf("en-SG", "en", "zh", "ms"), 1.35, 103.82, 0.1, listOf(
            Estado("Central", "Asia/Singapore"), Estado("Este", "Asia/Singapore"),
            Estado("Norte", "Asia/Singapore"), Estado("Oeste", "Asia/Singapore"))),
        Persona("Somalia", "SO", "so-SO", listOf("so-SO", "so", "ar", "en"), 5.15, 46.20, 5.0, listOf(
            Estado("Banadir", "Africa/Mogadishu"), Estado("Puntlandia", "Africa/Mogadishu"),
            Estado("Somalilandia", "Africa/Mogadishu"), Estado("Jubalandia", "Africa/Mogadishu"))),
        Persona("Sudáfrica", "ZA", "en-ZA", listOf("en-ZA", "en", "af", "zu"), -30.56, 22.94, 6.0, listOf(
            Estado("Gauteng", "Africa/Johannesburg"), Estado("Cabo Occidental", "Africa/Johannesburg"),
            Estado("KwaZulu-Natal", "Africa/Johannesburg"), Estado("Cabo Oriental", "Africa/Johannesburg"))),
        Persona("Sudán", "SD", "ar-SD", listOf("ar-SD", "ar", "en"), 12.86, 30.22, 7.0, listOf(
            Estado("Jartum", "Africa/Khartoum"), Estado("Omdurmán", "Africa/Khartoum"),
            Estado("Puerto Sudán", "Africa/Khartoum"), Estado("Kasala", "Africa/Khartoum"))),
        Persona("Sudán del Sur", "SS", "en-SS", listOf("en-SS", "en", "ar"), 6.88, 31.31, 4.0, listOf(
            Estado("Juba", "Africa/Juba"), Estado("Wau", "Africa/Juba"),
            Estado("Malakal", "Africa/Juba"), Estado("Yei", "Africa/Juba"))),
        Persona("Suiza", "CH", "de-CH", listOf("de-CH", "de", "fr", "it", "en"), 46.82, 8.23, 0.7, listOf(
            Estado("Zúrich", "Europe/Zurich"), Estado("Berna", "Europe/Zurich"),
            Estado("Ginebra", "Europe/Zurich"), Estado("Basilea", "Europe/Zurich"),
            Estado("Tesino", "Europe/Zurich"))),
        Persona("Surinam", "SR", "nl-SR", listOf("nl-SR", "nl", "en"), 3.92, -56.03, 2.0, listOf(
            Estado("Paramaribo", "America/Paramaribo"), Estado("Wanica", "America/Paramaribo"),
            Estado("Nickerie", "America/Paramaribo"), Estado("Commewijne", "America/Paramaribo"))),
        Persona("Tanzania", "TZ", "sw-TZ", listOf("sw-TZ", "sw", "en"), -6.37, 34.89, 5.0, listOf(
            Estado("Dar es Salaam", "Africa/Dar_es_Salaam"), Estado("Dodoma", "Africa/Dar_es_Salaam"),
            Estado("Arusha", "Africa/Dar_es_Salaam"), Estado("Mwanza", "Africa/Dar_es_Salaam"))),
        Persona("Taiwán", "TW", "zh-TW", listOf("zh-TW", "zh", "en"), 23.70, 120.96, 0.7, listOf(
            Estado("Taipéi", "Asia/Taipei"), Estado("Kaohsiung", "Asia/Taipei"),
            Estado("Taichung", "Asia/Taipei"), Estado("Tainan", "Asia/Taipei"))),
        Persona("Togo", "TG", "fr-TG", listOf("fr-TG", "fr", "en"), 8.62, 0.82, 0.8, listOf(
            Estado("Maritime", "Africa/Lome"), Estado("Kara", "Africa/Lome"),
            Estado("Centrale", "Africa/Lome"), Estado("Plateaux", "Africa/Lome"))),
        Persona("Trinidad y Tobago", "TT", "en-TT", listOf("en-TT", "en"), 10.69, -61.22, 0.4, listOf(
            Estado("Couva-Tabaquite-Talparo", "America/Port_of_Spain"),
            Estado("San Juan-Laventille", "America/Port_of_Spain"),
            Estado("Tobago", "America/Port_of_Spain"), Estado("Chaguanas", "America/Port_of_Spain"))),
        Persona("Turquía", "TR", "tr-TR", listOf("tr-TR", "tr", "en"), 38.96, 35.24, 5.0, listOf(
            Estado("Estambul", "Europe/Istanbul"), Estado("Ankara", "Europe/Istanbul"),
            Estado("Esmirna", "Europe/Istanbul"), Estado("Antalya", "Europe/Istanbul"))),
        Persona("Turkmenistán", "TM", "tk-TM", listOf("tk-TM", "tk", "ru", "en"), 38.97, 59.56, 4.0, listOf(
            Estado("Asjabad", "Asia/Ashgabat"), Estado("Türkmenabat", "Asia/Ashgabat"),
            Estado("Daşoguz", "Asia/Ashgabat"), Estado("Mary", "Asia/Ashgabat"))),
        Persona("Ucrania", "UA", "uk-UA", listOf("uk-UA", "uk", "ru", "en"), 48.38, 31.17, 4.0, listOf(
            Estado("Kiev", "Europe/Kyiv"), Estado("Leópolis", "Europe/Kyiv"),
            Estado("Odesa", "Europe/Kyiv"), Estado("Járkov", "Europe/Kyiv"))),
        Persona("Uganda", "UG", "en-UG", listOf("en-UG", "sw", "en"), 1.37, 32.29, 2.0, listOf(
            Estado("Kampala", "Africa/Kampala"), Estado("Gulu", "Africa/Kampala"),
            Estado("Mbarara", "Africa/Kampala"), Estado("Jinja", "Africa/Kampala"))),
        Persona("Uruguay", "UY", "es-UY", listOf("es-UY", "es", "en"), -32.52, -55.77, 1.5, listOf(
            Estado("Montevideo", "America/Montevideo"), Estado("Canelones", "America/Montevideo"),
            Estado("Maldonado", "America/Montevideo"), Estado("Salto", "America/Montevideo"))),
        Persona("Uzbekistán", "UZ", "uz-UZ", listOf("uz-UZ", "uz", "ru", "en"), 41.38, 64.59, 4.0, listOf(
            Estado("Taskent", "Asia/Tashkent"), Estado("Samarcanda", "Asia/Samarkand"),
            Estado("Bujará", "Asia/Samarkand"), Estado("Fergana", "Asia/Tashkent"))),
        Persona("Venezuela", "VE", "es-VE", listOf("es-VE", "es", "en"), 6.42, -66.59, 4.0, listOf(
            Estado("Distrito Capital", "America/Caracas"), Estado("Zulia", "America/Caracas"),
            Estado("Carabobo", "America/Caracas"), Estado("Miranda", "America/Caracas"),
            Estado("Lara", "America/Caracas"))),
        Persona("Vietnam", "VN", "vi-VN", listOf("vi-VN", "vi", "en"), 14.06, 108.28, 5.0, listOf(
            Estado("Hanói", "Asia/Ho_Chi_Minh"), Estado("Ciudad Ho Chi Minh", "Asia/Ho_Chi_Minh"),
            Estado("Da Nang", "Asia/Ho_Chi_Minh"), Estado("Hai Phong", "Asia/Ho_Chi_Minh"))),
        Persona("Zimbabue", "ZW", "en-ZW", listOf("en-ZW", "en", "sn"), -19.02, 29.15, 3.0, listOf(
            Estado("Harare", "Africa/Harare"), Estado("Bulawayo", "Africa/Harare"),
            Estado("Mutare", "Africa/Harare"), Estado("Gweru", "Africa/Harare")))
    )

    /**
     * Teléfonos para el User-Agent: "code" es el modelo que aparece en el UA
     * real de cada celular (verificado contra MobileModels/GSMArena/DeviceAtlas).
     * Además cada modelo trae sus datos REALES de fábrica: GPU (la que reporta
     * WebGL), núcleos y RAM. Así cada perfil es un celular DISTINTO de punta a
     * punta (UA + GPU + núcleos + RAM) y ninguno revela los del teléfono real.
     * tier 1 = gama baja, 2 = media, 3 = alta, 4 = flagship (solo se usa para
     * elegir un modelo de pantalla parecida a la del dispositivo real).
     * SIN tablets ni plegables grandes tipo Fold: solo pantalla vertical.
     */
    data class Phone(
        val brand: String,
        val name: String,
        val code: String,
        val android: IntRange,
        val tier: Int,
        val cores: Int,
        val ramGb: Int,
        val gpuVendor: String,
        val gpuRenderer: String
    )

    private val phones = listOf(
        // ---- Samsung
        Phone("Samsung", "Galaxy S24 Ultra", "SM-S928B", 14..15, 4, 8, 8, "Samsung", "Xclipse 940"),
        Phone("Samsung", "Galaxy S24+", "SM-S926B", 14..15, 4, 8, 8, "Samsung", "Xclipse 940"),
        Phone("Samsung", "Galaxy S24", "SM-S921B", 14..15, 4, 8, 8, "Samsung", "Xclipse 940"),
        Phone("Samsung", "Galaxy S23 Ultra", "SM-S918B", 13..15, 4, 8, 8, "Qualcomm", "Adreno (TM) 740"),
        Phone("Samsung", "Galaxy S23+", "SM-S916B", 13..15, 4, 8, 8, "Qualcomm", "Adreno (TM) 740"),
        Phone("Samsung", "Galaxy S23", "SM-S911B", 13..15, 4, 8, 8, "Qualcomm", "Adreno (TM) 740"),
        Phone("Samsung", "Galaxy S22 Ultra", "SM-S908B", 12..14, 4, 8, 8, "Samsung", "Xclipse 920"),
        Phone("Samsung", "Galaxy S22+", "SM-S906B", 12..14, 4, 8, 8, "Samsung", "Xclipse 920"),
        Phone("Samsung", "Galaxy S22", "SM-S901B", 12..14, 4, 8, 8, "Samsung", "Xclipse 920"),
        Phone("Samsung", "Galaxy S21 Ultra", "SM-G998B", 11..14, 4, 8, 8, "ARM", "Mali-G78"),
        Phone("Samsung", "Galaxy S21+", "SM-G996B", 11..14, 4, 8, 8, "ARM", "Mali-G78"),
        Phone("Samsung", "Galaxy S21", "SM-G991B", 11..14, 4, 8, 8, "ARM", "Mali-G78"),
        Phone("Samsung", "Galaxy Note20 Ultra", "SM-N986B", 11..13, 4, 8, 8, "ARM", "Mali-G77"),
        Phone("Samsung", "Galaxy Z Flip6", "SM-F741B", 14..15, 4, 8, 8, "Qualcomm", "Adreno (TM) 750"),
        Phone("Samsung", "Galaxy Z Flip5", "SM-F731B", 13..15, 4, 8, 8, "Qualcomm", "Adreno (TM) 740"),
        Phone("Samsung", "Galaxy A55", "SM-A556B", 14..15, 3, 8, 8, "Samsung", "Xclipse 920"),
        Phone("Samsung", "Galaxy A54", "SM-A546B", 13..15, 3, 8, 8, "ARM", "Mali-G68"),
        Phone("Samsung", "Galaxy A53", "SM-A536B", 12..14, 3, 8, 8, "ARM", "Mali-G68"),
        Phone("Samsung", "Galaxy A35", "SM-A356B", 14..15, 2, 8, 8, "ARM", "Mali-G68"),
        Phone("Samsung", "Galaxy A34", "SM-A346B", 13..15, 2, 8, 8, "ARM", "Mali-G68"),
        Phone("Samsung", "Galaxy A25", "SM-A256B", 14..15, 2, 8, 8, "ARM", "Mali-G68"),
        Phone("Samsung", "Galaxy A15", "SM-A156B", 14..15, 1, 8, 4, "ARM", "Mali-G57"),
        Phone("Samsung", "Galaxy A14", "SM-A146B", 13..14, 1, 8, 4, "ARM", "Mali-G68"),
        Phone("Samsung", "Galaxy A24", "SM-A245F", 13..14, 2, 8, 4, "ARM", "Mali-G57"),
        Phone("Samsung", "Galaxy A05", "SM-A055F", 13..14, 1, 8, 4, "ARM", "Mali-G52"),
        Phone("Samsung", "Galaxy M34", "SM-M346B2", 13..14, 2, 8, 8, "ARM", "Mali-G68"),
        // ---- Xiaomi / POCO
        Phone("Xiaomi", "Xiaomi 14", "23127PN0CG", 14..15, 4, 8, 8, "Qualcomm", "Adreno (TM) 750"),
        Phone("Xiaomi", "Xiaomi 13T Pro", "23078PND5G", 13..14, 4, 8, 8, "ARM", "Immortalis-G715"),
        Phone("Xiaomi", "Xiaomi 12", "2201123G", 12..14, 4, 8, 8, "Qualcomm", "Adreno (TM) 730"),
        Phone("Xiaomi", "Xiaomi 12 Lite", "2203129G", 12..14, 3, 8, 8, "Qualcomm", "Adreno (TM) 642L"),
        Phone("Xiaomi", "Xiaomi 11T", "21081111RG", 11..13, 3, 8, 8, "ARM", "Mali-G77"),
        Phone("Xiaomi", "Mi 11 Lite", "M2101K9AG", 11..13, 2, 8, 8, "Qualcomm", "Adreno (TM) 642L"),
        Phone("Xiaomi", "Redmi Note 13 Pro", "2312DRA50G", 13..15, 3, 8, 8, "Qualcomm", "Adreno (TM) 710"),
        Phone("Xiaomi", "Redmi Note 12", "23021RAAEG", 13..14, 2, 8, 4, "Qualcomm", "Adreno (TM) 610"),
        Phone("Xiaomi", "Redmi Note 11", "2201117TY", 11..13, 2, 8, 4, "Qualcomm", "Adreno (TM) 610"),
        Phone("Xiaomi", "Redmi 12", "23053RN02A", 13..14, 1, 8, 4, "ARM", "Mali-G52"),
        Phone("Xiaomi", "Redmi 10 2022", "21121119SG", 11..13, 1, 8, 4, "ARM", "Mali-G52"),
        Phone("Xiaomi", "POCO X6 Pro", "2311DRK48G", 14..15, 3, 8, 8, "ARM", "Mali-G615"),
        Phone("Xiaomi", "POCO F5", "23049PCD8G", 13..14, 3, 8, 8, "Qualcomm", "Adreno (TM) 710"),
        Phone("Xiaomi", "POCO X5", "22111317PG", 12..14, 2, 8, 8, "Qualcomm", "Adreno (TM) 619"),
        Phone("Xiaomi", "POCO M5s", "22071119PG", 12..13, 1, 8, 4, "ARM", "Mali-G76"),
        // ---- Motorola (en el UA va el nombre comercial)
        Phone("Motorola", "moto g84 5G", "moto g84 5G", 13..14, 2, 8, 8, "Qualcomm", "Adreno (TM) 619"),
        Phone("Motorola", "moto g34 5G", "moto g34 5G", 13..14, 1, 8, 4, "Qualcomm", "Adreno (TM) 619"),
        Phone("Motorola", "moto g23", "moto g23", 13..13, 1, 8, 4, "ARM", "Mali-G52"),
        Phone("Motorola", "moto g13", "moto g13", 13..13, 1, 8, 4, "ARM", "Mali-G52"),
        Phone("Motorola", "moto edge 40", "moto edge 40", 13..14, 3, 8, 8, "ARM", "Mali-G77"),
        Phone("Motorola", "moto edge 30", "moto edge 30", 12..14, 3, 8, 8, "Qualcomm", "Adreno (TM) 642L"),
        Phone("Motorola", "moto g(60)", "moto g(60)", 11..12, 1, 8, 8, "Qualcomm", "Adreno (TM) 618"),
        Phone("Motorola", "moto g(30)", "moto g(30)", 11..12, 1, 8, 4, "Qualcomm", "Adreno (TM) 610"),
        // ---- Google (en el UA va el nombre comercial)
        Phone("Google", "Pixel 9 Pro", "Pixel 9 Pro", 14..15, 4, 8, 8, "ARM", "Mali-G715"),
        Phone("Google", "Pixel 9", "Pixel 9", 14..15, 4, 8, 8, "ARM", "Mali-G715"),
        Phone("Google", "Pixel 8 Pro", "Pixel 8 Pro", 14..15, 4, 8, 8, "ARM", "Mali-G715"),
        Phone("Google", "Pixel 8", "Pixel 8", 14..15, 4, 8, 8, "ARM", "Mali-G715"),
        Phone("Google", "Pixel 7a", "Pixel 7a", 13..14, 3, 8, 8, "ARM", "Mali-G710"),
        Phone("Google", "Pixel 7", "Pixel 7", 13..14, 3, 8, 8, "ARM", "Mali-G710"),
        Phone("Google", "Pixel 6a", "Pixel 6a", 12..14, 3, 8, 8, "ARM", "Mali-G78"),
        Phone("Google", "Pixel 6", "Pixel 6", 12..14, 3, 8, 8, "ARM", "Mali-G78"),
        // ---- OnePlus
        Phone("OnePlus", "OnePlus 12", "CPH2581", 14..15, 4, 8, 8, "Qualcomm", "Adreno (TM) 750"),
        Phone("OnePlus", "OnePlus 11", "CPH2449", 13..14, 4, 8, 8, "Qualcomm", "Adreno (TM) 740"),
        Phone("OnePlus", "OnePlus Nord 3", "CPH2493", 13..14, 3, 8, 8, "ARM", "Mali-G710"),
        Phone("OnePlus", "OnePlus Nord CE 3 Lite", "CPH2467", 13..13, 2, 8, 8, "Qualcomm", "Adreno (TM) 619"),
        Phone("OnePlus", "OnePlus 10 Pro", "NE2213", 12..14, 4, 8, 8, "Qualcomm", "Adreno (TM) 730"),
        Phone("OnePlus", "OnePlus 9 Pro", "LE2123", 12..13, 4, 8, 8, "Qualcomm", "Adreno (TM) 660"),
        // ---- Honor
        Phone("Honor", "Honor 90", "REA-NX9", 13..14, 3, 8, 8, "Qualcomm", "Adreno (TM) 662"),
        Phone("Honor", "Honor 70", "FNE-NX9", 12..13, 3, 8, 8, "Qualcomm", "Adreno (TM) 642L"),
        Phone("Honor", "Honor X9b", "ALI-NX1", 13..14, 2, 8, 8, "Qualcomm", "Adreno (TM) 719"),
        Phone("Honor", "Honor Magic5 Lite", "RMO-NX1", 12..13, 2, 8, 8, "Qualcomm", "Adreno (TM) 619"),
        // ---- Huawei
        Phone("Huawei", "P30 Pro", "VOG-L29", 10..12, 3, 8, 8, "ARM", "Mali-G76"),
        Phone("Huawei", "P40 Lite", "JNY-LX1", 10..12, 2, 8, 4, "ARM", "Mali-G52"),
        Phone("Huawei", "nova 9", "NAM-LX9", 11..12, 2, 8, 8, "Qualcomm", "Adreno (TM) 642L"),
        Phone("Huawei", "P50 Pro", "JAD-LX9", 11..12, 4, 8, 8, "ARM", "Mali-G78"),
        // ---- Oppo
        Phone("Oppo", "Reno8 5G", "CPH2359", 12..14, 3, 8, 8, "ARM", "Mali-G77"),
        Phone("Oppo", "A78 5G", "CPH2495", 13..13, 2, 8, 4, "ARM", "Mali-G57"),
        Phone("Oppo", "A54", "CPH2239", 11..13, 2, 8, 4, "Imagination Technologies", "PowerVR Rogue GE8320"),
        Phone("Oppo", "Find X5 Pro", "CPH2305", 12..14, 4, 8, 8, "Qualcomm", "Adreno (TM) 660"),
        Phone("Oppo", "Reno11 F", "CPH2603", 14..15, 3, 8, 8, "ARM", "Mali-G68"),
        // ---- vivo
        Phone("Vivo", "vivo Y27", "V2249", 13..13, 1, 8, 4, "ARM", "Mali-G52"),
        Phone("Vivo", "vivo Y22", "V2207", 12..13, 1, 8, 4, "ARM", "Mali-G52"),
        Phone("Vivo", "vivo X90", "V2218", 13..14, 4, 8, 8, "ARM", "Immortalis-G715"),
        Phone("Vivo", "vivo Y21", "V2111", 11..12, 1, 8, 4, "Imagination Technologies", "PowerVR Rogue GE8320"),
        // ---- realme
        Phone("Realme", "realme 11 Pro+", "RMX3741", 13..14, 3, 8, 8, "ARM", "Mali-G68"),
        Phone("Realme", "realme 12 Pro", "RMX3842", 14..15, 3, 8, 8, "Qualcomm", "Adreno (TM) 719"),
        Phone("Realme", "realme 9 Pro+", "RMX3393", 12..13, 3, 8, 8, "ARM", "Mali-G68"),
        Phone("Realme", "realme C55", "RMX3710", 13..13, 1, 8, 8, "ARM", "Mali-G52"),
        // ---- Tecno
        Phone("Tecno", "Camon 20", "CK6n", 13..14, 2, 8, 8, "ARM", "Mali-G52"),
        Phone("Tecno", "Spark 10", "KJ6", 13..13, 1, 8, 4, "Imagination Technologies", "PowerVR Rogue GE8320"),
        // ---- Infinix
        Phone("Infinix", "Note 30", "X6833", 13..13, 2, 8, 8, "ARM", "Mali-G57"),
        Phone("Infinix", "Hot 12", "X6817", 12..12, 1, 8, 4, "ARM", "Mali-G52"),
        Phone("Infinix", "Note 12 G96", "X6763", 12..13, 2, 8, 8, "ARM", "Mali-G57"),
        // ---- Sony
        Phone("Sony", "Xperia 10 IV", "XQ-CC54", 12..13, 2, 8, 8, "Qualcomm", "Adreno (TM) 619"),
        Phone("Sony", "Xperia 10 V", "XQ-CQ54", 13..14, 2, 8, 8, "Qualcomm", "Adreno (TM) 619"),
        Phone("Sony", "Xperia 1 III", "XQ-BC72", 11..13, 4, 8, 8, "Qualcomm", "Adreno (TM) 660"),
        // ---- TCL (en el UA va el código interno)
        Phone("TCL", "TCL 40 SE", "T610K", 13..13, 1, 8, 4, "Imagination Technologies", "PowerVR Rogue GE8320"),
        // ---- ZTE
        Phone("ZTE", "Axon 30 5G", "A2322", 11..12, 3, 8, 8, "Qualcomm", "Adreno (TM) 650"),
        // ---- Nokia (en el UA va el nombre comercial)
        Phone("Nokia", "Nokia G22", "Nokia G22", 13..14, 1, 8, 4, "ARM", "Mali-G57"),
        // ---- LG
        Phone("LG", "LG Velvet", "LM-G910", 11..13, 3, 8, 8, "Qualcomm", "Adreno (TM) 650"),
        Phone("LG", "LG K52", "LM-K520", 10..11, 1, 8, 4, "Imagination Technologies", "PowerVR Rogue GE8320")
    )

    /** Chrome solo reporta RAM en potencias de 2 (tope 8): aproxima la del modelo. */
    private fun memBucket(gb: Int): Int = when {
        gb >= 6 -> 8
        gb >= 3 -> 4
        else -> 2
    }

    private fun screenOf(tier: Int): Pair<Int, Int> = when (tier) {
        4 -> 384 to 832
        3 -> 393 to 851
        2 -> 360 to 800
        else -> 360 to 780
    }

    private fun normalize(s: String): String =
        Normalizer.normalize(s.trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()

    private fun personaByName(country: String?): Persona? {
        if (country.isNullOrBlank()) return null
        val q = normalize(country)
        return personas.firstOrNull { normalize(it.country) == q }
            ?: personas.firstOrNull { normalize(it.country).contains(q) }
    }

    fun isKnownCountry(country: String?): Boolean = personaByName(country) != null

    fun statesOf(country: String?): List<String> =
        personaByName(country)?.states?.map { it.nombre } ?: emptyList()

    /** Zona horaria del estado pedido (o null si el país/estado no existe). */
    fun timezoneOf(country: String?, state: String?): String? =
        personaByName(country)?.states?.firstOrNull { it.nombre == state }?.tz

    /** Elige el teléfono de pantalla más parecida a la real (±40 px CSS). */
    private fun pickPhone(realScreenW: Int, rnd: Random): Phone {
        val pool = phones.filter { abs(screenOf(it.tier).first - realScreenW) <= 40 }
        if (pool.isNotEmpty()) return pool.random(rnd)
        return phones.minByOrNull { abs(screenOf(it.tier).first - realScreenW) } ?: phones.first()
    }

    /**
     * Huella COHERENTE de punta a punta: pantalla y densidad son las REALES
     * del dispositivo (fingirlas contradice al layout real de la pagina y es
     * la senal de bot que prendia Cloudflare en la v2.5). El resto del
     * dispositivo (modelo del UA, GPU, nucleos y RAM) es el del MODELO
     * elegido: cada perfil es un celular distinto y ninguno revela los
     * datos del telefono real, que eran iguales en todos los perfiles y
     * los enlazaba entre si. El pais se finge en idioma, zona horaria y
     * ubicacion.
     *
     * @param state estado/provincia elegido (si existe en el pais): se toma
     *        directo, sin sorteos.
     */
    fun generate(
        blockWebRtc: Boolean,
        realUserAgent: String,
        screenW: Int,
        screenH: Int,
        dpr: Double,
        realCores: Int,
        realRamBytes: Long,
        country: String? = null,
        state: String? = null
    ): Fingerprint {
        val rnd = Random(System.nanoTime())
        val persona = personaByName(country) ?: personas.random(rnd)
        val estado = persona.states.firstOrNull { it.nombre == state }
            ?: persona.states.random(rnd)
        val phone = pickPhone(screenW.coerceAtLeast(1), rnd)
        val androidVer = phone.android.random(rnd)
        // deviceMemory: Chrome solo reporta potencias de 2 (tope 8): se
        // aproxima la RAM del MODELO del perfil. La del telefono real no se
        // usa: era identica en todos los perfiles y los enlazaba entre si.
        val deviceMemory = memBucket(phone.ramGb)
        return Fingerprint(
            userAgent = buildUserAgent(realUserAgent, phone, androidVer),
            platform = "",   // no se finge: el valor real es el correcto
            locale = estado.locale ?: persona.locale,
            languages = estado.langs ?: persona.langs,
            screenW = screenW.coerceAtLeast(1),
            screenH = screenH.coerceAtLeast(1),
            dpr = if (dpr > 0.0) dpr else 1.0,
            timezone = estado.tz,
            webglVendor = phone.gpuVendor,
            webglRenderer = phone.gpuRenderer,
            hardwareConcurrency = phone.cores.coerceAtLeast(1),
            deviceMemory = deviceMemory,
            maxTouchPoints = 5,
            canvasSeed = rnd.nextInt(1, 999999),
            blockWebRtc = blockWebRtc,
            deviceBrand = phone.brand,
            deviceModel = phone.name,
            state = estado.nombre,
            country = persona.country,
            geoLat = jitter(persona.lat, persona.radius, rnd).coerceIn(-90.0, 90.0),
            geoLon = jitter(persona.lon, persona.radius, rnd).coerceIn(-180.0, 180.0)
        )
    }

    private fun jitter(v: Double, r: Double, rnd: Random): Double =
        v + (rnd.nextDouble() * 2 - 1) * r

    /**
     * Mantiene la pantalla y densidad REALES del dispositivo y re-sortea el
     * modelo: el nuevo UA viene con la GPU, nucleos y RAM del nuevo modelo,
     * la semilla de canvas y la ubicación, alineando zona horaria e idioma
     * al estado. Sirve para que perfiles viejos adopten los datos por
     * modelo de la v2.11.
     */
    fun reseed(fp: Fingerprint): Fingerprint {
        val rnd = Random(System.nanoTime())
        val persona = personaByName(fp.country) ?: personas.first()
        val estado = persona.states.firstOrNull { it.nombre == fp.state } ?: persona.states.random(rnd)
        val phone = pickPhone(fp.screenW, rnd)
        return fp.copy(
            userAgent = buildUserAgent(fp.userAgent, phone, phone.android.random(rnd)),
            deviceBrand = phone.brand,
            deviceModel = phone.name,
            hardwareConcurrency = phone.cores.coerceAtLeast(1),
            deviceMemory = memBucket(phone.ramGb),
            webglVendor = phone.gpuVendor,
            webglRenderer = phone.gpuRenderer,
            canvasSeed = rnd.nextInt(1, 999999),
            state = estado.nombre,
            timezone = estado.tz,
            locale = estado.locale ?: persona.locale,
            languages = estado.langs ?: persona.langs,
            geoLat = jitter(persona.lat, persona.radius, rnd).coerceIn(-90.0, 90.0),
            geoLon = jitter(persona.lon, persona.radius, rnd).coerceIn(-180.0, 180.0)
        )
    }

    fun buildUserAgent(realUserAgent: String, phone: Phone, androidVer: Int): String {
        val chrome = Regex("Chrome/(\\d+)").find(realUserAgent)?.groupValues?.get(1) ?: "131"
        return "Mozilla/5.0 (Linux; Android $androidVer; ${phone.code}) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chrome.0.0.0 Mobile Safari/537.36"
    }

    fun fallback(): Fingerprint = Fingerprint(
        userAgent = "Mozilla/5.0 (Linux; Android 14; SM-S911B) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
        platform = "Linux armv8l",
        locale = "es-AR",
        languages = listOf("es-AR", "es", "en"),
        screenW = 393,
        screenH = 851,
        dpr = 2.75,
        timezone = "America/Argentina/Buenos_Aires",
        webglVendor = "Qualcomm",
        webglRenderer = "Adreno (TM) 740",
        hardwareConcurrency = 8,
        deviceMemory = 8,
        maxTouchPoints = 5,
        canvasSeed = 123456,
        blockWebRtc = true,
        deviceBrand = "Samsung",
        deviceModel = "Galaxy S23",
        state = "Buenos Aires",
        country = "Argentina",
        geoLat = -34.60,
        geoLon = -58.38
    )

    fun nameFor(fp: Fingerprint): String {
        val p = personaFor(fp)
        val state = p.states.firstOrNull { it.nombre == fp.state }?.nombre
            ?: p.states.firstOrNull()?.nombre
            ?: ""
        return if (state.isEmpty()) p.country else p.country + " - " + state
    }

    private fun personaFor(fp: Fingerprint): Persona =
        personaByName(fp.country)
            ?: personas.firstOrNull { p ->
                p.locale == fp.locale || p.states.any { it.locale == fp.locale }
            }
            ?: personas.first()

    fun countryOf(fp: Fingerprint): String = personaFor(fp).country

    private fun flagOf(iso: String): String {
        if (iso.length != 2) return ""
        val base = 0x1F1E6 - 'A'.code
        return String(Character.toChars(base + iso[0].uppercaseChar().code)) +
            String(Character.toChars(base + iso[1].uppercaseChar().code))
    }

    fun countries(): List<Pais> = personas
        .map { Pais(it.country, it.iso, flagOf(it.iso)) }
        .sortedWith(compareBy(java.text.Collator.getInstance(java.util.Locale("es"))) { it.nombre })
}
