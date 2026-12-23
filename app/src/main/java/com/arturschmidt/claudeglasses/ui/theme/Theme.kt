package com.arturschmidt.claudeglasses.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Warm, editorial chat look: cream canvas, terracotta accent, serif headings over a humanist sans.
 * Tokens follow the claude.md reference in the design-md library; the brand's own typefaces are
 * not bundled, so headings use the system serif and body text the system sans.
 */
object Palette {
  val Primary = Color(0xFFCC785C)
  val PrimaryActive = Color(0xFFA9583E)
  val Ink = Color(0xFF141413)
  val Body = Color(0xFF3D3D3A)
  val Muted = Color(0xFF6C6A64)
  val MutedSoft = Color(0xFF8E8B82)
  val Hairline = Color(0xFFE6DFD8)
  val Canvas = Color(0xFFFAF9F5)
  val SurfaceSoft = Color(0xFFF5F0E8)
  val SurfaceCard = Color(0xFFEFE9DE)
  val SurfaceStrong = Color(0xFFE8E0D2)
  val Success = Color(0xFF5DB872)
  val Error = Color(0xFFC64545)
}

private val Colors =
    lightColorScheme(
        primary = Palette.Primary,
        onPrimary = Color.White,
        primaryContainer = Palette.SurfaceCard,
        onPrimaryContainer = Palette.Ink,
        secondary = Palette.Body,
        onSecondary = Color.White,
        secondaryContainer = Palette.SurfaceCard,
        onSecondaryContainer = Palette.Ink,
        background = Palette.Canvas,
        onBackground = Palette.Ink,
        surface = Palette.Canvas,
        onSurface = Palette.Ink,
        surfaceVariant = Palette.SurfaceCard,
        onSurfaceVariant = Palette.Muted,
        surfaceContainerLowest = Palette.Canvas,
        surfaceContainerLow = Palette.SurfaceSoft,
        surfaceContainer = Palette.SurfaceSoft,
        surfaceContainerHigh = Palette.SurfaceCard,
        surfaceContainerHighest = Palette.SurfaceStrong,
        outline = Palette.Hairline,
        outlineVariant = Palette.Hairline,
        error = Palette.Error,
        onError = Color.White,
    )

private val Sans = FontFamily.SansSerif
private val Serif = FontFamily.Serif

private val Type =
    Typography(
        headlineMedium =
            TextStyle(fontFamily = Serif, fontWeight = FontWeight.Normal, fontSize = 28.sp, lineHeight = 34.sp),
        headlineSmall =
            TextStyle(fontFamily = Serif, fontWeight = FontWeight.Normal, fontSize = 24.sp, lineHeight = 30.sp),
        titleLarge =
            TextStyle(fontFamily = Serif, fontWeight = FontWeight.Normal, fontSize = 22.sp, lineHeight = 28.sp),
        titleMedium =
            TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
        titleSmall =
            TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
        bodyLarge = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 25.sp),
        bodyMedium = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 22.sp),
        bodySmall = TextStyle(fontFamily = Sans, fontSize = 13.sp, lineHeight = 18.sp),
        labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp),
        labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 12.sp),
        labelSmall =
            TextStyle(
                fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 1.sp),
    )

private val Corners =
    Shapes(
        extraSmall = RoundedCornerShape(4.dp),
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(12.dp),
        large = RoundedCornerShape(16.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )

@Composable
fun ClaudeGlassesTheme(content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = Colors, typography = Type, shapes = Corners, content = content)
}
