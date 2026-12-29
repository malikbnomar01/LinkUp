package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.data.model.FileItem
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

sealed class ShareActionResult {
    data class Launched(val message: String) : ShareActionResult()
    data class Failure(val error: String) : ShareActionResult()
}

object ShareHelper {

    private val alreadyCompressedExtensions = setOf(
        "zip", "rar", "7z", "gz", "bz2", "xz", "tar", "apk",
        "mp4", "mkv", "avi", "mov", "webm", "m4v", "3gp",
        "mp3", "aac", "m4a", "ogg", "opus",
        "jpg", "jpeg", "png", "webp", "gif", "heic", "heif"
    )

    fun getShareUri(context: Context, fileItem: FileItem): Uri? {
        val f = File(fileItem.path)
        if (f.exists() && f.isFile) {
            return try {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            } catch (_: Exception) {
                null
            }
        }
        return fileItem.contentUriString?.takeIf { it.isNotBlank() }?.let {
            try {
                Uri.parse(it)
            } catch (_: Exception) {
                null
            }
        }
    }

    fun getShareUri(context: Context, file: File): Uri? {
        if (!file.exists() || !file.isFile) return null
        return try {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } catch (_: Exception) {
            null
        }
    }

    fun resolveMimeType(file: File): String {
        val ext = file.extension.lowercase()
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
        val detected = com.example.data.local.StorageScannerEngine.detectMimeType(file.name, ext, null)
        return if (detected == "application/octet-stream") "*/*" else detected
    }

    fun openFileExternal(context: Context, file: File): ShareActionResult {
        if (!file.exists()) return ShareActionResult.Failure("File not found: ${file.name}")
        val uri = getShareUri(context, file)
            ?: return ShareActionResult.Failure("Cannot create secure URI for ${file.name}")
        val mime = resolveMimeType(file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            val chooser = Intent.createChooser(intent, "Open ${file.name}").apply {
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            ShareActionResult.Launched("Opening ${file.name}")
        } catch (_: ActivityNotFoundException) {
            ShareActionResult.Failure("No installed app can open .${file.extension} files.")
        } catch (e: Exception) {
            ShareActionResult.Failure("Unable to open file: ${e.message ?: "Unknown error"}")
        }
    }

    /**
     * Compresses eligible local files into a temporary ZIP archive under cacheDir/shared_archives
     * without modifying or deleting any original file. Returns null if compression should be skipped
     * (for example, a single already-compressed file or when zipping did not reduce file size).
     */
    fun prepareShareArchive(context: Context, fileItems: List<FileItem>): File? {
        val localFiles = fileItems
            .map { File(it.path) }
            .filter { it.exists() && it.isFile && it.canRead() }
        if (localFiles.isEmpty()) return null

        val shouldCompress = when {
            localFiles.size > 1 -> true
            else -> {
                val single = localFiles.first()
                val ext = single.extension.lowercase(Locale.ROOT)
                single.length() > 0L && ext !in alreadyCompressedExtensions
            }
        }
        if (!shouldCompress) return null

        val archiveDir = File(context.cacheDir, "shared_archives").apply { mkdirs() }
        val baseName = if (localFiles.size == 1) {
            localFiles.first().nameWithoutExtension.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "file" }
        } else {
            "LinkUp_Share"
        }
        val archiveFile = File(archiveDir, "${baseName}_${System.currentTimeMillis()}.zip")
        val usedNames = mutableSetOf<String>()
        val buffer = ByteArray(16 * 1024)

        return try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(archiveFile))).use { zos ->
                zos.setLevel(Deflater.DEFAULT_COMPRESSION)
                for (source in localFiles) {
                    var entryName = source.name.ifBlank { "file_${usedNames.size + 1}" }
                    if (!usedNames.add(entryName)) {
                        val nameNoExt = source.nameWithoutExtension.ifBlank { "file" }
                        val ext = source.extension.takeIf { it.isNotEmpty() }?.let { ".$it" } ?: ""
                        var idx = 1
                        while (!usedNames.add("${nameNoExt}_$idx$ext")) idx++
                        entryName = "${nameNoExt}_$idx$ext"
                    }
                    zos.putNextEntry(ZipEntry(entryName))
                    FileInputStream(source).use { fis ->
                        var read: Int
                        while (fis.read(buffer).also { read = it } != -1) {
                            zos.write(buffer, 0, read)
                        }
                    }
                    zos.closeEntry()
                }
            }
            if (!archiveFile.exists() || archiveFile.length() == 0L) {
                archiveFile.delete()
                null
            } else if (localFiles.size == 1 && archiveFile.length() >= localFiles.first().length()) {
                archiveFile.delete()
                null
            } else {
                archiveFile
            }
        } catch (_: Exception) {
            runCatching { archiveFile.delete() }
            null
        }
    }

    suspend fun shareFilesWithOptionalCompression(
        context: Context,
        fileItems: List<FileItem>,
        compressBeforeShare: Boolean
    ): ShareActionResult {
        if (!compressBeforeShare) {
            return shareFiles(context, fileItems)
        }
        val archive = withContext(Dispatchers.IO) {
            prepareShareArchive(context, fileItems)
        }
        return if (archive != null) {
            val result = shareRawFiles(context, listOf(archive))
            if (result is ShareActionResult.Launched) {
                ShareActionResult.Launched("Compressed to ${archive.name} for sharing")
            } else {
                result
            }
        } else {
            shareFiles(context, fileItems)
        }
    }

    fun shareFiles(context: Context, fileItems: List<FileItem>): ShareActionResult {
        val uris = ArrayList<Uri>()
        val mimes = mutableSetOf<String>()
        for (item in fileItems) {
            val uri = getShareUri(context, item) ?: continue
            uris.add(uri)
            val mime = item.mimeType.takeIf { it.isNotBlank() && it != "*/*" }
                ?: resolveMimeType(File(item.path))
            mimes.add(mime)
        }
        if (uris.isEmpty()) {
            return ShareActionResult.Failure("Selected file(s) are missing or inaccessible.")
        }
        return launchShareUris(context, uris, resolveCommonMimeType(mimes))
    }

    fun shareRawFiles(context: Context, files: List<File>): ShareActionResult {
        val uris = ArrayList<Uri>()
        val mimes = mutableSetOf<String>()
        for (file in files) {
            val uri = getShareUri(context, file) ?: continue
            uris.add(uri)
            mimes.add(resolveMimeType(file))
        }
        if (uris.isEmpty()) {
            return ShareActionResult.Failure("Output file does not exist or cannot be shared.")
        }
        return launchShareUris(context, uris, resolveCommonMimeType(mimes))
    }

    private fun launchShareUris(
        context: Context,
        uris: ArrayList<Uri>,
        mimeType: String
    ): ShareActionResult {
        val clipData = android.content.ClipData.newUri(context.contentResolver, "shared_file", uris.first()).apply {
            for (i in 1 until uris.size) {
                addItem(android.content.ClipData.Item(uris[i]))
            }
        }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
                this.clipData = clipData
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                this.clipData = clipData
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return try {
            val chooser = Intent.createChooser(intent, null).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                    putExtra(
                        Intent.EXTRA_EXCLUDE_COMPONENTS,
                        arrayOf(android.content.ComponentName(context, com.example.MainActivity::class.java))
                    )
                }
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            ShareActionResult.Launched("Opened share sheet for ${uris.size} item(s)")
        } catch (_: ActivityNotFoundException) {
            ShareActionResult.Failure("No receiving app available to share files.")
        } catch (e: Exception) {
            ShareActionResult.Failure("Share failed: ${e.message ?: "Unknown error"}")
        }
    }

    private fun resolveCommonMimeType(mimes: Set<String>): String {
        if (mimes.isEmpty()) return "*/*"
        if (mimes.size == 1) return mimes.first()
        val families = mimes.map { it.substringBefore('/') }.toSet()
        return if (families.size == 1) "${families.first()}/*" else "*/*"
    }

    fun generateQrCodeBitmap(content: String, sizePx: Int = 512): Bitmap? {
        if (content.isBlank()) return null
        return try {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
                }
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }
}
