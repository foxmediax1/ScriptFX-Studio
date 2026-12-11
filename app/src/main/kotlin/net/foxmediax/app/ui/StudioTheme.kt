package net.foxmediax.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

/**
 * Единая палитра ScriptFX Studio.
 *
 * Все основные редакторы используют эти цвета,
 * поэтому изменение темы позволяет постепенно
 * обновлять дизайн приложения без переписывания логики.
 */
object StudioColors {

    // =====================================================
    // BACKGROUNDS
    // =====================================================

    val Background = Color(0xFF0B1118)

    val Surface = Color(0xFF111923)

    val SurfaceAlt = Color(0xFF172330)

    val Panel = Color(0xFF101A25)

    val PanelRaised = Color(0xFF1B2938)

    // =====================================================
    // BORDERS
    // =====================================================

    val Border = Color(0xFF2A3A4A)

    val BorderSoft = Color(0xFF202D3A)

    // =====================================================
    // ACCENT
    // =====================================================

    val Accent = Color(0xFF55B5D6)

    val AccentHover = Color(0xFF7ACBE5)

    val AccentSoft = Color(0xFF173746)

    // =====================================================
    // TEXT
    // =====================================================

    val Text = Color(0xFFE8EEF5)

    val TextMuted = Color(0xFF91A2B5)

    val TextDisabled = Color(0xFF5C6B7B)

    // =====================================================
    // STATUS COLORS
    // =====================================================

    val Success = Color(0xFF4BC78E)

    val Warning = Color(0xFFE6B45D)

    val Error = Color(0xFFED747D)

    // =====================================================
    // NODE COLORS
    // =====================================================

    val NodeGreen = Color(0xFF1D473A)

    val NodeRed = Color(0xFF4A2A35)

    val NodeBlue = Color(0xFF1D3D52)

    val NodeYellow = Color(0xFF4A3A1D)

    // =====================================================
    // ADDITIONAL UI COLORS
    // =====================================================

    val Selection = Color(0xFF1C5268)

    val Canvas = Color(0xFF0D151E)

    val Overlay = Color(0xB3000000)

    val White = Color(0xFFFFFFFF)
}

// =========================================================
// MATERIAL COLOR SCHEME
// =========================================================

private val ScriptFXDarkScheme = darkColorScheme(

    primary = StudioColors.Accent,
    onPrimary = Color(0xFF06151C),

    primaryContainer = StudioColors.AccentSoft,
    onPrimaryContainer = Color(0xFFD8F3FC),

    secondary = Color(0xFF91AFC1),
    onSecondary = Color(0xFF101B24),

    secondaryContainer = Color(0xFF263B49),
    onSecondaryContainer = Color(0xFFD7E7F0),

    tertiary = Color(0xFF78CDA7),
    onTertiary = Color(0xFF082016),

    tertiaryContainer = Color(0xFF1D4938),
    onTertiaryContainer = Color(0xFFCEEFDC),

    background = StudioColors.Background,
    onBackground = StudioColors.Text,

    surface = StudioColors.Surface,
    onSurface = StudioColors.Text,

    surfaceVariant = StudioColors.SurfaceAlt,
    onSurfaceVariant = StudioColors.TextMuted,

    outline = StudioColors.Border,
    outlineVariant = StudioColors.BorderSoft,

    error = StudioColors.Error,
    onError = Color(0xFFFFFFFF),

    errorContainer = Color(0xFF4A242B),
    onErrorContainer = Color(0xFFFFDADF)
)

// =========================================================
// TYPOGRAPHY
// =========================================================

private val ScriptFXTypography = Typography().copy(

    displayLarge = Typography().displayLarge.copy(
        fontSize = 42.sp,
        lineHeight = 50.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-1.0).sp
    ),

    displayMedium = Typography().displayMedium.copy(
        fontSize = 34.sp,
        lineHeight = 42.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp
    ),

    headlineLarge = Typography().headlineLarge.copy(
        fontSize = 30.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp
    ),

    headlineMedium = Typography().headlineMedium.copy(
        fontSize = 25.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp
    ),

    headlineSmall = Typography().headlineSmall.copy(
        fontSize = 21.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold
    ),

    titleLarge = Typography().titleLarge.copy(
        fontSize = 19.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold
    ),

    titleMedium = Typography().titleMedium.copy(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold
    ),

    titleSmall = Typography().titleSmall.copy(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),

    bodyLarge = Typography().bodyLarge.copy(
        fontSize = 15.sp,
        lineHeight = 23.sp
    ),

    bodyMedium = Typography().bodyMedium.copy(
        fontSize = 13.sp,
        lineHeight = 20.sp
    ),

    bodySmall = Typography().bodySmall.copy(
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),

    labelLarge = Typography().labelLarge.copy(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold
    ),

    labelMedium = Typography().labelMedium.copy(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    ),

    labelSmall = Typography().labelSmall.copy(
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