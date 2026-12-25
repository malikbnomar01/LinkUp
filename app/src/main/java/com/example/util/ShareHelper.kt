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
import java.io.File

sealed class ShareActionResult {
    data class Launched(val message: String) : ShareActionResult()
    data class Failure(val error: String) : ShareActionResult()
}

object ShareHelper {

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
