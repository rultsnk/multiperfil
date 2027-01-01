package com.wrs.multiperfil.web

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Puente local: WebView -> http://127.0.0.1:<puerto> -> proxy upstream.
 * Soporta upstream SOCKS5 (con o sin usuario/contraseña) y HTTP CONNECT
 * (con autenticación Basic). Así cada perfil usa su propio proxy aunque
 * WebView solo acepte proxies HTTP sin credenciales.
 */
class LocalProxyBridge(
    private val upstreamHost: String,
    private val upstreamPort: Int,
    private val user: String,
    private val pass: String,
    private val isSocks: Boolean
) {
    private var server: ServerSocket? = null
    private val running = AtomicBoolean(false)

    val port: Int get() = server?.localPort ?: -1

    fun start() {
        server = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        running.set(true)
        Thread {
            while (running.get()) {
                val client = try {
                    server?.accept() ?: break
                } catch (e: Exception) {
                    break
                }
                Thread { handle(client) }.apply {
                    isDaemon = true
                    start()
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running.set(false)
        try { server?.close() } catch (e: Exception) {}
    }

    private fun handle(client: Socket) {
        try {
            client.tcpNoDelay = true
            val input = client.getInputStream()
            val (lines, leftover) = readRequestHead(input) ?: return close(client)
            val first = lines.firstOrNull() ?: return close(client)
            val parts = first.split(" ")
            if (parts.size < 3) return close(client)

            if (parts[0].equals("CONNECT", true)) {
                val target = parts[1]
                val host: String
                val port: Int
                if (target.startsWith("[")) {
                    val end = target.indexOf(']')
                    if (end < 0) return close(client)
                    host = target.substring(1, end)
                    port = target.substring(end + 1).removePrefix(":").toIntOrNull() ?: 443
                } else {
                    host = target.substringBefore(":")
                    port = target.substringAfter(":", "443").toIntOrNull() ?: 443
                }
                val upstream = connectUpstream(host, port) ?: return respond502(client)
                respond200(client)
                upstream.getOutputStream().apply {
                    if (leftover.isNotEmpty()) write(leftover)
                    flush()
                }
                pump(client, upstream)
            } else {
                // Petición absoluta (proxy HTTP): "GET http://host/path HTTP/1.1"
                val uri = try { URI(parts[1]) } catch (e: Exception) { return close(client) }
                val hostHeader = lines.firstOrNull { it.startsWith("Host:", true) }
                    ?.substringAfter(':')?.trim()
                val host = hostHeader ?: uri.host ?: return close(client)
                val port = uri.port.takeIf { it >= 0 } ?: 80
                val upstream = connectUpstream(host, port) ?: return respond502(client)

                val path = (uri.rawPath?.ifEmpty { "/" } ?: "/") +
                    (uri.rawQuery?.let { "?$it" } ?: "")
                val kept = lines.drop(1).filter {
                    !it.startsWith("Proxy-Connection:", true) &&
                    !it.startsWith("Proxy-Authorization:", true) &&
                    !it.startsWith("Connection:", true)
                }
                val head = (listOf("${parts[0]} $path ${parts[2]}") + kept +
                    listOf("Connection: close")).joinToString("\r\n") + "\r\n"
                upstream.getOutputStream().apply {
                    write(head.toByteArray(Charsets.ISO_8859_1))
                    if (leftover.isNotEmpty()) write(leftover)
                    flush()
                }
                pump(client, upstream)
            }
        } catch (e: Exception) {
            close(client)
        }
    }

    /** Lee el encabezado HTTP y cualquier byte del cuerpo que ya haya llegado. */
    private fun readRequestHead(input: InputStream): Pair<List<String>, ByteArray>? {
        val out = ByteArrayOutputStream()
        val tmp = ByteArray(4096)
        while (out.size() < (1 shl 20)) {
            val n = input.read(tmp)
            if (n <= 0) return null
            out.write(tmp, 0, n)
            val s = out.toString("ISO-8859-1")
            val idx = s.indexOf("\r\n\r\n")
            if (idx >= 0) {
                val bytes = out.toByteArray()
                return Pair(
                    s.substring(0, idx).split("\r\n"),
                    bytes.copyOfRange(idx + 4, bytes.size)
                )
            }
        }
        return null
    }

    private fun connectUpstream(host: String, port: Int): Socket? {
        return try {
            val sock = Socket(upstreamHost, upstreamPort)
            sock.tcpNoDelay = true
            val ok = if (isSocks) socks5Connect(sock, host, port) else httpConnect(sock, host, port)
            if (ok) sock else { close(sock); null }
        } catch (e: Exception) {
            null
        }
    }

    private fun socks5Connect(sock: Socket, host: String, port: Int): Boolean {
        val inp = sock.getInputStream()
        val out = sock.getOutputStream()
        val hasAuth = user.isNotEmpty() || pass.isNotEmpty()
        out.write(if (hasAuth) byteArrayOf(0x05, 0x02, 0x00, 0x02) else byteArrayOf(0x05, 0x01, 0x00))
        out.flush()
        if (inp.read() != 0x05) return false
        val method = inp.read()
        if (method == 0x02) {
            val u = user.toByteArray(Charsets.UTF_8)
            val p = pass.toByteArray(Charsets.UTF_8)
            out.write(byteArrayOf(0x01, u.size.toByte()))
            out.write(u)
            out.write(p.size)
            out.write(p)
            out.flush()
            if (inp.read() != 0x01 || inp.read() != 0x00) return false
        } else if (method != 0x00) {
            return false
        }
        val hb = host.toByteArray(Charsets.UTF_8)
        out.write(byteArrayOf(0x05, 0x01, 0x00, 0x03, hb.size.toByte()))
        out.write(hb)
        out.write(byteArrayOf((port ushr 8).toByte(), port.toByte()))
        out.flush()
        if (inp.read() != 0x05) return false
        if (inp.read() != 0x00) return false
        inp.read() // RSV
        when (inp.read()) { // ATYP
            0x01 -> skip(inp, 4)
            0x03 -> skip(inp, inp.read())
            0x04 -> skip(inp, 16)
            else -> return false
        }
        skip(inp, 2)
        return true
    }

    private fun httpConnect(sock: Socket, host: String, port: Int): Boolean {
        val authority = if (host.contains(':')) "[$host]:$port" else "$host:$port"
        val req = buildString {
            append("CONNECT $authority HTTP/1.1\r\n")
            append("Host: $authority\r\n")
            if (user.isNotEmpty() || pass.isNotEmpty()) {
                val token = Base64.getEncoder()
                    .encodeToString("$user:$pass".toByteArray(Charsets.UTF_8))
                append("Proxy-Authorization: Basic $token\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        sock.getOutputStream().apply {
            write(req.toByteArray(Charsets.ISO_8859_1))
            flush()
        }
        val inp = sock.getInputStream()
        val status = readLine(inp)
        if (!status.startsWith("HTTP/1.") || !status.contains(" 200")) return false
        while (true) {
            val line = readLine(inp)
            if (line.isEmpty()) break
        }
        return true
    }

    private fun readLine(inp: InputStream): String {
        val sb = StringBuilder()
        while (true) {
            val b = inp.read()
            if (b == -1 || b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun skip(inp: InputStream, n: Int) {
        var remaining = n
        val buf = ByteArray(64)
        while (remaining > 0) {
            val r = inp.read(buf, 0, minOf(remaining, buf.size))
            if (r <= 0) return
            remaining -= r
        }
    }

    private fun pump(a: Socket, b: Socket) {
        val t1 = Thread { copy(a.getInputStream(), b.getOutputStream()) }
        val t2 = Thread { copy(b.getInputStream(), a.getOutputStream()) }
        t1.isDaemon = true
        t2.isDaemon = true
        t1.start()
        t2.start()
        t1.join()
        t2.join()
        close(a)
        close(b)
    }

    private fun copy(src: InputStream, dst: OutputStream) {
        try {
            val buf = ByteArray(16384)
            while (true) {
                val n = src.read(buf)
                if (n < 0) break
                dst.write(buf, 0, n)
                dst.flush()
            }
        } catch (e: Exception) {
        } finally {
            try { dst.close() } catch (e: Exception) {}
        }
    }

    private fun respond200(client: Socket) {
        client.getOutputStream().apply {
            write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
            flush()
        }
    }

    private fun respond502(client: Socket) {
        try {
            client.getOutputStream().apply {
                write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    .toByteArray(Charsets.ISO_8859_1))
                flush()
            }
        } catch (e: Exception) {
        }
        close(client)
    }

    private fun close(s: Socket) {
        try { s.close() } catch (e: Exception) {}
    }
}
