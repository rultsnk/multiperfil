package com.wrs.multiperfil.web

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import androidx.core.app.NotificationCompat
import com.wrs.multiperfil.R
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/**
 * Motor de descargas del perfil. Baja el archivo DESDE EL MISMO PERFIL:
 * sale por el mismo proxy del perfil (mismo país, misma IP) y viaja con
 * las mismas cookies de sesión del WebView, así el servidor ve a la misma
 * "persona" que está navegando.
 *
 * Guarda en Descargas del sistema (MediaStore) y avisa con una notificación
 * con progreso; al terminar, tocar la notificación abre el archivo.
 */
object DownloadEngine {

    /** Tope para descargas blob:/data: (van por memoria como data URL). */
    const val MAX_DATA_URL = 48_000_000

    private const val CHANNEL = "descargas"
    private val nextId = AtomicInteger(20)

    // ------------------------------------------------------------------ descarga HTTP

    /**
     * @param proxyPort puerto local del puente del perfil (-1 = sin proxy).
     *                  Las descargas TAMBIÉN salen por el proxy del perfil.
     */
    fun download(
        context: Context,
        proxyPort: Int,
        url: String,
        userAgent: String,
        contentDisposition: String?,
        mimetype: String?
    ) {
        val nm = notifications(context)
        val notifId = nextId.incrementAndGet()
        val fileName = guessFileName(url, contentDisposition, mimetype)
        notifyStart(context, nm, notifId, fileName)
        try {
            val proxy = if (proxyPort > 0)
                Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", proxyPort))
            else Proxy.NO_PROXY

            var current = url
            var conn: HttpURLConnection? = null
            var mime = mimetype ?: ""
            for (hop in 0..4) {
                val c = URL(current).openConnection(proxy) as HttpURLConnection
                conn = c
                c.connectTimeout = 20000
                c.readTimeout = 60000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", userAgent)
                c.setRequestProperty("Accept", "*/*")
                // Mismas cookies de sesión que el WebView del perfil.
                try {
                    CookieManager.getInstance().getCookie(current)?.let {
                        c.setRequestProperty("Cookie", it)
                    }
                } catch (e: Exception) {
                }
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    if (loc.isNullOrBlank()) throw IOException("Redirección sin destino")
                    current = URL(URL(current), loc).toString()
                    continue
                }
                if (code != 200) throw IOException("HTTP $code")
                val ct = c.contentType
                if (mime.isBlank() && !ct.isNullOrBlank()) {
                    mime = ct.substringBefore(';').trim()
                }
                if (mime.isBlank()) mime = "application/octet-stream"

                val total = c.contentLengthLong
                val input = c.inputStream ?: throw IOException("Sin contenido")
                val (uri, out) = createTarget(context, fileName, mime)
                try {
                    copyWithProgress(input, out, total) { done ->
                        notifyProgress(context, nm, notifId, fileName, done, total)
                    }
                    finishPending(context, uri)
                    notifyDone(context, nm, notifId, fileName, mime, uri)
                } finally {
                    try { input.close() } catch (e: Exception) {}
                    try { out.close() } catch (e: Exception) {}
                    try { c.disconnect() } catch (e: Exception) {}
                }
                return
            }
            throw IOException("Demasiadas redirecciones")
        } catch (e: Exception) {
            notifyFail(context, nm, notifId, fileName)
        }
    }

    // ------------------------------------------------------------------ descarga data:/blob:

    /** Limpia un nombre de archivo: sin rutas, sin caracteres raros, sin puntos iniciales. */
    fun sanitizeName(raw: String): String {
        var n = raw.substringBefore('?')
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
            .trim()
            .trimStart('.')
        if (n.isBlank()) n = "descarga"
        return n.take(120)
    }

    /** Guarda un data URL (así llegan las descargas blob: de las páginas). */
    fun downloadDataUrl(context: Context, fileName: String, dataUrl: String) {
        val safeName = sanitizeName(fileName)
        val nm = notifications(context)
        val notifId = nextId.incrementAndGet()
        notifyStart(context, nm, notifId, safeName)
        try {
            val comma = dataUrl.indexOf(',')
            if (comma < 0 || !dataUrl.startsWith("data:", true)) {
                throw IOException("data URL inválida")
            }
            val header = dataUrl.substring(5, comma)
            val payload = dataUrl.substring(comma + 1)
            if (payload.length > MAX_DATA_URL) throw IOException("Archivo demasiado grande")
            val bytes = if (header.contains("base64", true)) {
                android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
            } else {
                payload.toByteArray(Charsets.UTF_8)
            }
            val mime = header.substringBefore(';').trim()
                .ifBlank { "application/octet-stream" }
            val (uri, out) = createTarget(context, safeName, mime)
            try {
                out.write(bytes)
                out.flush()
                finishPending(context, uri)
                notifyDone(context, nm, notifId, safeName, mime, uri)
            } finally {
                try { out.close() } catch (e: Exception) {}
            }
        } catch (e: Exception) {
            notifyFail(context, nm, notifId, safeName)
        }
    }

    // ------------------------------------------------------------------ destino

    /** Crea el archivo destino: MediaStore (API 29+) o carpeta de la app (API 28). */
    private fun createTarget(
        context: Context,
        name: String,
        mime: String
    ): Pair<Uri?, OutputStream> {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
            ) ?: throw IOException("No se pudo crear el archivo")
            val out = context.contentResolver.openOutputStream(uri)
                ?: throw IOException("No se pudo abrir el archivo")
            return uri to out
        }
        // API 28: carpeta propia de la app (no requiere permisos).
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
            "MultiPerfil"
        )
        if (!dir.exists()) dir.mkdirs()
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "bin")
        var f = File(dir, name)
        var i = 1
        while (f.exists()) {
            f = File(dir, base + "_" + i + "." + ext)
            i++
        }
        return null to FileOutputStream(f)
    }

    private fun finishPending(context: Context, uri: Uri?) {
        if (uri == null || Build.VERSION.SDK_INT < 29) return
        try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            context.contentResolver.update(uri, values, null, null)
        } catch (e: Exception) {
        }
    }

    private fun copyWithProgress(
        input: InputStream,
        out: OutputStream,
        total: Long,
        onProgress: (Long) -> Unit
    ) {
        val buf = ByteArray(16384)
        var done = 0L
        var lastNotif = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            done += n
            if (done - lastNotif >= 512 * 1024) {
                lastNotif = done
                onProgress(done)
            }
        }
        out.flush()
    }

    // ------------------------------------------------------------------ nombre de archivo

    /** Nombre a partir del Content-Disposition, la URL o el mimetype. */
    fun guessFileName(url: String, contentDisposition: String?, mimetype: String?): String {
        var name: String? = null
        if (!contentDisposition.isNullOrBlank()) {
            val star = Regex("filename\\*=(?:UTF-8|utf-8)''([^;]+)", RegexOption.IGNORE_CASE)
                .find(contentDisposition)
            if (star != null) name = try {
                Uri.decode(star.groupValues[1].trim())
            } catch (e: Exception) {
                star.groupValues[1].trim()
            }
            if (name.isNullOrBlank()) {
                val q = Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE)
                    .find(contentDisposition)
                if (q != null) name = q.groupValues[1].trim()
            }
        }
        if (name.isNullOrBlank()) {
            val seg = try {
                Uri.parse(url).lastPathSegment
            } catch (e: Exception) {
                null
            }
            if (!seg.isNullOrBlank()) {
                name = try {
                    Uri.decode(seg)
                } catch (e: Exception) {
                    seg
                }
            }
        }
        if (name.isNullOrBlank()) name = "descarga"
        name = sanitizeName(name)
        // Sin extensión conocida: se deduce del mimetype (mp4, pdf, zip...).
        if (!name.contains('.')) {
            val ext = when (mimetype?.substringBefore(';')?.trim()?.lowercase()) {
                "video/mp4" -> ".mp4"
                "video/webm" -> ".webm"
                "video/quicktime" -> ".mov"
                "application/pdf" -> ".pdf"
                "application/zip" -> ".zip"
                "image/jpeg" -> ".jpg"
                "image/png" -> ".png"
                "image/webp" -> ".webp"
                "text/plain" -> ".txt"
                "text/csv" -> ".csv"
                else -> ""
            }
            if (ext.isNotEmpty()) name += ext
        }
        return name
    }

    // ------------------------------------------------------------------ notificaciones

    private fun notifications(context: Context): NotificationManager {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try {
            val ch = NotificationChannel(
                CHANNEL,
                context.getString(R.string.open_downloads),
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(ch)
        } catch (e: Exception) {
        }
        return nm
    }

    private fun notifyStart(
        context: Context, nm: NotificationManager, id: Int, name: String
    ) {
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(name)
            .setContentText("…")
            .setProgress(100, 0, true)
            .setOngoing(true)
            .build()
        nm.notify(id, n)
    }

    private fun notifyProgress(
        context: Context, nm: NotificationManager,
        id: Int, name: String, done: Long, total: Long
    ) {
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(name)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (total > 0) {
            val pct = ((done * 100) / total).toInt().coerceIn(0, 100)
            builder.setProgress(100, pct, false)
            builder.setContentText(human(done) + " / " + human(total))
        } else {
            builder.setProgress(0, 0, true)
            builder.setContentText(human(done))
        }
        nm.notify(id, builder.build())
    }

    private fun notifyDone(
        context: Context, nm: NotificationManager, id: Int,
        name: String, mime: String, uri: Uri?
    ) {
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(context.getString(R.string.download_complete))
            .setContentText(name)
            .setAutoCancel(true)
        if (uri != null) {
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_ACTIVITY_NEW_TASK
                    )
                }
                val pi = PendingIntent.getActivity(
                    context, id, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.setContentIntent(pi)
            } catch (e: Exception) {
            }
        }
        nm.notify(id, builder.build())
    }

    private fun notifyFail(
        context: Context, nm: NotificationManager, id: Int, name: String
    ) {
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(context.getString(R.string.download_failed))
            .setContentText(name)
            .setAutoCancel(true)
            .build()
        nm.notify(id, n)
    }

    private fun human(bytes: Long): String {
        if (bytes >= 1L shl 30) return String.format("%.1f GB", bytes / 1073741824.0)
        if (bytes >= 1L shl 20) return String.format("%.1f MB", bytes / 1048576.0)
        if (bytes >= 1024) return (bytes / 1024).toString() + " KB"
        return bytes.toString() + " B"
    }
}
