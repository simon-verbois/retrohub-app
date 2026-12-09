package ovh.verbois.retrohub.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ovh.verbois.retrohub.emulation.ThemeMode

/** The azure console sky, opaque text and glossy controls, in day and night variants. */
@Immutable
data class SkyScheme(
    val dark: Boolean,
    val skyTop: Color,
    val skyMid: Color,
    val skyLow: Color,
    val glowTop: Color,
    val glowA: Color,
    val glowB: Color,
    val glowBottom: Color,
    val text: Color,
    val textDim: Color,
    val textFaint: Color,
    val glass: Color,
    val glassStrong: Color,
    val line: Color,
    val accent: Color,
    val onAccent: Color,
    val deep: Color,
    val scrim: Color,
    val field: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val buttonTop: Color,
    val buttonBottom: Color,
    val buttonFocusTop: Color,
    val buttonFocusBottom: Color,
    val primaryTop: Color,
    val primaryBottom: Color,
    // Identity tokens (docs/brand/README.md, section 3).
    val ink: Color,
    val shadow: Color,
    val whiteShade: Color,
    val neonCyan: Color,
    val cyan: Color,
    val violet: Color,
    val spark: Color,
    val sparkShade: Color,
    /** Tint of the background waves and of the orbit. */
    val wave: Color,
)

val LightSky =
    SkyScheme(
        dark = false,
        skyTop = Color(0xFF0862E4),
        skyMid = Color(0xFF055CE9),
        skyLow = Color(0xFF1036DF),
        glowTop = Color(0xFF055CE9),
        glowA = Color(0x0C00F9FF),
        glowB = Color(0x0C009FFD),
        glowBottom = Color(0x60041653),
        text = Color(0xFFFFFFFF),
        textDim = Color(0xFFF6F8FF),
        textFaint = Color(0xFFEEF2FF),
        glass = Color(0x70041653),
        glassStrong = Color(0xB3041653),
        line = Color(0x4D00F9FF),
        accent = Color(0xFFFFFFFF),
        onAccent = Color(0xFF041653),
        deep = Color(0xFF0A2080),
        scrim = Color(0xE6030F3A),
        field = Color(0xE0041653),
        success = Color(0xFF7BE8B0),
        warning = Color(0xFFFFD27A),
        danger = Color(0xFFFFB4AB),
        buttonTop = Color(0xFF055CE9),
        buttonBottom = Color(0xFF1036DF),
        buttonFocusTop = Color(0xFF055CE9),
        buttonFocusBottom = Color(0xFF1B47EA),
        primaryTop = Color(0xFFFFFFFF),
        primaryBottom = Color(0xFFDCE0F3),
        ink = Color(0xFF041653),
        shadow = Color(0xFF052270),
        whiteShade = Color(0xFFDCE0F3),
        neonCyan = Color(0xFF00F9FF),
        cyan = Color(0xFF00BFF1),
        violet = Color(0xFF7D47FC),
        spark = Color(0xFFFFDF19),
        sparkShade = Color(0xFFFFB516),
        wave = Color(0xFF00BFF1),
    )

val DarkSky =
    SkyScheme(
        dark = true,
        skyTop = Color(0xFF1036DF),
        skyMid = Color(0xFF0A2080),
        skyLow = Color(0xFF041653),
        glowTop = Color(0xFF0B2E85),
        glowA = Color(0x1400D6FC),
        glowB = Color(0x10009FFD),
        glowBottom = Color(0x8C020B2E),
        text = Color(0xFFFFFFFF),
        textDim = Color(0xFFE6ECFF),
        textFaint = Color(0xFFC9D4FA),
        glass = Color(0x70041653),
        glassStrong = Color(0xB3041653),
        line = Color(0x4D00F9FF),
        accent = Color(0xFFFFFFFF),
        onAccent = Color(0xFF041653),
        deep = Color(0xFF041653),
        scrim = Color(0xE6020B2E),
        field = Color(0xE0030F3A),
        success = Color(0xFF6FD9A2),
        warning = Color(0xFFF5C86A),
        danger = Color(0xFFFFA59A),
        buttonTop = Color(0xFF0A2080),
        buttonBottom = Color(0xFF05185E),
        buttonFocusTop = Color(0xFF1036DF),
        buttonFocusBottom = Color(0xFF0A2080),
        primaryTop = Color(0xFFFFFFFF),
        primaryBottom = Color(0xFFDCE0F3),
        ink = Color(0xFF041653),
        shadow = Color(0xFF020B2E),
        whiteShade = Color(0xFFDCE0F3),
        neonCyan = Color(0xFF00F9FF),
        cyan = Color(0xFF00BFF1),
        violet = Color(0xFF7D47FC),
        spark = Color(0xFFFFDF19),
        sparkShade = Color(0xFFFFB516),
        wave = Color(0xFF00BFF1),
    )

/**
 * Jetons de couleur de l’interface. Ils suivent le thème courant (clair ou sombre) : les lire
 * dans une composition suffit pour que l’écran se redessine quand le thème change.
 */
object Palette {
    var scheme by mutableStateOf(LightSky)

    val SkyTop get() = scheme.skyTop
    val SkyMid get() = scheme.skyMid
    val SkyLow get() = scheme.skyLow
    val Background get() = scheme.skyMid
    val BackgroundHigh get() = scheme.deep
    val Deep get() = scheme.deep
    val Scrim get() = scheme.scrim
    val Field get() = scheme.field
    val Surface get() = scheme.glass
    val Raised get() = scheme.glassStrong
    val Glass get() = scheme.glass
    val GlassLight get() = scheme.glass
    val Line get() = scheme.line
    val Text get() = scheme.text
    val TextDim get() = scheme.textDim
    val TextFaint get() = scheme.textFaint
    val Accent get() = scheme.accent
    val OnAccent get() = scheme.onAccent
    val Select get() = scheme.text
    val Success get() = scheme.success
    val Danger get() = scheme.danger
    val Warning get() = scheme.warning
    val ButtonTop get() = scheme.buttonTop
    val ButtonBottom get() = scheme.buttonBottom
    val ButtonFocusTop get() = scheme.buttonFocusTop
    val ButtonFocusBottom get() = scheme.buttonFocusBottom
    val PrimaryTop get() = scheme.primaryTop
    val PrimaryBottom get() = scheme.primaryBottom
    val Ink get() = scheme.ink
    val Shadow get() = scheme.shadow
    val WhiteShade get() = scheme.whiteShade
    val NeonCyan get() = scheme.neonCyan
    val Cyan get() = scheme.cyan
    val Violet get() = scheme.violet
    val Spark get() = scheme.spark
    val SparkShade get() = scheme.sparkShade
    val Wave get() = scheme.wave

    // Boutons des manettes : couleurs fixes, lisibles sur les deux ciels.
    val PadA = Color(0xFF3FB27F)
    val PadB = Color(0xFFE0565B)
    val PadX = Color(0xFF5B8DEF)
    val PadY = Color(0xFFE3B341)
}

@Composable
fun RetroHubTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    reducedMotion: Boolean = ovh.verbois.retrohub.ui.components.LocalReducedMotion.current,
    content: @Composable () -> Unit,
) {
    val dark =
        when (mode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
    val scheme = if (dark) DarkSky else LightSky
    if (Palette.scheme != scheme) Palette.scheme = scheme
    // Departure Mono partout, sur la grille de 11 pixels : une seule graisse, sans gras ni italique simulés.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val base = TextStyle(fontFamily = pixelFontFamily(), color = scheme.text, fontSynthesis = NoSynthesis)
    val typography =
        MaterialTheme.typography
            .copy(
                displayLarge = base.copy(fontSize = 32.sp, lineHeight = 38.sp),
                displayMedium = base.copy(fontSize = 26.sp, lineHeight = 32.sp),
                displaySmall = base.copy(fontSize = 22.sp, lineHeight = 28.sp),
                headlineLarge = base.copy(fontSize = 28.sp, lineHeight = 34.sp),
                headlineMedium = base.copy(fontSize = 20.sp, lineHeight = 26.sp),
                headlineSmall = base.copy(fontSize = 18.sp, lineHeight = 24.sp),
                titleLarge = base.copy(fontSize = 18.sp, lineHeight = 24.sp),
                titleMedium = base.copy(fontSize = 15.sp, lineHeight = 20.sp),
                titleSmall = base.copy(fontSize = 13.sp, lineHeight = 18.sp),
                bodyLarge = base.copy(fontSize = 15.sp, lineHeight = 22.sp),
                bodyMedium = base.copy(fontSize = 13.sp, lineHeight = 20.sp),
                bodySmall = base.copy(fontSize = 12.sp, lineHeight = 16.sp, color = scheme.textDim),
                labelLarge = base.copy(fontSize = 14.sp, lineHeight = 20.sp),
                labelMedium = base.copy(fontSize = 12.sp, lineHeight = 16.sp),
                labelSmall = base.copy(fontSize = 11.sp, lineHeight = 14.sp),
            ).pixelSnapped(density)
    val colors =
        darkColorScheme(
            primary = scheme.accent,
            onPrimary = scheme.onAccent,
            secondary = scheme.text,
            onSecondary = scheme.onAccent,
            background = scheme.skyMid,
            onBackground = scheme.text,
            surface = scheme.skyLow,
            onSurface = scheme.text,
            surfaceVariant = scheme.glassStrong,
            onSurfaceVariant = scheme.textDim,
            outline = scheme.line,
            error = scheme.danger,
        )
    CompositionLocalProvider(LocalContentColor provides scheme.text, ovh.verbois.retrohub.ui.components.LocalReducedMotion provides reducedMotion) {
        MaterialTheme(colorScheme = colors, typography = typography, content = content)
    }
}

/** Couleur d’accent d’une console, reprise du web. */
fun consoleColor(console: String): Color = ovh.verbois.retrohub.emulation.Consoles[console]?.color?.let { Color(it) } ?: Palette.Select
