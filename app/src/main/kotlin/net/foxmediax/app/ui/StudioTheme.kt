package net.foxmediax.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Единая дизайн-система ScriptFX Studio.
 *
 * Graphite & Lavender:
 * - графитовые поверхности;
 * - нейтральные серые разделители;
 * - фиолетовые активные состояния;
 * - сиреневые акценты.
 */
object StudioColors {

    // BACKGROUNDS

    val Background = Color(0xFF14131A)
    val Surface = Color(0xFF1B1922)
    val SurfaceAlt = Color(0xFF24212D)
    val Panel = Color(0xFF191720)
    val PanelRaised = Color(0xFF262330)

    // BORDERS

    val Border = Color(0xFF3A3546)
    val BorderSoft = Color(0xFF2D2936)

    // ACCENTS

    val Accent = Color(0xFFAA8BD8)
    val AccentHover = Color(0xFFC9B2EC)
    val AccentSoft = Color(0xFF342B45)

    // TEXT

    val Text = Color(0xFFF0EDF5)
    val TextMuted = Color(0xFFAAA3B5)
    val TextDisabled = Color(0xFF766F80)

    // STATUS COLORS

    val Success = Color(0xFF79C99F)
    val Warning = Color(0xFFE2B978)
    val Error = Color(0xFFE58B96)

    // NODE COLORS

    val NodeGreen = Color(0xFF254238)
    val NodeRed = Color(0xFF482D38)
    val NodeBlue = Color(0xFF34314D)
    val NodeYellow = Color(0xFF48402D)

    // EDITOR COLORS

    val Selection = Color(0xFF3A3150)
    val Canvas = Color(0xFF131119)
    val Overlay = Color(0xB3000000)

    val White = Color(0xFFFFFFFF)
}

// =========================================================
// MATERIAL COLOR SCHEME
// =========================================================

private val ScriptFXDarkScheme = darkColorScheme(

    primary = StudioColors.Accent,
    onPrimary = Color(0xFF1B1425),

    primaryContainer = StudioColors.AccentSoft,
    onPrimaryContainer = Color(0xFFE9DDF9),

    secondary = Color(0xFFB5A7C9),
    onSecondary = Color(0xFF211B29),

    secondaryContainer = Color(0xFF393145),
    onSecondaryContainer = Color(0xFFE8DDF5),

    tertiary = Color(0xFF9DCBB1),
    onTertiary = Color(0xFF12251A),

    tertiaryContainer = Color(0xFF294638),
    onTertiaryContainer = Color(0xFFD4EDDC),

    background = StudioColors.Background,
    onBackground = StudioColors.Text,

    surface = StudioColors.Surface,
    onSurface = StudioColors.Text,

    surfaceVariant = StudioColors.SurfaceAlt,
    onSurfaceVariant = StudioColors.TextMuted,

    outline = StudioColors.Border,
    outlineVariant = StudioColors.BorderSoft,

    error = StudioColors.Error,
    onError = Color(0xFF2B1116),

    errorContainer = Color(0xFF482B34),
    onErrorContainer = Color(0xFFFFDCE3)
)

// =========================================================
// TYPOGRAPHY
// =========================================================

private val DefaultTypography = Typography()

private val ScriptFXTypography = DefaultTypography.copy(

    displayLarge = DefaultTypography.displayLarge.copy(
        fontSize = 42.sp,
        lineHeight = 50.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-1.0).sp
    ),

    displayMedium = DefaultTypography.displayMedium.copy(
        fontSize = 34.sp,
        lineHeight = 42.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp
    ),

    headlineLarge = DefaultTypography.headlineLarge.copy(
        fontSize = 30.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp
    ),

    headlineMedium = DefaultTypography.headlineMedium.copy(
        fontSize = 25.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp
    ),

    headlineSmall = DefaultTypography.headlineSmall.copy(
        fontSize = 21.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold
    ),

    titleLarge = DefaultTypography.titleLarge.copy(
        fontSize = 19.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold
    ),

    titleMedium = DefaultTypography.titleMedium.copy(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold
    ),

    titleSmall = DefaultTypography.titleSmall.copy(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),

    bodyLarge = DefaultTypography.bodyLarge.copy(
        fontSize = 15.sp,
        lineHeight = 23.sp
    ),

    bodyMedium = DefaultTypography.bodyMedium.copy(
        fontSize = 13.sp,
        lineHeight = 20.sp
    ),

    bodySmall = DefaultTypography.bodySmall.copy(
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),

    labelLarge = DefaultTypography.labelLarge.copy(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold
    ),

    labelMedium = DefaultTypography.labelMedium.copy(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    ),

    labelSmall = DefaultTypography.labelSmall.copy(
        fontSize = 10.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.3.sp
    )
)

// =========================================================
// SHAPES
// =========================================================

private val ScriptFXShapes = Shapes(

    extraSmall = RoundedCornerShape(6.dp),

    small = RoundedCornerShape(9.dp),

    medium = RoundedCornerShape(12.dp),

    large = RoundedCornerShape(16.dp),

    extraLarge = RoundedCornerShape(20.dp)
)

// =========================================================
// THEME ENTRY POINT
// =========================================================

@Composable
fun ScriptFXStudioTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ScriptFXDarkScheme,
        typography = ScriptFXTypography,
        shapes = ScriptFXShapes,
        content = content
    )
}