package io.github.aletiro.audiobookplayer.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import io.github.aletiro.audiobookplayer.R
import io.github.aletiro.audiobookplayer.data.ThemeChoice

@Immutable
data class Palette(
    val dark: Boolean,
    val background: Color,
    val text: Color,
    val soft: Color,
    val accent: Color,
    val onAccent: Color,
    val button: Color,
    val row: Color,
    val selected: Color,
    val line: Color,
)

val Black = Palette(
    dark = true,
    background = Color(0xFF000000),
    text = Color(0xFFF2F6F6),
    soft = Color(0xFFA3ADAF),
    accent = Color(0xFF9ADBD2),
    onAccent = Color(0xFF000000),
    button = Color(0xFF15191A),
    row = Color(0xFF111516),
    selected = Color(0xFF1B3D3A),
    line = Color(0xFF22292A),
)

val Light = Palette(
    dark = false,
    background = Color(0xFFF1F5F4),
    text = Color(0xFF10201F),
    soft = Color(0xFF52605D),
    accent = Color(0xFF0F5E5A),
    onAccent = Color(0xFFFFFFFF),
    button = Color(0xFFDDE7E5),
    row = Color(0xFFFFFFFF),
    selected = Color(0xFFC5E3DE),
    line = Color(0xFFCBD6D3),
)

/** Night mode is always dim amber on black, whatever the theme. */
val Night = Palette(
    dark = true,
    background = Color(0xFF000000),
    text = Color(0xFFD08A5E),
    soft = Color(0xFFA8714F),
    accent = Color(0xFFD08A5E),
    onAccent = Color(0xFF000000),
    button = Color(0xFF1C110B),
    row = Color(0xFF1C110B),
    selected = Color(0xFF2E1C12),
    line = Color(0xFF2E1C12),
)

val LocalPalette = staticCompositionLocalOf { Black }

@OptIn(ExperimentalTextApi::class)
private val Atkinson = FontFamily(
    listOf(400, 500, 600, 700).map {
        Font(
            R.font.atkinson_hyperlegible_next,
            weight = FontWeight(it),
            variationSettings = FontVariation.Settings(FontVariation.weight(it)),
        )
    },
)

/** Digits of equal width, so times don't jitter. */
@Composable
fun tabular(): TextStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

private fun Typography.with(font: FontFamily) = Typography(
    displayLarge.copy(fontFamily = font), displayMedium.copy(fontFamily = font), displaySmall.copy(fontFamily = font),
    headlineLarge.copy(fontFamily = font), headlineMedium.copy(fontFamily = font), headlineSmall.copy(fontFamily = font),
    titleLarge.copy(fontFamily = font), titleMedium.copy(fontFamily = font), titleSmall.copy(fontFamily = font),
    bodyLarge.copy(fontFamily = font), bodyMedium.copy(fontFamily = font), bodySmall.copy(fontFamily = font),
    labelLarge.copy(fontFamily = font), labelMedium.copy(fontFamily = font), labelSmall.copy(fontFamily = font),
)

@Composable
fun paletteFor(choice: ThemeChoice): Palette = when (choice) {
    ThemeChoice.LIGHT -> Light
    ThemeChoice.BLACK -> Black
    ThemeChoice.SYSTEM -> if (isSystemInDarkTheme()) Black else Light
}

@Composable
fun AppTheme(palette: Palette, content: @Composable () -> Unit) {
    val scheme = (if (palette.dark) darkColorScheme() else lightColorScheme()).copy(
        primary = palette.accent,
        onPrimary = palette.onAccent,
        secondaryContainer = palette.selected,
        onSecondaryContainer = palette.text,
        background = palette.background,
        onBackground = palette.text,
        surface = palette.background,
        onSurface = palette.text,
        onSurfaceVariant = palette.soft,
        surfaceVariant = palette.button,
        surfaceContainerLowest = palette.background,
        surfaceContainerLow = palette.row,
        surfaceContainer = palette.row,
        surfaceContainerHigh = palette.row,
        surfaceContainerHighest = palette.button,
        outline = palette.soft,
        outlineVariant = palette.line,
    )
    MaterialTheme(colorScheme = scheme, typography = Typography().with(Atkinson)) {
        CompositionLocalProvider(
            LocalPalette provides palette,
            LocalTextStyle provides TextStyle(fontFamily = Atkinson, color = palette.text),
            content = content,
        )
    }
}
