package com.example.crypted.crypto

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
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
 * - Wraps the 256-bit vault master DEK strictly with an Android Keystore key
 *   configured for BIOMETRIC_STRONG authentication (`setUserAuthenticationRequired(true)`,
 *   `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)`, and
 *   `setInvalidatedByBiometricEnrollment(true)`).
 * - Never writes plaintext encryption keys to preferences or files.
 */
class CryptedCryptoEngine(
    private val context: Context? = null,
    private val vaultDir: File? = null,
    private val testKeyOverride: ByteArray? = null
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

    sealed class KeyCipherResult {
        data class Ready(val cipher: Cipher, val isLegacyMigration: Boolean = false) : KeyCipherResult()
        data object KeyMissing : KeyCipherResult()
        data object KeyInvalidated : KeyCipherResult()
        data class Error(val message: String) : KeyCipherResult()
    }

    private val secureRandom = SecureRandom()

    @Volatile
    private var cachedMasterKey: ByteArray? = null

    private fun randomBytes(count: Int): ByteArray = ByteArray(count).also { secureRandom.nextBytes(it) }

    fun generateSalt(length: Int = SALT_SIZE_BYTES): ByteArray = randomBytes(length)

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

    fun hasWrappedMasterKey(storageDir: File): Boolean =
        File(storageDir, MASTER_KEY_FILE).exists()

    @Synchronized
    fun isUnlocked(): Boolean = cachedMasterKey != null

    @Synchronized
    fun requireUnlockedMasterKey(): ByteArray {
        return cachedMasterKey?.copyOf()
            ?: throw SecurityException("Crypted is locked. Fingerprint authentication is required.")
    }

    /**
     * Prepares a BIOMETRIC_STRONG-bound ENCRYPT Cipher to wrap a fresh 256-bit vault DEK
     * during first-time fingerprint setup. Must be passed into BiometricPrompt.CryptoObject.
     */
    fun createWrapCipher(forceRecreateKey: Boolean = false): KeyCipherResult {
        if (testKeyOverride != null) {
            return try {
                val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(testKeyOverride, "AES"))
                KeyCipherResult.Ready(cipher)
            } catch (e: Exception) {
                KeyCipherResult.Error(e.message ?: "Unable to prepare encryption key.")
            }
        }
        return try {
            val ksKey = getOrCreateBiometricKeystoreKey(forceRecreate = forceRecreateKey)
                ?: return KeyCipherResult.Error("Hardware-backed Android Keystore is unavailable on this device.")
            val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, ksKey)
            KeyCipherResult.Ready(cipher)
        } catch (_: KeyPermanentlyInvalidatedException) {
            KeyCipherResult.KeyInvalidated
        } catch (e: Exception) {
            KeyCipherResult.Error(e.message ?: "Unable to initialize fingerprint-protected encryption key.")
        }
    }

    /**
     * Prepares a BIOMETRIC_STRONG-bound DECRYPT Cipher to unwrap master.key.enc.
     * Detects biometric enrollment invalidation explicitly without deleting any encrypted data.
     */
    fun createUnwrapCipher(storageDir: File): KeyCipherResult {
        val wrappedFile = File(storageDir, MASTER_KEY_FILE)
        if (!wrappedFile.exists()) return KeyCipherResult.KeyMissing
        val payload = try {
            wrappedFile.readBytes()
        } catch (e: Exception) {
            return KeyCipherResult.Error(e.message ?: "Unable to read encrypted key record.")
        }
        if (payload.size < 2 + NONCE_SIZE_BYTES + GCM_TAG_BYTES) {
            return KeyCipherResult.Error("Encrypted master key record is truncated.")
        }
        val mode = payload[0]
        val ivLen = payload[1].toInt() and 0xFF
        if (ivLen !in 12..16 || payload.size < 2 + ivLen + GCM_TAG_BYTES) {
            return KeyCipherResult.Error("Encrypted master key record is corrupted.")
        }
        val iv = payload.copyOfRange(2, 2 + ivLen)

        if (testKeyOverride != null) {
            return try {
                val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(testKeyOverride, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
                KeyCipherResult.Ready(cipher, isLegacyMigration = mode == WRAP_MODE_LEGACY_KEYSTORE)
            } catch (e: Exception) {
                KeyCipherResult.Error(e.message ?: "Unable to initialize test decrypt cipher.")
            }
        }

        return when (mode) {
            WRAP_MODE_BIOMETRIC_KEYSTORE -> {
                try {
                    val ksKey = getExistingKeystoreKey(BIOMETRIC_KEYSTORE_ALIAS)
                        ?: return KeyCipherResult.KeyInvalidated
                    val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                    cipher.init(Cipher.DECRYPT_MODE, ksKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                    KeyCipherResult.Ready(cipher, isLegacyMigration = false)
                } catch (_: KeyPermanentlyInvalidatedException) {
                    KeyCipherResult.KeyInvalidated
                } catch (e: Exception) {
                    KeyCipherResult.Error(e.message ?: "Unable to unlock fingerprint-protected key.")
                }
            }
            WRAP_MODE_LEGACY_KEYSTORE -> {
                // Existing encrypted vaults created before the v2 fingerprint-only upgrade:
                // verify with BIOMETRIC_STRONG first, then unwrap using the legacy alias.
                try {
                    val legacyKey = getExistingKeystoreKey(LEGACY_KEYSTORE_ALIAS)
                        ?: return KeyCipherResult.Error("Legacy vault key is no longer available in device keystore.")
                    val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                    cipher.init(Cipher.DECRYPT_MODE, legacyKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                    KeyCipherResult.Ready(cipher, isLegacyMigration = true)
                } catch (_: KeyPermanentlyInvalidatedException) {
                    KeyCipherResult.KeyInvalidated
                } catch (e: Exception) {
                    KeyCipherResult.Error(e.message ?: "Unable to access legacy vault key.")
                }
            }
            else -> KeyCipherResult.Error("Unsupported encrypted key format.")
        }
    }

    /**
     * Generates a fresh 256-bit vault DEK, wraps it using the BiometricPrompt-authenticated
     * ENCRYPT [authenticatedCipher], persists master.key.enc, and keeps the DEK in memory
     * until lock/background.
     */
    @Synchronized
    fun initAndStoreMasterKey(storageDir: File, authenticatedCipher: Cipher): ByteArray {
        storageDir.mkdirs()
        val wrappedFile = File(storageDir, MASTER_KEY_FILE)
        val freshKey = randomBytes(KEY_SIZE_BYTES)
        val wrapped = wrapWithCipher(freshKey, authenticatedCipher, WRAP_MODE_BIOMETRIC_KEYSTORE)
        atomicWriteBytes(wrappedFile, wrapped)
        cachedMasterKey?.let { Arrays.fill(it, 0.toByte()) }
        cachedMasterKey = freshKey.copyOf()
        return freshKey
    }

    /**
     * Unwraps master.key.enc using the BiometricPrompt-authenticated DECRYPT [authenticatedCipher].
     */
    @Synchronized
    fun unlockMasterKey(storageDir: File, authenticatedCipher: Cipher): ByteArray {
        val wrappedFile = File(storageDir, MASTER_KEY_FILE)
        if (!wrappedFile.exists()) {
            throw IOException("Vault master key record is missing.")
        }
        val payload = wrappedFile.readBytes()
        if (payload.size < 2 + NONCE_SIZE_BYTES + GCM_TAG_BYTES) {
            throw IOException("Vault master key record is truncated.")
        }
        val mode = payload[0]
        val ivLen = payload[1].toInt() and 0xFF
        if (ivLen !in 12..16 || payload.size < 2 + ivLen + GCM_TAG_BYTES) {
            throw IOException("Vault master key record is corrupted.")
        }
        if (mode != WRAP_MODE_BIOMETRIC_KEYSTORE && mode != WRAP_MODE_LEGACY_KEYSTORE) {
            throw IOException("Unsupported encrypted key format.")
        }
        val ct = payload.copyOfRange(2 + ivLen, payload.size)
        authenticatedCipher.updateAAD(KEYSTORE_WRAP_AAD)
        val unwrapped = authenticatedCipher.doFinal(ct)
        if (unwrapped.size != KEY_SIZE_BYTES) {
            throw IOException("Unwrapped vault master key has an invalid length.")
        }
        cachedMasterKey?.let { Arrays.fill(it, 0.toByte()) }
        cachedMasterKey = unwrapped.copyOf()
        return unwrapped
    }

    /**
     * Re-wraps the already-unlocked master DEK under the BIOMETRIC_STRONG Keystore key
     * (used to upgrade legacy vaults after fingerprint authentication or restore from backup).
     */
    @Synchronized
    fun rewrapMasterKeyWithCipher(storageDir: File, masterKey: ByteArray, authenticatedEncryptCipher: Cipher) {
        require(masterKey.size == KEY_SIZE_BYTES) { "Master key must be 256 bits." }
        storageDir.mkdirs()
        val wrapped = wrapWithCipher(masterKey, authenticatedEncryptCipher, WRAP_MODE_BIOMETRIC_KEYSTORE)
        atomicWriteBytes(File(storageDir, MASTER_KEY_FILE), wrapped)
        cachedMasterKey?.let { Arrays.fill(it, 0.toByte()) }
        cachedMasterKey = masterKey.copyOf()
    }

    /**
     * Clears the in-memory vault master key immediately on lock or backgrounding.
     */
    @Synchronized
    fun clearMemoryKey() {
        cachedMasterKey?.let { Arrays.fill(it, 0.toByte()) }
        cachedMasterKey = null
    }

    @Synchronized
    internal fun unlockWithLegacyOrTestKey(storageDir: File): ByteArray {
        val testKey = testKeyOverride
            ?: throw SecurityException("Biometric-authenticated cipher is required.")
        val wrappedFile = File(storageDir, MASTER_KEY_FILE)
        return if (wrappedFile.exists()) {
            val payload = wrappedFile.readBytes()
            val ivLen = payload[1].toInt() and 0xFF
            val iv = payload.copyOfRange(2, 2 + ivLen)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(testKey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            unlockMasterKey(storageDir, cipher)
        } else {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(testKey, "AES"))
            initAndStoreMasterKey(storageDir, cipher)
        }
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

    private fun wrapWithCipher(plainKey: ByteArray, cipher: Cipher, modeByte: Byte): ByteArray {
        val iv = cipher.iv ?: throw IOException("Encryption cipher missing generated IV.")
        cipher.updateAAD(KEYSTORE_WRAP_AAD)
        val ct = cipher.doFinal(plainKey)
        return ByteBuffer.allocate(1 + 1 + iv.size + ct.size).apply {
            put(modeByte)
            put(iv.size.toByte())
            put(iv)
            put(ct)
        }.array()
    }

    private fun getExistingKeystoreKey(alias: String): SecretKey? {
        return try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER)
            ks.load(null)
            ks.getKey(alias, null) as? SecretKey
        } catch (_: Exception) {
            null
        }
    }

    private fun getOrCreateBiometricKeystoreKey(forceRecreate: Boolean = false): SecretKey? {
        return try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER)
            ks.load(null)
            if (forceRecreate && ks.containsAlias(BIOMETRIC_KEYSTORE_ALIAS)) {
                ks.deleteEntry(BIOMETRIC_KEYSTORE_ALIAS)
            }
            val existing = ks.getKey(BIOMETRIC_KEYSTORE_ALIAS, null) as? SecretKey
            if (existing != null && !forceRecreate) return existing

            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE_PROVIDER)
            val builder = KeyGenParameterSpec.Builder(
                BIOMETRIC_KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .setRandomizedEncryptionRequired(true)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            } else {
                @Suppress("DEPRECATION")
                builder.setUserAuthenticationValidityDurationSeconds(-1)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                builder.setIsStrongBoxBacked(false)
            }
            keyGenerator.init(builder.build())
            keyGenerator.generateKey()
        } catch (_: Exception) {
            null
        }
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
        private const val LEGACY_KEYSTORE_ALIAS = "linkup_crypted_master_key_v1"
        private const val BIOMETRIC_KEYSTORE_ALIAS = "linkup_crypted_strong_bio_key_v2"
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

        private const val WRAP_MODE_LEGACY_KEYSTORE: Byte = 1
        private const val WRAP_MODE_BIOMETRIC_KEYSTORE: Byte = 3

        private const val MASTER_KEY_FILE = "master.key.enc"
    }
}
