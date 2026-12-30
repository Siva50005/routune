package com.routune.app.presentation.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.routune.app.domain.usecase.RouteShade

/** The colours Material has no role for. Screens read these and never write a literal colour. */
@Immutable
data class RoutunePalette(
    val isDark: Boolean,
    val backdropTop: Color,
    val backdropBottom: Color,
    val glowViolet: Color,
    val glowBlue: Color,
    val glowWarm: Color,
    /** Start and end of the main action's gradient. White text on either passes 4.5:1. */
    val actionStart: Color,
    val actionEnd: Color,
    val card: Color,
    val cardRaised: Color,
    val hairline: Color,
    val warm: Color,
    val success: Color,
    val routeStart: Color,
    val routeEnd: Color,
    val mapGround: Color,
    val mapGrid: Color,
    val markerBorder: Color,
    /** Slow to fast. */
    val speeds: List<Color>,
    /** For songs and artists. Far enough apart to tell neighbours on a route from each other. */
    val groups: List<Color>,
    val silent: Color,
    val other: Color,
    /** Text on any of the route's colours. */
    val onRoute: Color,
) {
    fun color(shade: RouteShade): Color = when (shade) {
        is RouteShade.Speed -> speeds[shade.step]
        is RouteShade.Group -> groups[shade.colour]
        RouteShade.Other -> other
        RouteShade.Silent -> silent
    }
}

val DarkPalette = RoutunePalette(
    isDark = true,
    backdropTop = Color(0xFF111427),
    backdropBottom = Color(0xFF090B14),
    glowViolet = Color(0x59574BC2),
    glowBlue = Color(0x40306BD8),
    glowWarm = Color(0x1FFFA46B),
    actionStart = Color(0xFF6B5AE8),
    actionEnd = Color(0xFF3369E8),
    card = Color(0xFF161A2B),
    cardRaised = Color(0xFF1F2439),
    hairline = Color(0x17FFFFFF),
    warm = Color(0xFFFFB58A),
    success = Color(0xFF6FD9A8),
    routeStart = Color(0xFF9C8CFF),
    routeEnd = Color(0xFF55A2FF),
    mapGround = Color(0xFF0D1020),
    mapGrid = Color(0xFF1A1F36),
    markerBorder = Color(0xFFF4F3FF),
    speeds = listOf(Color(0xFF6F78FF), Color(0xFFB067F0), Color(0xFFF2659B), Color(0xFFFF9A55), Color(0xFFFFE16B)),
    groups = listOf(
        Color(0xFF9C8CFF), Color(0xFFFFA25E), Color(0xFF35D0BA), Color(0xFFFF7EB6),
        Color(0xFFFFD84D), Color(0xFF4FA8FF), Color(0xFF8BD450), Color(0xFFFF7070),
    ),
    silent = Color(0xFF6C718C),
    other = Color(0xFFC9CCDD),
    onRoute = Color(0xFF14172A),
)

val LightPalette = RoutunePalette(
    isDark = false,
    backdropTop = Color(0xFFEDEBFA),
    backdropBottom = Color(0xFFF8F6F3),
    glowViolet = Color(0x4DB6A8FF),
    glowBlue = Color(0x40A3C8FF),
    glowWarm = Color(0x40FFD3B5),
    actionStart = Color(0xFF6B5AE8),
    actionEnd = Color(0xFF3369E8),
    card = Color(0xFFFFFFFF),
    cardRaised = Color(0xFFF1EFFA),
    hairline = Color(0x141B1B33),
    warm = Color(0xFFA9501A),
    success = Color(0xFF1B7A4E),
    routeStart = Color(0xFF6B5AE8),
    routeEnd = Color(0xFF2F72E8),
    mapGround = Color(0xFFE9E8F2),
    mapGrid = Color(0xFFDAD9E8),
    markerBorder = Color(0xFFFFFFFF),
    speeds = listOf(Color(0xFF4A55E0), Color(0xFF8E3FD1), Color(0xFFCF2F74), Color(0xFFD65A12), Color(0xFFA87900)),
    groups = listOf(
        Color(0xFF6B5AE8), Color(0xFFC9570A), Color(0xFF00857A), Color(0xFFC92F7B),
        Color(0xFF8F7000), Color(0xFF1F6FE0), Color(0xFF4A861B), Color(0xFFCB3838),
    ),
    silent = Color(0xFF8A8DA3),
    other = Color(0xFF55586E),
    onRoute = Color(0xFFFFFFFF),
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

internal val DarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFB3A8FF),
    onPrimary = Color(0xFF1C1550),
    primaryContainer = Color(0xFF352C77),
    onPrimaryContainer = Color(0xFFE5E0FF),
    secondary = Color(0xFF8FBEFF),
    onSecondary = Color(0xFF06264F),
    secondaryContainer = Color(0xFF1F2B4D),
    onSecondaryContainer = Color(0xFFD6E5FF),
    tertiary = DarkPalette.warm,
    background = DarkPalette.backdropBottom,
    onBackground = Color(0xFFF3F2FA),
    surface = DarkPalette.card,
    onSurface = Color(0xFFF3F2FA),
    surfaceVariant = DarkPalette.cardRaised,
    onSurfaceVariant = Color(0xFFACAFC6),
    surfaceContainerLow = Color(0xFF12162A),
    surfaceContainer = DarkPalette.card,
    surfaceContainerHigh = DarkPalette.cardRaised,
    outline = Color(0xFF6E7290),
    outlineVariant = Color(0xFF2C3150),
    error = Color(0xFFFF9B9B),
    onError = Color(0xFF4A0A0E),
    errorContainer = Color(0xFF47202B),
    onErrorContainer = Color(0xFFFFDADB),
)

internal val LightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF5545CF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE4DFFF),
    onPrimaryContainer = Color(0xFF1E1462),
    secondary = Color(0xFF285FC4),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDDE7FC),
    onSecondaryContainer = Color(0xFF0B2A5E),
    tertiary = LightPalette.warm,
    background = LightPalette.backdropBottom,
    onBackground = Color(0xFF191A2B),
    surface = LightPalette.card,
    onSurface = Color(0xFF191A2B),
    surfaceVariant = LightPalette.cardRaised,
    onSurfaceVariant = Color(0xFF585B72),
    surfaceContainerLow = Color(0xFFFBFAFE),
    surfaceContainer = LightPalette.card,
    surfaceContainerHigh = LightPalette.cardRaised,
    outline = Color(0xFF7B7E95),
    outlineVariant = Color(0xFFDDDDEA),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBE0E0),
    onErrorContainer = Color(0xFF5F1412),
)
