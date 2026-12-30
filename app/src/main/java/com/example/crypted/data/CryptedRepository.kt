package com.example.crypted.data

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import com.example.crypted.crypto.CryptedCryptoEngine
import com.example.crypted.model.CryptedAuthMethod
import com.example.crypted.model.CryptedBackupResult
import com.example.crypted.model.CryptedCategory
import com.example.crypted.model.CryptedItem
import com.example.crypted.model.CryptedJournalEntry
import com.example.crypted.model.CryptedJournalState
import com.example.crypted.model.CryptedLockTimeout
import com.example.crypted.model.CryptedOperationResult
import com.example.crypted.model.CryptedPendingImport
import com.example.crypted.model.CryptedProgress
import com.example.crypted.model.CryptedRestoreRequest
import com.example.crypted.model.CryptedSettings
import com.example.crypted.model.CryptedStatus
import com.example.crypted.model.CryptedStorageStats
import com.example.crypted.model.sanitizeSafeEntryName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID

/**
 * Offline private encrypted storage repository for CRYPTED.
 *
 * All encrypted content lives strictly inside app-private storage (`filesDir/.crypted_vault/`).
 * Metadata (`index.enc`) and operation journal (`journal.enc`) are AES-256-GCM encrypted.
 * `.nomedia` files prevent media scanning of vault and temporary directories.
 * No cloud uploads, no internet calls, no external thumbnails, no notifications.
 */
class CryptedRepository(
    private val context: Context,
    val crypto: CryptedCryptoEngine = CryptedCryptoEngine(context),
    private val vaultRootOverride: File? = null,
    private val tempRootOverride: File? = null
) {
    val vaultDir: File
        get() = vaultRootOverride ?: File(context.filesDir, VAULT_DIR_NAME)
    val blobsDir: File
        get() = File(vaultDir, BLOBS_DIR_NAME)
    val tempDir: File
        get() = tempRootOverride ?: File(context.cacheDir, TEMP_DIR_NAME)

    private val authFile: File get() = File(vaultDir, AUTH_CONFIG_FILE)
    private val indexFile: File get() = File(vaultDir, INDEX_FILE_NAME)
    private val journalFile: File get() = File(vaultDir, JOURNAL_FILE_NAME)

    private val _items = MutableStateFlow<List<CryptedItem>>(emptyList())
    val items: StateFlow<List<CryptedItem>> = _items.asStateFlow()

    private val _settings = MutableStateFlow(CryptedSettings())
    val settings: StateFlow<CryptedSettings> = _settings.asStateFlow()

    private val _stats = MutableStateFlow(CryptedStorageStats())
    val stats: StateFlow<CryptedStorageStats> = _stats.asStateFlow()

    private val _progress = MutableStateFlow<CryptedProgress?>(null)
    val progress: StateFlow<CryptedProgress?> = _progress.asStateFlow()

    private val activeTempFiles = mutableSetOf<File>()

    init {
        ensurePrivateDirsAndNoMedia()
        loadAuthSettings()
        wipeAllTempFiles()
    }

    private fun ensurePrivateDirsAndNoMedia() {
        listOf(vaultDir, blobsDir, tempDir).forEach { dir ->
            if (!dir.exists()) dir.mkdirs()
            val nomedia = File(dir, ".nomedia")
            if (!nomedia.exists()) {
                try {
                    nomedia.createNewFile()
                } catch (_: Exception) {
                    // Best effort
                }
            }
        }
    }

    // region Authentication & Settings

    fun isConfigured(): Boolean = _settings.value.isConfigured

    private fun readAuthJson(): JSONObject? {
        if (!authFile.exists()) return null
        return try {
            JSONObject(authFile.readText(StandardCharsets.UTF_8))
        } catch (_: Exception) {
            null
        }
    }

    private fun writeAuthJson(obj: JSONObject) {
        ensurePrivateDirsAndNoMedia()
        crypto.atomicWriteBytes(authFile, obj.toString().toByteArray(StandardCharsets.UTF_8))
    }

    private fun loadAuthSettings() {
        val json = readAuthJson()
        if (json == null) {
            _settings.value = CryptedSettings(isConfigured = false)
            return
        }
        val method = runCatching {
            CryptedAuthMethod.valueOf(json.optString("authMethod", CryptedAuthMethod.PIN.name))
        }.getOrDefault(CryptedAuthMethod.PIN)
        val timeout = runCatching {
            CryptedLockTimeout.valueOf(json.optString("autoLockTimeout", CryptedLockTimeout.MINUTES_1.name))
        }.getOrDefault(CryptedLockTimeout.MINUTES_1)
        _settings.value = CryptedSettings(
            isConfigured = json.optBoolean("configured", false),
            authMethod = method,
            biometricEnabled = json.optBoolean("biometricEnabled", false),
            lockOnBackground = json.optBoolean("lockOnBackground", true),
            autoLockTimeout = timeout,
            hasRecoveryCode = json.optString("recoveryHash", "").isNotBlank(),
            lastBackupAtMs = json.optLong("lastBackupAtMs", 0L)
        )
    }

    /**
     * Initializes CRYPTED credentials with salted PBKDF2WithHmacSHA256.
     * Generates and returns a one-time recovery code so users can reset credentials if forgotten.
     */
    suspend fun setupCredentials(
        secret: CharArray,
        method: CryptedAuthMethod,
        enableBiometric: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        val validationError = validateSecret(secret, method)
        if (validationError != null) return@withContext Result.failure(IllegalArgumentException(validationError))
        try {
            ensurePrivateDirsAndNoMedia()
            val masterKey = crypto.getOrCreateMasterKey(vaultDir)
            val hashRecord = crypto.hashSecret(secret, method)
            val recoveryCode = crypto.generateRecoveryCode()
            val normalizedRecovery = crypto.normalizeRecoveryCode(recoveryCode).toCharArray()
            val recoveryHash = crypto.hashSecret(normalizedRecovery, CryptedAuthMethod.PASSWORD)
            val recoveryWrappedKey = crypto.wrapKeyWithPassword(masterKey, normalizedRecovery)

            val json = JSONObject().apply {
                put("configured", true)
                put("authMethod", method.name)
                put("salt", hashRecord.saltBase64)
                put("hash", hashRecord.hashBase64)
                put("iterations", hashRecord.iterations)
                put("biometricEnabled", enableBiometric)
                put("lockOnBackground", true)
                put("autoLockTimeout", CryptedLockTimeout.MINUTES_1.name)
                put("recoverySalt", recoveryHash.saltBase64)
                put("recoveryHash", recoveryHash.hashBase64)
                put("recoveryIterations", recoveryHash.iterations)
                put("recoveryWrappedMasterKey", Base64.encodeToString(recoveryWrappedKey, Base64.NO_WRAP))
                put("failedAttempts", 0)
                put("lockedUntilMs", 0L)
            }
            writeAuthJson(json)
            loadAuthSettings()
            if (!indexFile.exists()) {
                persistIndexLocked(emptyList(), masterKey)
            }
            loadVaultData()
            Result.success(recoveryCode)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getLockoutRemainingMs(nowMs: Long = System.currentTimeMillis()): Long {
        val json = readAuthJson() ?: return 0L
        val lockedUntil = json.optLong("lockedUntilMs", 0L)
        return (lockedUntil - nowMs).coerceAtLeast(0L)
    }

    fun getFailedAttempts(): Int = readAuthJson()?.optInt("failedAttempts", 0) ?: 0

    sealed class AuthResult {
        data object Success : AuthResult()
        data class Invalid(val attemptsRemainingBeforeLockout: Int) : AuthResult()
        data class LockedOut(val remainingMs: Long) : AuthResult()
        data object NotConfigured : AuthResult()
    }

    suspend fun verifyCredentials(
        secret: CharArray,
        nowMs: Long = System.currentTimeMillis()
    ): AuthResult = withContext(Dispatchers.IO) {
        val json = readAuthJson() ?: return@withContext AuthResult.NotConfigured
        if (!json.optBoolean("configured", false)) return@withContext AuthResult.NotConfigured

        val lockedUntil = json.optLong("lockedUntilMs", 0L)
        if (nowMs < lockedUntil) {
            return@withContext AuthResult.LockedOut(lockedUntil - nowMs)
        }

        val method = runCatching {
            CryptedAuthMethod.valueOf(json.optString("authMethod", CryptedAuthMethod.PIN.name))
        }.getOrDefault(CryptedAuthMethod.PIN)
        val record = CryptedCryptoEngine.PasswordHashRecord(
            method = method,
            saltBase64 = json.optString("salt"),
            hashBase64 = json.optString("hash"),
            iterations = json.optInt("iterations", CryptedCryptoEngine.PBKDF2_ITERATIONS)
        )

        val valid = crypto.verifySecret(secret, record)
        if (valid) {
            json.put("failedAttempts", 0)
            json.put("lockedUntilMs", 0L)
            writeAuthJson(json)
            performStartupRecovery()
            loadVaultData()
            AuthResult.Success
        } else {
            val fails = json.optInt("failedAttempts", 0) + 1
            json.put("failedAttempts", fails)
            if (fails >= MAX_FAILED_ATTEMPTS) {
                val multiplier = 1L shl (fails - MAX_FAILED_ATTEMPTS).coerceAtMost(4)
                val cooldownMs = (BASE_LOCKOUT_MS * multiplier).coerceAtMost(MAX_LOCKOUT_MS)
                json.put("lockedUntilMs", nowMs + cooldownMs)
                writeAuthJson(json)
                AuthResult.LockedOut(cooldownMs)
            } else {
                writeAuthJson(json)
                AuthResult.Invalid(MAX_FAILED_ATTEMPTS - fails)
            }
        }
    }

    suspend fun resetCredentialsWithRecoveryCode(
        recoveryCode: String,
        newSecret: CharArray,
        newMethod: CryptedAuthMethod
    ): Result<String> = withContext(Dispatchers.IO) {
        val validationError = validateSecret(newSecret, newMethod)
        if (validationError != null) return@withContext Result.failure(IllegalArgumentException(validationError))
        val json = readAuthJson() ?: return@withContext Result.failure(IllegalStateException("CRYPTED is not configured."))
        val rSalt = json.optString("recoverySalt")
        val rHash = json.optString("recoveryHash")
        val rIter = json.optInt("recoveryIterations", CryptedCryptoEngine.PBKDF2_ITERATIONS)
        if (rSalt.isBlank() || rHash.isBlank()) {
            return@withContext Result.failure(IllegalStateException("No recovery code is configured."))
        }
        val normalized = crypto.normalizeRecoveryCode(recoveryCode).toCharArray()
        val ok = crypto.verifySecret(
            normalized,
            CryptedCryptoEngine.PasswordHashRecord(CryptedAuthMethod.PASSWORD, rSalt, rHash, rIter)
        )
        if (!ok) return@withContext Result.failure(SecurityException("Invalid recovery code."))

        // Restore master key if wrapped with recovery code and missing in keystore
        val wrappedB64 = json.optString("recoveryWrappedMasterKey")
        if (wrappedB64.isNotBlank()) {
            val wrapped = runCatching { Base64.decode(wrappedB64, Base64.NO_WRAP) }.getOrNull()
            if (wrapped != null) {
                val recoveredKey = crypto.unwrapKeyWithPassword(wrapped, normalized)
                if (recoveredKey != null && recoveredKey.size == 32) {
                    crypto.installMasterKey(vaultDir, recoveredKey)
                }
            }
        }

        val masterKey = crypto.getOrCreateMasterKey(vaultDir)
        val newRecord = crypto.hashSecret(newSecret, newMethod)
        val newRecoveryCode = crypto.generateRecoveryCode()
        val newNormalized = crypto.normalizeRecoveryCode(newRecoveryCode).toCharArray()
        val newRecoveryHash = crypto.hashSecret(newNormalized, CryptedAuthMethod.PASSWORD)
        val newRecoveryWrapped = crypto.wrapKeyWithPassword(masterKey, newNormalized)

        json.apply {
            put("authMethod", newMethod.name)
            put("salt", newRecord.saltBase64)
            put("hash", newRecord.hashBase64)
            put("iterations", newRecord.iterations)
            put("recoverySalt", newRecoveryHash.saltBase64)
            put("recoveryHash", newRecoveryHash.hashBase64)
            put("recoveryIterations", newRecoveryHash.iterations)
            put("recoveryWrappedMasterKey", Base64.encodeToString(newRecoveryWrapped, Base64.NO_WRAP))
            put("failedAttempts", 0)
            put("lockedUntilMs", 0L)
        }
        writeAuthJson(json)
        loadAuthSettings()
        loadVaultData()
        Result.success(newRecoveryCode)
    }

    suspend fun changeCredentials(
        currentSecret: CharArray,
        newSecret: CharArray,
        newMethod: CryptedAuthMethod
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val check = verifyCredentials(currentSecret)
        if (check !is AuthResult.Success) {
            return@withContext Result.failure(SecurityException("Current PIN/password is incorrect."))
        }
        val validationError = validateSecret(newSecret, newMethod)
        if (validationError != null) return@withContext Result.failure(IllegalArgumentException(validationError))
        val json = readAuthJson() ?: return@withContext Result.failure(IllegalStateException("Not configured."))
        val record = crypto.hashSecret(newSecret, newMethod)
        json.apply {
            put("authMethod", newMethod.name)
            put("salt", record.saltBase64)
            put("hash", record.hashBase64)
            put("iterations", record.iterations)
            put("failedAttempts", 0)
            put("lockedUntilMs", 0L)
        }
        writeAuthJson(json)
        loadAuthSettings()
        Result.success(Unit)
    }

    fun updateSettings(
        biometricEnabled: Boolean? = null,
        lockOnBackground: Boolean? = null,
        autoLockTimeout: CryptedLockTimeout? = null
    ) {
        val json = readAuthJson() ?: return
        biometricEnabled?.let { json.put("biometricEnabled", it) }
        lockOnBackground?.let { json.put("lockOnBackground", it) }
        autoLockTimeout?.let { json.put("autoLockTimeout", it.name) }
        writeAuthJson(json)
        loadAuthSettings()
    }

    fun validateSecret(secret: CharArray, method: CryptedAuthMethod): String? = when (method) {
        CryptedAuthMethod.PIN -> when {
            secret.size !in 4..12 -> "PIN must be between 4 and 12 digits."
            !secret.all { it.isDigit() } -> "PIN must contain only digits."
            else -> null
        }
        CryptedAuthMethod.PASSWORD -> when {
            secret.size < 6 -> "Password must be at least 6 characters."
            else -> null
        }
    }

    /**
     * Marks vault locked: wipes all temporary decrypted files and clears cached key from memory.
     * Does NOT delete any encrypted user data.
     */
    fun onLockOrBackground() {
        wipeAllTempFiles()
        crypto.clearMemoryKey()
    }

    /**
     * Loads stats safely without exposing decrypted file names (used for VIP expired banner).
     */
    fun getEncryptedBlobStorageBytesOnly(): Long {
        if (!blobsDir.exists()) return 0L
        return blobsDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".crpt") }
            ?.sumOf { it.length() } ?: 0L
    }

    // endregion

    // region Index, Journal & Crash Recovery

    suspend fun loadVaultData() = withContext(Dispatchers.IO) {
        ensurePrivateDirsAndNoMedia()
        if (!indexFile.exists()) {
            _items.value = emptyList()
            recomputeStats(emptyList())
            return@withContext
        }
        try {
            val masterKey = crypto.getOrCreateMasterKey(vaultDir)
            val plainBytes = crypto.decryptBytes(indexFile.readBytes(), masterKey, INDEX_AAD)
            val parsed = deserializeItems(String(plainBytes, StandardCharsets.UTF_8))
            _items.value = parsed
            recomputeStats(parsed)
        } catch (_: Exception) {
            // Preserve file on disk; never silently wipe user index
            _items.value = emptyList()
            recomputeStats(emptyList())
        }
    }

    suspend fun performStartupRecovery(): Int = withContext(Dispatchers.IO) {
        ensurePrivateDirsAndNoMedia()
        var cleaned = 0
        // 1. Wipe any leftover decrypted temporary files
        wipeAllTempFiles()
        // 2. Remove orphaned partial .part files from interrupted encryptions
        blobsDir.listFiles()?.forEach { f ->
            if (f.name.endsWith(".part") || f.name.endsWith(".tmp")) {
                crypto.secureWipeFile(f)
                cleaned++
            }
        }
        // 3. Reconcile unfinished journal entries
        val entries = readJournal()
        val pending = entries.filter {
            it.state == CryptedJournalState.ENCRYPTING ||
                it.state == CryptedJournalState.VERIFYING ||
                it.state == CryptedJournalState.DECRYPTING
        }
        if (pending.isNotEmpty()) {
            val knownBlobs = _items.value.mapNotNull { it.blobId }.toSet()
            pending.forEach { entry ->
                val blobId = entry.blobId
                if (!blobId.isNullOrBlank() && blobId !in knownBlobs && entry.state != CryptedJournalState.DECRYPTING) {
                    val orphan = File(blobsDir, "$blobId.crpt")
                    if (orphan.exists()) {
                        crypto.secureWipeFile(orphan)
                        cleaned++
                    }
                }
            }
            writeJournal(emptyList())
        }
        cleaned
    }

    private fun readJournal(): List<CryptedJournalEntry> {
        if (!journalFile.exists()) return emptyList()
        return try {
            val masterKey = crypto.getOrCreateMasterKey(vaultDir)
            val plain = crypto.decryptBytes(journalFile.readBytes(), masterKey, JOURNAL_AAD)
            val arr = JSONArray(String(plain, StandardCharsets.UTF_8))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                CryptedJournalEntry(
                    opId = o.getString("opId"),
                    itemId = o.optString("itemId").takeIf { it.isNotBlank() },
                    blobId = o.optString("blobId").takeIf { it.isNotBlank() },
                    state = runCatching { CryptedJournalState.valueOf(o.getString("state")) }
                        .getOrDefault(CryptedJournalState.FAILED),
                    startedAtMs = o.optLong("startedAtMs", 0L),
                    description = o.optString("description")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeJournal(entries: List<CryptedJournalEntry>) {
        try {
            val masterKey = crypto.getOrCreateMasterKey(vaultDir)
            val arr = JSONArray()
            entries.forEach { e ->
                arr.put(JSONObject().apply {
                    put("opId", e.opId)
                    put("itemId", e.itemId ?: "")
                    put("blobId", e.blobId ?: "")
                    put("state", e.state.name)
                    put("startedAtMs", e.startedAtMs)
                    put("description", e.description)
                })
            }
            val encrypted = crypto.encryptBytes(arr.toString().toByteArray(StandardCharsets.UTF_8), masterKey, JOURNAL_AAD)
            crypto.atomicWriteBytes(journalFile, encrypted)
        } catch (_: Exception) {
            // Non-fatal
        }
    }

    private fun persistIndexLocked(list: List<CryptedItem>, masterKey: ByteArray) {
        val jsonStr = serializeItems(list)
        val encrypted = crypto.encryptBytes(jsonStr.toByteArray(StandardCharsets.UTF_8), masterKey, INDEX_AAD)
        crypto.atomicWriteBytes(indexFile, encrypted)
        _items.value = list
        recomputeStats(list)
    }

    private fun recomputeStats(list: List<CryptedItem>) {
        val files = list.filter { !it.isFolder }
        val folders = list.filter { it.isFolder }
        val origExists = files.count { !it.originalRemoved || it.status == CryptedStatus.ENCRYPTED_ORIGINAL_EXISTS }
        _stats.value = CryptedStorageStats(
            itemCount = files.size,
            folderCount = folders.size,
            encryptedTotalBytes = files.sumOf { it.encryptedSizeBytes.coerceAtLeast(0L) },
            originalTotalBytes = files.sumOf { it.originalSizeBytes.coerceAtLeast(0L) },
            originalStillExistsCount = origExists
        )
    }

    // endregion

    // region Pending Import Inspection

    suspend fun inspectUriForImport(uri: Uri): CryptedPendingImport? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var displayName = "item"
        var size = 0L
        var mimeType = resolver.getType(uri) ?: ""
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !c.isNull(nameIdx)) displayName = c.getString(nameIdx)
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
                }
            }
        } catch (_: Exception) {
            displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "item"
        }
        if (mimeType.isBlank()) mimeType = guessMimeType(displayName)
        CryptedPendingImport(
            id = UUID.randomUUID().toString(),
            name = displayName,
            mimeType = mimeType,
            category = CryptedCategory.fromFileNameAndMime(displayName, mimeType, isFolder = false),
            sizeBytes = size.coerceAtLeast(0L),
            originalLocation = uri.toString(),
            isFolder = false,
            sourceUri = uri.toString()
        )
    }

    suspend fun inspectTreeUriForImport(treeUri: Uri): CryptedPendingImport? = withContext(Dispatchers.IO) {
        try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            var name = "Folder"
            context.contentResolver.query(
                rootDocUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) name = c.getString(0) ?: "Folder"
            }
            val (count, totalSize) = countSafTreeRecursive(treeUri, docId)
            CryptedPendingImport(
                id = UUID.randomUUID().toString(),
                name = name,
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                category = CryptedCategory.FOLDERS,
                sizeBytes = totalSize,
                originalLocation = treeUri.toString(),
                isFolder = true,
                childCount = count,
                sourceUri = treeUri.toString()
            )
        } catch (_: Exception) {
            null
        }
    }

    fun inspectFileForImport(file: File): CryptedPendingImport? {
        if (!file.exists()) return null
        return if (file.isDirectory) {
            val (count, totalSize) = countLocalDirRecursive(file)
            CryptedPendingImport(
                id = UUID.randomUUID().toString(),
                name = file.name,
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                category = CryptedCategory.FOLDERS,
                sizeBytes = totalSize,
                originalLocation = file.absolutePath,
                isFolder = true,
                childCount = count,
                sourcePath = file.absolutePath
            )
        } else {
            val mime = guessMimeType(file.name)
            CryptedPendingImport(
                id = UUID.randomUUID().toString(),
                name = file.name,
                mimeType = mime,
                category = CryptedCategory.fromFileNameAndMime(file.name, mime, isFolder = false),
                sizeBytes = file.length().coerceAtLeast(0L),
                originalLocation = file.absolutePath,
                isFolder = false,
                sourcePath = file.absolutePath
            )
        }
    }

    private fun countLocalDirRecursive(dir: File): Pair<Int, Long> {
        var count = 0
        var size = 0L
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                val (c, s) = countLocalDirRecursive(child)
                count += c
                size += s
            } else if (child.isFile) {
                count++
                size += child.length().coerceAtLeast(0L)
            }
        }
        return count to size
    }

    private fun countSafTreeRecursive(treeUri: Uri, parentDocId: String): Pair<Int, Long> {
        var count = 0
        var size = 0L
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val proj = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        runCatching {
            context.contentResolver.query(childrenUri, proj, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val cid = c.getString(0) ?: continue
                    val mime = c.getString(1) ?: ""
                    val sz = if (c.isNull(2)) 0L else c.getLong(2)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        val (cc, cs) = countSafTreeRecursive(treeUri, cid)
                        count += cc
                        size += cs
                    } else {
                        count++
                        size += sz.coerceAtLeast(0L)
                    }
                }
            }
        }
        return count to size
    }

    // endregion

    // region Encryption Pipeline (Verified Before Original Deletion)

    suspend fun importPendingItems(
        pendingList: List<CryptedPendingImport>,
        targetParentFolderId: String? = null,
        onFilesChanged: () -> Unit = {}
    ): CryptedOperationResult = withContext(Dispatchers.IO) {
        ensurePrivateDirsAndNoMedia()
        val masterKey = crypto.getOrCreateMasterKey(vaultDir)
        val currentList = _items.value.toMutableList()
        var succeeded = 0
        var originalsRemoved = 0
        var originalsStillExist = 0
        var duplicatesSkipped = 0
        var failed = 0
        val messages = mutableListOf<String>()

        val totalBytes = pendingList.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        var processedBytesGlobal = 0L

        for ((idx, pending) in pendingList.withIndex()) {
            _progress.value = CryptedProgress(
                operationLabel = "Encrypting",
                currentFileName = pending.name,
                processedBytes = processedBytesGlobal,
                totalBytes = totalBytes,
                processedItems = idx,
                totalItems = pendingList.size
            )
            if (pending.isFolder) {
                val res = if (pending.sourcePath != null) {
                    encryptLocalFolderRecursive(
                        folder = File(pending.sourcePath),
                        parentFolderId = targetParentFolderId,
                        masterKey = masterKey,
                        itemsList = currentList,
                        totalBytes = totalBytes,
                        baseProcessedBytes = processedBytesGlobal
                    )
                } else if (pending.sourceUri != null) {
                    val treeUri = Uri.parse(pending.sourceUri)
                    val docId = DocumentsContract.getTreeDocumentId(treeUri)
                    encryptSafFolderRecursive(
                        treeUri = treeUri,
                        docId = docId,
                        folderName = pending.name,
                        parentFolderId = targetParentFolderId,
                        masterKey = masterKey,
                        itemsList = currentList,
                        totalBytes = totalBytes,
                        baseProcessedBytes = processedBytesGlobal
                    )
                } else {
                    CryptedOperationResult(0, 0, 0, 0, 1, listOf("Unsupported folder source: ${pending.name}"))
                }
                succeeded += res.succeeded
                originalsRemoved += res.originalsRemoved
                originalsStillExist += res.originalsStillExist
                duplicatesSkipped += res.duplicatesSkipped
                failed += res.failed
                messages.addAll(res.messages)
                processedBytesGlobal += pending.sizeBytes.coerceAtLeast(0L)
            } else {
                val outcome = encryptSingleSource(
                    name = pending.name,
                    mimeType = pending.mimeType,
                    expectedSize = pending.sizeBytes,
                    sourcePath = pending.sourcePath,
                    sourceUri = pending.sourceUri?.let { Uri.parse(it) },
                    isSafDocument = pending.sourceUri != null &&
                        runCatching { DocumentsContract.isDocumentUri(context, Uri.parse(pending.sourceUri)) }.getOrDefault(false),
                    parentFolderId = targetParentFolderId,
                    masterKey = masterKey,
                    itemsList = currentList,
                    onBytesProgress = { fileBytes ->
                        _progress.value = CryptedProgress(
                            operationLabel = "Encrypting & Verifying",
                            currentFileName = pending.name,
                            processedBytes = processedBytesGlobal + fileBytes,
                            totalBytes = totalBytes,
                            processedItems = idx,
                            totalItems = pendingList.size
                        )
                    }
                )
                when (outcome) {
                    is SingleEncryptOutcome.Success -> {
                        succeeded++
                        if (outcome.item.originalRemoved) originalsRemoved++ else {
                            originalsStillExist++
                            outcome.item.statusMessage?.let { messages.add(it) }
                        }
                    }
                    is SingleEncryptOutcome.Duplicate -> {
                        duplicatesSkipped++
                        messages.add("Skipped duplicate: ${pending.name}")
                    }
                    is SingleEncryptOutcome.Error -> {
                        failed++
                        messages.add(outcome.message)
                    }
                }
                processedBytesGlobal += pending.sizeBytes.coerceAtLeast(0L)
            }
        }

        persistIndexLocked(currentList, masterKey)
        writeJournal(emptyList())
        _progress.value = null
        if (originalsRemoved > 0) {
            onFilesChanged()
        }
        CryptedOperationResult(
            succeeded = succeeded,
            originalsRemoved = originalsRemoved,
            originalsStillExist = originalsStillExist,
            duplicatesSkipped = duplicatesSkipped,
            failed = failed,
            messages = messages
        )
    }

    /**
     * Public helper for tests and direct local file import with strict verify-before-delete semantics.
     */
    suspend fun encryptLocalFile(
        sourceFile: File,
        parentFolderId: String? = null,
        onBeforeVerifyHook: ((blobFile: File) -> Unit)? = null,
        onFilesChanged: () -> Unit = {}
    ): Result<CryptedItem> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || !sourceFile.isFile) {
            return@withContext Result.failure(IOException("Source file does not exist."))
        }
        val masterKey = crypto.getOrCreateMasterKey(vaultDir)
        val currentList = _items.value.toMutableList()
        val outcome = encryptSingleSource(
            name = sourceFile.name,
            mimeType = guessMimeType(sourceFile.name),
            expectedSize = sourceFile.length(),
            sourcePath = sourceFile.absolutePath,
            sourceUri = null,
            isSafDocument = false,
            parentFolderId = parentFolderId,
            masterKey = masterKey,
            itemsList = currentList,
            onBeforeVerifyHook = onBeforeVerifyHook
        )
        when (outcome) {
            is SingleEncryptOutcome.Success -> {
                persistIndexLocked(currentList, masterKey)
                writeJournal(emptyList())
                if (outcome.item.originalRemoved) onFilesChanged()
                Result.success(outcome.item)
            }
            is SingleEncryptOutcome.Duplicate -> Result.failure(IllegalStateException("This file is already encrypted in CRYPTED."))
            is SingleEncryptOutcome.Error -> Result.failure(IOException(outcome.message))
        }
    }

    private sealed class SingleEncryptOutcome {
        data class Success(val item: CryptedItem) : SingleEncryptOutcome()
        data object Duplicate : SingleEncryptOutcome()
        data class Error(val message: String) : SingleEncryptOutcome()
    }

    private fun encryptSingleSource(
        name: String,
        mimeType: String,
        expectedSize: Long,
        sourcePath: String?,
        sourceUri: Uri?,
        isSafDocument: Boolean,
        parentFolderId: String?,
        masterKey: ByteArray,
        itemsList: MutableList<CryptedItem>,
        onBeforeVerifyHook: ((blobFile: File) -> Unit)? = null,
        onBytesProgress: ((Long) -> Unit)? = null
    ): SingleEncryptOutcome {
        val originalLoc = sourcePath ?: sourceUri?.toString().orEmpty()
        // Duplicate check by original location & size within same parent
        val dupByPath = itemsList.any {
            !it.isFolder &&
                it.parentFolderId == parentFolderId &&
                it.originalPath == originalLoc &&
                it.originalSizeBytes == expectedSize &&
                expectedSize >= 0L
        }
        if (dupByPath) return SingleEncryptOutcome.Duplicate

        val itemId = UUID.randomUUID().toString()
        val blobId = UUID.randomUUID().toString()
        val partFile = File(blobsDir, "$blobId.crpt.part")
        val finalBlobFile = File(blobsDir, "$blobId.crpt")
        val opId = UUID.randomUUID().toString()

        writeJournal(
            listOf(
                CryptedJournalEntry(
                    opId = opId,
                    itemId = itemId,
                    blobId = blobId,
                    state = CryptedJournalState.ENCRYPTING,
                    startedAtMs = System.currentTimeMillis(),
                    description = name
                )
            )
        )

        return try {
            // Step 1: Stream-encrypt source into staging .part file
            val encResult = openSourceInputStream(sourcePath, sourceUri).use { input ->
                crypto.encryptStreamToFile(
                    input = input,
                    destFile = partFile,
                    masterKey = masterKey,
                    fileId = itemId,
                    onProgress = onBytesProgress
                )
            }

            // Duplicate check by exact content hash + filename within same parent
            val dupByHash = itemsList.any {
                !it.isFolder &&
                    it.parentFolderId == parentFolderId &&
                    it.name == name &&
                    it.sha256Hex.equals(encResult.sha256Hex, ignoreCase = true)
            }
            if (dupByHash) {
                crypto.secureWipeFile(partFile)
                return SingleEncryptOutcome.Duplicate
            }

            // Step 2: Atomic commit .part -> .crpt
            if (finalBlobFile.exists()) finalBlobFile.delete()
            if (!partFile.renameTo(finalBlobFile)) {
                partFile.copyTo(finalBlobFile, overwrite = true)
                partFile.delete()
            }

            // Test hook allows verifying that original is NOT deleted if encrypted blob fails verification
            onBeforeVerifyHook?.invoke(finalBlobFile)

            // Step 3: Full decryption verification pass (GCM tags + AAD + size + SHA-256)
            writeJournal(
                listOf(
                    CryptedJournalEntry(
                        opId = opId,
                        itemId = itemId,
                        blobId = blobId,
                        state = CryptedJournalState.VERIFYING,
                        startedAtMs = System.currentTimeMillis(),
                        description = name
                    )
                )
            )
            crypto.verifyEncryptedFile(
                sourceFile = finalBlobFile,
                masterKey = masterKey,
                expectedFileId = itemId,
                expectedSizeBytes = encResult.plaintextSizeBytes,
                expectedSha256Hex = encResult.sha256Hex
            )

            // Step 4: Save item into encrypted index BEFORE attempting original removal
            val extension = name.substringAfterLast('.', "").takeIf { name.contains('.') && it.length <= 15 }.orEmpty()
            val resolvedMime = mimeType.ifBlank { guessMimeType(name) }
            val provisionalItem = CryptedItem(
                id = itemId,
                name = name,
                extension = extension,
                mimeType = resolvedMime,
                category = CryptedCategory.fromFileNameAndMime(name, resolvedMime, isFolder = false),
                isFolder = false,
                parentFolderId = parentFolderId,
                originalPath = originalLoc,
                originalUri = sourceUri?.toString(),
                originalSizeBytes = encResult.plaintextSizeBytes,
                encryptedSizeBytes = finalBlobFile.length(),
                sha256Hex = encResult.sha256Hex,
                blobId = blobId,
                encryptedAtMs = System.currentTimeMillis(),
                originalRemoved = false,
                status = CryptedStatus.ENCRYPTED_ORIGINAL_EXISTS,
                statusMessage = null
            )
            itemsList.add(provisionalItem)
            persistIndexLocked(itemsList, masterKey)

            // Step 5: ONLY NOW attempt to remove the original unencrypted copy
            writeJournal(
                listOf(
                    CryptedJournalEntry(
                        opId = opId,
                        itemId = itemId,
                        blobId = blobId,
                        state = CryptedJournalState.REMOVING_ORIGINAL,
                        startedAtMs = System.currentTimeMillis(),
                        description = name
                    )
                )
            )
            val removal = removeOriginalCopy(sourcePath, sourceUri, isSafDocument)
            val finalItem = provisionalItem.copy(
                originalRemoved = removal.removed,
                status = if (removal.removed) CryptedStatus.ENCRYPTED_HIDDEN else CryptedStatus.ENCRYPTED_ORIGINAL_EXISTS,
                statusMessage = if (removal.removed) null else removal.warningMessage
            )
            val replaceIdx = itemsList.indexOfFirst { it.id == itemId }
            if (replaceIdx >= 0) itemsList[replaceIdx] = finalItem
            persistIndexLocked(itemsList, masterKey)

            // Step 6: Refresh media index when original was removed
            if (removal.removed && sourcePath != null) {
                notifyMediaScanner(sourcePath)
            }

            SingleEncryptOutcome.Success(finalItem)
        } catch (e: Exception) {
            // NEVER delete original when encryption or verification fails!
            crypto.secureWipeFile(partFile)
            crypto.secureWipeFile(finalBlobFile)
            itemsList.removeAll { it.id == itemId }
            SingleEncryptOutcome.Error("Failed to encrypt $name: ${e.message ?: "Verification error"}. Original file was kept untouched.")
        }
    }

    private fun encryptLocalFolderRecursive(
        folder: File,
        parentFolderId: String?,
        masterKey: ByteArray,
        itemsList: MutableList<CryptedItem>,
        totalBytes: Long,
        baseProcessedBytes: Long
    ): CryptedOperationResult {
        if (!folder.exists() || !folder.isDirectory) {
            return CryptedOperationResult(0, 0, 0, 0, 1, listOf("Folder not found: ${folder.name}"))
        }
        val existingFolder = itemsList.firstOrNull {
            it.isFolder && it.parentFolderId == parentFolderId && it.name == folder.name
        }
        val folderItem = existingFolder ?: CryptedItem(
            id = UUID.randomUUID().toString(),
            name = folder.name,
            extension = "",
            mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
            category = CryptedCategory.FOLDERS,
            isFolder = true,
            parentFolderId = parentFolderId,
            originalPath = folder.absolutePath,
            originalSizeBytes = 0L,
            encryptedSizeBytes = 0L,
            sha256Hex = "",
            blobId = null,
            encryptedAtMs = System.currentTimeMillis(),
            originalRemoved = false,
            status = CryptedStatus.ENCRYPTED_ORIGINAL_EXISTS
        ).also { itemsList.add(it) }

        var succeeded = 0
        var removed = 0
        var stillExists = 0
        var skipped = 0
        var failed = 0
        val messages = mutableListOf<String>()
        var bytesSoFar = 0L

        folder.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                val sub = encryptLocalFolderRecursive(child, folderItem.id, masterKey, itemsList, totalBytes, baseProcessedBytes + bytesSoFar)
                succeeded += sub.succeeded
                removed += sub.originalsRemoved
                stillExists += sub.originalsStillExist
                skipped += sub.duplicatesSkipped
                failed += sub.failed
                messages.addAll(sub.messages)
            } else if (child.isFile) {
                val res = encryptSingleSource(
                    name = child.name,
                    mimeType = guessMimeType(child.name),
                    expectedSize = child.length(),
                    sourcePath = child.absolutePath,
                    sourceUri = null,
                    isSafDocument = false,
                    parentFolderId = folderItem.id,
                    masterKey = masterKey,
                    itemsList = itemsList,
                    onBytesProgress = { b ->
                        _progress.value = CryptedProgress("Encrypting Folder", child.name, baseProcessedBytes + bytesSoFar + b, totalBytes, succeeded, 0)
                    }
                )
                bytesSoFar += child.length().coerceAtLeast(0L)
                when (res) {
                    is SingleEncryptOutcome.Success -> {
                        succeeded++
                        if (res.item.originalRemoved) removed++ else stillExists++
                    }
                    is SingleEncryptOutcome.Duplicate -> skipped++
                    is SingleEncryptOutcome.Error -> {
                        failed++
                        messages.add(res.message)
                    }
                }
            }
        }

        // Remove original folder only if empty after verified removal of all children
        val folderDeleted = (folder.listFiles()?.isEmpty() == true) && folder.delete()
        val updatedFolder = folderItem.copy(
            originalRemoved = folderDeleted,
            status = if (folderDeleted || (failed == 0 && stillExists == 0)) CryptedStatus.ENCRYPTED_HIDDEN else CryptedStatus.ENCRYPTED_ORIGINAL_EXISTS,
            statusMessage = if (folderDeleted) null else if (failed > 0 || stillExists > 0) "Some original files inside this folder still exist." else null
        )
        val idx = itemsList.indexOfFirst { it.id == folderItem.id }
        if (idx >= 0) itemsList[idx] = updatedFolder
        persistIndexLocked(itemsList, masterKey)

        return CryptedOperationResult(succeeded, removed, stillExists, skipped, failed, messages)
    }

    private fun encryptSafFolderRecursive(
        treeUri: Uri,
        docId: String,
        folderName: String,
        parentFolderId: String?,
        masterKey: ByteArray,
        itemsList: MutableList<CryptedItem>,
        totalBytes: Long,
        baseProcessedBytes: Long
    ): CryptedOperationResult {
        val folderItem = itemsList.firstOrNull {
            it.isFolder && it.parentFolderId == parentFolderId && it.name == folderName
        } ?: CryptedItem(
            id = UUID.randomUUID().toString(),
            name = folderName,
            extension = "",
            mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
            category = CryptedCategory.FOLDERS,
            isFolder = true,
            parentFolderId = parentFolderId,
            originalPath = treeUri.toString(),
            originalUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString(),
            originalSizeBytes = 0L,
            encryptedSizeBytes = 0L,
            sha256Hex = "",
            blobId = null,
            encryptedAtMs = System.currentTimeMillis(),
            originalRemoved = false,
            status = CryptedStatus.ENCRYPTED_ORIGINAL_EXISTS
        ).also { itemsList.add(it) }

        var succeeded = 0
        var removed = 0
        var stillExists = 0
        var skipped = 0
        var failed = 0
        val messages = mutableListOf<String>()
        var bytesSoFar = 0L

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val proj = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        context.contentResolver.query(childrenUri, proj, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val cid = c.getString(0) ?: continue
                val cname = c.getString(1) ?: "item"
                val cmime = c.getString(2) ?: ""
                val csize = if (c.isNull(3)) 0L else c.getLong(3)
                if (cmime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    val sub = encryptSafFolderRecursive(treeUri, cid, cname, folderItem.id, masterKey, itemsList, totalBytes, baseProcessedBytes + bytesSoFar)
                    succeeded += sub.succeeded
                    removed += sub.originalsRemoved
                    stillExists += sub.originalsStillExist
                    skipped += sub.duplicatesSkipped
                    failed += sub.failed
                    messages.addAll(sub.messages)
                } else {
                    val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, cid)
                    val res = encryptSingleSource(
                        name = cname,
                        mimeType = cmime,
                        expectedSize = csize,
                        sourcePath = null,
                        sourceUri = childUri,
                        isSafDocument = true,
                        parentFolderId = folderItem.id,
                        masterKey = masterKey,
                        itemsList = itemsList,
                        onBytesProgress = { b ->
                            _progress.value = CryptedProgress("Encrypting Folder", cname, baseProcessedBytes + bytesSoFar + b, totalBytes, succeeded, 0)
                        }
                    )
                    bytesSoFar += csize.coerceAtLeast(0L)
                    when (res) {
                        is SingleEncryptOutcome.Success -> {
                            succeeded++
                            if (res.item.originalRemoved) removed++ else stillExists++
                        }
                        is SingleEncryptOutcome.Duplicate -> skipped++
                        is SingleEncryptOutcome.Error -> {
                            failed++
                            messages.add(res.message)
                        }
                    }
                }
            }
        }

        val removedFolder = if (failed == 0 && stillExists == 0) {
            runCatching {
                val dirUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                DocumentsContract.deleteDocument(context.contentResolver, dirUri)
            }.getOrDefault(false)
        } else false

        val idx = itemsList.indexOfFirst { it.id == folderItem.id }
        if (idx >= 0) {
            itemsList[idx] = folderItem.copy(
                originalRemoved = removedFolder,
                status = if (removedFolder) CryptedStatus.ENCRYPTED_HIDDEN else CryptedStatus.ENCRYPTED_ORIGINAL_EXISTS,
                statusMessage = if (removedFolder) null else "Original folder may still exist due to Android storage permissions."
            )
        }
        persistIndexLocked(itemsList, masterKey)
        return CryptedOperationResult(succeeded, removed, stillExists, skipped, failed, messages)
    }

    private data class RemovalResult(val removed: Boolean, val warningMessage: String? = null)

    private fun removeOriginalCopy(sourcePath: String?, sourceUri: Uri?, isSafDocument: Boolean): RemovalResult {
        if (sourcePath != null) {
            val f = File(sourcePath)
            if (!f.exists()) return RemovalResult(true)
            val deleted = runCatching { f.delete() }.getOrDefault(false)
            if (deleted && !f.exists()) return RemovalResult(true)
            return RemovalResult(
                removed = false,
                warningMessage = "Encrypted copy is verified and safe, but Android prevented removing the original file at this location (read-only or protected storage). Delete the original manually to hide it completely."
            )
        }
        if (sourceUri != null) {
            val deleted = try {
                if (isSafDocument) {
                    DocumentsContract.deleteDocument(context.contentResolver, sourceUri)
                } else {
                    context.contentResolver.delete(sourceUri, null, null) > 0
                }
            } catch (_: Exception) {
                false
            }
            if (deleted && !uriStillReadable(sourceUri)) {
                return RemovalResult(true)
            }
            return RemovalResult(
                removed = false,
                warningMessage = "Encrypted copy is verified and safe, but Android prevented removing the original item because it is protected or owned by another app. An unencrypted copy still exists."
            )
        }
        return RemovalResult(
            removed = false,
            warningMessage = "Original copy could not be verified as removed."
        )
    }

    private fun uriStillReadable(uri: Uri): Boolean = try {
        context.contentResolver.openInputStream(uri)?.use { true } ?: false
    } catch (_: Exception) {
        false
    }

    private fun openSourceInputStream(sourcePath: String?, sourceUri: Uri?): InputStream {
        return when {
            sourcePath != null -> FileInputStream(File(sourcePath))
            sourceUri != null -> context.contentResolver.openInputStream(sourceUri)
                ?: throw IOException("Cannot open selected item for reading.")
            else -> throw IOException("No readable source specified.")
        }
    }

    private fun notifyMediaScanner(path: String) {
        try {
            MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
            context.contentResolver.notifyChange(MediaStore.Files.getContentUri("external"), null)
        } catch (_: Exception) {
            // Best effort
        }
    }

    // endregion

    // region Decryption & Verified Restoration

    suspend fun restoreItems(
        request: CryptedRestoreRequest,
        onFilesChanged: () -> Unit = {}
    ): CryptedOperationResult = withContext(Dispatchers.IO) {
        val masterKey = crypto.getOrCreateMasterKey(vaultDir)
        val allItems = _items.value
        val currentList = allItems.toMutableList()
        var succeeded = 0
        var failed = 0
        val messages = mutableListOf<String>()

        val totalItems = request.items.size
        request.items.forEachIndexed { idx, item ->
            _progress.value = CryptedProgress(
                operationLabel = "Decrypting & Verifying",
                currentFileName = item.name,
                processedBytes = 0L,
                totalBytes = item.originalSizeBytes,
                processedItems = idx,
                totalItems = totalItems
            )
            val result = if (item.isFolder) {
                restoreFolderRecursive(item, request, allItems, currentList, masterKey)
            } else {
                restoreSingleFile(item, request.destinationPath, request.destinationTreeUri?.let { Uri.parse(it) }, masterKey)
            }
            succeeded += result.succeeded
            failed += result.failed
            messages.addAll(result.messages)

            if (result.failed == 0 && request.deleteEncryptedAfterVerifiedRestore) {
                removeItemAndChildrenFromList(item.id, currentList)
            }
        }

        if (request.deleteEncryptedAfterVerifiedRestore) {
            persistIndexLocked(currentList, masterKey)
        }
        _progress.value = null
        if (succeeded > 0) onFilesChanged()
        CryptedOperationResult(succeeded, 0, 0, 0, failed, messages)
    }

    private fun restoreSingleFile(
        item: CryptedItem,
        destPath: String?,
        destTreeUri: Uri?,
        masterKey: ByteArray
    ): CryptedOperationResult {
        val blobId = item.blobId ?: return CryptedOperationResult(0, 0, 0, 0, 1, listOf("Missing encrypted data for ${item.name}."))
        val blobFile = File(blobsDir, "$blobId.crpt")
        val safeName = sanitizeSafeEntryName(item.name, fallback = "restored_${item.id.take(8)}")

        return try {
            if (destPath != null) {
                val destDir = File(destPath).apply { mkdirs() }
                val targetFile = resolveUniqueLocalFile(destDir, safeName)
                val staging = File(destDir, ".${safeName}.${UUID.randomUUID()}.part")
                try {
                    FileOutputStream(staging).use { out ->
                        crypto.decryptFileToStream(
                            sourceFile = blobFile,
                            output = out,
                            masterKey = masterKey,
                            expectedFileId = item.id,
                            expectedSizeBytes = item.originalSizeBytes,
                            expectedSha256Hex = item.sha256Hex
                        )
                    }
                    if (!staging.renameTo(targetFile)) {
                        staging.copyTo(targetFile, overwrite = false)
                        staging.delete()
                    }
                    notifyMediaScanner(targetFile.absolutePath)
                    CryptedOperationResult(1, 0, 0, 0, 0, listOf("Restored ${targetFile.name}"))
                } catch (e: Exception) {
                    crypto.secureWipeFile(staging)
                    throw e
                }
            } else if (destTreeUri != null) {
                val parentDocId = DocumentsContract.getTreeDocumentId(destTreeUri)
                val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(destTreeUri, parentDocId)
                val createdUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentDocUri,
                    item.mimeType.ifBlank { "application/octet-stream" },
                    safeName
                ) ?: throw IOException("Could not create restored file in selected folder.")
                try {
                    context.contentResolver.openOutputStream(createdUri)?.use { out ->
                        crypto.decryptFileToStream(
                            sourceFile = blobFile,
                            output = out,
                            masterKey = masterKey,
                            expectedFileId = item.id,
                            expectedSizeBytes = item.originalSizeBytes,
                            expectedSha256Hex = item.sha256Hex
                        )
                    } ?: throw IOException("Cannot write to selected destination folder.")
                    CryptedOperationResult(1, 0, 0, 0, 0, listOf("Restored $safeName"))
                } catch (e: Exception) {
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, createdUri) }
                    throw e
                }
            } else {
                CryptedOperationResult(0, 0, 0, 0, 1, listOf("Please choose a destination folder."))
            }
        } catch (e: Exception) {
            CryptedOperationResult(
                0, 0, 0, 0, 1,
                listOf("Restore failed for ${item.name}: ${e.message ?: "Integrity check failed"}. Encrypted copy was kept safe.")
            )
        }
    }

    private fun restoreFolderRecursive(
        folder: CryptedItem,
        request: CryptedRestoreRequest,
        allItems: List<CryptedItem>,
        currentList: MutableList<CryptedItem>,
        masterKey: ByteArray
    ): CryptedOperationResult {
        val safeFolderName = sanitizeSafeEntryName(folder.name, fallback = "folder_${folder.id.take(6)}")
        val children = allItems.filter { it.parentFolderId == folder.id }
        var succeeded = 0
        var failed = 0
        val messages = mutableListOf<String>()

        if (request.destinationPath != null) {
            val baseDir = File(request.destinationPath)
            val subDir = resolveSafeChildDir(baseDir, safeFolderName)
            subDir.mkdirs()
            children.forEach { child ->
                val res = if (child.isFolder) {
                    restoreFolderRecursive(child, request.copy(destinationPath = subDir.absolutePath), allItems, currentList, masterKey)
                } else {
                    restoreSingleFile(child, subDir.absolutePath, null, masterKey)
                }
                succeeded += res.succeeded
                failed += res.failed
                messages.addAll(res.messages)
            }
        } else if (request.destinationTreeUri != null) {
            val treeUri = Uri.parse(request.destinationTreeUri)
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val subDocUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                safeFolderName
            ) ?: return CryptedOperationResult(0, 0, 0, 0, 1, listOf("Could not create folder $safeFolderName"))
            val subDocId = DocumentsContract.getDocumentId(subDocUri)
            val subTreeUri = DocumentsContract.buildTreeDocumentUri(treeUri.authority, subDocId)
            children.forEach { child ->
                val res = if (child.isFolder) {
                    restoreFolderRecursive(child, request.copy(destinationTreeUri = subTreeUri.toString()), allItems, currentList, masterKey)
                } else {
                    restoreSingleFile(child, null, subTreeUri, masterKey)
                }
                succeeded += res.succeeded
                failed += res.failed
                messages.addAll(res.messages)
            }
        } else {
            return CryptedOperationResult(0, 0, 0, 0, 1, listOf("Please choose a destination folder."))
        }
        return CryptedOperationResult(succeeded, 0, 0, 0, failed, messages)
    }

    private fun resolveSafeChildDir(parentDir: File, safeName: String): File {
        val candidate = File(parentDir, safeName).canonicalFile
        val parentCanonical = parentDir.canonicalFile
        if (!candidate.path.startsWith(parentCanonical.path + File.separator) && candidate.path != parentCanonical.path) {
            throw SecurityException("Invalid restore destination path.")
        }
        return candidate
    }

    private fun resolveUniqueLocalFile(dir: File, fileName: String): File {
        var target = File(dir, fileName)
        if (!target.exists()) return target
        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        val ext = if (dot > 0) fileName.substring(dot) else ""
        var i = 1
        while (target.exists() && i < 10_000) {
            target = File(dir, "$base ($i)$ext")
            i++
        }
        return target
    }

    // endregion

    // region In-App Viewer Temp File Handling (Secure Wipe on Close/Lock)

    suspend fun materializeTempFileForViewing(item: CryptedItem): Result<File> = withContext(Dispatchers.IO) {
        if (item.isFolder) return@withContext Result.failure(IllegalArgumentException("Cannot preview a folder."))
        val blobId = item.blobId ?: return@withContext Result.failure(IOException("Missing encrypted blob."))
        val blobFile = File(blobsDir, "$blobId.crpt")
        val sessionDir = File(tempDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val safeName = sanitizeSafeEntryName(item.name, fallback = "preview")
        val outFile = File(sessionDir, safeName)
        try {
            val masterKey = crypto.getOrCreateMasterKey(vaultDir)
            FileOutputStream(outFile).use { fout ->
                crypto.decryptFileToStream(
                    sourceFile = blobFile,
                    output = fout,
                    masterKey = masterKey,
                    expectedFileId = item.id,
                    expectedSizeBytes = item.originalSizeBytes,
                    expectedSha256Hex = item.sha256Hex
                )
            }
            synchronized(activeTempFiles) {
                activeTempFiles.add(sessionDir)
            }
            Result.success(outFile)
        } catch (e: Exception) {
            crypto.secureWipeFile(sessionDir)
            Result.failure(e)
        }
    }

    fun wipeTempFile(file: File?) {
        if (file == null) return
        val parent = file.parentFile
        val target = if (parent != null && parent.parentFile == tempDir) parent else file
        crypto.secureWipeFile(target)
        synchronized(activeTempFiles) { activeTempFiles.remove(target) }
    }

    fun wipeAllTempFiles() {
        synchronized(activeTempFiles) {
            activeTempFiles.toList().forEach { crypto.secureWipeFile(it) }
            activeTempFiles.clear()
        }
        if (tempDir.exists()) {
            tempDir.listFiles()?.forEach { f ->
                if (f.name != ".nomedia") crypto.secureWipeFile(f)
            }
        }
    }

    // endregion

    // region Delete, Backup & Helpers

    suspend fun deleteEncryptedItems(itemIds: Set<String>): Int = withContext(Dispatchers.IO) {
        val masterKey = crypto.getOrCreateMasterKey(vaultDir)
        val currentList = _items.value.toMutableList()
        var deleted = 0
        itemIds.forEach { id ->
            deleted += removeItemAndChildrenFromList(id, currentList)
        }
        persistIndexLocked(currentList, masterKey)
        deleted
    }

    private fun removeItemAndChildrenFromList(itemId: String, list: MutableList<CryptedItem>): Int {
        val target = list.firstOrNull { it.id == itemId } ?: return 0
        var count = 0
        if (target.isFolder) {
            val childIds = list.filter { it.parentFolderId == itemId }.map { it.id }
            childIds.forEach { count += removeItemAndChildrenFromList(it, list) }
        }
        target.blobId?.let { blobId ->
            crypto.secureWipeFile(File(blobsDir, "$blobId.crpt"))
        }
        if (list.removeAll { it.id == itemId }) count++
        return count
    }

    suspend fun exportEncryptedBackup(output: OutputStream, password: CharArray): CryptedBackupResult {
        val masterKey = crypto.getOrCreateMasterKey(vaultDir)
        val res = CryptedBackupHelper.exportBackup(
            output = output,
            backupPassword = password,
            items = _items.value,
            blobsDir = blobsDir,
            crypto = crypto,
            masterKey = masterKey,
            serializeItems = ::serializeItems
        )
        if (res.success) {
            readAuthJson()?.let { json ->
                json.put("lastBackupAtMs", System.currentTimeMillis())
                writeAuthJson(json)
                loadAuthSettings()
            }
        }
        return res
    }

    suspend fun importEncryptedBackup(input: InputStream, password: CharArray): CryptedBackupResult {
        val masterKey = crypto.getOrCreateMasterKey(vaultDir)
        return CryptedBackupHelper.importBackup(
            input = input,
            backupPassword = password,
            blobsDir = blobsDir,
            tempDir = tempDir,
            crypto = crypto,
            targetMasterKey = masterKey,
            existingItems = _items.value,
            deserializeItems = ::deserializeItems,
            onMergeItems = { newItems ->
                val merged = _items.value + newItems
                persistIndexLocked(merged, masterKey)
            }
        )
    }

    fun getFolderBreadcrumbs(folderId: String?): List<CryptedItem> {
        val result = mutableListOf<CryptedItem>()
        var currentId = folderId
        val seen = mutableSetOf<String>()
        while (currentId != null && seen.add(currentId)) {
            val folder = _items.value.firstOrNull { it.id == currentId && it.isFolder } ?: break
            result.add(0, folder)
            currentId = folder.parentFolderId
        }
        return result
    }

    fun getFolderChildCount(folderId: String): Int =
        _items.value.count { it.parentFolderId == folderId }

    fun getFolderTotalSize(folderId: String): Long {
        var total = 0L
        val children = _items.value.filter { it.parentFolderId == folderId }
        children.forEach { child ->
            total += if (child.isFolder) getFolderTotalSize(child.id) else child.originalSizeBytes
        }
        return total
    }

    private fun guessMimeType(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isBlank()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "md", "log", "csv" -> "text/plain"
            "mkv" -> "video/x-matroska"
            "opus" -> "audio/opus"
            "pdf" -> "application/pdf"
            else -> "application/octet-stream"
        }
    }

    private fun serializeItems(list: List<CryptedItem>): String {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("extension", item.extension)
                put("mimeType", item.mimeType)
                put("category", item.category.name)
                put("isFolder", item.isFolder)
                put("parentFolderId", item.parentFolderId ?: JSONObject.NULL)
                put("originalPath", item.originalPath)
                put("originalUri", item.originalUri ?: JSONObject.NULL)
                put("originalSizeBytes", item.originalSizeBytes)
                put("encryptedSizeBytes", item.encryptedSizeBytes)
                put("sha256Hex", item.sha256Hex)
                put("blobId", item.blobId ?: JSONObject.NULL)
                put("encryptedAtMs", item.encryptedAtMs)
                put("originalRemoved", item.originalRemoved)
                put("status", item.status.name)
                put("statusMessage", item.statusMessage ?: JSONObject.NULL)
            })
        }
        return arr.toString()
    }

    private fun deserializeItems(jsonStr: String): List<CryptedItem> {
        val arr = JSONArray(jsonStr)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val category = runCatching { CryptedCategory.valueOf(o.getString("category")) }
                .getOrDefault(CryptedCategory.OTHERS)
            val status = runCatching { CryptedStatus.valueOf(o.getString("status")) }
                .getOrDefault(CryptedStatus.ENCRYPTED_ORIGINAL_EXISTS)
            CryptedItem(
                id = o.getString("id"),
                name = o.getString("name"),
                extension = o.optString("extension"),
                mimeType = o.optString("mimeType"),
                category = category,
                isFolder = o.optBoolean("isFolder", false),
                parentFolderId = o.optString("parentFolderId").takeIf { it.isNotBlank() && it != "null" },
                originalPath = o.optString("originalPath"),
                originalUri = o.optString("originalUri").takeIf { it.isNotBlank() && it != "null" },
                originalSizeBytes = o.optLong("originalSizeBytes", 0L),
                encryptedSizeBytes = o.optLong("encryptedSizeBytes", 0L),
                sha256Hex = o.optString("sha256Hex"),
                blobId = o.optString("blobId").takeIf { it.isNotBlank() && it != "null" },
                encryptedAtMs = o.optLong("encryptedAtMs", 0L),
                originalRemoved = o.optBoolean("originalRemoved", false),
                status = status,
                statusMessage = o.optString("statusMessage").takeIf { it.isNotBlank() && it != "null" }
            )
        }
    }

    // endregion

    companion object {
        private const val VAULT_DIR_NAME = ".crypted_vault"
        private const val BLOBS_DIR_NAME = "blobs"
        private const val TEMP_DIR_NAME = ".crypted_tmp"
        private const val AUTH_CONFIG_FILE = "auth.json"
        private const val INDEX_FILE_NAME = "index.enc"
        private const val JOURNAL_FILE_NAME = "journal.enc"
        private const val INDEX_AAD = "LINKUP_CRYPTED_INDEX_V1"
        private const val JOURNAL_AAD = "LINKUP_CRYPTED_JOURNAL_V1"
        const val MAX_FAILED_ATTEMPTS = 5
        private const val BASE_LOCKOUT_MS = 30_000L
        private const val MAX_LOCKOUT_MS = 5 * 60_000L
    }
}
