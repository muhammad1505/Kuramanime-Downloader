package com.kuramanime.downloader.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun formatEpisode(episode: Double?): String =
    episode?.let { "Eps ${formatEpisodeNumber(it)}" } ?: "Eps ?"

fun formatEpisodeNumber(episode: Double): String =
    if (episode % 1.0 == 0.0) episode.toLong().toString() else episode.toString()

fun formatFileSize(bytes: Long?): String {
    if (bytes == null) {
        return "-"
    }
    if (bytes < 1024L) {
        return "$bytes B"
    }

    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unitIndex = -1
    while (value >= 1024.0 && unitIndex < units.lastIndex) {
        value /= 1024.0
        unitIndex++
    }
    return String.format(Locale.US, "%.1f %s", value, units[unitIndex])
}

fun formatDateTime(epochMillis: Long): String =
    DATE_TIME_FORMAT.format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

private val DATE_TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale("id", "ID"))
