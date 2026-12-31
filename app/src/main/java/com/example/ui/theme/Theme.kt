package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class SemanticColors(
    val active: Color,
    val activeSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val neutralSoft: Color,
    val bubbleOutgoing: Color,
    val bubbleOnOutgoing: Color
)

private val LightSemanticColors = SemanticColors(
    active = StatusActiveLight,
    activeSoft = StatusActiveSoftLight,
    warning = StatusWarningLight,
    warningSoft = StatusWarningSoftLight,
    neutralSoft = StatusNeutralSoftLight,
    bubbleOutgoing = BubbleOutgoingLight,
    bubbleOnOutgoing = Color.White
)

private val DarkSemanticColors = SemanticColors(
    active = StatusActiveDark,
    activeSoft = StatusActiveSoftDark,
    warning = StatusWarningDark,
    warningSoft = StatusWarningSoftDark,
    neutralSoft = StatusNeutralSoftDark,
    bubbleOutgoing = BubbleOutgoingDark,
    bubbleOnOutgoing = Color.White
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }

private val DarkColorScheme = darkColorScheme(
    primary = TealPrimaryDark,
    onPrimary = OnTealPrimaryDark,
    primaryContainer = TealContainerDark,
    onPrimaryContainer = OnTealContainerDark,
    secondary = StatusActiveDark,
    onSecondary = Color(0xFF002415),
    background = CanvasDark,
    onBackground = InkPrimaryDark,
    surface = SurfaceCardDark,
    onSurface = InkPrimaryDark,
    surfaceVariant = SurfaceSubtleDark,
    onSurfaceVariant = InkSecondaryDark,
    surfaceContainerLowest = Color(0xFF0E1218),
    surfaceContainerLow = SurfaceCardDark,
    surfaceContainer = SurfaceCardDark,
    surfaceContainerHigh = SurfaceSubtleDark,
    surfaceContainerHighest = Color(0xFF252E3A),
    outline = Color(0xFF394454),
    outlineVariant = HairlineDark,
    error = ErrorDark,
    onError = Color(0xFF3A0009),
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

private val LightColorScheme = lightColorScheme(
    primary = TealPrimaryLight,
    onPrimary = OnTealPrimaryLight,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = OnTealContainerLight,
    secondary = StatusActiveLight,
    onSecondary = Color.White,
    background = CanvasLight,
    onBackground = InkPrimaryLight,
    surface = SurfaceCardLight,
    onSurface = InkPrimaryLight,
    surfaceVariant = SurfaceSubtleLight,
    onSurfaceVariant = InkSecondaryLight,
    surfaceContainerLowest = SurfaceCardLight,
    surfaceContainerLow = SurfaceCardLight,
    surfaceContainer = SurfaceCardLight,
    surfaceContainerHigh = SurfaceSubtleLight,
    surfaceContainerHighest = Color(0xFFDFE5EC),
    outline = Color(0xFFB7C2CF),
    outlineVariant = HairlineLight,
    error = ErrorLight,
    onError = Color.White,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

val MaterialTheme.semanticColors: SemanticColors
    @Composable
    get() = LocalSemanticColors.current

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semantic = if (darkTheme) DarkSemanticColors else LightSemanticColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalSemanticColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}
