package com.recopilavideos.app.ui.common

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val esLocale = Locale("es", "ES")

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var i = 0
    while (value >= 1024 && i < units.lastIndex) {
        value /= 1024
        i++
    }
    return String.format(esLocale, if (value >= 100) "%.0f %s" else "%.1f %s", value, units[i])
}

fun formatSpeed(bytesPerSecond: Long): String =
    if (bytesPerSecond <= 0) "—" else "${formatBytes(bytesPerSecond)}/s"

fun formatDate(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy", esLocale).format(Date(millis))

fun formatDateTime(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", esLocale).format(Date(millis))
