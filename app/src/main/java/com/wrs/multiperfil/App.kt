package com.wrs.multiperfil

import android.app.Application
import android.webkit.WebView

/**
 * Application de MultiPerfil.
 *
 * Corre en TODOS los procesos de la app (el principal y los 6 slots
 * :web0..:web5). En cada slot fija el directorio de datos del WebView
 * ANTES de que se toque un solo WebView en ese proceso: así las cookies,
 * el storage y la caché de cada slot viven en app_webview_slotN y nunca
 * se mezclan entre perfiles.
 *
 * setDataDirectorySuffix solo puede llamarse una vez por proceso, y debe
 * ser antes de crear cualquier WebView: por eso vive acá y no en la
 * actividad (si Android recrea la actividad, una segunda llamada desde
 * onCreate tiraría IllegalStateException y la pantalla quedaba en negro).
 */
class App : Application() {

    override fun onCreate() {
        super.onCreate()
        // getProcessName() existe desde API 28 (minSdk de la app).
        val process = getProcessName()
        val m = Regex(":web(\\d+)$").find(process)
        if (m != null) {
            try {
                WebView.setDataDirectorySuffix("slot" + m.groupValues[1])
            } catch (e: Exception) {
                // Ya estaba fijado: no debería pasar, el Application corre
                // primero en cada proceso.
            }
        }
    }
}
