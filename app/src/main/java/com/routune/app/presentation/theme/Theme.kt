package com.routune.app.presentation.theme

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.routune.app.R
import com.routune.app.domain.model.ThemeMode

/** The spacing scale. Screen edges use [edge]. */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val edge = 20.dp
    val xl = 24.dp
    val xxl = 32.dp
    val huge = 48.dp

    /** Room that scrolling content leaves for the floating navigation bar. */
    val navigationBar = 104.dp

    /** Wider than this and lines get hard to read, so content stays centred. */
    val maxContentWidth = 620.dp
}

@OptIn(ExperimentalTextApi::class)
private fun inter(weight: Int, opticalSize: Float) = Font(
    resId = R.font.inter,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight),
        // Inter draws tighter, finer letters for headings along this axis.
        FontVariation.Setting("opsz", opticalSize),
    ),
)

private val InterText = FontFamily(inter(400, 14f), inter(500, 14f), inter(600, 14f))
private val InterDisplay = FontFamily(inter(600, 32f), inter(700, 32f))

private val RoutuneType = Typography(
    displayLarge = display(48, 52),
    displayMedium = display(40, 44),
    displaySmall = display(34, 40),
    headlineLarge = display(32, 38),
    headlineMedium = display(26, 32),
    headlineSmall = display(22, 28),
    titleLarge = display(20, 26),
    titleMedium = text(16, 22, FontWeight.SemiBold),
    titleSmall = text(14, 20, FontWeight.SemiBold),
    bodyLarge = text(16, 24),
    bodyMedium = text(14, 20),
    bodySmall = text(13, 18),
    labelLarge = text(15, 20, FontWeight.SemiBold),
    labelMedium = text(12, 16, FontWeight.Medium),
    labelSmall = text(11, 14, FontWeight.Medium),
)

private fun display(size: Int, line: Int) = TextStyle(
    fontFamily = InterDisplay,
    fontWeight = FontWeight.Bold,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = (-0.02).em,
)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = InterText,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
)

/** Digits of equal width, so a running clock doesn't jump about. */
fun TextStyle.tabular() = copy(fontFeatureSettings = "tnum")

private val RoutuneShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

/** True when the user has turned system animations off. Every animation then shows its end state. */
val LocalReduceMotion = staticCompositionLocalOf { false }

@Composable
fun RoutuneTheme(mode: ThemeMode = ThemeMode.DARK, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val resolver = LocalContext.current.contentResolver
    val reduceMotion = remember {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    CompositionLocalProvider(
        LocalPalette provides if (dark) DarkPalette else LightPalette,
        LocalGlassTokens provides if (dark) DarkGlass else LightGlass,
        LocalReduceMotion provides reduceMotion,
    ) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = RoutuneType,
            shapes = RoutuneShapes,
            content = content,
        )
    }
}
