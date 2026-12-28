package com.routune.app.presentation.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.LocalReduceMotion
import com.routune.app.presentation.theme.Space
import kotlinx.coroutines.delay

/** The soft colour field every screen sits on. It gives the glass something to blur. */
@Composable
fun Backdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) {
    val palette = LocalPalette.current
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Box(
            modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(Brush.verticalGradient(listOf(palette.backdropTop, palette.backdropBottom)))
                    fun glow(color: Color, x: Float, y: Float, radius: Float) = drawRect(
                        Brush.radialGradient(
                            listOf(color, Color.Transparent),
                            center = Offset(size.width * x, size.height * y),
                            radius = size.width * radius,
                        ),
                    )
                    glow(palette.glowViolet, 0.05f, 0.02f, 0.95f)
                    glow(palette.glowBlue, 1.05f, 0.28f, 0.85f)
                    glow(palette.glowWarm, 0.1f, 0.85f, 0.8f)
                },
            content = content,
        )
    }
}

/** A solid card for content. Glass is kept for what floats above it. */
@Composable
fun ContentCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(Space.edge),
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.large
    val press = rememberPress()
    Column(
        modifier
            .then(if (onClick != null) press.scale() else Modifier)
            .clip(shape)
            .background(palette.card)
            .border(BorderStroke(1.dp, Brush.verticalGradient(listOf(palette.hairline, Color.Transparent))), shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(press.source, ripple(), role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(padding),
        content = content,
    )
}

class Press(val source: MutableInteractionSource, private val scale: () -> Float) {
    /** Read while drawing, so pressing never recomposes the content. */
    fun scale() = Modifier.graphicsLayer {
        scaleX = scale.invoke()
        scaleY = scale.invoke()
    }
}

@Composable
fun rememberPress(): Press {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (pressed && !LocalReduceMotion.current) 0.97f else 1f,
        MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "press",
    )
    return remember(source, scale) { Press(source) { scale.value } }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    ButtonShell(
        text, onClick, modifier, icon, enabled,
        background = Brush.horizontalGradient(listOf(palette.actionStart, palette.actionEnd)),
        content = Color.White,
    )
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val background = if (isDestructive) colors.errorContainer else colors.surfaceContainerHigh
    ButtonShell(
        text, onClick, modifier, icon, enabled,
        background = Brush.linearGradient(listOf(background, background)),
        content = if (isDestructive) colors.onErrorContainer else colors.onSurface,
    )
}

@Composable
private fun ButtonShell(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    icon: Int?,
    enabled: Boolean,
    background: Brush,
    content: Color,
) {
    val press = rememberPress()
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .then(press.scale())
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .background(background)
            .clickable(press.source, ripple(color = content), enabled, role = Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            }
            .heightIn(min = 54.dp)
            .padding(horizontal = Space.xl, vertical = Space.m),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp), tint = content)
            Spacer(Modifier.width(Space.s))
        }
        Text(text, color = content, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/** A round icon button with a 48 dp touch area. */
@Composable
fun RoundIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    iconSize: Dp = 24.dp,
    background: Color = Color.Transparent,
    tint: Color = LocalContentColor.current,
) {
    val press = rememberPress()
    Box(
        modifier
            .size(size)
            .then(press.scale())
            .clip(CircleShape)
            .background(background)
            .clickable(press.source, ripple(), role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription, Modifier.size(iconSize), tint = tint)
    }
}

/** A coloured disc with an icon, used to head rows and steps. */
@Composable
fun IconDisc(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    Box(
        modifier.size(size).clip(CircleShape).background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(size * 0.52f), tint = tint)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.fillMaxWidth().semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
    )
}

/** Fades and lifts an item in once. Only the first few items wait their turn, so long lists never lag behind. */
@Composable
fun Modifier.entrance(index: Int = 0): Modifier {
    if (LocalReduceMotion.current) return this
    var done by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (done) 1f else 0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) {
        if (done) return@LaunchedEffect
        delay(index.coerceAtMost(6) * 40L)
        progress.animateTo(1f, spec)
        done = true
    }
    return graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1f - progress.value) * 28.dp.toPx()
    }
}
