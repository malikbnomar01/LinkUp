package com.example.localshare.engine

import okhttp3.OkHttpClient
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Ephemeral self-signed TLS 1.2/1.3 identity + certificate-pinned OkHttpClient
 * for strictly local LinkUp Share transfers.
 *
 * Why this exists:
 * - Android 9+ blocks cleartext HTTP (`http://192.168.x.x`) by default and
 *   `network_security_config.xml` does not support IP/subnet wildcards.
 * - Generating an ephemeral EC P-256 certificate in pure Kotlin (zero external libs)
 *   and pinning its SHA-256 fingerprint inside the QR code / NSD TXT record
 *   eliminates the CLEARTEXT error permanently while keeping internet HTTPS
 *   strictly enforced and encrypting every local file transfer in transit.
 */
object LocalShareTls {

    data class TlsIdentity(
        val sslContext: SSLContext,
        val certificate: X509Certificate,
        val fingerprintSha256: String
    )

    private val FINGERPRINT_REGEX = Regex("^[0-9a-fA-F]{64}$")

    fun isValidFingerprint(fp: String): Boolean = FINGERPRINT_REGEX.matches(fp.trim())

    fun generateEphemeralIdentity(commonName: String = "LinkUp Share Local"): TlsIdentity {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        val keyPair = kpg.generateKeyPair()

        val nowMs = System.currentTimeMillis()
        // Allow slight clock skew between two physical devices
        val notBefore = Date(nowMs - 60L * 60L * 1000L)
        val notAfter = Date(nowMs + 7L * 24L * 60L * 60L * 1000L)
        val serial = BigInteger(63, SecureRandom()).add(BigInteger.ONE)

        val sigAlgId = derSeq(
            derOid(intArrayOf(1, 2, 840, 10045, 4, 3, 2)) // ecdsa-with-SHA256
        )
        val name = derSeq(
            derSet(
                derSeq(
                    derOid(intArrayOf(2, 5, 4, 3)), // commonName
                    derUtf8String(commonName.take(48).ifBlank { "LinkUp Share Local" })
                )
            )
        )
        val validity = derSeq(
            derUtcTime(notBefore),
            derUtcTime(notAfter)
        )
        val spki = keyPair.public.encoded // Already DER-encoded SubjectPublicKeyInfo

        val tbsCert = derSeq(
            derExplicit(0, derInteger(BigInteger.valueOf(2))), // X.509 v3
            derInteger(serial),
            sigAlgId,
            name, // Issuer
            validity,
            name, // Subject
            spki
        )

        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(keyPair.private)
        signer.update(tbsCert)
        val signatureBytes = signer.sign()

        val certDer = derSeq(
            tbsCert,
            sigAlgId,
            derBitString(signatureBytes)
        )

        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
        val fingerprint = sha256Hex(cert.encoded)

        val password = generateRandomPassword()
        val keyStore = createInMemoryKeyStore()
        keyStore.load(null, null)
        keyStore.setKeyEntry("linkup_local", keyPair.private, password, arrayOf(cert))

        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(keyStore, password)

        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(kmf.keyManagers, null, SecureRandom())

        return TlsIdentity(
            sslContext = sslContext,
            certificate = cert,
            fingerprintSha256 = fingerprint
        )
    }

    /**
     * Builds an OkHttpClient that ONLY trusts the exact peer certificate matching
     * [expectedFingerprintSha256] (constant-time SHA-256 verification) and ONLY
     * accepts TLS connections to [expectedHost].
     */
    fun createPinnedClient(
        expectedHost: String,
        expectedFingerprintSha256: String,
        connectTimeoutSec: Long = 15,
        readTimeoutSec: Long = 180
    ): OkHttpClient {
        val cleanExpected = expectedFingerprintSha256.trim().lowercase(Locale.ROOT)
        require(isValidFingerprint(cleanExpected)) { "Invalid TLS certificate fingerprint." }
        val expectedBytes = hexToBytes(cleanExpected)

        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                throw java.security.cert.CertificateException("Client certificates not used")
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (chain.isNullOrEmpty()) {
                    throw java.security.cert.CertificateException("Empty server certificate chain")
                }
                val leaf = chain[0]
                leaf.checkValidity()
                val actualBytes = MessageDigest.getInstance("SHA-256").digest(leaf.encoded)
                if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
                    throw java.security.cert.CertificateException("Server certificate fingerprint mismatch")
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf<TrustManager>(trustManager), SecureRandom())

        val hostnameVerifier = HostnameVerifier { hostname, _ ->
            hostname.equals(expectedHost, ignoreCase = true)
        }

        return OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier(hostnameVerifier)
            .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
            .writeTimeout(readTimeoutSec, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return LocalShareStorage.toHex(digest)
    }

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        var i = 0
        while (i < hex.length) {
            out[i / 2] = hex.substring(i, i + 2).toInt(16).toByte()
            i += 2
        }
        return out
    }

    private fun createInMemoryKeyStore(): KeyStore {
        return try {
            KeyStore.getInstance("PKCS12")
        } catch (_: Exception) {
            KeyStore.getInstance(KeyStore.getDefaultType())
        }
    }

    private fun generateRandomPassword(): CharArray {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return LocalShareStorage.toHex(bytes).toCharArray()
    }

    // --- Minimal DER encoding helpers (pure Kotlin, zero external dependencies) ---

    private fun derTlv(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(content.size + 6)
        out.write(tag)
        writeDerLength(out, content.size)
        out.write(content)
        return out.toByteArray()
    }

    private fun writeDerLength(out: ByteArrayOutputStream, len: Int) {
        if (len < 0x80) {
            out.write(len)
        } else {
            val bytes = ByteArrayOutputStream(4)
            var v = len
            while (v > 0) {
                bytes.write(v and 0xFF)
                v = v ushr 8
            }
            val raw = bytes.toByteArray()
            out.write(0x80 or raw.size)
            for (i in raw.lastIndex downTo 0) {
                out.write(raw[i].toInt())
            }
        }
    }

    private fun derSeq(vararg items: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        items.forEach { out.write(it) }
        return derTlv(0x30, out.toByteArray())
    }

    private fun derSet(vararg items: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        items.forEach { out.write(it) }
        return derTlv(0x31, out.toByteArray())
    }

    private fun derExplicit(tagNumber: Int, content: ByteArray): ByteArray {
        return derTlv(0xA0 or tagNumber, content)
    }

    private fun derInteger(value: BigInteger): ByteArray = derTlv(0x02, value.toByteArray())

    private fun derBitString(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(bytes.size + 1)
        out.write(0) // 0 unused bits
        out.write(bytes)
        return derTlv(0x03, out.toByteArray())
    }

    private fun derUtf8String(text: String): ByteArray = derTlv(0x0C, text.toByteArray(Charsets.UTF_8))

    private fun derUtcTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return derTlv(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
    }

    private fun derOid(arcs: IntArray): ByteArray {
        require(arcs.size >= 2)
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            writeBase128(out, arcs[i])
        }
        return derTlv(0x06, out.toByteArray())
    }

    private fun writeBase128(out: ByteArrayOutputStream, value: Int) {
        if (value == 0) {
            out.write(0)
            return
        }
        val stack = IntArray(5)
        var count = 0
        var v = value
        while (v > 0) {
            stack[count++] = v and 0x7F
            v = v ushr 7
        }
        for (i in count - 1 downTo 0) {
            val b = stack[i] or if (i > 0) 0x80 else 0
            out.write(b)
        }
    }
}
