package com.routune.app.presentation.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
    /** Used where nothing is blurred. Opaque enough for text to be readable on its own. */
    val solidFallback: Color,
    val borderTop: Color,
    val borderBottom: Color,
    val shadow: Color,
    val blurRadius: Dp = 26.dp,
)

val DarkGlass = GlassTokens(
    tint = Color(0x9E141829),
    solidFallback = Color(0xEB171B2D),
    borderTop = Color(0x3DFFFFFF),
    borderBottom = Color(0x0DFFFFFF),
    shadow = Color(0x99000000),
)
val LightGlass = GlassTokens(
    tint = Color(0xADFFFFFF),
    solidFallback = Color(0xF2FBFAFF),
    borderTop = Color(0xE6FFFFFF),
    borderBottom = Color(0x1F1B1B33),
    shadow = Color(0x33232346),
)
val LocalGlassTokens = staticCompositionLocalOf { DarkGlass }

/**
 * The one glass container in the app, for things that float. What it blurs carries Modifier.hazeSource(state).
 * Pass a null [state] over a map, whose surface can't be captured: the panel is then nearly solid, with the same
 * shape, edge and shadow.
 */
@Composable
fun GlassSurface(
    state: HazeState?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    tokens: GlassTokens = LocalGlassTokens.current,
    content: @Composable BoxScope.() -> Unit,
) {
    val blurs = state != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val style = remember(tokens) { HazeBlurStyle { blurRadius(tokens.blurRadius) } }
    val edge = remember(tokens) { Brush.verticalGradient(listOf(tokens.borderTop, tokens.borderBottom)) }
    val surface = if (blurs) {
        Modifier.hazeBlur(input = HazeInput.Sources(state), style = style).background(tokens.tint)
    } else {
        Modifier.background(tokens.solidFallback)
    }
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(
            modifier
                .shadow(18.dp, shape, ambientColor = tokens.shadow, spotColor = tokens.shadow)
                .clip(shape)
                .then(surface)
                .border(1.dp, edge, shape),
            content = content,
        )
    }
}
