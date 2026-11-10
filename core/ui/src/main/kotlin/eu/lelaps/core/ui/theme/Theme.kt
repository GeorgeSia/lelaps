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

private val Brand = Color(0xFF1B4D3E)
private val BrandLight = Color(0xFF8FD1B8)

private val LightColors =
    lightColorScheme(
        primary = Brand,
        onPrimary = Color.White,
        primaryContainer = Color(0xFFCDEBDF),
        onPrimaryContainer = Color(0xFF00201A),
        secondary = Color(0xFF4A635A),
        background = Color(0xFFFBFDFA),
        surface = Color(0xFFFBFDFA),
    )

private val DarkColors =
    darkColorScheme(
        primary = BrandLight,
        onPrimary = Color(0xFF00382B),
        primaryContainer = Color(0xFF0F5140),
        onPrimaryContainer = Color(0xFFCDEBDF),
        secondary = Color(0xFFB1CCC1),
        background = Color(0xFF101413),
        surface = Color(0xFF101413),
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
