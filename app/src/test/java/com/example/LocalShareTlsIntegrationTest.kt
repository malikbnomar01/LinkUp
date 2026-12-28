package com.example

import com.example.localshare.engine.LocalShareTls
import okhttp3.Request
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.util.concurrent.Executors
import javax.net.ssl.SSLException
import javax.net.ssl.SSLServerSocket

/**
 * Pure-JVM (non-Robolectric) integration test verifying real TLS 1.2/1.3 handshakes
 * with our pure-Kotlin EC P-256 self-signed X.509 v3 certificate and SHA-256 pinning.
 *
 * Runs outside Robolectric's sandbox because Robolectric injects Conscrypt on JDK 21,
 * which conflicts with JDK 21's module restrictions on java.base/java.net.
 */
class LocalShareTlsIntegrationTest {

    @Test
    fun realTlsHandshakeAndCertificatePinningSucceedAndRejectMismatch() {
        val identity = LocalShareTls.generateEphemeralIdentity("LinkUp Test Sender")
        assertTrue(LocalShareTls.isValidFingerprint(identity.fingerprintSha256))
        identity.certificate.checkValidity()

        val payload = ByteArray(512 * 1024 + 321) { idx -> ((idx * 37 + 11) and 0xFF).toByte() }
        val serverSocket = identity.sslContext.serverSocketFactory
            .createServerSocket(0, 8, InetAddress.getByName("127.0.0.1")) as SSLServerSocket
        serverSocket.enabledProtocols = serverSocket.supportedProtocols
            .filter { it == "TLSv1.3" || it == "TLSv1.2" }
            .ifEmpty { serverSocket.enabledProtocols.toList() }
            .toTypedArray()

        val port = serverSocket.localPort
        val exec = Executors.newSingleThreadExecutor()
        val serverErrors = java.util.concurrent.CopyOnWriteArrayList<Throwable>()
        val serverTask = exec.submit {
            repeat(2) {
                try {
                    serverSocket.accept().use { sock ->
                        val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                        val reqLine = reader.readLine().orEmpty()
                        var rangeStart = 0
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            if (line.startsWith("Range:", ignoreCase = true)) {
                                rangeStart = line.substringAfter("bytes=").substringBefore('-').trim().toIntOrNull() ?: 0
                            }
                        }
                        val out = BufferedOutputStream(sock.getOutputStream())
                        if (reqLine.contains("/file")) {
                            val slice = payload.copyOfRange(rangeStart, payload.size)
                            val hdr = buildString {
                                if (rangeStart > 0) {
                                    append("HTTP/1.1 206 Partial Content\r\n")
                                    append("Content-Range: bytes $rangeStart-${payload.size - 1}/${payload.size}\r\n")
                                } else {
                                    append("HTTP/1.1 200 OK\r\n")
                                }
                                append("Content-Length: ${slice.size}\r\n")
                                append("Connection: close\r\n\r\n")
                            }
                            out.write(hdr.toByteArray(Charsets.UTF_8))
                            out.write(slice)
                            out.flush()
                        }
                    }
                } catch (t: Throwable) {
                    serverErrors.add(t)
                }
            }
        }

        try {
            // 1. Pinned client with MATCHING SHA-256 fingerprint succeeds (including Range 206)
            val goodClient = LocalShareTls.createPinnedClient("127.0.0.1", identity.fingerprintSha256)
            try {
                goodClient.newCall(
                    Request.Builder()
                        .url("https://127.0.0.1:$port/file")
                        .header("Range", "bytes=100000-")
                        .get()
                        .build()
                ).execute().use { res ->
                    assertEquals(206, res.code)
                    val received = res.body!!.bytes()
                    assertArrayEquals(payload.copyOfRange(100_000, payload.size), received)
                }
            } catch (e: Exception) {
                throw AssertionError("Client failed (${e.message}); serverErrors=${serverErrors.map { "${it.javaClass.name}: ${it.message}" }}", e)
            }

            // 2. Pinned client with WRONG SHA-256 fingerprint MUST fail TLS handshake
            val wrongClient = LocalShareTls.createPinnedClient("127.0.0.1", "f".repeat(64))
            try {
                wrongClient.newCall(
                    Request.Builder()
                        .url("https://127.0.0.1:$port/file")
                        .get()
                        .build()
                ).execute().close()
                fail("Expected SSLException when server certificate fingerprint does not match")
            } catch (_: SSLException) {
                // Expected!
            }
        } finally {
            serverSocket.close()
            exec.shutdownNow()
            runCatching { serverTask.get() }
        }
    }
}
