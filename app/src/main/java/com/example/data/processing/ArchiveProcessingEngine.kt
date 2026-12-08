package com.example.data.processing

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.EncryptionMethod
import net.lingala.zip4j.progress.ProgressMonitor
import java.io.File
import java.io.IOException

enum class ArchiveDuplicatePolicy {
    RENAME,
    OVERWRITE,
    FAIL
}

data class ArchiveProgress(
    val operationName: String,
    val currentEntry: String,
    val processedBytes: Long,
    val totalBytes: Long,
    val percent: Int
)

data class ArchiveEntryInfo(
    val name: String,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val isDirectory: Boolean,
    val isEncrypted: Boolean,
    val crc: Long,
    val lastModifiedMs: Long
)

data class ArchiveInspection(
    val archiveFile: File,
    val entries: List<ArchiveEntryInfo>,
    val totalCompressedBytes: Long,
    val totalUncompressedBytes: Long,
    val isEncrypted: Boolean,
    val entryCount: Int
)

data class ArchiveExtractResult(
    val outputDirectory: File,
    val extractedFiles: List<File>,
    val extractedFileCount: Int
)

class ArchiveProcessingEngine {

    suspend fun inspectZip(
        archiveFile: File,
        password: String? = null
    ): ToolResult<ArchiveInspection> = withContext(Dispatchers.IO) {
        if (!archiveFile.exists() || !archiveFile.isFile) {
            return@withContext ToolResult.Error("Archive file does not exist: ${archiveFile.name}")
        }
        if (archiveFile.length() == 0L) {
            return@withContext ToolResult.Error("Archive file is empty (0 bytes)")
        }
        val ext = archiveFile.extension.lowercase()
        if (ext != "zip") {
            return@withContext ToolResult.Error("Only ZIP archives can be inspected (.zip). '$ext' extraction is not supported.")
        }

        try {
            val zip = if (!password.isNullOrEmpty()) {
                ZipFile(archiveFile, password.toCharArray())
            } else {
                ZipFile(archiveFile)
            }
            if (!zip.isValidZipFile) {
                return@withContext ToolResult.Error("Invalid or corrupted ZIP archive: ${archiveFile.name}")
            }
            val headers = zip.fileHeaders
            val entries = headers.map { header ->
                ArchiveEntryInfo(
                    name = header.fileName,
                    compressedSize = header.compressedSize,
                    uncompressedSize = header.uncompressedSize,
                    isDirectory = header.isDirectory,
                    isEncrypted = header.isEncrypted,
                    crc = header.crc,
                    lastModifiedMs = header.lastModifiedTimeEpoch
                )
            }
            ToolResult.Success(
                data = ArchiveInspection(
                    archiveFile = archiveFile,
                    entries = entries,
                    totalCompressedBytes = entries.sumOf { it.compressedSize.coerceAtLeast(0L) },
                    totalUncompressedBytes = entries.sumOf { it.uncompressedSize.coerceAtLeast(0L) },
                    isEncrypted = zip.isEncrypted,
                    entryCount = entries.size
                ),
                message = "Loaded ${entries.size} entries from ${archiveFile.name}",
                outputFile = archiveFile
            )
        } catch (e: ZipException) {
            ToolResult.Error(mapZipException(e), e)
        } catch (e: Exception) {
            ToolResult.Error("Failed to inspect archive: ${e.message ?: "Unknown error"}", e)
        }
    }

    suspend fun createZip(
        sources: List<File>,
        outputZip: File,
        password: String? = null,
        compressionLevel: Int = 5,
        duplicatePolicy: ArchiveDuplicatePolicy = ArchiveDuplicatePolicy.OVERWRITE,
        onProgress: (ArchiveProgress) -> Unit = {}
    ): ToolResult<ArchiveInspection> = withContext(Dispatchers.IO) {
        val validSources = sources.filter { it.exists() }
        if (validSources.isEmpty()) {
            return@withContext ToolResult.Error("Select at least one existing file or folder to compress.")
        }

        val parentDir = outputZip.parentFile
            ?: return@withContext ToolResult.Error("Invalid output destination.")
        if (!parentDir.exists() && !parentDir.mkdirs()) {
            return@withContext ToolResult.Error("Cannot create destination folder.")
        }

        val resolvedOutput = when {
            !outputZip.exists() -> outputZip
            duplicatePolicy == ArchiveDuplicatePolicy.FAIL -> {
                return@withContext ToolResult.Error("A ZIP file named '${outputZip.name}' already exists in ${parentDir.name}.")
            }
            duplicatePolicy == ArchiveDuplicatePolicy.RENAME -> {
                StorageOutputHelper.resolveUniqueFile(parentDir, outputZip.name, "zip")
            }
            else -> {
                if (!outputZip.delete()) {
                    return@withContext ToolResult.Error("Cannot overwrite existing file '${outputZip.name}'.")
                }
                outputZip
            }
        }

        val estimatedSize = validSources.sumOf { calculateSizeRecursive(it) }.coerceAtLeast(1L)
        if (!StorageOutputHelper.hasSufficientSpace(parentDir, estimatedSize)) {
            return@withContext ToolResult.Error("Insufficient storage space to create ${resolvedOutput.name}.")
        }

        try {
            onProgress(
                ArchiveProgress(
                    operationName = "Creating ${resolvedOutput.name}",
                    currentEntry = validSources.first().name,
                    processedBytes = 0L,
                    totalBytes = estimatedSize,
                    percent = 0
                )
            )

            val params = ZipParameters().apply {
                this.compressionLevel = when {
                    compressionLevel <= 2 -> CompressionLevel.FASTEST
                    compressionLevel <= 4 -> CompressionLevel.FAST
                    compressionLevel <= 6 -> CompressionLevel.NORMAL
                    compressionLevel <= 8 -> CompressionLevel.MAXIMUM
                    else -> CompressionLevel.ULTRA
                }
                if (!password.isNullOrEmpty()) {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                    aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                }
            }

            val zipFile = if (!password.isNullOrEmpty()) {
                ZipFile(resolvedOutput, password.toCharArray())
            } else {
                ZipFile(resolvedOutput)
            }

            val totalSources = validSources.size.coerceAtLeast(1)
            var processedSourceBytes = 0L
            for ((index, source) in validSources.withIndex()) {
                currentCoroutineContext().ensureActive()
                if (source.canonicalPath == resolvedOutput.canonicalPath) continue
                val sourceBytes = calculateSizeRecursive(source)
                zipFile.isRunInThread = true
                if (source.isDirectory) {
                    zipFile.addFolder(source, params)
                } else {
                    zipFile.addFile(source, params)
                }
                val monitor = zipFile.progressMonitor
                while (monitor.state == ProgressMonitor.State.BUSY) {
                    currentCoroutineContext().ensureActive()
                    val subFraction = (monitor.percentDone.coerceIn(0, 100)) / 100f
                    val approxProcessed = (processedSourceBytes + (sourceBytes * subFraction).toLong())
                        .coerceAtMost(estimatedSize)
                    val overallPct = if (estimatedSize > 0L) {
                        ((approxProcessed * 100L) / estimatedSize).toInt().coerceIn(0, 99)
                    } else {
                        (((index + subFraction) / totalSources) * 100f).toInt().coerceIn(0, 99)
                    }
                    onProgress(
                        ArchiveProgress(
                            operationName = "Creating ${resolvedOutput.name}",
                            currentEntry = monitor.fileName?.let { File(it).name } ?: source.name,
                            processedBytes = approxProcessed,
                            totalBytes = estimatedSize,
                            percent = overallPct
                        )
                    )
                    delay(30)
                }
                if (monitor.result == ProgressMonitor.Result.ERROR) {
                    val err = monitor.exception
                    if (err != null) throw err
                    return@withContext ToolResult.Error("Compression failed while adding ${source.name}.")
                }
                processedSourceBytes += sourceBytes
            }

            if (!resolvedOutput.exists() || !zipFile.isValidZipFile) {
                return@withContext ToolResult.Error("Archive creation produced an invalid output.")
            }

            onProgress(
                ArchiveProgress(
                    operationName = "Completed ${resolvedOutput.name}",
                    currentEntry = resolvedOutput.name,
                    processedBytes = estimatedSize,
                    totalBytes = estimatedSize,
                    percent = 100
                )
            )

            return@withContext when (val inspected = inspectZip(resolvedOutput, password)) {
                is ToolResult.Success -> ToolResult.Success(
                    data = inspected.data,
                    message = "Created ${resolvedOutput.name} (${inspected.data.entryCount} entries)",
                    outputFile = resolvedOutput
                )
                is ToolResult.Error -> inspected
            }
        } catch (e: CancellationException) {
            if (resolvedOutput.exists()) resolvedOutput.delete()
            throw e
        } catch (e: ZipException) {
            if (resolvedOutput.exists()) resolvedOutput.delete()
            ToolResult.Error(mapZipException(e), e)
        } catch (e: IOException) {
            if (resolvedOutput.exists()) resolvedOutput.delete()
            val msg = if (isNoSpaceException(e)) {
                "Insufficient storage space to complete ${resolvedOutput.name}."
            } else {
                "Compression failed: ${e.message ?: "I/O error"}"
            }
            ToolResult.Error(msg, e)
        } catch (e: Exception) {
            if (resolvedOutput.exists()) resolvedOutput.delete()
            val msg = if (isNoSpaceException(e)) {
                "Insufficient storage space to complete ${resolvedOutput.name}."
            } else {
                "Compression failed: ${e.message ?: "Unknown error"}"
            }
            ToolResult.Error(msg, e)
        }
    }

    suspend fun extractZip(
        archiveFile: File,
        outputDir: File,
        password: String? = null,
        duplicatePolicy: ArchiveDuplicatePolicy = ArchiveDuplicatePolicy.RENAME,
        onProgress: (ArchiveProgress) -> Unit = {}
    ): ToolResult<ArchiveExtractResult> = withContext(Dispatchers.IO) {
        if (!archiveFile.exists() || !archiveFile.isFile) {
            return@withContext ToolResult.Error("Archive file not found.")
        }
        if (archiveFile.length() == 0L) {
            return@withContext ToolResult.Error("Archive file is empty or corrupted.")
        }
        if (!archiveFile.extension.equals("zip", ignoreCase = true)) {
            return@withContext ToolResult.Error("Unsupported archive format '.${archiveFile.extension}'. Only ZIP extraction is supported.")
        }

        try {
            val zip = if (!password.isNullOrEmpty()) {
                ZipFile(archiveFile, password.toCharArray())
            } else {
                ZipFile(archiveFile)
            }
            if (!zip.isValidZipFile) {
                return@withContext ToolResult.Error("Corrupted or invalid ZIP archive.")
            }
            if (zip.isEncrypted && password.isNullOrEmpty()) {
                return@withContext ToolResult.Error("Archive is password-protected. Please enter the password.")
            }

            val headers = zip.fileHeaders
            val totalUncompressed = headers.sumOf { it.uncompressedSize.coerceAtLeast(0L) }.coerceAtLeast(1L)
            if (!outputDir.exists() && !outputDir.mkdirs()) {
                return@withContext ToolResult.Error("Failed to create extraction directory.")
            }
            if (!StorageOutputHelper.hasSufficientSpace(outputDir, totalUncompressed)) {
                return@withContext ToolResult.Error("Insufficient storage space to extract ${archiveFile.name}.")
            }

            val destCanonical = outputDir.canonicalPath
            for (header in headers) {
                val target = File(outputDir, header.fileName)
                val targetCanonical = target.canonicalPath
                if (targetCanonical != destCanonical && !targetCanonical.startsWith("$destCanonical${File.separator}")) {
                    return@withContext ToolResult.Error("Blocked unsafe archive entry (Zip-Slip): ${header.fileName}")
                }
                if (duplicatePolicy == ArchiveDuplicatePolicy.FAIL && !header.isDirectory && target.exists()) {
                    return@withContext ToolResult.Error("Duplicate file conflict: '${target.name}' already exists in ${outputDir.name}.")
                }
            }

            onProgress(
                ArchiveProgress(
                    operationName = "Extracting ${archiveFile.name}",
                    currentEntry = headers.firstOrNull()?.fileName ?: archiveFile.name,
                    processedBytes = 0L,
                    totalBytes = totalUncompressed,
                    percent = 0
                )
            )

            val extracted = mutableListOf<File>()
            if (duplicatePolicy == ArchiveDuplicatePolicy.OVERWRITE || duplicatePolicy == ArchiveDuplicatePolicy.FAIL) {
                zip.isRunInThread = true
                zip.extractAll(outputDir.absolutePath)
                val monitor = zip.progressMonitor
                while (monitor.state == ProgressMonitor.State.BUSY) {
                    currentCoroutineContext().ensureActive()
                    val pct = monitor.percentDone.coerceIn(0, 99)
                    onProgress(
                        ArchiveProgress(
                            operationName = "Extracting ${archiveFile.name}",
                            currentEntry = monitor.fileName?.let { File(it).name } ?: archiveFile.name,
                            processedBytes = monitor.workCompleted.coerceAtLeast(0L),
                            totalBytes = totalUncompressed,
                            percent = pct
                        )
                    )
                    delay(30)
                }
                if (monitor.result == ProgressMonitor.Result.ERROR) {
                    val err = monitor.exception
                    if (err != null) throw err
                    return@withContext ToolResult.Error("Extraction failed.")
                }
                headers.filter { !it.isDirectory }
                    .map { File(outputDir, it.fileName) }
                    .filterTo(extracted) { it.exists() }
            } else {
                // Safe entry-by-entry extraction preserving existing files when duplicates occur
                var processedBytes = 0L
                val buffer = ByteArray(32 * 1024)
                for (header in headers) {
                    currentCoroutineContext().ensureActive()
                    val rawTarget = File(outputDir, header.fileName)
                    if (header.isDirectory) {
                        rawTarget.mkdirs()
                        continue
                    }
                    val targetParent = rawTarget.parentFile ?: outputDir
                    if (!targetParent.exists()) targetParent.mkdirs()
                    val finalTarget = if (rawTarget.exists()) {
                        StorageOutputHelper.resolveUniqueFile(targetParent, rawTarget.name)
                    } else {
                        rawTarget
                    }
                    zip.getInputStream(header).use { input ->
                        finalTarget.outputStream().use { out ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                out.write(buffer, 0, read)
                                processedBytes += read
                            }
                        }
                    }
                    extracted.add(finalTarget)
                    val pct = ((processedBytes * 100L) / totalUncompressed).toInt().coerceIn(0, 99)
                    onProgress(
                        ArchiveProgress(
                            operationName = "Extracting ${archiveFile.name}",
                            currentEntry = finalTarget.name,
                            processedBytes = processedBytes,
                            totalBytes = totalUncompressed,
                            percent = pct
                        )
                    )
                }
            }

            onProgress(
                ArchiveProgress(
                    operationName = "Extracted ${archiveFile.name}",
                    currentEntry = outputDir.name,
                    processedBytes = totalUncompressed,
                    totalBytes = totalUncompressed,
                    percent = 100
                )
            )

            ToolResult.Success(
                data = ArchiveExtractResult(
                    outputDirectory = outputDir,
                    extractedFiles = extracted,
                    extractedFileCount = extracted.size
                ),
                message = "Extracted ${extracted.size} files to ${outputDir.name}",
                outputFile = outputDir
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: ZipException) {
            ToolResult.Error(mapZipException(e), e)
        } catch (e: IOException) {
            val msg = if (isNoSpaceException(e)) {
                "Insufficient storage space to extract ${archiveFile.name}."
            } else {
                "Extraction failed: ${e.message ?: "I/O error"}"
            }
            ToolResult.Error(msg, e)
        } catch (e: Exception) {
            val msg = if (isNoSpaceException(e)) {
                "Insufficient storage space to extract ${archiveFile.name}."
            } else {
                "Extraction failed: ${e.message ?: "Unknown error"}"
            }
            ToolResult.Error(msg, e)
        }
    }

    suspend fun verifyIntegrity(
        archiveFile: File,
        password: String? = null
    ): ToolResult<String> = withContext(Dispatchers.IO) {
        if (!archiveFile.exists()) {
            return@withContext ToolResult.Error("Archive not found.")
        }
        try {
            val zip = if (!password.isNullOrEmpty()) {
                ZipFile(archiveFile, password.toCharArray())
            } else {
                ZipFile(archiveFile)
            }
            if (!zip.isValidZipFile) {
                return@withContext ToolResult.Error("Integrity check failed: Not a valid ZIP file.")
            }
            val headers = zip.fileHeaders
            if (zip.isEncrypted && password.isNullOrEmpty()) {
                return@withContext ToolResult.Success(
                    data = "Header valid (${headers.size} entries). Archive is encrypted; provide password for full payload CRC verification.",
                    message = "Header verified (${headers.size} encrypted entries)"
                )
            }
            var verifiedCount = 0
            val buffer = ByteArray(8192)
            for (header in headers) {
                if (header.isDirectory) continue
                zip.getInputStream(header).use { stream ->
                    while (stream.read(buffer) != -1) {
                        // Reading to EOF triggers zip4j CRC / AES auth tag verification
                    }
                }
                verifiedCount++
            }
            ToolResult.Success(
                data = "Verified $verifiedCount files inside ${archiveFile.name} (headers + CRC/AEAD intact).",
                message = "Integrity scan passed ($verifiedCount files verified)"
            )
        } catch (e: ZipException) {
            ToolResult.Error(mapZipException(e), e)
        } catch (e: Exception) {
            ToolResult.Error("Integrity check failed: ${e.message ?: "Corrupted stream"}", e)
        }
    }

    private fun isNoSpaceException(e: Throwable): Boolean {
        val msg = (e.message ?: "") + " " + (e.cause?.message ?: "")
        return msg.contains("ENOSPC", ignoreCase = true) ||
            msg.contains("No space left", ignoreCase = true) ||
            msg.contains("not enough space", ignoreCase = true)
    }

    private fun mapZipException(e: ZipException): String {
        return when (e.type) {
            ZipException.Type.WRONG_PASSWORD -> "Incorrect archive password."
            ZipException.Type.UNKNOWN_COMPRESSION_METHOD -> "Unsupported compression method in archive."
            ZipException.Type.CHECKSUM_MISMATCH -> "Archive checksum mismatch — file may be corrupted."
            ZipException.Type.FILE_NOT_FOUND -> "Archive file could not be found."
            else -> e.message ?: "ZIP archive error"
        }
    }

    private fun calculateSizeRecursive(file: File): Long {
        if (!file.exists()) return 0L
        if (!file.isDirectory) return file.length()
        return file.listFiles()?.sumOf { calculateSizeRecursive(it) } ?: 0L
    }
}
