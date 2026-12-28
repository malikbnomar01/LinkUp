package com.example.localshare.engine

import com.example.localshare.model.LocalQrPayload
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLServerSocket

/**
 * Lightweight local TLS listener running on the RECEIVER while waiting to receive.
 * Advertised via NSD (`role=rx`) so nearby LinkUp senders on the same Wi-Fi network
 * can discover this device by name and push a secure transfer offer (`POST /v1/offer`).
 *
 * Security:
 * - No files are ever downloaded automatically; the receiver MUST tap Accept.
 * - Uses pinned TLS and validates offer fields (private LAN IPv4, valid port, token, cert fingerprint).
 */
class LocalShareReceiveBeacon(
    private val deviceName: String,
    private val allowLoopback: Boolean = false,
    private val onOfferReceived: (LocalQrPayload) -> Unit
) {
    private val tlsIdentity = LocalShareTls.generateEphemeralIdentity(deviceName)
    val certFingerprint: String get() = tlsIdentity.fingerprintSha256

    private val closed = AtomicBoolean(false)
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()
    private var serverSocket: SSLServerSocket? = null
    private var acceptExecutor: ExecutorService? = null
    private var workerExecutor: ExecutorService? = null

    val port: Int get() = serverSocket?.localPort ?: -1

    fun start(bindAddress: String? = null): Int {
        if (closed.get()) throw IllegalStateException("Beacon already closed")
        val factory = tlsIdentity.sslContext.serverSocketFactory
        val sock = (if (!bindAddress.isNullOrBlank()) {
            factory.createServerSocket(0, 8, InetAddress.getByName(bindAddress))
        } else {
            factory.createServerSocket(0, 8)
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
                    client.soTimeout = 10_000
                    activeSockets.add(client)
                    workerExecutor?.execute {
                        try {
                            handleOfferConnection(client)
                        } catch (_: Exception) {
                            // Ignore malformed or aborted probe connections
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
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeSockets.forEach { runCatching { it.close() } }
        activeSockets.clear()
        acceptExecutor?.shutdownNow()
        workerExecutor?.shutdownNow()
        acceptExecutor = null
        workerExecutor = null
    }

    private fun handleOfferConnection(socket: Socket) {
        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
        val output = BufferedOutputStream(socket.getOutputStream(), 8 * 1024)

        val requestLine = reader.readLine() ?: return
        val parts = requestLine.trim().split(' ')
        if (parts.size < 2) {
            writeJson(output, 400, "Bad Request", JSONObject().put("error", "bad_request"))
            return
        }
        val method = parts[0].uppercase()
        val pathOnly = parts[1].substringBefore('?')
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
        }

        if (method != "POST" || pathOnly != "/v1/offer") {
            writeJson(output, 404, "Not Found", JSONObject().put("error", "not_found"))
            return
        }

        val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 16 * 1024) ?: 0
        val bodyBuf = CharArray(contentLength)
        var read = 0
        while (read < contentLength) {
            val n = reader.read(bodyBuf, read, contentLength - read)
            if (n <= 0) break
            read += n
        }
        val rawBody = String(bodyBuf, 0, read)
        val json = runCatching { JSONObject(rawBody) }.getOrNull()
            ?: run {
                writeJson(output, 400, "Bad Request", JSONObject().put("error", "invalid_json"))
                return
            }

        val remoteIp = socket.inetAddress?.hostAddress.orEmpty()
        val declaredIp = json.optString("ip").trim().ifBlank { remoteIp }
        val port = json.optInt("port", -1)
        val token = json.optString("tok").trim()
        val proto = json.optString("proto", "https").trim().lowercase()
        val fp = json.optString("fp").trim().lowercase()
        val senderName = json.optString("senderName", "LinkUp Sender").trim().take(40)
        val fileCount = json.optInt("fileCount", 0).coerceAtLeast(0)
        val totalBytes = json.optLong("totalBytes", 0L).coerceAtLeast(0L)

        if (proto != "https" ||
            port !in 1..65535 ||
            token.length !in 16..128 ||
            !LocalShareTls.isValidFingerprint(fp) ||
            !LocalShareNetwork.isLocalPrivateIpv4(declaredIp) ||
            (declaredIp.startsWith("127.") && !allowLoopback)
        ) {
            writeJson(output, 400, "Bad Request", JSONObject().put("error", "invalid_offer"))
            return
        }

        writeJson(output, 200, "OK", JSONObject().put("received", true))
        onOfferReceived(
            LocalQrPayload(
                ipAddress = declaredIp,
                port = port,
                sessionToken = token,
                senderName = senderName,
                fileCount = fileCount,
                totalBytes = totalBytes,
                protocol = proto,
                certFingerprint = fp
            )
        )
    }

    private fun writeJson(output: BufferedOutputStream, status: Int, reason: String, json: JSONObject) {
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
}
