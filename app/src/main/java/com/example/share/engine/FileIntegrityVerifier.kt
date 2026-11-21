package com.example.share.engine

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest

object FileIntegrityVerifier {

    private const val BUFFER_SIZE = 64 * 1024 // 64 KB streaming buffer

    /**
     * Computes the SHA-256 hash of a file without reading the entire file into memory.
     */
    fun calculateSha256(file: File): String {
        if (!file.exists() || !file.canRead()) return ""
        return try {
            FileInputStream(file).use { calculateSha256(it) }
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * Computes the SHA-256 hash from an InputStream.
     */
    fun calculateSha256(inputStream: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        var bytesRead: Int
        while (inputStream.read(buffer).also { bytesRead = it } != -1) {
            digest.update(buffer, 0, bytesRead)
        }
        val hashBytes = digest.digest()
        val hexString = StringBuilder()
        for (b in hashBytes) {
            val hex = Integer.toHexString(0xff and b.toInt())
            if (hex.length == 1) hexString.append('0')
            hexString.append(hex)
        }
        return hexString.toString()
    }

    /**
     * Verifies whether the computed SHA-256 checksum of a file matches the expected checksum.
     */
    fun verifyChecksum(file: File, expectedSha256: String): Boolean {
        if (expectedSha256.isBlank()) return false
        val computed = calculateSha256(file)
        return computed.equals(expectedSha256.trim(), ignoreCase = true)
    }
}
