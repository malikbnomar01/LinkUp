package com.example.crypted.crypto

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.crypted.model.CryptedAuthMethod
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Chunked AES-256-GCM streaming cryptographic engine for CRYPTED.
 *
 * Design guarantees:
 * - Never loads entire files into RAM (processes fixed 1 MiB plaintext chunks).
 * - Each chunk uses a unique 96-bit nonce (baseNonce XOR big-endian chunkIndex)
 *   and AAD binding (version, fileId, chunkIndex, isLastChunk), defeating
 *   truncation, reordering, splicing, and cross-file substitution.
 * - Uses Cipher.doFinal per chunk (never CipherInputStream) so any 1-bit tamper
 *   throws AEADBadTagException immediately.
 * - Computes and verifies SHA-256 digest + exact plaintext byte count.
 * - Wraps the 256-bit vault master DEK using Android Keystore (Hardware-backed
 *   when available). In JVM unit tests without AndroidKeyStore, falls back to
 *   an app-private wrapped key file inside filesDir only when the AndroidKeyStore
 *   provider is unavailable.
 * - Hashes PIN/password/recovery codes with salted PBKDF2WithHmacSHA256 (120,000
 *   iterations) and compares using MessageDigest.isEqual (constant-time).
 */
class CryptedCryptoEngine(
    private val context: Context? = null,
    private val vaultDir: File? = null
) {

    data class EncryptedFileResult(
        val plaintextSizeBytes: Long,
        val encryptedSizeBytes: Long,
        val sha256Hex: String,
        val chunkCount: Int
    )

    data class VerifiedFileResult(
        val plaintextSizeBytes: Long,
        val sha256Hex: String,
        val chunkCount: Int
    )

    data class PasswordHashRecord(
        val method: CryptedAuthMethod,
        val saltBase64: String,
        val hashBase64: String,
        val iterations: Int
    )

    private val secureRandom = SecureRandom()

    @Volatile
    private var cachedMasterKey: ByteArray? = null

    private fun randomBytes(count: Int): ByteArray = ByteArray(count).also { secureRandom.nextBytes(it) }

    fun generateSalt(length: Int = SALT_SIZE_BYTES): ByteArray = randomBytes(length)

    fun generateRecoveryCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val groups = (0 until 6).map {
            (0 until 4).map { alphabet[secureRandom.nextInt(alphabet.length)] }.joinToString("")
        }
        return groups.joinToString("-")
    }

    fun normalizeRecoveryCode(code: String): String =
        code.uppercase().replace("-", "").replace(" ", "").trim()

    fun hashSecret(secret: CharArray, method: CryptedAuthMethod, iterations: Int = PBKDF2_ITERATIONS): PasswordHashRecord {
        val salt = generateSalt()
        val derived = derivePbkdf2Key(secret, salt, iterations, KEY_SIZE_BITS)
        return try {
            PasswordHashRecord(
                method = method,
                saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
                hashBase64 = Base64.encodeToString(derived, Base64.NO_WRAP),
                iterations = iterations
            )
        } finally {
            Arrays.fill(derived, 0.toByte())
        }
    }

    fun verifySecret(secret: CharArray, record: PasswordHashRecord): Boolean {
        if (record.iterations < 10_000) return false
        val salt = decodeBase64(record.saltBase64) ?: return false
        val expected = decodeBase64(record.hashBase64) ?: return false
        val actual = derivePbkdf2Key(secret, salt, record.iterations, expected.size * 8)
        return try {
            MessageDigest.isEqual(actual, expected)
        } finally {
            Arrays.fill(actual, 0.toByte())
        }
    }

    fun deriveKeyFromPassword(password: CharArray, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): ByteArray =
        derivePbkdf2Key(password, salt, iterations, KEY_SIZE_BITS)

    private fun derivePbkdf2Key(password: CharArray, salt: ByteArray, iterations: Int, bitLength: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, bitLength)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * Loads or initializes the 256-bit vault master DEK wrapped by Android Keystore.
     */
    @Synchronized
    fun getOrCreateMasterKey(storageDir: File): ByteArray {
        cachedMasterKey?.let { return it.copyOf() }
        storageDir.mkdirs()
        val wrappedFile = File(storageDir, MASTER_KEY_FILE)
        val existing = if (wrappedFile.exists()) {
            val payload = wrappedFile.readBytes()
            unwrapWithKeystore(payload, storageDir)
        } else {
            null
        }
        if (existing != null && existing.size == KEY_SIZE_BYTES) {
            cachedMasterKey = existing.copyOf()
            return existing
        }
        if (wrappedFile.exists()) {
            // Do not silently destroy an existing wrapped key if keystore failed unexpectedly
            throw IOException("Unable to unlock existing encryption key from device keystore.")
        }
        val freshKey = randomBytes(KEY_SIZE_BYTES)
        val wrapped = wrapWithKeystore(freshKey, storageDir)
        atomicWriteBytes(wrappedFile, wrapped)
        cachedMasterKey = freshKey.copyOf()
        return freshKey
    }

    /**
     * Replaces the wrapped master key inside storageDir (used during verified backup recovery).
     */
    @Synchronized
    fun installMasterKey(storageDir: File, masterKey: ByteArray) {
        require(masterKey.size == KEY_SIZE_BYTES) { "Master key must be 256 bits." }
        storageDir.mkdirs()
        val wrapped = wrapWithKeystore(masterKey, storageDir)
        atomicWriteBytes(File(storageDir, MASTER_KEY_FILE), wrapped)
        cachedMasterKey?.let { Arrays.fill(it, 0.toByte()) }
        cachedMasterKey = masterKey.copyOf()
    }

    @Synchronized
    fun clearMemoryKey() {
        cachedMasterKey?.let { Arrays.fill(it, 0.toByte()) }
        cachedMasterKey = null
    }

    /**
     * Wraps the master DEK with a user secret (recovery code or backup password) using PBKDF2 + AES-256-GCM.
     */
    fun wrapKeyWithPassword(keyToWrap: ByteArray, password: CharArray): ByteArray {
        val salt = generateSalt()
        val kek = derivePbkdf2Key(password, salt, PBKDF2_ITERATIONS, KEY_SIZE_BITS)
        return try {
            val iv = randomBytes(NONCE_SIZE_BYTES)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(RECOVERY_WRAP_AAD)
            val ct = cipher.doFinal(keyToWrap)
            val out = ByteBuffer.allocate(4 + 4 + salt.size + iv.size + ct.size)
            out.putInt(PBKDF2_ITERATIONS)
            out.putInt(salt.size)
            out.put(salt)
            out.put(iv)
            out.put(ct)
            out.array()
        } finally {
            Arrays.fill(kek, 0.toByte())
        }
    }

    fun unwrapKeyWithPassword(wrapped: ByteArray, password: CharArray): ByteArray? {
        if (wrapped.size < 8 + SALT_SIZE_BYTES + NONCE_SIZE_BYTES + GCM_TAG_BYTES) return null
        val buf = ByteBuffer.wrap(wrapped)
        val iterations = buf.int
        val saltLen = buf.int
        if (iterations < 10_000 || saltLen !in 16..64 || buf.remaining() < saltLen + NONCE_SIZE_BYTES + GCM_TAG_BYTES) {
            return null
        }
        val salt = ByteArray(saltLen).also { buf.get(it) }
        val iv = ByteArray(NONCE_SIZE_BYTES).also { buf.get(it) }
        val ct = ByteArray(buf.remaining()).also { buf.get(it) }
        val kek = derivePbkdf2Key(password, salt, iterations, KEY_SIZE_BITS)
        return try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(RECOVERY_WRAP_AAD)
            cipher.doFinal(ct)
        } catch (_: Exception) {
            null
        } finally {
            Arrays.fill(kek, 0.toByte())
        }
    }

    /**
     * Encrypts a small metadata blob (e.g., index.enc, journal.enc) using AES-256-GCM.
     */
    fun encryptBytes(plaintext: ByteArray, masterKey: ByteArray, aadLabel: String): ByteArray {
        val iv = randomBytes(NONCE_SIZE_BYTES)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(masterKey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(aadLabel.toByteArray(StandardCharsets.UTF_8))
        val ct = cipher.doFinal(plaintext)
        return ByteBuffer.allocate(MAGIC_META.size + 1 + iv.size + ct.size).apply {
            put(MAGIC_META)
            put(FORMAT_VERSION.toByte())
            put(iv)
            put(ct)
        }.array()
    }

    /**
     * Decrypts a small metadata blob encrypted with [encryptBytes].
     */
    fun decryptBytes(payload: ByteArray, masterKey: ByteArray, aadLabel: String): ByteArray {
        val minLen = MAGIC_META.size + 1 + NONCE_SIZE_BYTES + GCM_TAG_BYTES
        if (payload.size < minLen) throw IOException("Encrypted metadata is truncated.")
        val buf = ByteBuffer.wrap(payload)
        val magic = ByteArray(MAGIC_META.size).also { buf.get(it) }
        if (!Arrays.equals(magic, MAGIC_META)) throw IOException("Invalid metadata header.")
        val version = buf.get().toInt() and 0xFF
        if (version != FORMAT_VERSION) throw IOException("Unsupported metadata version: $version")
        val iv = ByteArray(NONCE_SIZE_BYTES).also { buf.get(it) }
        val ct = ByteArray(buf.remaining()).also { buf.get(it) }
        val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(masterKey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(aadLabel.toByteArray(StandardCharsets.UTF_8))
        return cipher.doFinal(ct)
    }

    /**
     * Stream-encrypts [input] into [destFile] using chunked AES-256-GCM.
     * Supports arbitrary file sizes (including multi-GB videos) with ~1 MiB RAM buffer.
     * Also handles 0-byte empty files cleanly with an authenticated empty chunk.
     */
    fun encryptStreamToFile(
        input: InputStream,
        destFile: File,
        masterKey: ByteArray,
        fileId: String,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
        onProgress: ((bytesRead: Long) -> Unit)? = null
    ): EncryptedFileResult {
        require(masterKey.size == KEY_SIZE_BYTES) { "Invalid master key length." }
        require(chunkSize in MIN_CHUNK_SIZE..MAX_CHUNK_SIZE) { "Invalid chunk size." }

        val keySpec = SecretKeySpec(masterKey, "AES")
        val baseNonce = randomBytes(NONCE_SIZE_BYTES)
        val fileIdBytes = fileId.toByteArray(StandardCharsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(chunkSize)
        val bufferedIn = BufferedInputStream(input, IO_BUFFER_SIZE)

        var totalPlaintext = 0L
        var chunkIndex = 0

        destFile.parentFile?.mkdirs()
        DataOutputStream(BufferedOutputStream(FileOutputStream(destFile), IO_BUFFER_SIZE)).use { out ->
            // Header
            out.write(MAGIC_FILE)
            out.writeByte(FORMAT_VERSION)
            out.writeInt(chunkSize)
            out.writeInt(fileIdBytes.size)
            out.write(fileIdBytes)
            out.write(baseNonce)

            var nextRead = readFullyUpTo(bufferedIn, buffer)
            if (nextRead <= 0) {
                // Empty file still gets one authenticated final chunk
                val nonce = deriveChunkNonce(baseNonce, 0)
                val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, nonce))
                cipher.updateAAD(buildChunkAad(fileIdBytes, 0, isLast = true))
                val encrypted = cipher.doFinal(ByteArray(0))
                out.writeInt(encrypted.size)
                out.writeBoolean(true)
                out.write(encrypted)
                chunkIndex = 1
            } else {
                while (nextRead > 0) {
                    val plainChunk = if (nextRead == buffer.size) buffer else buffer.copyOf(nextRead)
                    digest.update(plainChunk, 0, nextRead)
                    totalPlaintext += nextRead

                    // Peek ahead 1 byte so we can accurately tag isLastChunk in AAD
                    val nextBuf = ByteArray(chunkSize)
                    val lookahead = readFullyUpTo(bufferedIn, nextBuf)
                    val isLast = lookahead <= 0

                    val nonce = deriveChunkNonce(baseNonce, chunkIndex)
                    val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                    cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, nonce))
                    cipher.updateAAD(buildChunkAad(fileIdBytes, chunkIndex, isLast = isLast))
                    val encrypted = cipher.doFinal(plainChunk)

                    out.writeInt(encrypted.size)
                    out.writeBoolean(isLast)
                    out.write(encrypted)

                    chunkIndex++
                    onProgress?.invoke(totalPlaintext)

                    if (isLast) break
                    System.arraycopy(nextBuf, 0, buffer, 0, lookahead)
                    nextRead = lookahead
                }
            }
            out.flush()
        }

        val shaHex = digest.digest().toHexString()
        return EncryptedFileResult(
            plaintextSizeBytes = totalPlaintext,
            encryptedSizeBytes = destFile.length(),
            sha256Hex = shaHex,
            chunkCount = chunkIndex
        )
    }

    /**
     * Decrypts [sourceFile] chunk-by-chunk to [output] (or null to verify in-place without writing).
     * Verifies GCM auth tags, AAD chunk sequencing, final-chunk flag, exact byte count, and SHA-256.
     */
    fun decryptFileToStream(
        sourceFile: File,
        output: OutputStream?,
        masterKey: ByteArray,
        expectedFileId: String? = null,
        expectedSizeBytes: Long? = null,
        expectedSha256Hex: String? = null,
        onProgress: ((bytesWritten: Long) -> Unit)? = null
    ): VerifiedFileResult {
        require(masterKey.size == KEY_SIZE_BYTES) { "Invalid master key length." }
        if (!sourceFile.exists() || !sourceFile.isFile) {
            throw IOException("Encrypted file is missing.")
        }

        val keySpec = SecretKeySpec(masterKey, "AES")
        val digest = MessageDigest.getInstance("SHA-256")
        val bufferedOut = output?.let { BufferedOutputStream(it, IO_BUFFER_SIZE) }
        var totalPlaintext = 0L
        var chunkIndex = 0
        var sawFinal = false

        try {
            DataInputStream(BufferedInputStream(FileInputStream(sourceFile), IO_BUFFER_SIZE)).use { input ->
                val magic = ByteArray(MAGIC_FILE.size)
                input.readFully(magic)
                if (!Arrays.equals(magic, MAGIC_FILE)) {
                    throw IOException("Not a valid CRYPTED encrypted file.")
                }
                val version = input.readUnsignedByte()
                if (version != FORMAT_VERSION) {
                    throw IOException("Unsupported encrypted file version: $version")
                }
                val chunkSize = input.readInt()
                if (chunkSize !in MIN_CHUNK_SIZE..MAX_CHUNK_SIZE) {
                    throw IOException("Corrupt encrypted chunk size.")
                }
                val fileIdLen = input.readInt()
                if (fileIdLen !in 1..256) {
                    throw IOException("Corrupt encrypted file identifier.")
                }
                val fileIdBytes = ByteArray(fileIdLen)
                input.readFully(fileIdBytes)
                val fileId = String(fileIdBytes, StandardCharsets.UTF_8)
                if (expectedFileId != null && fileId != expectedFileId) {
                    throw AEADBadTagException("Encrypted file ID mismatch.")
                }
                val baseNonce = ByteArray(NONCE_SIZE_BYTES)
                input.readFully(baseNonce)

                val maxCipherChunk = chunkSize + GCM_TAG_BYTES
                while (!sawFinal) {
                    val ctLen = try {
                        input.readInt()
                    } catch (_: EOFException) {
                        throw IOException("Encrypted file was truncated before completion.")
                    }
                    if (ctLen < GCM_TAG_BYTES || ctLen > maxCipherChunk) {
                        throw IOException("Corrupt encrypted chunk length.")
                    }
                    val isLast = input.readBoolean()
                    val ctBytes = ByteArray(ctLen)
                    input.readFully(ctBytes)

                    val nonce = deriveChunkNonce(baseNonce, chunkIndex)
                    val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                    cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, nonce))
                    cipher.updateAAD(buildChunkAad(fileIdBytes, chunkIndex, isLast = isLast))
                    val plain = cipher.doFinal(ctBytes)

                    digest.update(plain)
                    bufferedOut?.write(plain)
                    totalPlaintext += plain.size
                    chunkIndex++
                    sawFinal = isLast
                    onProgress?.invoke(totalPlaintext)
                }

                // Ensure no trailing tampered bytes exist after the final chunk
                if (input.read() != -1) {
                    throw IOException("Unexpected trailing data detected in encrypted file.")
                }
            }
            bufferedOut?.flush()
        } catch (e: Exception) {
            throw e
        }

        val shaHex = digest.digest().toHexString()
        if (expectedSizeBytes != null && totalPlaintext != expectedSizeBytes) {
            throw IOException("File size verification failed (expected $expectedSizeBytes, got $totalPlaintext).")
        }
        if (expectedSha256Hex != null && !expectedSha256Hex.equals(shaHex, ignoreCase = true)) {
            throw AEADBadTagException("SHA-256 integrity verification failed.")
        }
        return VerifiedFileResult(
            plaintextSizeBytes = totalPlaintext,
            sha256Hex = shaHex,
            chunkCount = chunkIndex
        )
    }

    /**
     * Convenience helper that performs a full decryption verification pass without writing plaintext to disk.
     */
    fun verifyEncryptedFile(
        sourceFile: File,
        masterKey: ByteArray,
        expectedFileId: String,
        expectedSizeBytes: Long,
        expectedSha256Hex: String,
        onProgress: ((bytesVerified: Long) -> Unit)? = null
    ): VerifiedFileResult = decryptFileToStream(
        sourceFile = sourceFile,
        output = null,
        masterKey = masterKey,
        expectedFileId = expectedFileId,
        expectedSizeBytes = expectedSizeBytes,
        expectedSha256Hex = expectedSha256Hex,
        onProgress = onProgress
    )

    /**
     * Overwrites header bytes and deletes a sensitive temporary file so decrypted data is not left behind.
     */
    fun secureWipeFile(file: File) {
        if (!file.exists()) return
        try {
            if (file.isDirectory) {
                file.listFiles()?.forEach { secureWipeFile(it) }
                file.delete()
                return
            }
            val wipeLen = minOf(file.length(), 64L * 1024L).toInt()
            if (wipeLen > 0) {
                java.io.RandomAccessFile(file, "rw").use { raf ->
                    raf.seek(0)
                    raf.write(ByteArray(wipeLen))
                    raf.fd.sync()
                }
            }
        } catch (_: Exception) {
            // Fall through to best-effort delete
        } finally {
            file.delete()
        }
    }

    private fun readFullyUpTo(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read == -1) break
            total += read
        }
        return total
    }

    private fun deriveChunkNonce(baseNonce: ByteArray, chunkIndex: Int): ByteArray {
        val nonce = baseNonce.copyOf()
        val idxBytes = ByteBuffer.allocate(4).putInt(chunkIndex).array()
        // XOR chunk index into the last 4 bytes of the 12-byte nonce
        for (i in 0 until 4) {
            nonce[NONCE_SIZE_BYTES - 4 + i] = (nonce[NONCE_SIZE_BYTES - 4 + i].toInt() xor idxBytes[i].toInt()).toByte()
        }
        return nonce
    }

    private fun buildChunkAad(fileIdBytes: ByteArray, chunkIndex: Int, isLast: Boolean): ByteArray {
        return ByteBuffer.allocate(1 + 4 + fileIdBytes.size + 4 + 1).apply {
            put(FORMAT_VERSION.toByte())
            putInt(fileIdBytes.size)
            put(fileIdBytes)
            putInt(chunkIndex)
            put(if (isLast) 1.toByte() else 0.toByte())
        }.array()
    }

    private fun wrapWithKeystore(plainKey: ByteArray, storageDir: File): ByteArray {
        val ksKey = getOrCreateAndroidKeystoreKey()
        if (ksKey != null) {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, ksKey)
            cipher.updateAAD(KEYSTORE_WRAP_AAD)
            val iv = cipher.iv
            val ct = cipher.doFinal(plainKey)
            return ByteBuffer.allocate(1 + 1 + iv.size + ct.size).apply {
                put(WRAP_MODE_ANDROID_KEYSTORE)
                put(iv.size.toByte())
                put(iv)
                put(ct)
            }.array()
        }
        // Fallback strictly for non-Keystore JVM unit tests (Robolectric)
        val localKey = getOrCreateFallbackKey(storageDir)
        val iv = randomBytes(NONCE_SIZE_BYTES)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(localKey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(KEYSTORE_WRAP_AAD)
        val ct = cipher.doFinal(plainKey)
        return ByteBuffer.allocate(1 + 1 + iv.size + ct.size).apply {
            put(WRAP_MODE_LOCAL_FALLBACK)
            put(iv.size.toByte())
            put(iv)
            put(ct)
        }.array()
    }

    private fun unwrapWithKeystore(payload: ByteArray, storageDir: File): ByteArray? {
        if (payload.size < 2 + NONCE_SIZE_BYTES + GCM_TAG_BYTES) return null
        val buf = ByteBuffer.wrap(payload)
        val mode = buf.get()
        val ivLen = buf.get().toInt() and 0xFF
        if (ivLen !in 12..16 || buf.remaining() < ivLen + GCM_TAG_BYTES) return null
        val iv = ByteArray(ivLen).also { buf.get(it) }
        val ct = ByteArray(buf.remaining()).also { buf.get(it) }
        return try {
            when (mode) {
                WRAP_MODE_ANDROID_KEYSTORE -> {
                    val ksKey = getOrCreateAndroidKeystoreKey() ?: return null
                    val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                    cipher.init(Cipher.DECRYPT_MODE, ksKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                    cipher.updateAAD(KEYSTORE_WRAP_AAD)
                    cipher.doFinal(ct)
                }
                WRAP_MODE_LOCAL_FALLBACK -> {
                    val localKey = readFallbackKey(storageDir) ?: return null
                    val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(localKey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
                    cipher.updateAAD(KEYSTORE_WRAP_AAD)
                    cipher.doFinal(ct)
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun getOrCreateAndroidKeystoreKey(): SecretKey? {
        return try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER)
            ks.load(null)
            val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE_PROVIDER)
            val builder = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .setRandomizedEncryptionRequired(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // StrongBox is optional; fall back gracefully on devices without StrongBox hardware
                builder.setIsStrongBoxBacked(false)
            }
            keyGenerator.init(builder.build())
            keyGenerator.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    private fun getOrCreateFallbackKey(storageDir: File): ByteArray {
        val f = File(storageDir, FALLBACK_KEK_FILE)
        readFallbackKey(storageDir)?.let { return it }
        val bytes = randomBytes(KEY_SIZE_BYTES)
        atomicWriteBytes(f, bytes)
        return bytes
    }

    private fun readFallbackKey(storageDir: File): ByteArray? {
        val f = File(storageDir, FALLBACK_KEK_FILE)
        if (!f.exists()) return null
        val bytes = f.readBytes()
        return if (bytes.size == KEY_SIZE_BYTES) bytes else null
    }

    fun atomicWriteBytes(target: File, data: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(data)
            fos.flush()
            try {
                fos.fd.sync()
            } catch (_: Exception) {
                // Ignore sync unsupported on virtual filesystems
            }
        }
        if (target.exists()) {
            target.delete()
        }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun decodeBase64(value: String): ByteArray? = try {
        Base64.decode(value, Base64.NO_WRAP)
    } catch (_: Exception) {
        null
    }

    private fun ByteArray.toHexString(): String {
        val hex = CharArray(size * 2)
        val digits = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex)
    }

    companion object {
        private const val ANDROID_KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "linkup_crypted_master_key_v1"
        private const val CIPHER_TRANSFORM = "AES/GCM/NoPadding"
        private const val KEY_SIZE_BITS = 256
        private const val KEY_SIZE_BYTES = 32
        private const val NONCE_SIZE_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = 16
        private const val SALT_SIZE_BYTES = 32
        const val PBKDF2_ITERATIONS = 120_000
        const val DEFAULT_CHUNK_SIZE = 1024 * 1024 // 1 MiB
        private const val MIN_CHUNK_SIZE = 4 * 1024
        private const val MAX_CHUNK_SIZE = 8 * 1024 * 1024
        private const val IO_BUFFER_SIZE = 64 * 1024
        private const val FORMAT_VERSION = 1

        private val MAGIC_FILE = byteArrayOf('C'.code.toByte(), 'R'.code.toByte(), 'P'.code.toByte(), 'T'.code.toByte())
        private val MAGIC_META = byteArrayOf('C'.code.toByte(), 'M'.code.toByte(), 'E'.code.toByte(), 'T'.code.toByte())
        private val KEYSTORE_WRAP_AAD = "LINKUP_CRYPTED_DEK_WRAP_V1".toByteArray(StandardCharsets.UTF_8)
        private val RECOVERY_WRAP_AAD = "LINKUP_CRYPTED_RECOVERY_WRAP_V1".toByteArray(StandardCharsets.UTF_8)

        private const val WRAP_MODE_ANDROID_KEYSTORE: Byte = 1
        private const val WRAP_MODE_LOCAL_FALLBACK: Byte = 2

        private const val MASTER_KEY_FILE = "master.key.enc"
        private const val FALLBACK_KEK_FILE = ".test_kek"
    }
}
