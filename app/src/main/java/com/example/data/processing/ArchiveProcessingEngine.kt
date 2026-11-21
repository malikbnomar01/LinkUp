package com.example.data.processing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.File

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
        compressionLevel: Int = 5
    ): ToolResult<ArchiveInspection> = withContext(Dispatchers.IO) {
        val validSources = sources.filter { it.exists() }
        if (validSources.isEmpty()) {
            return@withContext ToolResult.Error("Select at least one existing file or folder to compress.")
        }

        val estimatedSize = validSources.sumOf { calculateSizeRecursive(it) }
        val parentDir = outputZip.parentFile ?: return@withContext ToolResult.Error("Invalid output destination.")
        if (!parentDir.exists() && !parentDir.mkdirs()) {
            return@withContext ToolResult.Error("Cannot create destination folder.")
        }
        if (!StorageOutputHelper.hasSufficientSpace(parentDir, estimatedSize)) {
            return@withContext ToolResult.Error("Insufficient storage space to create ${outputZip.name}.")
        }

        try {
            if (outputZip.exists()) {
                outputZip.delete()
            }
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
                ZipFile(outputZip, password.toCharArray())
            } else {
                ZipFile(outputZip)
            }

            for (source in validSources) {
                if (source.canonicalPath == outputZip.canonicalPath) continue
                if (source.isDirectory) {
                    zipFile.addFolder(source, params)
                } else {
                    zipFile.addFile(source, params)
                }
            }

            if (!outputZip.exists() || !zipFile.isValidZipFile) {
                return@withContext ToolResult.Error("Archive creation produced an invalid output.")
            }

            return@withContext when (val inspected = inspectZip(outputZip, password)) {
                is ToolResult.Success -> ToolResult.Success(
                    data = inspected.data,
                    message = "Created ${outputZip.name} (${inspected.data.entryCount} entries)",
                    outputFile = outputZip
                )
                is ToolResult.Error -> inspected
            }
        } catch (e: ZipException) {
            if (outputZip.exists()) outputZip.delete()
            ToolResult.Error(mapZipException(e), e)
        } catch (e: Exception) {
            if (outputZip.exists()) outputZip.delete()
            ToolResult.Error("Compression failed: ${e.message ?: "Unknown error"}", e)
        }
    }

    suspend fun extractZip(
        archiveFile: File,
        outputDir: File,
        password: String? = null
    ): ToolResult<ArchiveExtractResult> = withContext(Dispatchers.IO) {
        if (!archiveFile.exists() || !archiveFile.isFile) {
            return@withContext ToolResult.Error("Archive file not found.")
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
            val totalUncompressed = headers.sumOf { it.uncompressedSize.coerceAtLeast(0L) }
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
            }

            zip.extractAll(outputDir.absolutePath)

            val extracted = headers.filter { !it.isDirectory }
                .map { File(outputDir, it.fileName) }
                .filter { it.exists() }

            ToolResult.Success(
                data = ArchiveExtractResult(
                    outputDirectory = outputDir,
                    extractedFiles = extracted,
                    extractedFileCount = extracted.size
                ),
                message = "Extracted ${extracted.size} files to ${outputDir.name}",
                outputFile = outputDir
            )
        } catch (e: ZipException) {
            ToolResult.Error(mapZipException(e), e)
        } catch (e: Exception) {
            ToolResult.Error("Extraction failed: ${e.message ?: "Unknown error"}", e)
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
