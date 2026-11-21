package com.example.util

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.data.model.FileItem
import com.example.ui.theme.DarkElectricBlue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class AppVisualPreferences(
    val accentColor: Color = DarkElectricBlue,
    val frostedGlassEnabled: Boolean = true,
    val animatedWavesEnabled: Boolean = true,
    val animationsEnabled: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val showFileExtensions: Boolean = true,
    val displayFileSizes: Boolean = true,
    val is24HourTime: Boolean = true,
    val dateFormatPattern: String = "YYYY-MM-DD",
    val languageTag: String = "en"
)

val LocalAppPreferences = staticCompositionLocalOf { AppVisualPreferences() }

object AppFormatting {

    fun formatDateTime(
        epochMillis: Long,
        dateFormatPattern: String,
        is24HourTime: Boolean,
        languageTag: String = "en"
    ): String {
        val datePart = when (dateFormatPattern) {
            "DD/MM/YYYY" -> "dd/MM/yyyy"
            "MM/DD/YYYY" -> "MM/dd/yyyy"
            else -> "yyyy-MM-dd"
        }
        val timePart = if (is24HourTime) "HH:mm" else "hh:mm a"
        val locale = LocaleHelper.toLocale(languageTag)
        return try {
            SimpleDateFormat("$datePart $timePart", locale).format(Date(epochMillis))
        } catch (_: Exception) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(epochMillis))
        }
    }

    fun formatDateOnly(
        epochMillis: Long,
        dateFormatPattern: String,
        languageTag: String = "en"
    ): String {
        val datePart = when (dateFormatPattern) {
            "DD/MM/YYYY" -> "dd/MM/yyyy"
            "MM/DD/YYYY" -> "MM/dd/yyyy"
            else -> "yyyy-MM-dd"
        }
        val locale = LocaleHelper.toLocale(languageTag)
        return try {
            SimpleDateFormat(datePart, locale).format(Date(epochMillis))
        } catch (_: Exception) {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMillis))
        }
    }

    fun formatDisplayFileName(item: FileItem, showExtensions: Boolean): String {
        if (showExtensions || item.isDirectory) return item.name
        val name = item.name
        val dotIndex = name.lastIndexOf('.')
        return if (dotIndex > 0) name.substring(0, dotIndex) else name
    }
}
