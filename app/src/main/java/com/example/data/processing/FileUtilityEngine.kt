package com.example.data.processing

import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.security.MessageDigest
import kotlin.math.max

data class DuplicateGroupResult(
    val sha256Hash: String,
    val fileSizeBytes: Long,
    val files: List<FileItem>
)

enum class DiffLineType {
    EQUAL,
    ADDED,
    REMOVED
}

data class DiffLine(
    val type: DiffLineType,
    val lineNumberA: Int?,
    val lineNumberB: Int?,
    val content: String
)

data class FileComparisonResult(
    val fileA: File,
    val fileB: File,
    val sha256A: String,
    val sha256B: String,
    val isIdenticalBytes: Boolean,
    val isTextDiffAvailable: Boolean,
    val addedLines: Int,
    val removedLines: Int,
    val unchangedLines: Int,
    val diffLines: List<DiffLine>,
    val note: String? = null
)

data class DeveloperFileInspection(
    val fileName: String,
    val fullPath: String,
    val sizeBytes: Long,
    val formattedSize: String,
    val md5: String,
    val sha1: String,
    val sha256: String,
    val magicBytesHex: String,
    val detectedSignature: String,
    val posixSummary: String,
    val isReadable: Boolean,
    val isWritable: Boolean,
    val isExecutable: Boolean,
    val isHidden: Boolean,
    val lastModifiedMs: Long
)

data class JsonValidationResult(
    val isValid: Boolean,
    val formattedJson: String?,
    val minifiedJson: String?,
    val rootType: String,
    val keyOrItemCount: Int,
    val errorMessage: String? = null
)

data class BatchRenamePreviewItem(
    val original: FileItem,
    val newName: String,
    val willConflict: Boolean,
    val willChange: Boolean
)

data class SmartFileInsight(
    val summary: String,
    val details: List<String>,
    val matchedFiles: List<FileItem>
)

class FileUtilityEngine {

    suspend fun computeDigest(file: File, algorithm: String): String = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile) return@withContext ""
        try {
            val md = MessageDigest.getInstance(algorithm)
            file.inputStream().use { stream ->
                val buffer = ByteArray(16 * 1024)
                var read = stream.read(buffer)
                while (read != -1) {
                    md.update(buffer, 0, read)
                    read = stream.read(buffer)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun findExactDuplicates(files: List<FileItem>): List<DuplicateGroupResult> =
        withContext(Dispatchers.IO) {
            val sizeBuckets = files
                .asSequence()
                .filter { !it.isDirectory && it.sizeBytes > 0L }
                .distinctBy { it.path }
                .groupBy { it.sizeBytes }
                .filter { it.value.size > 1 }

            val results = mutableListOf<DuplicateGroupResult>()
            for ((sizeBytes, candidates) in sizeBuckets) {
                val hashBuckets = mutableMapOf<String, MutableList<FileItem>>()
                for (item in candidates) {
                    val f = File(item.path)
                    if (!f.exists() || !f.canRead()) continue
                    val hash = computeDigest(f, "SHA-256")
                    if (hash.isNotEmpty()) {
                        hashBuckets.getOrPut(hash) { mutableListOf() }.add(item)
                    }
                }
                for ((hash, dupFiles) in hashBuckets) {
                    if (dupFiles.size > 1) {
                        results.add(DuplicateGroupResult(hash, sizeBytes, dupFiles.sortedBy { it.modifiedTime }))
                    }
                }
            }
            results.sortedByDescending { it.fileSizeBytes * (it.files.size - 1) }
        }

    suspend fun inspectForDeveloper(file: File): ToolResult<DeveloperFileInspection> =
        withContext(Dispatchers.IO) {
            if (!file.exists()) {
                return@withContext ToolResult.Error("File does not exist: ${file.name}")
            }
            try {
                val md5 = if (file.isFile) computeDigest(file, "MD5") else "N/A (directory)"
                val sha1 = if (file.isFile) computeDigest(file, "SHA-1") else "N/A (directory)"
                val sha256 = if (file.isFile) computeDigest(file, "SHA-256") else "N/A (directory)"

                val magicBytes = ByteArray(12)
                val readMagicCount = if (file.isFile && file.canRead() && file.length() > 0) {
                    file.inputStream().use { it.read(magicBytes) }.coerceAtLeast(0)
                } else 0
                val magicHex = if (readMagicCount > 0) {
                    magicBytes.take(readMagicCount).joinToString(" ") { "%02X".format(it) }
                } else {
                    "(empty)"
                }
                val sig = detectMagicSignature(magicBytes, readMagicCount, file.extension)

                val r = if (file.canRead()) "r" else "-"
                val w = if (file.canWrite()) "w" else "-"
                val x = if (file.canExecute()) "x" else "-"
                val d = if (file.isDirectory) "d" else "-"
                val posix = "$d$r$w$x"

                ToolResult.Success(
                    data = DeveloperFileInspection(
                        fileName = file.name,
                        fullPath = file.absolutePath,
                        sizeBytes = file.length(),
                        formattedSize = StorageDevice.formatBytes(file.length()),
                        md5 = md5,
                        sha1 = sha1,
                        sha256 = sha256,
                        magicBytesHex = magicHex,
                        detectedSignature = sig,
                        posixSummary = posix,
                        isReadable = file.canRead(),
                        isWritable = file.canWrite(),
                        isExecutable = file.canExecute(),
                        isHidden = file.isHidden || file.name.startsWith("."),
                        lastModifiedMs = file.lastModified()
                    ),
                    message = "Inspected ${file.name}"
                )
            } catch (e: Exception) {
                ToolResult.Error("Inspection failed: ${e.message ?: "Unknown error"}", e)
            }
        }

    fun validateJson(rawJson: String): JsonValidationResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return JsonValidationResult(
                isValid = false,
                formattedJson = null,
                minifiedJson = null,
                rootType = "Empty",
                keyOrItemCount = 0,
                errorMessage = "JSON input is empty."
            )
        }
        return try {
            val parsed = JSONTokener(trimmed).nextValue()
            when (parsed) {
                is JSONObject -> {
                    // Verify no trailing garbage
                    JsonValidationResult(
                        isValid = true,
                        formattedJson = parsed.toString(2),
                        minifiedJson = parsed.toString(),
                        rootType = "JSONObject",
                        keyOrItemCount = parsed.length()
                    )
                }
                is JSONArray -> JsonValidationResult(
                    isValid = true,
                    formattedJson = parsed.toString(2),
                    minifiedJson = parsed.toString(),
                    rootType = "JSONArray",
                    keyOrItemCount = parsed.length()
                )
                else -> JsonValidationResult(
                    isValid = false,
                    formattedJson = null,
                    minifiedJson = null,
                    rootType = parsed::class.java.simpleName,
                    keyOrItemCount = 0,
                    errorMessage = "Root JSON value must be an Object {...} or Array [...]."
                )
            }
        } catch (e: JSONException) {
            JsonValidationResult(
                isValid = false,
                formattedJson = null,
                minifiedJson = null,
                rootType = "Invalid",
                keyOrItemCount = 0,
                errorMessage = e.message ?: "Syntax error in JSON"
            )
        }
    }

    suspend fun compareFiles(fileA: File, fileB: File): ToolResult<FileComparisonResult> =
        withContext(Dispatchers.IO) {
            if (!fileA.exists() || !fileA.isFile) {
                return@withContext ToolResult.Error("First file does not exist or is not readable: ${fileA.name}")
            }
            if (!fileB.exists() || !fileB.isFile) {
                return@withContext ToolResult.Error("Second file does not exist or is not readable: ${fileB.name}")
            }
            try {
                val shaA = computeDigest(fileA, "SHA-256")
                val shaB = computeDigest(fileB, "SHA-256")
                val identical = shaA.isNotEmpty() && shaA == shaB && fileA.length() == fileB.length()

                val isTextA = isProbablyText(fileA)
                val isTextB = isProbablyText(fileB)
                val maxDiffBytes = 256L * 1024L

                if (!isTextA || !isTextB || fileA.length() > maxDiffBytes || fileB.length() > maxDiffBytes) {
                    val reason = when {
                        identical -> "Binary files are 100% byte-identical (SHA-256 match)."
                        !isTextA || !isTextB -> "Binary comparison mode: SHA-256 checksums differ (${fileA.length()} bytes vs ${fileB.length()} bytes)."
                        else -> "File exceeds 256 KB line-diff limit; binary SHA-256 comparison performed."
                    }
                    return@withContext ToolResult.Success(
                        data = FileComparisonResult(
                            fileA = fileA,
                            fileB = fileB,
                            sha256A = shaA,
                            sha256B = shaB,
                            isIdenticalBytes = identical,
                            isTextDiffAvailable = false,
                            addedLines = 0,
                            removedLines = 0,
                            unchangedLines = 0,
                            diffLines = emptyList(),
                            note = reason
                        ),
                        message = if (identical) "Files are identical" else "Binary comparison complete"
                    )
                }

                val linesA = fileA.readLines()
                val linesB = fileB.readLines()
                val diff = computeLineDiff(linesA, linesB)
                val added = diff.count { it.type == DiffLineType.ADDED }
                val removed = diff.count { it.type == DiffLineType.REMOVED }
                val same = diff.count { it.type == DiffLineType.EQUAL }

                ToolResult.Success(
                    data = FileComparisonResult(
                        fileA = fileA,
                        fileB = fileB,
                        sha256A = shaA,
                        sha256B = shaB,
                        isIdenticalBytes = identical,
                        isTextDiffAvailable = true,
                        addedLines = added,
                        removedLines = removed,
                        unchangedLines = same,
                        diffLines = diff
                    ),
                    message = if (identical) "Files are identical ($same lines)" else "+$added added, -$removed removed"
                )
            } catch (e: Exception) {
                ToolResult.Error("Comparison failed: ${e.message ?: "Unknown error"}", e)
            }
        }

    fun buildBatchRenamePreview(
        files: List<FileItem>,
        findText: String,
        replaceWith: String,
        prefix: String = "",
        suffix: String = "",
        useSequentialNumbering: Boolean = false
    ): List<BatchRenamePreviewItem> {
        val targetNamesSeen = mutableSetOf<String>()
        return files.mapIndexed { index, item ->
            val file = File(item.path)
            val originalName = item.name
            val dotIdx = if (!item.isDirectory) originalName.lastIndexOf('.') else -1
            val base = if (dotIdx > 0) originalName.substring(0, dotIdx) else originalName
            val ext = if (dotIdx > 0) originalName.substring(dotIdx) else ""

            val replacedBase = if (findText.isNotEmpty()) base.replace(findText, replaceWith) else base
            val indexedPart = if (useSequentialNumbering) "_${String.format("%03d", index + 1)}" else ""
            val candidateName = "$prefix$replacedBase$suffix$indexedPart$ext"

            val parentDir = file.parentFile
            val existsOnDisk = candidateName != originalName && parentDir != null && File(parentDir, candidateName).exists()
            val duplicateInBatch = !targetNamesSeen.add("${parentDir?.absolutePath}/$candidateName")
            val invalidChars = candidateName.isBlank() || candidateName.contains('/')

            BatchRenamePreviewItem(
                original = item,
                newName = candidateName,
                willConflict = existsOnDisk || duplicateInBatch || invalidChars,
                willChange = candidateName != originalName
            )
        }
    }

    suspend fun analyzeQueryLocally(
        query: String,
        files: List<FileItem>,
        pdfEngine: PdfProcessingEngine? = null
    ): SmartFileInsight = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase()
        val regularFiles = files.filter { !it.isDirectory }
        if (regularFiles.isEmpty()) {
            return@withContext SmartFileInsight(
                summary = "No indexed files are currently available.",
                details = listOf("Grant storage permission and run a full storage scan first."),
                matchedFiles = emptyList()
            )
        }

        val totalSize = regularFiles.sumOf { it.sizeBytes }
        return@withContext when {
            q.contains("duplicate") -> {
                val dups = findExactDuplicates(regularFiles)
                val wasted = dups.sumOf { it.fileSizeBytes * (it.files.size - 1) }
                if (dups.isEmpty()) {
                    SmartFileInsight(
                        summary = "SHA-256 scan found 0 exact duplicate files across ${regularFiles.size} indexed files.",
                        details = listOf("Every file has unique content."),
                        matchedFiles = emptyList()
                    )
                } else {
                    SmartFileInsight(
                        summary = "Found ${dups.size} exact SHA-256 duplicate groups wasting ${StorageDevice.formatBytes(wasted)}.",
                        details = dups.take(8).map { g ->
                            "${g.files.first().name} (${g.files.size} copies • ${StorageDevice.formatBytes(g.fileSizeBytes)} each)"
                        },
                        matchedFiles = dups.flatMap { it.files.drop(1) }
                    )
                }
            }
            q.contains("large") || q.contains("big") || q.contains("heavy") || q.contains("space") -> {
                val largest = regularFiles.sortedByDescending { it.sizeBytes }.take(10)
                val catTotals = regularFiles.groupBy { it.category }
                    .mapValues { (_, list) -> list.sumOf { it.sizeBytes } }
                    .entries.sortedByDescending { it.value }
                SmartFileInsight(
                    summary = "Scanned ${regularFiles.size} files (${StorageDevice.formatBytes(totalSize)} total). Top category: ${catTotals.firstOrNull()?.key?.name ?: "OTHER"}.",
                    details = largest.take(6).map { "${it.name} — ${it.formattedSize} (${it.category.name})" },
                    matchedFiles = largest
                )
            }
            q.contains("summarize") || q.contains("summary") || q.contains("read") -> {
                val targetFile = regularFiles.firstOrNull { q.contains(it.name.lowercase()) }
                    ?: regularFiles.firstOrNull {
                        it.extension.lowercase() in listOf("txt", "md", "json", "csv", "log", "pdf")
                    }
                if (targetFile == null) {
                    SmartFileInsight(
                        summary = "No readable text or PDF file found to summarize.",
                        details = listOf("Select or create a .txt, .md, .json, or .pdf document first."),
                        matchedFiles = emptyList()
                    )
                } else {
                    val f = File(targetFile.path)
                    val extracted = when {
                        targetFile.extension.equals("pdf", true) && pdfEngine != null -> {
                            when (val info = pdfEngine.inspectPdf(f)) {
                                is ToolResult.Success -> info.data.extractedPreviewText.ifBlank { "PDF has ${info.data.pageCount} pages (no embedded text layer / scanned image PDF)." }
                                is ToolResult.Error -> "Could not read PDF: ${info.message}"
                            }
                        }
                        f.exists() && isProbablyText(f) -> f.readText().take(2000)
                        else -> ""
                    }
                    val lines = extracted.lines().map { it.trim() }.filter { it.isNotBlank() }
                    val wordCount = extracted.split(Regex("\\s+")).count { it.isNotBlank() }
                    SmartFileInsight(
                        summary = "Content inspection for ${targetFile.name} (${targetFile.formattedSize}, $wordCount extracted words):",
                        details = lines.take(6).ifEmpty { listOf("File contains no readable plain text.") },
                        matchedFiles = listOf(targetFile)
                    )
                }
            }
            else -> {
                val keywords = q.split(Regex("\\s+")).filter { it.length >= 2 }
                val matched = if (keywords.isEmpty()) {
                    regularFiles.sortedByDescending { it.modifiedTime }.take(8)
                } else {
                    regularFiles.filter { item ->
                        keywords.any { kw ->
                            item.name.lowercase().contains(kw) ||
                                item.category.name.lowercase().contains(kw) ||
                                item.extension.lowercase() == kw
                        }
                    }.sortedByDescending { it.modifiedTime }
                }
                val summary = if (keywords.isEmpty()) {
                    "Indexed ${regularFiles.size} files totaling ${StorageDevice.formatBytes(totalSize)}."
                } else {
                    "Found ${matched.size} real file matches for \"$query\" across ${regularFiles.size} indexed files."
                }
                SmartFileInsight(
                    summary = summary,
                    details = matched.take(8).map { "${it.name} • ${it.formattedSize} (${it.parentDirectory.substringAfterLast('/')})" },
                    matchedFiles = matched
                )
            }
        }
    }

    private fun computeLineDiff(linesA: List<String>, linesB: List<String>): List<DiffLine> {
        val m = linesA.size
        val n = linesB.size
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (linesA[i] == linesB[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    max(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }
        val out = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        while (i < m && j < n) {
            when {
                linesA[i] == linesB[j] -> {
                    out.add(DiffLine(DiffLineType.EQUAL, i + 1, j + 1, linesA[i]))
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    out.add(DiffLine(DiffLineType.REMOVED, i + 1, null, linesA[i]))
                    i++
                }
                else -> {
                    out.add(DiffLine(DiffLineType.ADDED, null, j + 1, linesB[j]))
                    j++
                }
            }
        }
        while (i < m) {
            out.add(DiffLine(DiffLineType.REMOVED, i + 1, null, linesA[i]))
            i++
        }
        while (j < n) {
            out.add(DiffLine(DiffLineType.ADDED, null, j + 1, linesB[j]))
            j++
        }
        return out
    }

    private fun isProbablyText(file: File): Boolean {
        val textExts = setOf(
            "txt", "md", "json", "xml", "csv", "log", "kt", "java", "html",
            "css", "js", "ts", "yaml", "yml", "ini", "properties", "sql", "sh", "py"
        )
        if (file.extension.lowercase() in textExts) return true
        return try {
            val sample = ByteArray(512)
            val count = file.inputStream().use { it.read(sample) }
            if (count <= 0) return true
            for (idx in 0 until count) {
                if (sample[idx].toInt() == 0) return false
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun detectMagicSignature(bytes: ByteArray, length: Int, ext: String): String {
        if (length == 0) return "Empty File"
        fun hexStartsWith(vararg prefix: Int): Boolean {
            if (length < prefix.size) return false
            return prefix.indices.all { (bytes[it].toInt() and 0xFF) == prefix[it] }
        }
        return when {
            hexStartsWith(0x25, 0x50, 0x44, 0x46) -> "PDF Document (%PDF)"
            hexStartsWith(0x50, 0x4B, 0x03, 0x04) -> "ZIP / Office / APK Container (PK..)"
            hexStartsWith(0x89, 0x50, 0x4E, 0x47) -> "PNG Image"
            hexStartsWith(0xFF, 0xD8, 0xFF) -> "JPEG Image"
            hexStartsWith(0x52, 0x49, 0x46, 0x46) -> "RIFF Container (WEBP / WAV / AVI)"
            hexStartsWith(0x49, 0x44, 0x33) || hexStartsWith(0xFF, 0xFB) -> "MP3 Audio"
            hexStartsWith(0x66, 0x4C, 0x61, 0x43) -> "FLAC Audio"
            length >= 8 && (bytes[4].toInt() == 'f'.code && bytes[5].toInt() == 't'.code) -> "ISO Base Media (MP4 / M4A)"
            hexStartsWith(0x7F, 0x45, 0x4C, 0x46) -> "ELF Executable / Shared Object"
            else -> "UTF-8 / Raw Binary (${ext.uppercase().ifBlank { "DATA" }})"
        }
    }
}
