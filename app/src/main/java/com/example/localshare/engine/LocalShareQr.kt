package com.example.localshare.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.example.localshare.model.LocalQrPayload
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.nio.ByteBuffer
import java.util.Locale

/**
 * Pure QR payload encoder/decoder + ZXing bitmap generator for LinkUp Share local pairing.
 * Encodes protocol (https), IPv4, port, session token, and pinned TLS cert SHA-256 fingerprint.
 */
object LocalShareQr {

    private const val SCHEME = "linkupshare"
    private const val HOST = "v1"
    private val TOKEN_REGEX = Regex("^[A-Za-z0-9]{16,128}$")

    fun buildUri(payload: LocalQrPayload): String {
        val proto = payload.protocol.lowercase(Locale.ROOT).ifBlank { "https" }
        val encodedName = Uri.encode(payload.senderName.take(40))
        val fpPart = if (payload.certFingerprint.isNotBlank()) {
            "&fp=${Uri.encode(payload.certFingerprint.trim().lowercase(Locale.ROOT))}"
        } else {
            ""
        }
        return "$SCHEME://$HOST?ip=${Uri.encode(payload.ipAddress)}" +
            "&port=${payload.port}" +
            "&tok=${Uri.encode(payload.sessionToken)}" +
            "&proto=${Uri.encode(proto)}" +
            fpPart +
            "&name=$encodedName" +
            "&n=${payload.fileCount}" +
            "&b=${payload.totalBytes}"
    }

    /**
     * Strict parser for LinkUp Share QR URIs.
     * - Restricts IPv4 to private LAN/Hotspot/link-local addresses.
     * - Requires a valid 64-char SHA-256 certificate fingerprint for `https` connections.
     */
    fun parseUri(raw: String, allowLoopback: Boolean = false): LocalQrPayload? {
        val text = raw.trim()
        if (!text.startsWith("$SCHEME://$HOST?", ignoreCase = true)) return null
        val query = text.substringAfter('?', "")
        if (query.isBlank()) return null

        val params = mutableMapOf<String, String>()
        query.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = pair.substring(0, idx).lowercase(Locale.ROOT)
                val value = runCatching {
                    java.net.URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                }.getOrDefault(pair.substring(idx + 1))
                params[key] = value
            }
        }

        val ip = params["ip"].orEmpty().trim()
        val port = params["port"]?.toIntOrNull() ?: return null
        val token = params["tok"].orEmpty().trim()
        val proto = params["proto"].orEmpty().trim().lowercase(Locale.ROOT).ifBlank { "https" }
        val fp = params["fp"].orEmpty().trim().lowercase(Locale.ROOT)
        val name = params["name"].orEmpty().trim().ifBlank { "LinkUp Sender" }
        val fileCount = params["n"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val totalBytes = params["b"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L

        if (port !in 1..65535) return null
        if (!TOKEN_REGEX.matches(token)) return null
        if (proto != "https") return null
        if (!LocalShareTls.isValidFingerprint(fp)) return null
        if (!LocalShareNetwork.isLocalPrivateIpv4(ip)) return null
        if (ip.startsWith("127.") && !allowLoopback) return null

        return LocalQrPayload(
            ipAddress = ip,
            port = port,
            sessionToken = token,
            senderName = name,
            fileCount = fileCount,
            totalBytes = totalBytes,
            protocol = proto,
            certFingerprint = fp
        )
    }

    fun generateQrBitmap(content: String, sizePx: Int = 640): Bitmap? {
        if (content.isBlank() || sizePx <= 0) return null
        return try {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 2,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val rowOffset = y * width
                for (x in 0 until width) {
                    pixels[rowOffset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun decodeFromBitmap(bitmap: Bitmap): String? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return decodeSource(RGBLuminanceSource(w, h, pixels))
    }

    fun decodeFromYuvPlane(yBuffer: ByteBuffer, width: Int, height: Int, rowStride: Int): String? {
        if (width <= 0 || height <= 0) return null
        val data = ByteArray(width * height)
        val dup = yBuffer.duplicate()
        dup.rewind()
        if (rowStride == width) {
            dup.get(data, 0, minOf(data.size, dup.remaining()))
        } else {
            for (row in 0 until height) {
                val pos = row * rowStride
                if (pos < dup.limit()) {
                    dup.position(pos)
                    val toRead = minOf(width, dup.remaining())
                    dup.get(data, row * width, toRead)
                }
            }
        }
        val source = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
        return decodeSource(source)
    }

    private fun decodeSource(source: LuminanceSource): String? {
        val hints = mapOf(
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.CHARACTER_SET to "UTF-8"
        )
        val reader = MultiFormatReader()
        return try {
            reader.decode(BinaryBitmap(HybridBinarizer(source)), hints).text
        } catch (_: NotFoundException) {
            null
        } catch (_: Exception) {
            null
        } finally {
            reader.reset()
        }
    }
}
