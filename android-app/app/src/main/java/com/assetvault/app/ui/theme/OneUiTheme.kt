package com.assetvault.app.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

// Clean Samsung One UI + Material 3 Expressive Palette
val OneUiBlue = Color(0xFF1259C3)
val OneUiBlueLight = Color(0xFF4D8DFF)
val OneUiBlueTint = Color(0xFFE8F0FE)
val OneUiBgLight = Color(0xFFF3F5F9)
val OneUiCardLight = Color(0xFFFFFFFF)
val OneUiBgDark = Color(0xFF000000)
val OneUiCardDark = Color(0xFF14161B)
val OneUiCardElevatedDark = Color(0xFF1C1F27)
val OneUiDividerLight = Color(0xFFE3E7F0)
val OneUiDividerDark = Color(0xFF262A34)

// Expressive Hero Gradients & Domain Accents
val HeroBlueStart = Color(0xFF0E4DA4)
val HeroBlueEnd = Color(0xFF2A73E8)
val HeroDarkStart = Color(0xFF102447)
val HeroDarkEnd = Color(0xFF1B3A6B)

val EvTeal = Color(0xFF0D9488)
val EvTealBg = Color(0xFFCCFBF1)
val FuelAmber = Color(0xFFD97706)
val FuelAmberBg = Color(0xFFFEF3C7)
val VaultIndigo = Color(0xFF4F46E5)
val VaultIndigoBg = Color(0xFFE0E7FF)

// Semantic Traffic-Light Urgency Colors
val UrgencyRed = Color(0xFFD92D20)
val UrgencyRedBg = Color(0xFFFEE4E2)
val UrgencyOrange = Color(0xFFDC6803)
val UrgencyOrangeBg = Color(0xFFFEF0C7)
val UrgencyGreen = Color(0xFF15803D)
val UrgencyGreenBg = Color(0xFFDCFCE7)

private val LightColors = lightColorScheme(
    primary = OneUiBlue,
    onPrimary = Color.White,
    primaryContainer = OneUiBlueTint,
    onPrimaryContainer = Color(0xFF0A3270),
    secondary = Color(0xFF475569),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7ECF5),
    onSecondaryContainer = Color(0xFF1E293B),
    background = OneUiBgLight,
    onBackground = Color(0xFF10131A),
    surface = OneUiCardLight,
    onSurface = Color(0xFF10131A),
    surfaceVariant = Color(0xFFEAEEF5),
    onSurfaceVariant = Color(0xFF566070),
    surfaceContainerLow = Color(0xFFF8FAFD),
    surfaceContainer = OneUiCardLight,
    surfaceContainerHigh = Color(0xFFEEF2F9),
    outline = OneUiDividerLight,
    error = UrgencyRed
)

private val DarkColors = darkColorScheme(
    primary = OneUiBlueLight,
    onPrimary = Color(0xFF001C40),
    primaryContainer = Color(0xFF162C52),
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF1E2430),
    onSecondaryContainer = Color(0xFFDDE4F0),
    background = OneUiBgDark,
    onBackground = Color(0xFFF5F7FB),
    surface = OneUiCardDark,
    onSurface = Color(0xFFF5F7FB),
    surfaceVariant = Color(0xFF20242E),
    onSurfaceVariant = Color(0xFF9EA6B6),
    surfaceContainerLow = Color(0xFF0F1116),
    surfaceContainer = OneUiCardDark,
    surfaceContainerHigh = OneUiCardElevatedDark,
    outline = OneUiDividerDark,
    error = Color(0xFFF97066)
)

val OneUiCardShape = RoundedCornerShape(26.dp)
val BentoCardShape = RoundedCornerShape(28.dp)
val ExpressiveChipShape = RoundedCornerShape(16.dp)
val OneUiPillShape = RoundedCornerShape(50)

@Composable
fun bentoBorder(): BorderStroke =
    BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))

/**
 * Material 3 Expressive tactile spring scale animation on touch.
 */
fun Modifier.bentoScale(pressed: Boolean): Modifier = composed {
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "bentoScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun AssetVaultTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
