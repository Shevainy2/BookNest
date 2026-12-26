package com.booknest.app.ui.reader

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.booknest.app.domain.model.AppSettings
import java.io.File

fun readerFontFamily(settings: AppSettings): FontFamily {
    return when (settings.reader.fontFamily) {
        "sans" -> FontFamily.SansSerif
        "mono" -> FontFamily.Monospace
        "custom" -> {
            val font = settings.customFonts.firstOrNull { it.id == settings.reader.customFontId }
            if (font != null && File(font.path).exists()) {
                runCatching { FontFamily(Font(file = File(font.path), weight = FontWeight.Normal)) }.getOrNull() ?: FontFamily.Serif
            } else FontFamily.Serif
        }
        else -> FontFamily.Serif
    }
}

fun readerFontLabel(settings: AppSettings): String = when (settings.reader.fontFamily) {
    "sans" -> "Sans Serif"
    "mono" -> "Monospace"
    "custom" -> settings.customFonts.firstOrNull { it.id == settings.reader.customFontId }?.displayName ?: "Serif"
    else -> "Literata Serif"
}
