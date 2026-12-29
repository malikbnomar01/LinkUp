package com.example.localshare.engine

import android.content.Context
import com.example.localshare.model.LocalFileProgress
import com.example.localshare.model.LocalManifestFile
import com.example.localshare.model.LocalSelectedFile
import com.example.localshare.model.LocalShareManifest
import com.example.localshare.model.LocalTransferProgress
import com.example.localshare.model.LocalTransferRole
import com.example.localshare.model.LocalTransferStatus
import com.example.sharecore.BandwidthThrottle
import com.example.sharecore.FolderTransferProgress
import com.example.sharecore.ShareFormatters
import com.example.sharecore.TransferItemStatus
import com.example.sharecore.TransferPathUtils
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLServerSocket

/**
 * Pure local HTTPS (TLS 1.2/1.3) streaming file & folder server running on the SENDER device.
 * - Uses an ephemeral EC P-256 certificate pinned by SHA-256 fingerprint in the QR code / offer.
 * - Requires a cryptographically random session token on every request (constant-time verified).
 * - Blocks all file downloads with 403 Forbidden until the receiver explicitly POSTs /v1/accept.
 * - Preserves full nested folder hierarchies (`relativePath`) and empty folders (`emptyFolders`).
 * - Streams files directly from ContentResolver/File (zero full-file RAM load) with HTTP Range (206).
 * - Enforces live VIP membership transfer speed control:
 *   - Normal members: max 3 Mbps (375,000 bytes/sec)
 *   - VIP members (incl. Guest VIP): Unlimited
 *   - Checked dynamically on every slice so activation/expiry takes effect immediately mid-transfer.
 */
class LocalShareServer(
    private val context: Context,
    private val manifest: LocalShareManifest,
    private val sourceFiles: List<LocalSelectedFile>,
    private val onProgressUpdate: (LocalTransferProgress) -> Unit,
    private val onReceiverConnected: () -> Unit = {},
    private val onReceiverAccepted: () -> Unit = {},
    private val onReceiverDeclined: () -> Unit = {},
    private val onTransferCompleted: () -> Unit = {},
    private val isVipProvider: () -> Boolean = { false },
    private val bandwidthThrottle: BandwidthThrottle = BandwidthThrottle(
        maxBytesPerSecond = BandwidthThrottle.NORMAL_MAX_BYTES_PER_SEC,
        isUnlimitedProvider = isVipProvider
    )
) {
    val sessionToken: String = generateToken()
    private val tlsIdentity = LocalShareTls.generateEphemeralIdentity(manifest.senderName)
    val certFingerprint: String get() = tlsIdentity.fingerprintSha256

    private val filesById = sourceFiles.associateBy { it.id }
    private val manifestById = manifest.files.associateBy { it.id }

    private val accepted = AtomicBoolean(false)
    private val declined = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private val completed = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)

    private val sentPerFile = ConcurrentHashMap<String, AtomicLong>().apply {
        manifest.files.forEach { put(it.id, AtomicLong(0L)) }
    }
    private val statusPerFile = ConcurrentHashMap<String, TransferItemStatus>().apply {
        manifest.files.forEach { put(it.id, TransferItemStatus.PENDING) }
    }
    private val verifiedPerFile = ConcurrentHashMap<String, Boolean>()
    private val computedShaPerFile = ConcurrentHashMap<String, String>().apply {
        manifest.files.forEach { if (it.sha256.isNotBlank()) put(it.id, it.sha256) }
    }
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()

    @Volatile
    private var transferStartMs: Long = 0L

    @Volatile
    private var lastActiveFileName: String = ""

    @Volatile
    private var lastActiveFileIndex: Int = 0

    private var serverSocket: ServerSocket? = null
    private var acceptExecutor: ExecutorService? = null
    private var workerExecutor: ExecutorService? = null

    val port: Int
        get() = serverSocket?.localPort ?: -1

    val isPaused: Boolean
        get() = paused.get()

    fun pause() {
        if (paused.compareAndSet(false, true)) {
            emitProgress(
                status = LocalTransferStatus.PAUSED,
                currentFileName = lastActiveFileName,
                currentIndex = lastActiveFileIndex,
                message = "Transfer paused"
            )
        }
    }

    fun resume() {
        if (paused.compareAndSet(true, false)) {
            bandwidthThrottle.reset()
            emitProgress(
                status = LocalTransferStatus.TRANSFERRING,
                currentFileName = lastActiveFileName,
                currentIndex = lastActiveFileIndex,
                message = "Resuming transfer…"
            )
        }
    }

    fun start(bindAddress: String? = null): Int {
        if (closed.get()) throw IllegalStateException("Server already closed")
        val sslFactory = tlsIdentity.sslContext.serverSocketFactory
        val sock = (if (!bindAddress.isNullOrBlank()) {
            sslFactory.createServerSocket(0, 32, InetAddress.getByName(bindAddress))
        } else {
            sslFactory.createServerSocket(0, 32)
        }) as SSLServerSocket
        sock.reuseAddress = true
        sock.enabledProtocols = sock.supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }
            .ifEmpty { sock.enabledProtocols.toList() }
            .toTypedArray()
        serverSocket = sock
        acceptExecutor = Executors.newSingleThreadExecutor()
        workerExecutor = Executors.newCachedThreadPool()

        acceptExecutor?.execute {
            while (!closed.get() && !sock.isClosed) {
                try {
                    val client = sock.accept()
                    if (closed.get()) {
                        runCatching { client.close() }
                        break
                    }
                    client.soTimeout = 180_000
                    client.tcpNoDelay = true
                    activeSockets.add(client)
                    workerExecutor?.execute {
                        try {
                            handleClient(client)
                        } catch (_: Exception) {
                            // Ignore abrupt disconnects or TLS handshake aborts from stale peers
                        } finally {
                            activeSockets.remove(client)
                            runCatching { client.close() }
                        }
                    }
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                    if (closed.get()) break
                }
            }
        }
        return sock.localPort
    }

    fun stop() {
        if (!closed.compareAndSet(false, true)) return
        paused.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeSockets.forEach { socket -> runCatching { socket.close() } }
        activeSockets.clear()
        acceptExecutor?.shutdownNow()
        workerExecutor?.shutdownNow()
        acceptExecutor = null
        workerExecutor = null
    }

    private fun handleClient(socket: Socket) {
        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
        val output = BufferedOutputStream(socket.getOutputStream(), LocalShareStorage.STREAM_BUFFER_SIZE)

        val requestLine = reader.readLine() ?: return
        val parts = requestLine.trim().split(' ')
        if (parts.size < 2) {
            writeJson(output, 400, "Bad Request", JSONObject().put("error", "bad_request"))
            return
        }
        val method = parts[0].uppercase()
        val rawTarget = parts[1]
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
        }

        val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 256 * 1024) ?: 0
        val bodyText = if (contentLength > 0) {
            val buf = CharArray(contentLength)
            var read = 0
            while (read < contentLength) {
                val n = reader.read(buf, read, contentLength - read)
                if (n <= 0) break
                read += n
            }
            String(buf, 0, read)
        } else ""

        val pathOnly = rawTarget.substringBefore('?')
        val query = rawTarget.substringAfter('?', "")
        val queryParams = parseQuery(query)
        val providedToken = headers["x-linkup-token"] ?: queryParams["tok"].orEmpty()

        if (!constantTimeEquals(sessionToken, providedToken)) {
            writeJson(output, 403, "Forbidden", JSONObject().put("error", "invalid_token"))
            return
        }

        when {
            method == "GET" && pathOnly == "/v1/manifest" -> {
                onReceiverConnected()
                val json = JSONObject().apply {
                    put("transferId", manifest.transferId)
                    put("senderName", manifest.senderName)
                    put("totalBytes", manifest.totalBytes)
                    put("emptyFolders", JSONArray().apply {
                        manifest.emptyFolders.forEach { put(it) }
                    })
                    put("files", JSONArray().apply {
                        manifest.files.forEach { f ->
                            put(JSONObject().apply {
                                put("id", f.id)
                                put("name", f.name)
                                put("relativePath", f.effectiveRelativePath)
                                put("sizeBytes", f.sizeBytes)
                                put("mimeType", f.mimeType)
                                put("sha256", f.sha256)
                            })
                        }
                    })
                }
                writeJson(output, 200, "OK", json)
            }

            method == "POST" && pathOnly == "/v1/accept" -> {
                if (declined.get() || closed.get()) {
                    writeJson(output, 410, "Gone", JSONObject().put("error", "session_closed"))
                    return
                }
                if (accepted.compareAndSet(false, true)) {
                    transferStartMs = System.currentTimeMillis()
                    onReceiverAccepted()
                    emitProgress(
                        LocalTransferStatus.TRANSFERRING,
                        currentFileName = manifest.files.firstOrNull()?.name.orEmpty(),
                        currentIndex = if (manifest.files.isNotEmpty()) 1 else 0
                    )
                }
                writeJson(output, 200, "OK", JSONObject().put("accepted", true))
            }

            method == "POST" && pathOnly == "/v1/decline" -> {
                if (declined.compareAndSet(false, true)) {
                    onReceiverDeclined()
                    emitProgress(LocalTransferStatus.DECLINED, message = "Declined by receiver")
                }
                writeJson(output, 200, "OK", JSONObject().put("declined", true))
            }

            method == "POST" && pathOnly == "/v1/pause" -> {
                pause()
                writeJson(output, 200, "OK", JSONObject().put("paused", true))
            }

            method == "POST" && pathOnly == "/v1/resume" -> {
                resume()
                writeJson(output, 200, "OK", JSONObject().put("paused", false))
            }

            method == "GET" && pathOnly == "/v1/status" -> {
                writeJson(
                    output,
                    200,
                    "OK",
                    JSONObject()
                        .put("paused", paused.get())
                        .put("completed", completed.get())
                        .put("isVipUnlimited", bandwidthThrottle.isUnlimited())
                        .put("maxBytesPerSecond", bandwidthThrottle.currentMode().maxBytesPerSecond)
                )
            }

            method == "POST" && pathOnly == "/v1/file-done" -> {
                if (!accepted.get()) {
                    writeJson(output, 403, "Forbidden", JSONObject().put("error", "not_accepted"))
                    return
                }
                val fileId = runCatching { JSONObject(bodyText).optString("fileId") }.getOrDefault("")
                val meta = manifestById[fileId]
                if (meta != null) {
                    verifiedPerFile[fileId] = true
                    sentPerFile[fileId]?.set(meta.sizeBytes)
                    statusPerFile[fileId] = TransferItemStatus.COMPLETED
                    emitProgress(
                        status = if (paused.get()) LocalTransferStatus.PAUSED else LocalTransferStatus.TRANSFERRING,
                        currentFileName = meta.name,
                        currentIndex = lastActiveFileIndex
                    )
                }
                writeJson(output, 200, "OK", JSONObject().put("ok", true))
            }

            method == "POST" && pathOnly == "/v1/complete" -> {
                if (!accepted.get()) {
                    writeJson(output, 403, "Forbidden", JSONObject().put("error", "not_accepted"))
                    return
                }
                manifest.files.forEach { f ->
                    verifiedPerFile[f.id] = true
                    sentPerFile[f.id]?.set(f.sizeBytes)
                    statusPerFile[f.id] = TransferItemStatus.COMPLETED
                }
                if (completed.compareAndSet(false, true)) {
                    emitProgress(LocalTransferStatus.COMPLETED, currentIndex = manifest.files.size)
                    onTransferCompleted()
                }
                writeJson(output, 200, "OK", JSONObject().put("completed", true))
            }

            method == "GET" && pathOnly.startsWith("/v1/file/") -> {
                if (!accepted.get()) {
                    writeJson(output, 403, "Forbidden", JSONObject().put("error", "not_accepted"))
                    return
                }
                val fileId = pathOnly.removePrefix("/v1/file/").trim()
                val source = filesById[fileId]
                val meta = manifestById[fileId]
                if (source == null || meta == null) {
                    writeJson(output, 404, "Not Found", JSONObject().put("error", "file_not_found"))
                    return
                }
                streamFile(socket, output, source, meta, headers["range"])
            }

            method == "GET" && pathOnly.startsWith("/v1/checksum/") -> {
                if (!accepted.get()) {
                    writeJson(output, 403, "Forbidden", JSONObject().put("error", "not_accepted"))
                    return
                }
                val fileId = pathOnly.removePrefix("/v1/checksum/").trim()
                val source = filesById[fileId]
                val meta = manifestById[fileId]
                if (source == null || meta == null) {
                    writeJson(output, 404, "Not Found", JSONObject().put("error", "file_not_found"))
                    return
                }
                val sha = computedShaPerFile[fileId].orEmpty().ifBlank {
                    try {
                        val (_, computed) = LocalShareStorage.computeSizeAndSha256(context, source)
                        computedShaPerFile[fileId] = computed
                        computed
                    } catch (_: Exception) {
                        ""
                    }
                }
                if (sha.isBlank()) {
                    writeJson(output, 500, "Internal Server Error", JSONObject().put("error", "checksum_unavailable"))
                } else {
                    writeJson(
                        output,
                        200,
                        "OK",
                        JSONObject()
                            .put("fileId", fileId)
                            .put("sha256", sha)
                            .put("sizeBytes", meta.sizeBytes)
                    )
                }
            }

            else -> {
                writeJson(output, 404, "Not Found", JSONObject().put("error", "not_found"))
            }
        }
    }

    private fun streamFile(
        socket: Socket,
        output: BufferedOutputStream,
        source: LocalSelectedFile,
        meta: LocalManifestFile,
        rangeHeader: String?
    ) {
        val totalSize = meta.sizeBytes
        val rangeStart = parseRangeStart(rangeHeader, totalSize)
        if (rangeStart == -1L) {
            val hdr = buildString {
                append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                append("Content-Range: bytes */$totalSize\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(hdr.toByteArray(Charsets.UTF_8))
            output.flush()
            return
        }

        val isPartial = rangeHeader != null && rangeStart > 0L
        val lengthToSend = (totalSize - rangeStart).coerceAtLeast(0L)
        val fileIndex = (manifest.files.indexOfFirst { it.id == meta.id } + 1).coerceAtLeast(1)
        lastActiveFileName = meta.name
        lastActiveFileIndex = fileIndex
        statusPerFile[meta.id] = TransferItemStatus.TRANSFERRING

        val knownSha = computedShaPerFile[meta.id] ?: meta.sha256
        val headers = buildString {
            if (isPartial) {
                append("HTTP/1.1 206 Partial Content\r\n")
                append("Content-Range: bytes $rangeStart-${(totalSize - 1).coerceAtLeast(0L)}/$totalSize\r\n")
            } else {
                append("HTTP/1.1 200 OK\r\n")
            }
            append("Content-Type: ${meta.mimeType.ifBlank { "application/octet-stream" }}\r\n")
            append("Content-Length: $lengthToSend\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("X-Content-SHA256: $knownSha\r\n")
            append("X-LinkUp-Speed-Mode: ${bandwidthThrottle.currentMode().name}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.UTF_8))
        output.flush()

        if (lengthToSend == 0L) {
            if (totalSize == 0L && knownSha.isBlank()) {
                computedShaPerFile[meta.id] = EMPTY_SHA256
            }
            sentPerFile[meta.id]?.set(totalSize)
            statusPerFile[meta.id] = TransferItemStatus.VERIFYING
            emitProgress(LocalTransferStatus.TRANSFERRING, currentFileName = meta.name, currentIndex = fileIndex)
            return
        }

        val buffer = ByteArray(LocalShareStorage.STREAM_BUFFER_SIZE)
        var sentForThisFile = rangeStart
        var lastEmitAt = 0L
        var lastFlushAt = System.currentTimeMillis()
        // Compute SHA-256 on-the-fly in a single streaming pass when not precomputed
        val needHash = knownSha.isBlank()
        val digest = if (needHash && rangeStart == 0L) {
            java.security.MessageDigest.getInstance("SHA-256")
        } else {
            null
        }

        LocalShareStorage.openInputStreamAtOffset(context, source, rangeStart).use { input ->
            var remaining = lengthToSend
            while (remaining > 0L && !closed.get() && !socket.isClosed) {
                // Honor pause cleanly without dropping or corrupting the transfer session
                while (paused.get() && !closed.get() && !socket.isClosed) {
                    statusPerFile[meta.id] = TransferItemStatus.PAUSED
                    output.flush()
                    try {
                        Thread.sleep(60L)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return
                    }
                }
                if (closed.get() || socket.isClosed) break
                statusPerFile[meta.id] = TransferItemStatus.TRANSFERRING

                // Dynamically re-evaluate VIP status on every slice!
                val sliceLimit = bandwidthThrottle.recommendedSliceSize(buffer.size)
                val toRead = minOf(sliceLimit.toLong(), remaining).toInt()
                val read = input.read(buffer, 0, toRead)
                if (read <= 0) break

                // Enforce 3 Mbps outgoing limit for Normal members; instant bypass for VIP members
                bandwidthThrottle.consume(read) { closed.get() || socket.isClosed || paused.get() }
                if (closed.get() || socket.isClosed) break

                output.write(buffer, 0, read)
                digest?.update(buffer, 0, read)
                remaining -= read
                sentForThisFile += read
                sentPerFile[meta.id]?.set(sentForThisFile)

                val now = System.currentTimeMillis()
                if (now - lastFlushAt >= 120L || remaining == 0L || bandwidthThrottle.currentMode() == com.example.sharecore.TransferSpeedMode.LIMITED_3_MBPS) {
                    output.flush()
                    lastFlushAt = now
                }
                if (now - lastEmitAt >= 120L || remaining == 0L) {
                    lastEmitAt = now
                    emitProgress(
                        status = if (paused.get()) LocalTransferStatus.PAUSED else LocalTransferStatus.TRANSFERRING,
                        currentFileName = meta.name,
                        currentIndex = fileIndex
                    )
                }
            }
            output.flush()
        }
        if (digest != null && sentForThisFile >= totalSize && !closed.get()) {
            computedShaPerFile[meta.id] = LocalShareStorage.toHex(digest.digest())
        }
        if (sentForThisFile >= totalSize && verifiedPerFile[meta.id] != true) {
            statusPerFile[meta.id] = TransferItemStatus.VERIFYING
        }
    }

    private fun emitProgress(
        status: LocalTransferStatus,
        currentFileName: String = "",
        currentIndex: Int = 0,
        message: String = ""
    ) {
        val totalSent = sentPerFile.values.sumOf { it.get() }.coerceAtMost(manifest.totalBytes)
        val elapsedMs = if (transferStartMs > 0L) (System.currentTimeMillis() - transferStartMs).coerceAtLeast(1L) else 1L
        val speed = if (status == LocalTransferStatus.TRANSFERRING) (totalSent * 1000L) / elapsedMs else 0L
        val remaining = (manifest.totalBytes - totalSent).coerceAtLeast(0L)
        val eta = if (status == LocalTransferStatus.TRANSFERRING) {
            ShareFormatters.formatEtaSeconds(remaining, speed)
        } else {
            null
        }
        val mode = bandwidthThrottle.currentMode()
        val isVip = bandwidthThrottle.isUnlimited()

        var completedCount = 0
        var failedCount = 0
        var pendingCount = 0

        val items = manifest.files.map { f ->
            val sent = (sentPerFile[f.id]?.get() ?: 0L).coerceAtMost(f.sizeBytes)
            val isVerified = verifiedPerFile[f.id] == true
            val st = if (isVerified) TransferItemStatus.COMPLETED else statusPerFile[f.id] ?: TransferItemStatus.PENDING
            when (st) {
                TransferItemStatus.COMPLETED, TransferItemStatus.SKIPPED -> completedCount++
                TransferItemStatus.FAILED -> failedCount++
                else -> pendingCount++
            }
            LocalFileProgress(
                fileId = f.id,
                name = f.name,
                sizeBytes = f.sizeBytes,
                transferredBytes = sent,
                verified = isVerified,
                relativePath = f.effectiveRelativePath,
                status = st
            )
        }

        val folders = buildFolderProgress(items)

        onProgressUpdate(
            LocalTransferProgress(
                role = LocalTransferRole.SENDER,
                status = status,
                currentFileName = currentFileName,
                currentFileIndex = currentIndex,
                totalFiles = manifest.files.size,
                transferredBytes = totalSent,
                totalBytes = manifest.totalBytes,
                bytesPerSecond = speed,
                etaSeconds = eta,
                completedCount = completedCount,
                pendingCount = pendingCount,
                failedCount = failedCount,
                files = items,
                folderProgress = folders,
                speedMode = mode,
                isVipUnlimited = isVip,
                message = message
            )
        )
    }

    private fun buildFolderProgress(items: List<LocalFileProgress>): List<FolderTransferProgress> {
        val grouped = LinkedHashMap<String, MutableList<LocalFileProgress>>()
        items.forEach { fp ->
            val top = TransferPathUtils.topLevelFolderName(fp.effectiveRelativePath) ?: return@forEach
            grouped.getOrPut(top) { mutableListOf() }.add(fp)
        }
        return grouped.map { (name, list) ->
            FolderTransferProgress(
                folderName = name,
                completedFiles = list.count { it.status == TransferItemStatus.COMPLETED || it.verified },
                totalFiles = list.size,
                transferredBytes = list.sumOf { it.transferredBytes },
                totalBytes = list.sumOf { it.sizeBytes }
            )
        }
    }

    private fun parseRangeStart(rangeHeader: String?, totalSize: Long): Long {
        if (rangeHeader.isNullOrBlank()) return 0L
        val match = Regex("^bytes=(\\d+)-\\d*$", RegexOption.IGNORE_CASE).matchEntire(rangeHeader.trim())
            ?: return -1L
        val start = match.groupValues[1].toLongOrNull() ?: return -1L
        if (start < 0L || (totalSize > 0L && start >= totalSize) || (totalSize == 0L && start > 0L)) {
            return -1L
        }
        return start
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        query.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = pair.substring(0, idx).lowercase()
                val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }
                    .getOrDefault(pair.substring(idx + 1))
                map[k] = v
            }
        }
        return map
    }

    private fun writeJson(output: OutputStream, status: Int, reason: String, json: JSONObject) {
        val body = json.toString().toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        output.write(header)
        output.write(body)
        output.flush()
    }

    private fun constantTimeEquals(expected: String, actual: String): Boolean {
        if (expected.isEmpty() || actual.isEmpty()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            actual.toByteArray(Charsets.UTF_8)
        )
    }

    companion object {
        private const val EMPTY_SHA256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        private val rng = SecureRandom()

        private fun generateToken(): String {
            val bytes = ByteArray(16)
            rng.nextBytes(bytes)
            return LocalShareStorage.toHex(bytes)
        }
    }
}
