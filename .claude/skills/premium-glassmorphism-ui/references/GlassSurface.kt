package com.routune.reference.glass

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur

@Immutable
data class GlassTokens(
    val tint: Color,
    /** Used where nothing is blurred. Opaque enough for text to pass contrast on its own. */
    val solidFallback: Color,
    val borderTop: Color,
    val borderBottom: Color,
    val blurRadius: Dp = 24.dp,
)

val DarkGlass = GlassTokens(
    tint = Color(0x8C14121F),
    solidFallback = Color(0xF21B1828),
    borderTop = Color(0x4DFFFFFF),
    borderBottom = Color(0x0FFFFFFF),
)
val LightGlass = GlassTokens(
    tint = Color(0xA6FFFFFF),
    solidFallback = Color(0xF5F7F5FF),
    borderTop = Color(0xCCFFFFFF),
    borderBottom = Color(0x1A1B1828),
)
val LocalGlassTokens = staticCompositionLocalOf { DarkGlass }

/**
 * The one glass container in the app. The background it blurs carries Modifier.hazeSource(state).
 * Pass a null [state] over a live map (its SurfaceView can't be captured) or when the user has
 * turned transparency down: the surface is then a solid panel with the same shape and border.
 */
@Composable
fun GlassSurface(
    state: HazeState?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    tokens: GlassTokens = LocalGlassTokens.current,
    content: @Composable BoxScope.() -> Unit,
) {
    // RenderEffect blur needs API 31. Below that the solid panel looks better than a slow blur.
    val blurs = state != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val style = remember(tokens) { HazeBlurStyle { blurRadius(tokens.blurRadius) } }
    val border = remember(tokens) { Brush.verticalGradient(listOf(tokens.borderTop, tokens.borderBottom)) }
    val surface = if (blurs) {
        Modifier.hazeBlur(input = HazeInput.Sources(state), style = style).background(tokens.tint)
    } else {
        Modifier.background(tokens.solidFallback)
    }
    Box(modifier.clip(shape).then(surface).border(1.dp, border, shape), content = content)
}
