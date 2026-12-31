package com.example.data.cast

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Local HTTP/1.1 media server with byte-range (206 Partial Content), DLNA headers,
 * and O(1) FileChannel seeking for large local files and content:// URIs.
 */
class CastLocalMediaServer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val allowLoopbackForTesting: Boolean = false
) {
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private val sessionSeq = AtomicLong(0L)
    private val running = AtomicBoolean(false)

    @Volatile
    private var activeItem: CastMediaItem? = null

    @Volatile
    private var activeToken: String = ""

    @Volatile
    private var activeExt: String = ""

    fun startForMedia(item: CastMediaItem): String? {
        val totalLength = resolveTotalLength(item)
        val hasReadableLocalFile = item.path.isNotBlank() && File(item.path).let {
            it.exists() && it.isFile && it.canRead()
        }
        val contentUri = item.contentUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if ((!hasReadableLocalFile && contentUri == null) || totalLength <= 0L) return null

        val hostIp = resolveLanIpv4()
            ?: if (allowLoopbackForTesting) "127.0.0.1" else return null
        stop()

        return try {
            val socket = ServerSocket(0)
            serverSocket = socket
            val token = UUID.randomUUID().toString().replace("-", "").take(20)
            val ext = sanitizeExtension(item)
            activeToken = token
            activeExt = ext
            activeItem = item
            val mySession = sessionSeq.incrementAndGet()
            running.set(true)

            serverJob = scope.launch(Dispatchers.IO) {
                while (isActive && running.get() && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        launch(Dispatchers.IO) { handleClient(client, mySession) }
                    } catch (_: Exception) {
                        if (!running.get() || socket.isClosed) break
                    }
                }
            }

            "http://$hostIp:${socket.localPort}/cast/$token.$ext"
        } catch (_: Exception) {
            stop()
            null
        }
    }

    fun isRunning(): Boolean = running.get() && serverSocket?.isClosed == false

    fun stop() {
        running.set(false)
        sessionSeq.incrementAndGet()
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
        activeItem = null
        activeToken = ""
        activeExt = ""
    }

    private fun handleClient(client: Socket, mySession: Long) {
        client.use { sock ->
            try {
                sock.soTimeout = CLIENT_TIMEOUT_MS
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
                    val resp = "HTTP/1.1 200 OK\r\n" +
                        "Access-Control-Allow-Origin: *\r\n" +
                        "Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
                        "Access-Control-Allow-Headers: Range, Content-Type, getcontentFeatures.dlna.org, transferMode.dlna.org\r\n" +
                        "Content-Length: 0\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(resp.toByteArray(Charsets.US_ASCII))
                    out.flush()
                    return
                }

                if (method != "GET" && method != "HEAD") {
                    writeStatus(out, "405 Method Not Allowed", "text/plain", 0L)
                    return
                }

                val item = activeItem
                val token = activeToken
                val ext = activeExt
                val expectedPath = if (ext.isNotBlank()) "/cast/$token.$ext" else "/cast/$token"
                if (!running.get() ||
                    sessionSeq.get() != mySession ||
                    item == null ||
                    token.isBlank() ||
                    (rawPath != expectedPath && rawPath != "/cast/$token")
                ) {
                    writeStatus(out, "404 Not Found", "text/plain", 0L)
                    return
                }

                val totalLength = resolveTotalLength(item)
                if (totalLength <= 0L) {
                    writeStatus(out, "404 Not Found", "text/plain", 0L)
                    return
                }

                val mime = item.mimeType.ifBlank {
                    CastMediaItem.inferMimeType(item.extension, item.kind)
                }
                val rangeHeader = headers["range"]
                val range = if (rangeHeader != null) parseRangeHeader(rangeHeader, totalLength) else null

                if (rangeHeader != null && range == null) {
                    val invalid = "HTTP/1.1 416 Range Not Satisfiable\r\n" +
                        "Content-Range: bytes */$totalLength\r\n" +
                        "Content-Length: 0\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(invalid.toByteArray(Charsets.US_ASCII))
                    out.flush()
                    return
                }

                val start = range?.first ?: 0L
                val end = range?.second ?: (totalLength - 1L)
                val contentLength = (end - start + 1L).coerceAtLeast(0L)
                val dlnaTransferMode = if (item.kind == CastMediaKind.PICTURE) "Interactive" else "Streaming"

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
                    append("transferMode.dlna.org: $dlnaTransferMode\r\n")
                    if (headers.containsKey("getcontentfeatures.dlna.org")) {
                        val op = if (item.kind == CastMediaKind.PICTURE) "00" else "01"
                        append("contentFeatures.dlna.org: DLNA.ORG_OP=$op;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
                    }
                    append("Cache-Control: no-cache\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(responseHeaders.toByteArray(Charsets.US_ASCII))
                out.flush()

                if (method == "GET" && contentLength > 0L) {
                    streamBytes(item, start, contentLength, out, mySession)
                    out.flush()
                }
            } catch (_: Exception) {
            }
        }
    }

    internal fun resolveTotalLength(item: CastMediaItem): Long {
        if (item.path.isNotBlank()) {
            val file = File(item.path)
            if (file.exists() && file.isFile && file.canRead()) {
                return file.length()
            }
        }
        val uri = item.contentUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: return item.sizeBytes.coerceAtLeast(0L)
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
        return item.sizeBytes.coerceAtLeast(0L)
    }

    private fun streamBytes(
        item: CastMediaItem,
        offset: Long,
        length: Long,
        out: OutputStream,
        mySession: Long
    ) {
        if (item.path.isNotBlank()) {
            val localFile = File(item.path)
            if (localFile.exists() && localFile.isFile && localFile.canRead()) {
                RandomAccessFile(localFile, "r").use { raf ->
                    raf.seek(offset)
                    val buf = ByteArray(STREAM_BUFFER_BYTES)
                    var remaining = length
                    while (remaining > 0L && running.get() && sessionSeq.get() == mySession) {
                        val toRead = minOf(buf.size.toLong(), remaining).toInt()
                        val read = raf.read(buf, 0, toRead)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        remaining -= read
                    }
                }
                return
            }
        }

        val uri = item.contentUriString?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return
        // Prefer ParcelFileDescriptor + FileChannel for O(1) random-access seeking on large content:// files
        val streamedViaChannel = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { fis ->
                    val channel = fis.channel
                    channel.position(offset)
                    val buf = ByteArray(STREAM_BUFFER_BYTES)
                    val bb = ByteBuffer.wrap(buf)
                    var remaining = length
                    while (remaining > 0L && running.get() && sessionSeq.get() == mySession) {
                        bb.clear()
                        bb.limit(minOf(buf.size.toLong(), remaining).toInt())
                        val read = channel.read(bb)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        remaining -= read
                    }
                }
                true
            } ?: false
        }.getOrDefault(false)

        if (streamedViaChannel) return

        context.contentResolver.openInputStream(uri)?.use { input ->
            skipFully(input, offset, mySession)
            val buf = ByteArray(STREAM_BUFFER_BYTES)
            var remaining = length
            while (remaining > 0L && running.get() && sessionSeq.get() == mySession) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val read = input.read(buf, 0, toRead)
                if (read <= 0) break
                out.write(buf, 0, read)
                remaining -= read
            }
        }
    }

    private fun skipFully(input: InputStream, bytesToSkip: Long, mySession: Long) {
        var remaining = bytesToSkip
        while (remaining > 0L && running.get() && sessionSeq.get() == mySession) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                if (input.read() == -1) break
                remaining--
            }
        }
    }

    internal fun parseRangeHeader(header: String?, totalLength: Long): Pair<Long, Long>? {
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

    private fun sanitizeExtension(item: CastMediaItem): String {
        val cleaned = item.extension.lowercase().replace(Regex("[^a-z0-9]"), "")
        return cleaned.ifBlank {
            when (item.kind) {
                CastMediaKind.VIDEO -> "mp4"
                CastMediaKind.PICTURE -> "jpg"
                CastMediaKind.MUSIC -> "mp3"
            }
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
        return try {
            val candidates = mutableListOf<Pair<Int, String>>()
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.orEmpty().lowercase()
                // Never return cellular, VPN, or dummy IPs unreachable by LAN receivers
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
                        if (!ip.isNullOrBlank()) {
                            val siteLocalBonus = if (addr.isSiteLocalAddress) 0 else 10
                            candidates += (priority + siteLocalBonus) to ip
                        }
                    }
                }
            }
            candidates.minByOrNull { it.first }?.second
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val STREAM_BUFFER_BYTES = 64 * 1024
        private const val CLIENT_TIMEOUT_MS = 30_000
        private const val MAX_HEADERS = 64
    }
}
