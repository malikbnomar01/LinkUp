package com.example.crypted.data

import com.example.crypted.crypto.CryptedCryptoEngine
import com.example.crypted.model.CryptedBackupResult
import com.example.crypted.model.CryptedItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Arrays
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Handles offline, password-protected encrypted backup export & import (.crptbak)
 * using PBKDF2WithHmacSHA256 + chunked AES-256-GCM streaming.
 */
object CryptedBackupHelper {

    private val BACKUP_MAGIC = byteArrayOf('C'.code.toByte(), 'B'.code.toByte(), 'A'.code.toByte(), 'K'.code.toByte())
    private const val BACKUP_VERSION = 1
    private const val SALT_BYTES = 32
    private const val NONCE_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val CHUNK_SIZE = 1024 * 1024 // 1 MiB
    private const val CIPHER_TRANSFORM = "AES/GCM/NoPadding"

    suspend fun exportBackup(
        output: OutputStream,
        backupPassword: CharArray,
        items: List<CryptedItem>,
        blobsDir: File,
        crypto: CryptedCryptoEngine,
        masterKey: ByteArray,
        serializeItems: (List<CryptedItem>) -> String
    ): CryptedBackupResult = withContext(Dispatchers.IO) {
        if (backupPassword.size < 8) {
            return@withContext CryptedBackupResult(
                success = false,
                message = "Backup password must be at least 8 characters."
            )
        }
        val secureRandom = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val baseNonce = ByteArray(NONCE_BYTES).also { secureRandom.nextBytes(it) }
        val backupKey = crypto.deriveKeyFromPassword(backupPassword, salt)
        val keySpec = SecretKeySpec(backupKey, "AES")

        try {
            val manifestObj = JSONObject().apply {
                put("masterKeyLen", masterKey.size)
                put("items", JSONArray(serializeItems(items)))
                put("createdAtMs", System.currentTimeMillis())
            }
            val manifestBytes = manifestObj.toString().toByteArray(StandardCharsets.UTF_8)

            var totalBytesWritten = 0L
            var chunkCounter = 0

            DataOutputStream(BufferedOutputStream(output, 64 * 1024)).use { out ->
                out.write(BACKUP_MAGIC)
                out.writeByte(BACKUP_VERSION)
                out.writeInt(CryptedCryptoEngine.PBKDF2_ITERATIONS)
                out.writeInt(salt.size)
                out.write(salt)
                out.write(baseNonce)

                // Encrypt manifest + master key as authenticated header block
                val headerPlain = ByteBuffer.allocate(4 + masterKey.size + 4 + manifestBytes.size).apply {
                    putInt(masterKey.size)
                    put(masterKey)
                    putInt(manifestBytes.size)
                    put(manifestBytes)
                }.array()
                writeEncryptedFrame(out, keySpec, baseNonce, chunkCounter++, "MANIFEST", headerPlain)
                Arrays.fill(headerPlain, 0.toByte())

                val blobItems = items.filter { !it.isFolder && !it.blobId.isNullOrBlank() }
                out.writeInt(blobItems.size)

                for (item in blobItems) {
                    val blobId = item.blobId ?: continue
                    val blobFile = File(blobsDir, "$blobId.crpt")
                    if (!blobFile.exists()) {
                        throw IOException("Missing encrypted data for ${item.name}.")
                    }
                    val blobIdBytes = blobId.toByteArray(StandardCharsets.UTF_8)
                    writeEncryptedFrame(out, keySpec, baseNonce, chunkCounter++, "BLOB_ID", blobIdBytes)
                    out.writeLong(blobFile.length())

                    var remaining = blobFile.length()
                    val buf = ByteArray(CHUNK_SIZE)
                    BufferedInputStream(FileInputStream(blobFile), 64 * 1024).use { fin ->
                        while (remaining > 0L) {
                            val toRead = minOf(remaining, buf.size.toLong()).toInt()
                            val read = fin.read(buf, 0, toRead)
                            if (read <= 0) throw IOException("Unexpected end of file while exporting ${item.name}.")
                            val chunk = if (read == buf.size) buf else buf.copyOf(read)
                            writeEncryptedFrame(out, keySpec, baseNonce, chunkCounter++, "BLOB_DATA:$blobId", chunk)
                            remaining -= read
                            totalBytesWritten += read
                        }
                    }
                }
                out.flush()
            }

            CryptedBackupResult(
                success = true,
                itemsExportedOrImported = items.size,
                bytesProcessed = totalBytesWritten,
                message = "Encrypted backup exported (${items.size} items)."
            )
        } catch (e: Exception) {
            CryptedBackupResult(
                success = false,
                message = "Backup export failed: ${e.message ?: "Unknown error"}"
            )
        } finally {
            Arrays.fill(backupKey, 0.toByte())
        }
    }

    suspend fun importBackup(
        input: InputStream,
        backupPassword: CharArray,
        blobsDir: File,
        tempDir: File,
        crypto: CryptedCryptoEngine,
        targetMasterKey: ByteArray,
        existingItems: List<CryptedItem>,
        deserializeItems: (String) -> List<CryptedItem>,
        onMergeItems: (List<CryptedItem>) -> Unit
    ): CryptedBackupResult = withContext(Dispatchers.IO) {
        if (backupPassword.isEmpty()) {
            return@withContext CryptedBackupResult(success = false, message = "Enter the backup password.")
        }
        val stageDir = File(tempDir, "backup_import_${UUID.randomUUID()}")
        stageDir.mkdirs()
        var backupKey: ByteArray? = null
        var sourceMasterKey: ByteArray? = null
        val createdTargetBlobs = mutableListOf<File>()

        try {
            var importedItems: List<CryptedItem>
            val stagedBlobs = mutableMapOf<String, File>()
            var totalBytesRead = 0L

            DataInputStream(BufferedInputStream(input, 64 * 1024)).use { din ->
                val magic = ByteArray(BACKUP_MAGIC.size)
                din.readFully(magic)
                if (!Arrays.equals(magic, BACKUP_MAGIC)) {
                    throw IOException("Selected file is not a valid CRYPTED backup.")
                }
                val version = din.readUnsignedByte()
                if (version != BACKUP_VERSION) {
                    throw IOException("Unsupported backup version: $version")
                }
                val iterations = din.readInt()
                val saltLen = din.readInt()
                if (iterations < 10_000 || saltLen !in 16..64) {
                    throw IOException("Backup header is corrupted.")
                }
                val salt = ByteArray(saltLen).also { din.readFully(it) }
                val baseNonce = ByteArray(NONCE_BYTES).also { din.readFully(it) }

                backupKey = crypto.deriveKeyFromPassword(backupPassword, salt, iterations)
                val keySpec = SecretKeySpec(backupKey!!, "AES")
                var chunkCounter = 0

                val headerPlain = try {
                    readEncryptedFrame(din, keySpec, baseNonce, chunkCounter++, "MANIFEST")
                } catch (_: AEADBadTagException) {
                    throw AEADBadTagException("Incorrect backup password or damaged backup file.")
                }
                val hBuf = ByteBuffer.wrap(headerPlain)
                val mkLen = hBuf.int
                if (mkLen != 32 || hBuf.remaining() < mkLen + 4) {
                    throw IOException("Backup master key entry is invalid.")
                }
                sourceMasterKey = ByteArray(mkLen).also { hBuf.get(it) }
                val mLen = hBuf.int
                if (mLen < 2 || hBuf.remaining() < mLen) {
                    throw IOException("Backup manifest is invalid.")
                }
                val manifestStr = String(ByteArray(mLen).also { hBuf.get(it) }, StandardCharsets.UTF_8)
                Arrays.fill(headerPlain, 0.toByte())

                val manifestObj = JSONObject(manifestStr)
                importedItems = deserializeItems(manifestObj.getJSONArray("items").toString())

                val blobCount = din.readInt()
                if (blobCount < 0 || blobCount > 100_000) {
                    throw IOException("Backup item count is invalid.")
                }

                for (i in 0 until blobCount) {
                    val blobIdBytes = readEncryptedFrame(din, keySpec, baseNonce, chunkCounter++, "BLOB_ID")
                    val blobId = String(blobIdBytes, StandardCharsets.UTF_8)
                    val safeBlobId = blobId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
                    if (safeBlobId.isBlank() || safeBlobId != blobId) {
                        throw IOException("Backup contains an invalid blob identifier.")
                    }
                    val blobLen = din.readLong()
                    if (blobLen < 0L) throw IOException("Backup contains an invalid file length.")
                    val stagedFile = File(stageDir, "$safeBlobId.crpt")
                    var remaining = blobLen
                    BufferedOutputStream(FileOutputStream(stagedFile), 64 * 1024).use { fout ->
                        while (remaining > 0L) {
                            val chunk = readEncryptedFrame(din, keySpec, baseNonce, chunkCounter++, "BLOB_DATA:$blobId")
                            fout.write(chunk)
                            remaining -= chunk.size
                            totalBytesRead += chunk.size
                        }
                        fout.flush()
                    }
                    stagedBlobs[blobId] = stagedFile
                }
            }

            val existingIds = existingItems.map { it.id }.toHashSet()
            val existingHashes = existingItems
                .filter { !it.isFolder && it.sha256Hex.isNotBlank() }
                .map { "${it.name}:${it.sha256Hex}" }
                .toHashSet()

            val sameKey = Arrays.equals(sourceMasterKey, targetMasterKey)
            val newItems = mutableListOf<CryptedItem>()
            blobsDir.mkdirs()

            for (item in importedItems) {
                if (item.id in existingIds) continue
                if (!item.isFolder && "${item.name}:${item.sha256Hex}" in existingHashes) continue

                if (item.isFolder) {
                    newItems.add(item)
                    continue
                }
                val srcBlobId = item.blobId ?: continue
                val stagedBlob = stagedBlobs[srcBlobId] ?: throw IOException("Missing data for ${item.name} in backup.")

                val newBlobId = UUID.randomUUID().toString()
                val targetBlob = File(blobsDir, "$newBlobId.crpt")

                if (sameKey) {
                    // Verify integrity directly against target master key
                    crypto.verifyEncryptedFile(
                        sourceFile = stagedBlob,
                        masterKey = targetMasterKey,
                        expectedFileId = item.id,
                        expectedSizeBytes = item.originalSizeBytes,
                        expectedSha256Hex = item.sha256Hex
                    )
                    stagedBlob.copyTo(targetBlob, overwrite = true)
                    createdTargetBlobs.add(targetBlob)
                } else {
                    // Re-encrypt stream from backup master key to current vault master key via temp file
                    val plainTmp = File(stageDir, "reenc_${UUID.randomUUID()}.tmp")
                    try {
                        FileOutputStream(plainTmp).use { pout ->
                            crypto.decryptFileToStream(
                                sourceFile = stagedBlob,
                                output = pout,
                                masterKey = sourceMasterKey!!,
                                expectedFileId = item.id,
                                expectedSizeBytes = item.originalSizeBytes,
                                expectedSha256Hex = item.sha256Hex
                            )
                        }
                        val encResult = FileInputStream(plainTmp).use { pin ->
                            crypto.encryptStreamToFile(
                                input = pin,
                                destFile = targetBlob,
                                masterKey = targetMasterKey,
                                fileId = item.id
                            )
                        }
                        createdTargetBlobs.add(targetBlob)
                        crypto.verifyEncryptedFile(
                            sourceFile = targetBlob,
                            masterKey = targetMasterKey,
                            expectedFileId = item.id,
                            expectedSizeBytes = encResult.plaintextSizeBytes,
                            expectedSha256Hex = encResult.sha256Hex
                        )
                    } finally {
                        crypto.secureWipeFile(plainTmp)
                    }
                }
                newItems.add(item.copy(blobId = newBlobId, encryptedSizeBytes = targetBlob.length()))
            }

            if (newItems.isNotEmpty()) {
                onMergeItems(newItems)
            }

            CryptedBackupResult(
                success = true,
                itemsExportedOrImported = newItems.size,
                bytesProcessed = totalBytesRead,
                message = if (newItems.isEmpty()) {
                    "Backup verified. All items are already inside CRYPTED."
                } else {
                    "Backup verified and restored ${newItems.size} item(s)."
                }
            )
        } catch (e: AEADBadTagException) {
            createdTargetBlobs.forEach { crypto.secureWipeFile(it) }
            CryptedBackupResult(
                success = false,
                message = "Incorrect backup password or backup file was tampered with."
            )
        } catch (e: Exception) {
            createdTargetBlobs.forEach { crypto.secureWipeFile(it) }
            CryptedBackupResult(
                success = false,
                message = "Backup restore failed: ${e.message ?: "Unknown error"}"
            )
        } finally {
            backupKey?.let { Arrays.fill(it, 0.toByte()) }
            sourceMasterKey?.let { Arrays.fill(it, 0.toByte()) }
            crypto.secureWipeFile(stageDir)
        }
    }

    private fun writeEncryptedFrame(
        out: DataOutputStream,
        keySpec: SecretKeySpec,
        baseNonce: ByteArray,
        counter: Int,
        label: String,
        plaintext: ByteArray
    ) {
        val nonce = deriveFrameNonce(baseNonce, counter)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD("$counter:$label".toByteArray(StandardCharsets.UTF_8))
        val ct = cipher.doFinal(plaintext)
        out.writeInt(ct.size)
        out.write(ct)
    }

    private fun readEncryptedFrame(
        din: DataInputStream,
        keySpec: SecretKeySpec,
        baseNonce: ByteArray,
        counter: Int,
        label: String
    ): ByteArray {
        val ctLen = din.readInt()
        if (ctLen < 16 || ctLen > CHUNK_SIZE + 4 * 1024 * 1024) {
            throw IOException("Backup frame size is invalid.")
        }
        val ct = ByteArray(ctLen).also { din.readFully(it) }
        val nonce = deriveFrameNonce(baseNonce, counter)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD("$counter:$label".toByteArray(StandardCharsets.UTF_8))
        return cipher.doFinal(ct)
    }

    private fun deriveFrameNonce(baseNonce: ByteArray, counter: Int): ByteArray {
        val nonce = baseNonce.copyOf()
        val idx = ByteBuffer.allocate(4).putInt(counter).array()
        for (i in 0 until 4) {
            nonce[NONCE_BYTES - 4 + i] = (nonce[NONCE_BYTES - 4 + i].toInt() xor idx[i].toInt()).toByte()
        }
        return nonce
    }
}
