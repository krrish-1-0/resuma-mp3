package com.resuma.mp3player.ui

import java.util.Locale

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

fun formatDurationShort(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}

fun extractAudioFormat(fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").uppercase(Locale.US)
    return if (ext.isNotBlank() && ext.length <= 5) ext else "MP3"
}

fun formatSpeed(speed: Float): String {
    val formatted = String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')
    val withDecimal = if (!formatted.contains('.')) "$formatted.0" else formatted
    return "${withDecimal}×"
}
