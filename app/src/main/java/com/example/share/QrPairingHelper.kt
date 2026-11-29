package com.example.share

import android.graphics.Bitmap
import android.net.Uri
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.json.JSONObject
import java.nio.ByteBuffer

data class QrPairingPayload(
    val ipAddress: String,
    val port: Int,
    val deviceName: String,
    val sessionPin: String
)

object QrPairingHelper {

    private const val SCHEME = "linkup"
    private const val HOST_PAIR = "pair"

    fun buildPairingUri(
        ipAddress: String,
        port: Int,
        deviceName: String,
        sessionPin: String
    ): String {
        return Uri.Builder()
            .scheme(SCHEME)
            .authority(HOST_PAIR)
            .appendQueryParameter("ip", ipAddress.trim())
            .appendQueryParameter("port", port.toString())
            .appendQueryParameter("name", deviceName.trim())
            .appendQueryParameter("pin", sessionPin.trim())
            .build()
            .toString()
    }

    fun parsePairingPayload(raw: String): QrPairingPayload? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null

        // 1. Custom LinkUp pairing URI: linkup://pair?ip=...&port=...&name=...&pin=...
        if (trimmed.startsWith("$SCHEME://", ignoreCase = true)) {
            return try {
                val uri = Uri.parse(trimmed)
                val ip = uri.getQueryParameter("ip")?.trim().orEmpty()
                val port = uri.getQueryParameter("port")?.toIntOrNull() ?: 8989
                val name = uri.getQueryParameter("name")?.trim()?.ifBlank { "LinkUp Receiver" } ?: "LinkUp Receiver"
                val pin = uri.getQueryParameter("pin")?.trim().orEmpty()
                if (ip.isBlank() || port !in 1..65535) null
                else QrPairingPayload(ipAddress = ip, port = port, deviceName = name, sessionPin = pin)
            } catch (_: Exception) {
                null
            }
        }

        // 2. JSON payload: {"ip":"...","port":8989,"name":"...","pin":"..."}
        if (trimmed.startsWith("{")) {
            return try {
                val json = JSONObject(trimmed)
                val ip = json.optString("ip", json.optString("ipAddress", "")).trim()
                val port = json.optInt("port", 8989)
                val name = json.optString("name", json.optString("deviceName", "LinkUp Receiver")).trim()
                val pin = json.optString("pin", json.optString("sessionPin", "")).trim()
                if (ip.isBlank() || port !in 1..65535) null
                else QrPairingPayload(
                    ipAddress = ip,
                    port = port,
                    deviceName = name.ifBlank { "LinkUp Receiver" },
                    sessionPin = pin
                )
            } catch (_: Exception) {
                null
            }
        }

        // 3. Bare host:port fallback (e.g., 192.168.1.42:8989 or 192.168.1.42)
        val ipPortRegex = Regex("^([0-9]{1,3}(?:\\.[0-9]{1,3}){3})(?::([0-9]{1,5}))?$")
        val match = ipPortRegex.matchEntire(trimmed)
        if (match != null) {
            val ip = match.groupValues[1]
            val port = match.groupValues[2].toIntOrNull() ?: 8989
            if (port in 1..65535) {
                return QrPairingPayload(
                    ipAddress = ip,
                    port = port,
                    deviceName = "Device ($ip)",
                    sessionPin = ""
                )
            }
        }

        return null
    }

    fun decodeQrFromBitmap(bitmap: Bitmap): String? {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return null
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        return decodeLuminanceSource(source)
    }

    fun decodeQrFromYuvPlane(
        yBuffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int
    ): String? {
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
        val source = PlanarYUVLuminanceSource(
            data,
            width,
            height,
            0,
            0,
            width,
            height,
            false
        )
        return decodeLuminanceSource(source)
    }

    private fun decodeLuminanceSource(source: com.google.zxing.LuminanceSource): String? {
        val hints = mapOf(
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.CHARACTER_SET to "UTF-8"
        )
        val reader = MultiFormatReader()
        return try {
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            reader.decode(binaryBitmap, hints).text
        } catch (_: NotFoundException) {
            null
        } catch (_: Exception) {
            null
        } finally {
            reader.reset()
        }
    }
}
