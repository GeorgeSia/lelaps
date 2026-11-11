package eu.lelaps.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import eu.lelaps.core.common.RiskLevel

/** Brand: navy #0F1B2A and bronze #C08A4A (app icon, docs/brand). Text pairs meet WCAG AA (4.5:1). */
private val Navy = Color(0xFF0F1B2A)
private val Bronze = Color(0xFFC08A4A)
private val BronzeDark = Color(0xFF8A5A1F)
private val BronzeLight = Color(0xFFD6A564)

private val LightColors =
    lightColorScheme(
        primary = Navy,
        onPrimary = Color.White,
        primaryContainer = Color(0xFFDCE4EE),
        onPrimaryContainer = Navy,
        secondary = BronzeDark,
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFF6E6D2),
        onSecondaryContainer = Color(0xFF3A2408),
        tertiary = BronzeDark,
        onTertiary = Color.White,
        background = Color(0xFFFBFAF8),
        onBackground = Color(0xFF15191F),
        surface = Color(0xFFFBFAF8),
        onSurface = Color(0xFF15191F),
        surfaceVariant = Color(0xFFE4E1DC),
        onSurfaceVariant = Color(0xFF4A4F57),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF7F5F2),
        surfaceContainer = Color(0xFFF1EEEA),
        surfaceContainerHigh = Color(0xFFEBE8E3),
        surfaceContainerHighest = Color(0xFFE5E1DC),
        outline = Color(0xFF7A7F87),
        outlineVariant = Color(0xFFCBC7C1),
    )

private val DarkColors =
    darkColorScheme(
        primary = BronzeLight,
        onPrimary = Color(0xFF2B1A05),
        primaryContainer = Color(0xFF5A3D17),
        onPrimaryContainer = Color(0xFFF6E0C2),
        secondary = Bronze,
        onSecondary = Color(0xFF2B1A05),
        secondaryContainer = Color(0xFF233A53),
        onSecondaryContainer = Color(0xFFDCE4EE),
        tertiary = BronzeLight,
        onTertiary = Color(0xFF2B1A05),
        background = Navy,
        onBackground = Color(0xFFE6E9EE),
        surface = Navy,
        onSurface = Color(0xFFE6E9EE),
        surfaceVariant = Color(0xFF2A3D52),
        onSurfaceVariant = Color(0xFFB8C2CF),
        surfaceContainerLowest = Color(0xFF0A131E),
        surfaceContainerLow = Color(0xFF132234),
        surfaceContainer = Color(0xFF172A3F),
        surfaceContainerHigh = Color(0xFF1D3249),
        surfaceContainerHighest = Color(0xFF233A53),
        outline = Color(0xFF8592A3),
        outlineVariant = Color(0xFF2A3D52),
    )

/** Colors for 🟢 🟡 🔴. Text on container meets WCAG AA (4.5:1). */
@Immutable
data class RiskColors(
    val safe: Color,
    val onSafe: Color,
    val safeContainer: Color,
    val onSafeContainer: Color,
    val caution: Color,
    val onCaution: Color,
    val cautionContainer: Color,
    val onCautionContainer: Color,
    val danger: Color,
    val onDanger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
) {
    fun main(level: RiskLevel) =
        when (level) {
            RiskLevel.SAFE -> safe
            RiskLevel.CAUTION -> caution
            RiskLevel.DANGER -> danger
        }

    fun onMain(level: RiskLevel) =
        when (level) {
            RiskLevel.SAFE -> onSafe
            RiskLevel.CAUTION -> onCaution
            RiskLevel.DANGER -> onDanger
        }

    fun container(level: RiskLevel) =
        when (level) {
            RiskLevel.SAFE -> safeContainer
            RiskLevel.CAUTION -> cautionContainer
            RiskLevel.DANGER -> dangerContainer
        }

    fun onContainer(level: RiskLevel) =
        when (level) {
            RiskLevel.SAFE -> onSafeContainer
            RiskLevel.CAUTION -> onCautionContainer
            RiskLevel.DANGER -> onDangerContainer
        }
}

private val LightRisk =
    RiskColors(
        safe = Color(0xFF1E7D32),
        onSafe = Color.White,
        safeContainer = Color(0xFFDDF3E0),
        onSafeContainer = Color(0xFF0B3D14),
        caution = Color(0xFF8A5300),
        onCaution = Color.White,
        cautionContainer = Color(0xFFFFEFCC),
        onCautionContainer = Color(0xFF3D2600),
        danger = Color(0xFFB3261E),
        onDanger = Color.White,
        dangerContainer = Color(0xFFFDE2E0),
        onDangerContainer = Color(0xFF410E0B),
    )

private val DarkRisk =
    RiskColors(
        safe = Color(0xFF7FD68A),
        onSafe = Color(0xFF00390F),
        safeContainer = Color(0xFF14421D),
        onSafeContainer = Color(0xFFC8F0CD),
        caution = Color(0xFFFFC266),
        onCaution = Color(0xFF452B00),
        cautionContainer = Color(0xFF4A3200),
        onCautionContainer = Color(0xFFFFE3B3),
        danger = Color(0xFFFFB4AB),
        onDanger = Color(0xFF690005),
        dangerContainer = Color(0xFF6B1712),
        onDangerContainer = Color(0xFFFFDAD6),
    )

val LocalRiskColors = staticCompositionLocalOf { LightRisk }

/** Larger base text: many users are older people. Scales with system font size. */
private val LelapsTypography =
    Typography().run {
        copy(
            bodyLarge = bodyLarge.copy(fontSize = 18.sp, lineHeight = 26.sp),
            bodyMedium = bodyMedium.copy(fontSize = 16.sp, lineHeight = 23.sp),
            titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleMedium = titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
            labelLarge = labelLarge.copy(fontSize = 16.sp),
        )
    }

@Composable
fun LelapsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalRiskColors provides if (darkTheme) DarkRisk else LightRisk) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = LelapsTypography,
            content = content,
        )
    }
}

object LelapsTheme {
    val risk: RiskColors
        @Composable get() = LocalRiskColors.current
}
