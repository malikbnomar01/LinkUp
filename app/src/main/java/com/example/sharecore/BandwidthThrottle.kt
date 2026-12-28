package com.example.sharecore

import kotlin.math.ceil

/**
 * Thread-safe outgoing transfer bandwidth limiter used EXCLUSIVELY by LinkUp Share.
 *
 * - Normal members: capped at 3 Mbps (= 375,000 bytes/sec).
 * - VIP members (including active Guest VIP): unlimited (zero throttling).
 * - Evaluates [isUnlimitedProvider] dynamically on every chunk/slice so activating
 *   or expiring VIP immediately updates ongoing and future transfers without restart.
 */
class BandwidthThrottle(
    private val maxBytesPerSecond: Long = NORMAL_MAX_BYTES_PER_SEC,
    private val isUnlimitedProvider: () -> Boolean = { false },
    private val clockNanos: () -> Long = { System.nanoTime() },
    private val sleeper: (Long) -> Unit = { ms -> if (ms > 0L) Thread.sleep(ms) }
) {
    private val lock = Any()
    private var nextAllowedNanos: Long = 0L

    fun isUnlimited(): Boolean = isUnlimitedProvider()

    fun currentMode(): TransferSpeedMode =
        if (isUnlimited()) TransferSpeedMode.UNLIMITED_VIP else TransferSpeedMode.LIMITED_3_MBPS

    /**
     * Returns an appropriate read/write slice size so throttled transfers report smooth
     * progress updates (~10–25 updates/sec at 3 Mbps) while VIP transfers stream full buffers.
     */
    fun recommendedSliceSize(fullBufferSize: Int): Int {
        return if (isUnlimited()) {
            fullBufferSize
        } else {
            minOf(fullBufferSize, LIMITED_SLICE_BYTES)
        }
    }

    /**
     * Blocks the calling IO thread only if the current member is NOT VIP and outgoing
     * bytes exceed the 3 Mbps rate. Returns immediately when VIP is active or [isCancelled] is true.
     */
    fun consume(bytes: Int, isCancelled: () -> Boolean = { false }) {
        if (bytes <= 0 || maxBytesPerSecond <= 0L) return
        if (isUnlimited()) {
            // Reset pacing cursor so if VIP expires later, throttling starts cleanly from "now".
            synchronized(lock) {
                nextAllowedNanos = 0L
            }
            return
        }

        val waitNanos: Long = synchronized(lock) {
            val now = clockNanos()
            val slotStart = if (nextAllowedNanos > now) nextAllowedNanos else now
            val durationNanos = (bytes.toLong() * NANOS_PER_SECOND) / maxBytesPerSecond
            nextAllowedNanos = slotStart + durationNanos
            (slotStart - now).coerceAtLeast(0L)
        }

        if (waitNanos <= 0L) return
        var remainingMs = ceil(waitNanos / 1_000_000.0).toLong()
        while (remainingMs > 0L && !isCancelled()) {
            // Re-check VIP live during any sleep so upgrading takes effect within <=25 ms!
            if (isUnlimited()) {
                synchronized(lock) { nextAllowedNanos = 0L }
                return
            }
            val step = minOf(remainingMs, MAX_SLEEP_STEP_MS)
            try {
                sleeper(step)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
            remainingMs -= step
        }
    }

    fun reset() {
        synchronized(lock) {
            nextAllowedNanos = 0L
        }
    }

    companion object {
        // 3 Mbps = 3,000,000 bits/sec = 375,000 bytes/sec
        const val NORMAL_MAX_BYTES_PER_SEC: Long = 375_000L
        const val LIMITED_SLICE_BYTES: Int = 16 * 1024 // 16 KB slices (~43ms per slice at 3 Mbps)
        private const val NANOS_PER_SECOND: Long = 1_000_000_000L
        private const val MAX_SLEEP_STEP_MS: Long = 25L
    }
}
