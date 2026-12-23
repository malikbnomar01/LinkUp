package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import kotlin.math.max

/**
 * Shared safety helpers for reading user files and decoding images without
 * triggering OutOfMemoryError, ANRs, or uncaught I/O exceptions.
 */
object SafeTextLoader {

    const val DEFAULT_MAX_CHARS: Int = 512 * 1024

    data class ReadResult(
        val text: String,
        val truncated: Boolean,
        val errorMessage: String? = null
    )

    fun readBoundedText(file: File, maxChars: Int = DEFAULT_MAX_CHARS): ReadResult {
        if (!file.exists()) {
            return ReadResult(text = "", truncated = false, errorMessage = "File not found.")
        }
        if (!file.isFile) {
            return ReadResult(text = "", truncated = false, errorMessage = "Selected item is not a file.")
        }
        if (!file.canRead()) {
            return ReadResult(text = "", truncated = false, errorMessage = "Permission denied while reading file.")
        }
        return try {
            val sb = StringBuilder(minOf(maxChars, 16 * 1024))
            var truncated = false
            BufferedReader(InputStreamReader(file.inputStream(), Charsets.UTF_8)).use { reader ->
                val buf = CharArray(8192)
                while (sb.length < maxChars) {
                    val remaining = maxChars - sb.length
                    val read = reader.read(buf, 0, minOf(buf.size, remaining))
                    if (read < 0) break
                    sb.appendRange(buf, 0, read)
                }
                if (reader.read() >= 0) {
                    truncated = true
                }
            }
            ReadResult(text = sb.toString(), truncated = truncated)
        } catch (e: SecurityException) {
            ReadResult(text = "", truncated = false, errorMessage = "Access denied: ${e.message ?: "storage permission required"}")
        } catch (e: OutOfMemoryError) {
            ReadResult(text = "", truncated = true, errorMessage = "File is too large to open safely in memory.")
        } catch (e: Exception) {
            ReadResult(text = "", truncated = false, errorMessage = e.message ?: "Could not read file.")
        }
    }

    fun decodeSampledBitmapFromBytes(
        bytes: ByteArray,
        maxDimensionPx: Int = 1600
    ): Bitmap? {
        if (bytes.isEmpty()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    fun decodeSampledSoftwareBitmapFromUri(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = 1600
    ): Bitmap? {
        return try {
            val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val w = info.size.width
                    val h = info.size.height
                    val longest = max(w, h)
                    if (longest > maxDimensionPx) {
                        val scale = maxDimensionPx.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1)
                        )
                    }
                    decoder.isMutableRequired = false
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            }
            if (raw != null && raw.config == Bitmap.Config.HARDWARE) {
                raw.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                raw
            }
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val longest = max(width, height)
        if (longest <= 0 || maxDim <= 0) return 1
        while (longest / (sample * 2) >= maxDim) {
            sample *= 2
        }
        return sample
    }
}
