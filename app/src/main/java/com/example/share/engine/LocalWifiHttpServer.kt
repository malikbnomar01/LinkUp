package com.example.share.engine

import android.webkit.MimeTypeMap
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder

data class HttpServerStatus(
    val isRunning: Boolean = false,
    val url: String = "",
    val hostIp: String = "127.0.0.1",
    val port: Int = 0,
    val sharedCount: Int = 0,
    val downloadsServed: Int = 0,
    val error: String? = null
)

class LocalWifiHttpServer(private val scope: CoroutineScope) {

    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private var sharedFiles: List<File> = emptyList()

    private val _status = MutableStateFlow(HttpServerStatus())
    val status: StateFlow<HttpServerStatus> = _status.asStateFlow()

    fun start(files: List<FileItem>, preferredPort: Int = 0): Boolean {
        val valid = files.map { File(it.path) }.filter { it.exists() && it.isFile && it.canRead() }
        if (valid.isEmpty()) {
            _status.value = HttpServerStatus(
                isRunning = false,
                error = "Select at least one readable local file to host over Wi-Fi."
            )
            return false
        }
        stop()
        sharedFiles = valid

        return try {
            val socket = ServerSocket(preferredPort)
            serverSocket = socket
            val port = socket.localPort
            val hostIp = resolveLocalIpv4Address()
            val url = "http://$hostIp:$port/"
            _status.value = HttpServerStatus(
                isRunning = true,
                url = url,
                hostIp = hostIp,
                port = port,
                sharedCount = valid.size,
                downloadsServed = 0,
                error = null
            )

            serverJob = scope.launch(Dispatchers.IO) {
                while (isActive && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        launch(Dispatchers.IO) { handleClient(client) }
                    } catch (_: Exception) {
                        if (socket.isClosed) break
                    }
                }
            }
            true
        } catch (e: Exception) {
            _status.value = HttpServerStatus(
                isRunning = false,
                error = "Could not start local Wi-Fi server: ${e.message ?: "Port busy"}"
            )
            false
        }
    }

    fun stop() {
        try {
            serverSocket?.close()
        } catch (_: Exception) {}
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
        _status.value = HttpServerStatus(isRunning = false)
    }

    private fun handleClient(client: Socket) {
        client.use { sock ->
            try {
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val requestLine = reader.readLine() ?: return
                while (true) {
                    val h = reader.readLine()
                    if (h.isNullOrEmpty()) break
                }

                val parts = requestLine.split(" ")
                if (parts.size < 2 || parts[0].uppercase() != "GET") {
                    writeSimpleResponse(sock.getOutputStream(), "405 Method Not Allowed", "text/plain", "Method Not Allowed".toByteArray())
                    return
                }

                val rawPath = parts[1].substringBefore("?")
                val out = sock.getOutputStream()
                if (rawPath == "/" || rawPath == "/index.html") {
                    val html = buildIndexHtml()
                    writeSimpleResponse(out, "200 OK", "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
                } else if (rawPath.startsWith("/download/")) {
                    val idx = rawPath.removePrefix("/download/").toIntOrNull()
                    val file = idx?.let { sharedFiles.getOrNull(it) }
                    if (file == null || !file.exists() || !file.canRead()) {
                        writeSimpleResponse(out, "404 Not Found", "text/plain", "File not found".toByteArray())
                        return
                    }
                    streamFileDownload(out, file)
                    _status.value = _status.value.copy(downloadsServed = _status.value.downloadsServed + 1)
                } else {
                    writeSimpleResponse(out, "404 Not Found", "text/plain", "Not Found".toByteArray())
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun buildIndexHtml(): String {
        val rows = sharedFiles.mapIndexed { idx, file ->
            val encodedName = URLEncoder.encode(file.name, "UTF-8").replace("+", "%20")
            val escapedName = file.name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            "<li><span>$escapedName (${StorageDevice.formatBytes(file.length())})</span> " +
                "<a href=\"/download/$idx?name=$encodedName\">Download</a></li>"
        }.joinToString("\n")
        return """
            <!doctype html>
            <html>
            <head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>LinkUp Wi-Fi File Share</title>
            <style>body{font-family:sans-serif;max-width:640px;margin:24px auto;padding:16px;background:#0f172a;color:#f8fafc}
            li{display:flex;justify-content:space-between;align-items:center;padding:12px;margin:8px 0;background:#1e293b;border-radius:10px}
            a{background:#3b82f6;color:#fff;padding:8px 14px;border-radius:8px;text-decoration:none;font-weight:bold}</style>
            </head><body>
            <h2>LinkUp Wi-Fi Transfer</h2>
            <p>Shared files ready for direct download on your local network:</p>
            <ul style="list-style:none;padding:0">$rows</ul>
            </body></html>
        """.trimIndent()
    }

    private fun writeSimpleResponse(out: OutputStream, status: String, contentType: String, body: ByteArray) {
        val headers = "HTTP/1.1 $status\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private fun streamFileDownload(out: OutputStream, file: File) {
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
            ?: "application/octet-stream"
        val safeName = file.name.replace("\"", "_")
        val headers = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: $mime\r\n" +
            "Content-Length: ${file.length()}\r\n" +
            "Content-Disposition: attachment; filename=\"$safeName\"\r\n" +
            "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.US_ASCII))
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            var read = input.read(buf)
            while (read != -1) {
                out.write(buf, 0, read)
                read = input.read(buf)
            }
        }
        out.flush()
    }

    fun resolveLocalIpv4Address(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val ip = addr.hostAddress
                        if (!ip.isNullOrBlank()) return ip
                    }
                }
            }
            "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }
}
