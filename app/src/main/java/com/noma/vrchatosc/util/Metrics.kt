package com.noma.vrchatosc.util

import java.text.SimpleDateFormat
import java.util.*

object Metrics {
    val ORDER = listOf(
        "My Time",
        "Time Played",
        "Custom Message",
        "Recording",
        "RAM Usage",
        "Network Speed",
        "CPU Usage"
    )

    fun currentTime(): String {
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }

    fun elapsed(millis: Long): String {
        val totalSeconds = millis / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        return String.format("%02d:%02d", hours, minutes)
    }

    fun ram(usedBytes: Long, totalBytes: Long): String {
        val usedGB = usedBytes / (1024.0 * 1024.0 * 1024.0)
        val totalGB = totalBytes / (1024.0 * 1024.0 * 1024.0)
        return String.format("%.1f/%.1f GB", usedGB, totalGB)
    }

    fun network(txBytesPerSec: Long, rxBytesPerSec: Long): String {
        fun formatSpeed(bytes: Long): String {
            return when {
                bytes >= 1024 * 1024 -> String.format("%.1f MB/s", bytes / (1024.0 * 1024.0))
                bytes >= 1024 -> String.format("%.1f KB/s", bytes / 1024.0)
                else -> "$bytes B/s"
            }
        }
        return "↑${formatSpeed(txBytesPerSec)} ↓${formatSpeed(rxBytesPerSec)}"
    }
}
