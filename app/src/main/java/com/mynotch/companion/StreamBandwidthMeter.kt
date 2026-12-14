package com.mynotch.companion

import java.util.Locale

data class BandwidthSnapshot(
    val bytesPerSec: Double,
    val totalBytes: Long,
)

class StreamBandwidthMeter(
    private val sampleIntervalMs: Long = 500L,
    private val emaAlpha: Double = 0.45,
) {
    private var totalBytes: Long = 0L
    private var windowBytes: Long = 0L
    private var lastSampleMs: Long = 0L
    private var emaBytesPerSec: Double = 0.0

    @Synchronized
    fun reset(nowMs: Long = System.currentTimeMillis()) {
        totalBytes = 0L
        windowBytes = 0L
        lastSampleMs = nowMs
        emaBytesPerSec = 0.0
    }

    @Synchronized
    fun recordBytes(count: Int, nowMs: Long = System.currentTimeMillis()): BandwidthSnapshot? {
        if (count <= 0) return null
        if (lastSampleMs == 0L) {
            lastSampleMs = nowMs
        }
        totalBytes += count.toLong()
        windowBytes += count.toLong()
        val elapsed = nowMs - lastSampleMs
        if (elapsed < sampleIntervalMs) return null

        val instant = (windowBytes * 1000.0) / elapsed.coerceAtLeast(1L).toDouble()
        emaBytesPerSec = if (emaBytesPerSec <= 0.0) {
            instant
        } else {
            emaAlpha * instant + (1.0 - emaAlpha) * emaBytesPerSec
        }
        windowBytes = 0L
        lastSampleMs = nowMs
        return BandwidthSnapshot(bytesPerSec = emaBytesPerSec, totalBytes = totalBytes)
    }

    @Synchronized
    fun currentSnapshot(): BandwidthSnapshot =
        BandwidthSnapshot(bytesPerSec = emaBytesPerSec, totalBytes = totalBytes)

    companion object {
        fun formatRate(bytesPerSec: Double): String {
            if (bytesPerSec <= 0.0) return "0 KB/s"
            return when {
                bytesPerSec < 1024.0 -> "${bytesPerSec.toInt()} B/s"
                bytesPerSec < 1024.0 * 1024.0 -> "${(bytesPerSec / 1024.0).toInt()} KB/s"
                else -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
            }
        }

        fun formatTotal(totalBytes: Long): String {
            val safe = totalBytes.coerceAtLeast(0L)
            return when {
                safe < 1024L * 1024L -> "${safe / 1024L} KB"
                safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
                else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
            }
        }

        fun formatHudSuffix(bytesPerSec: Double, totalBytes: Long): String =
            "${formatRate(bytesPerSec)} (${formatTotal(totalBytes)})"
    }
}
