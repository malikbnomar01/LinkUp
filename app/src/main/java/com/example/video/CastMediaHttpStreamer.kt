package com.example.video

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.video.VideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Local HTTP server with HTTP/1.1 byte-range support (206 Partial Content) so Cast
 * receivers on the same Wi-Fi LAN can stream and seek local device videos without
 * loading full files into memory.
 */
class CastMediaHttpStreamer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val allowLoopbackForTesting: Boolean = false
) {
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    @Volatile
    private var activeVideo: VideoItem? = null
    @Volatile
    private var activeToken: String = ""
    private val sessionSeq = AtomicLong(0L)

    fun startForVideo(video: VideoItem): String? {
        val localFile = File(video.path)
        val hasLocalFile = localFile.exists() && localFile.isFile && localFile.canRead()
        val contentUri = video.contentUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (!hasLocalFile && contentUri == null) return null

        val totalLength = resolveTotalLength(video)
        if (totalLength <= 0L) return null

        val hostIp = resolveLanIpv4() ?: return null
        stop()

        return try {
            val socket = ServerSocket(0)
            serverSocket = socket
            val token = UUID.randomUUID().toString().replace("-", "").take(16)
            activeToken = token
            activeVideo = video
            val currentSession = sessionSeq.incrementAndGet()

            serverJob = scope.launch(Dispatchers.IO) {
                while (isActive && !socket.isClosed && sessionSeq.get() == currentSession) {
                    try {
                        val client = socket.accept()
                        client.soTimeout = CLIENT_TIMEOUT_MS
                        launch(Dispatchers.IO) { handleClient(client, currentSession) }
                    } catch (_: Exception) {
                        if (socket.isClosed || sessionSeq.get() != currentSession) break
                    }
                }
            }

            val ext = sanitizeExtension(video.extension)
            "http://$hostIp:${socket.localPort}/media/$token.$ext"
        } catch (_: Exception) {
            stop()
            null
        }
    }

    fun stop() {
        sessionSeq.incrementAndGet()
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
        activeVideo = null
        activeToken = ""
    }

    private fun handleClient(client: Socket, currentSession: Long) {
        client.use { sock ->
            try {
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val headers = HashMap<String, String>()
                var headerCount = 0
                while (headerCount < MAX_HEADERS) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        headers[line.substring(0, idx).trim().lowercase()] =
                            line.substring(idx + 1).trim()
                    }
                    headerCount++
                }

                val parts = requestLine.split(" ")
                val method = parts.getOrNull(0)?.uppercase() ?: return
                val rawPath = parts.getOrNull(1)?.substringBefore("?") ?: return
                val out = sock.getOutputStream()

                if (method == "OPTIONS") {
                    val preflight = "HTTP/1.1 200 OK\r\n" +
                        "Access-Control-Allow-Origin: *\r\n" +
                        "Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
                        "Access-Control-Allow-Headers: Range, Content-Type, getcontentFeatures.dlna.org, transferMode.dlna.org\r\n" +
                        "Content-Length: 0\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(preflight.toByteArray(Charsets.US_ASCII))
                    out.flush()
                    return
                }

                if (method != "GET" && method != "HEAD") {
                    writeStatus(out, "405 Method Not Allowed", "text/plain", 0L)
                    return
                }

                val video = activeVideo
                val token = activeToken
                if (video == null || token.isBlank() ||
                    sessionSeq.get() != currentSession ||
                    !isMatchingTokenPath(rawPath, token)
                ) {
                    writeStatus(out, "404 Not Found", "text/plain", 0L)
                    return
                }

                val totalLength = resolveTotalLength(video)
                if (totalLength <= 0L) {
                    writeStatus(out, "404 Not Found", "text/plain", 0L)
                    return
                }

                val mime = video.mimeType.ifBlank { "video/mp4" }
                val rangeHeader = headers["range"]
                val range = parseRangeHeader(rangeHeader, totalLength)

                if (rangeHeader != null && range == null) {
                    val invalid = "HTTP/1.1 416 Range Not Satisfiable\r\n" +
                        "Content-Range: bytes */$totalLength\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(invalid.toByteArray(Charsets.US_ASCII))
                    out.flush()
                    return
                }

                val start = range?.first ?: 0L
                val end = range?.second ?: (totalLength - 1L)
                val contentLength = (end - start + 1L).coerceAtLeast(0L)

                val responseHeaders = buildString {
                    if (range != null) {
                        append("HTTP/1.1 206 Partial Content\r\n")
                        append("Content-Range: bytes $start-$end/$totalLength\r\n")
                    } else {
                        append("HTTP/1.1 200 OK\r\n")
                    }
                    append("Content-Type: $mime\r\n")
                    append("Content-Length: $contentLength\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("transferMode.dlna.org: Streaming\r\n")
                    append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
                    append("Cache-Control: no-cache\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(responseHeaders.toByteArray(Charsets.US_ASCII))

                if (method == "GET" && contentLength > 0L) {
                    streamBytes(video, start, contentLength, out, currentSession)
                }
                out.flush()
            } catch (_: Exception) {
            }
        }
    }

    private fun isMatchingTokenPath(rawPath: String, token: String): Boolean {
        if (!rawPath.startsWith("/media/")) return false
        val fileSegment = rawPath.removePrefix("/media/")
        if (fileSegment.contains("/") || fileSegment.contains("..")) return false
        return fileSegment == token || fileSegment.startsWith("$token.")
    }

    private fun sanitizeExtension(ext: String): String {
        val cleaned = ext.trim().lowercase().filter { it.isLetterOrDigit() }.take(8)
        return cleaned.ifBlank { "mp4" }
    }

    private fun resolveTotalLength(video: VideoItem): Long {
        val file = File(video.path)
        if (file.exists() && file.isFile && file.canRead()) {
            val len = file.length()
            if (len > 0L) return len
        }
        val uri = video.contentUriString?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return 0L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val col = c.getColumnIndex(OpenableColumns.SIZE)
                    if (col >= 0 && !c.isNull(col)) {
                        val size = c.getLong(col)
                        if (size > 0L) return size
                    }
                }
            }
        }
        runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                if (afd.length > 0L) return afd.length
            }
        }
        return video.sizeBytes.coerceAtLeast(0L)
    }

    private fun streamBytes(
        video: VideoItem,
        offset: Long,
        length: Long,
        out: OutputStream,
        currentSession: Long
    ) {
        val localFile = File(video.path)
        if (localFile.exists() && localFile.isFile && localFile.canRead()) {
            RandomAccessFile(localFile, "r").use { raf ->
                raf.seek(offset)
                val buf = ByteArray(STREAM_BUFFER_BYTES)
                var remaining = length
                while (remaining > 0L && sessionSeq.get() == currentSession) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val read = raf.read(buf, 0, toRead)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    remaining -= read
                }
            }
            return
        }

        val uri = video.contentUriString?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return
        // Prefer seekable FileChannel for O(1) range seeking on large content:// videos.
        val seekedViaFd = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { fis ->
                    fis.channel.position(offset)
                    val buf = ByteArray(STREAM_BUFFER_BYTES)
                    var remaining = length
                    while (remaining > 0L && sessionSeq.get() == currentSession) {
                        val toRead = minOf(buf.size.toLong(), remaining).toInt()
                        val read = fis.read(buf, 0, toRead)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        remaining -= read
                    }
                    true
                }
            } ?: false
        }.getOrDefault(false)

        if (seekedViaFd) return

        context.contentResolver.openInputStream(uri)?.use { input ->
            skipFully(input, offset)
            val buf = ByteArray(STREAM_BUFFER_BYTES)
            var remaining = length
            while (remaining > 0L && sessionSeq.get() == currentSession) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val read = input.read(buf, 0, toRead)
                if (read <= 0) break
                out.write(buf, 0, read)
                remaining -= read
            }
        }
    }

    private fun skipFully(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                if (input.read() == -1) break
                remaining--
            }
        }
    }

    private fun parseRangeHeader(header: String?, totalLength: Long): Pair<Long, Long>? {
        if (header.isNullOrBlank()) return null
        if (!header.startsWith("bytes=", ignoreCase = true)) return null
        val spec = header.substringAfter("=").substringBefore(",").trim()
        val dashIdx = spec.indexOf('-')
        if (dashIdx < 0) return null
        val startPart = spec.substring(0, dashIdx).trim()
        val endPart = spec.substring(dashIdx + 1).trim()
        return if (startPart.isEmpty()) {
            val suffix = endPart.toLongOrNull() ?: return null
            if (suffix <= 0L) return null
            val start = (totalLength - suffix).coerceAtLeast(0L)
            start to (totalLength - 1L)
        } else {
            val start = startPart.toLongOrNull() ?: return null
            val end = if (endPart.isEmpty()) totalLength - 1L else endPart.toLongOrNull() ?: return null
            if (start < 0L || start >= totalLength || end < start) return null
            start to minOf(end, totalLength - 1L)
        }
    }

    private fun writeStatus(out: OutputStream, status: String, contentType: String, len: Long) {
        val headers = "HTTP/1.1 $status\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: $len\r\n" +
            "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.US_ASCII))
        out.flush()
    }

    fun resolveLanIpv4(): String? {
        if (allowLoopbackForTesting) {
            return "127.0.0.1"
        }
        return try {
            val candidates = mutableListOf<Pair<Int, String>>()
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.orEmpty().lowercase()
                if (name.startsWith("tun") ||
                    name.startsWith("ppp") ||
                    name.startsWith("dummy") ||
                    name.startsWith("rmnet") ||
                    name.startsWith("ccmni") ||
                    name.startsWith("pdp")
                ) {
                    continue
                }
                val priority = when {
                    name.startsWith("wlan") -> 0
                    name.startsWith("eth") -> 1
                    name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") -> 2
                    else -> 3
                }
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && !addr.isLinkLocalAddress && addr is Inet4Address) {
                        val ip = addr.hostAddress
                        if (!ip.isNullOrBlank() && addr.isSiteLocalAddress) {
                            candidates += priority to ip
                        }
                    }
                }
            }
            candidates.minByOrNull { it.first }?.second
        } catch (_: Exception) {
            null
        }
    }

    private companion object {
        const val CLIENT_TIMEOUT_MS = 30_000
        const val MAX_HEADERS = 64
        const val STREAM_BUFFER_BYTES = 64 * 1024
    }
}
