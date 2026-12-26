package com.booknest.app.domain.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

val builtInPageThemes = listOf(
    PageThemePreset("white", "Белая бумага", "#FFFFFF", "#292321", "paper", true),
    PageThemePreset("cream", "Кремовая бумага", "#F7F0E4", "#352820", "paper", true),
    PageThemePreset("old", "Старая бумага", "#EADDBF", "#3B2A1D", "aged", true),
    PageThemePreset("parchment", "Пергамент", "#E5CFA4", "#382718", "aged", true),
    PageThemePreset("sepia", "Сепия", "#D8C3A0", "#322319", "paper", true),
    PageThemePreset("gray", "Светло-серый", "#ECEEF0", "#252B32", "plain", true),
    PageThemePreset("dark", "Тёмная бумага", "#1D191D", "#D9CBBE", "dark", true),
    PageThemePreset("night", "Тёплая ночь", "#171411", "#C5AC8D", "dark", true)
)

fun resolvePageTheme(settings: AppSettings): PageThemePreset {
    val reader = settings.reader
    if (reader.pageTheme == "custom") {
        return PageThemePreset("custom", "Своя тема", reader.customBg, reader.customText, "custom", false)
    }
    return builtInPageThemes.firstOrNull { it.id == reader.pageTheme }
        ?: settings.customThemes.firstOrNull { it.id == reader.pageTheme }
        ?: builtInPageThemes[1]
}

fun parseHexColor(value: String, fallback: Color): Color = try {
    Color(android.graphics.Color.parseColor(value))
} catch (_: Exception) {
    fallback
}

fun Color.isDarkColor(): Boolean = luminance() < 0.38f

fun contrastAdjustedText(text: Color, background: Color, contrast: Float): Color {
    val amount = (contrast - 1f).coerceIn(-0.25f, 0.45f)
    return if (amount >= 0f) {
        lerp(text, if (background.luminance() > 0.45f) Color.Black else Color.White, amount * 0.55f)
    } else {
        lerp(text, background, -amount)
    }
}

val highlightColors = listOf(
    "amber" to "#F3C969",
    "rose" to "#E8A0A8",
    "sage" to "#A9C6A1",
    "sky" to "#9FC5E8",
    "lavender" to "#C5AFE3"
)
