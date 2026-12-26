package com.booknest.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.SeasonalTheme
import java.time.LocalDate
import java.time.Month

val Cream = Color(0xFFF7EFE3)
val CreamLight = Color(0xFFFFF9F0)
val Sand = Color(0xFFEADBC8)
val Coffee = Color(0xFF7C5941)
val Espresso = Color(0xFF2C1D20)
val Plum = Color(0xFF6D4C88)
val PlumDeep = Color(0xFF3C254B)
val PlumSoft = Color(0xFFAF8DC9)
val Gold = Color(0xFFD4AA66)
val RoseDust = Color(0xFFD9A6A0)
val Sage = Color(0xFF9DB59A)
val Ink = Color(0xFF2C2224)
val Paper = Color(0xFFFCF6ED)
val NightBackground = Color(0xFF181216)
val NightSurface = Color(0xFF261C22)
val NightSurfaceHi = Color(0xFF342630)
val NightText = Color(0xFFF1E4D6)

val LocalAppSettings = compositionLocalOf { AppSettings() }

data class SeasonPalette(
    val skyTop: Color,
    val skyBottom: Color,
    val glow: Color,
    val ornament: Color
)

fun effectiveSeason(settings: AppSettings, date: LocalDate = LocalDate.now()): SeasonalTheme {
    if (!settings.seasonalEnabled) return SeasonalTheme.WINTER
    if (settings.seasonalTheme != SeasonalTheme.AUTO.storage) {
        return SeasonalTheme.entries.firstOrNull { it.storage == settings.seasonalTheme } ?: SeasonalTheme.WINTER
    }
    val m = date.month
    val d = date.dayOfMonth
    return when {
        m == Month.DECEMBER && d >= 20 || m == Month.JANUARY && d <= 10 -> SeasonalTheme.NEW_YEAR
        m == Month.FEBRUARY && d == 14 -> SeasonalTheme.VALENTINE
        m == Month.OCTOBER && d == 31 -> SeasonalTheme.HALLOWEEN
        m in listOf(Month.DECEMBER, Month.JANUARY, Month.FEBRUARY) -> SeasonalTheme.WINTER
        m in listOf(Month.MARCH, Month.APRIL, Month.MAY) -> SeasonalTheme.SPRING
        m in listOf(Month.JUNE, Month.JULY, Month.AUGUST) -> SeasonalTheme.SUMMER
        else -> SeasonalTheme.AUTUMN
    }
}

fun effectiveDecorationIntensity(settings: AppSettings): Float =
    if (settings.seasonalEnabled) settings.decorationIntensity.coerceIn(0f, 1f) else 0f

fun seasonPalette(theme: SeasonalTheme, dark: Boolean): SeasonPalette {
    val top: Color
    val bottom: Color
    val glow: Color
    val ornament: Color
    when (theme) {
        SeasonalTheme.SPRING -> {
            top = Color(0xFF3F4E61); bottom = Color(0xFF7C7A86)
            glow = Color(0xFFF2C6B5); ornament = Color(0xFFFFD9D0)
        }
        SeasonalTheme.SUMMER -> {
            top = Color(0xFF233D54); bottom = Color(0xFF826A77)
            glow = Color(0xFFF5D597); ornament = Color(0xFFF7DFAE)
        }
        SeasonalTheme.AUTUMN -> {
            top = Color(0xFF3A2D3A); bottom = Color(0xFF8B5943)
            glow = Color(0xFFF0B36A); ornament = Color(0xFFE6B073)
        }
        SeasonalTheme.NEW_YEAR, SeasonalTheme.CHRISTMAS -> {
            top = Color(0xFF241B3D); bottom = Color(0xFF594466)
            glow = Color(0xFFF2C780); ornament = Color(0xFFF7E5C2)
        }
        SeasonalTheme.VALENTINE -> {
            top = Color(0xFF3E2438); bottom = Color(0xFFA15E75)
            glow = Color(0xFFF2B4C1); ornament = Color(0xFFF8D3D9)
        }
        SeasonalTheme.HALLOWEEN -> {
            top = Color(0xFF1C1B2B); bottom = Color(0xFF5D405F)
            glow = Color(0xFFF0A44C); ornament = Color(0xFFF1B363)
        }
        else -> {
            top = Color(0xFF211B3C); bottom = Color(0xFF604B6E)
            glow = Color(0xFFF0BD79); ornament = Color(0xFFF8E8CF)
        }
    }
    return if (dark) SeasonPalette(
        Color(0xFF14101A).lerp(top, 0.45f), Color(0xFF221927).lerp(bottom, 0.45f),
        glow.copy(alpha = 0.85f), ornament.copy(alpha = 0.9f)
    ) else SeasonPalette(top, bottom, glow, ornament)
}

private fun Color.lerp(other: Color, fraction: Float): Color = Color(
    red = red + (other.red - red) * fraction,
    green = green + (other.green - green) * fraction,
    blue = blue + (other.blue - blue) * fraction,
    alpha = alpha + (other.alpha - alpha) * fraction
)

private val LightColors = lightColorScheme(
    primary = Plum, onPrimary = Color.White, primaryContainer = Color(0xFFE9D9F4), onPrimaryContainer = PlumDeep,
    secondary = Color(0xFF8A6048), onSecondary = Color.White, secondaryContainer = Color(0xFFF3E1D0), onSecondaryContainer = Color(0xFF3F281B),
    tertiary = Color(0xFF9A7736), onTertiary = Color.White, tertiaryContainer = Color(0xFFF5E4B9), onTertiaryContainer = Color(0xFF3E2D0B),
    background = Cream, onBackground = Ink, surface = CreamLight, onSurface = Ink,
    surfaceVariant = Color(0xFFF0E4D8), onSurfaceVariant = Color(0xFF62524C),
    outline = Color(0xFFD8C7B8), outlineVariant = Color(0xFFE8DACD),
    surfaceContainer = Color(0xFFFBF3E9), surfaceContainerHigh = Color(0xFFF6EADD),
    surfaceContainerHighest = Color(0xFFF1E3D5), surfaceContainerLow = Color(0xFFFFF8F0),
    error = Color(0xFFB3413D), onError = Color.White, errorContainer = Color(0xFFFFDAD5), onErrorContainer = Color(0xFF410002)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFD0B3E8), onPrimary = Color(0xFF3A1F4B), primaryContainer = Color(0xFF55386B), onPrimaryContainer = Color(0xFFF0DDFC),
    secondary = Color(0xFFDDB99D), onSecondary = Color(0xFF422C1E), secondaryContainer = Color(0xFF4C392D), onSecondaryContainer = Color(0xFFF8E1D2),
    tertiary = Color(0xFFE8C77D), onTertiary = Color(0xFF3F2F0E), tertiaryContainer = Color(0xFF5A4725), onTertiaryContainer = Color(0xFFFFEBC0),
    background = NightBackground, onBackground = NightText, surface = NightSurface, onSurface = NightText,
    surfaceVariant = NightSurfaceHi, onSurfaceVariant = Color(0xFFD7C5BB),
    outline = Color(0xFF6A5860), outlineVariant = Color(0xFF473A42),
    surfaceContainer = Color(0xFF21181E), surfaceContainerHigh = Color(0xFF2C2028),
    surfaceContainerHighest = Color(0xFF3A2B35), surfaceContainerLow = Color(0xFF1D151A),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6)
)

private fun bookNestTypography(): Typography {
    val base = Typography()
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
        displayMedium = base.displayMedium.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
        displaySmall = base.displaySmall.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold),
        headlineLarge = base.headlineLarge.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
        headlineMedium = base.headlineMedium.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    )
}

@Composable
fun BookNestTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val colors = if (dark) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalAppSettings provides settings) {
        androidx.compose.material3.MaterialTheme(
            colorScheme = colors,
            typography = bookNestTypography(),
            content = content
        )
    }
}
