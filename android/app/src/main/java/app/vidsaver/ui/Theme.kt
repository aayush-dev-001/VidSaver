@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package app.vidsaver.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.vidsaver.R

/** Same "projection booth" palette as the desktop app (vidsaver/web/app.css). */
@Immutable
data class Pal(
    val dark: Boolean,
    val bg: Color, val bg2: Color, val panel: Color, val panel2: Color, val line: Color, val line2: Color,
    val text: Color, val muted: Color, val faint: Color,
    val amber: Color, val amber2: Color, val amberInk: Color,
    val ok: Color, val bad: Color, val info: Color,
) {
    val cta get() = Brush.linearGradient(listOf(amber, amber2))
}

val DarkPal = Pal(
    true,
    Color(0xFF0C0B0A), Color(0xFF12100D), Color(0xFF171410), Color(0xFF1E1A15), Color(0xFF2C261E), Color(0xFF3A3228),
    Color(0xFFF4EDE1), Color(0xFFA0957F), Color(0xFF6D6455),
    Color(0xFFFFB238), Color(0xFFFF7F3F), Color(0xFF241401),
    Color(0xFF7FD8A6), Color(0xFFFF6F5E), Color(0xFF8FC7FF),
)

val LightPal = Pal(
    false,
    Color(0xFFF2EBDF), Color(0xFFECE3D4), Color(0xFFFBF7F0), Color(0xFFF5EEE2), Color(0xFFE1D5C1), Color(0xFFD3C4AB),
    Color(0xFF1C1813), Color(0xFF74695A), Color(0xFFA59A88),
    Color(0xFFE08A12), Color(0xFFD4561D), Color(0xFFFFF8EC),
    Color(0xFF24935B), Color(0xFFCF3D2E), Color(0xFF2E6FB5),
)

val LocalPal = staticCompositionLocalOf { DarkPal }

private fun bricolage(w: Int) = Font(
    R.font.bricolage, FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.Setting("opsz", 48f)),
)

private fun instrument(w: Int) = Font(R.font.instrument, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Display = FontFamily(bricolage(600), bricolage(700), bricolage(800))
val Body = FontFamily(instrument(400), instrument(500), instrument(600), instrument(700))
val Mono = FontFamily(
    Font(R.font.plexmono_regular, FontWeight.Normal),
    Font(R.font.plexmono_medium, FontWeight.Medium),
    Font(R.font.plexmono_semibold, FontWeight.SemiBold),
)

object T {
    val hero = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 42.sp, lineHeight = 42.sp, letterSpacing = (-0.035).em)
    val page = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, lineHeight = 36.sp, letterSpacing = (-0.03).em)
    val h2 = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.01).em)
    val h3 = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 20.sp)
    val body = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp)
    val bodyStrong = body.copy(fontWeight = FontWeight.SemiBold)
    val small = TextStyle(fontFamily = Body, fontSize = 13.sp, lineHeight = 18.sp)
    val button = TextStyle(fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 0.01.em)
    val mono = TextStyle(fontFamily = Mono, fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = "zero")
    val monoStrong = mono.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    val eyebrow = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.18.em)
}

@Composable
fun VidSaverTheme(theme: String, content: @Composable () -> Unit) {
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val p = if (dark) DarkPal else LightPal
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.amber, onPrimary = p.amberInk, secondary = p.amber2, background = p.bg, onBackground = p.text,
        surface = p.panel, onSurface = p.text, surfaceVariant = p.panel2, onSurfaceVariant = p.muted, outline = p.line2,
        outlineVariant = p.line, error = p.bad, surfaceContainerHigh = p.panel2, surfaceContainer = p.panel,
    )
    CompositionLocalProvider(LocalPal provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
