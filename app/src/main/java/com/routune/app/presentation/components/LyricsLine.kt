package com.routune.app.presentation.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.routune.app.R
import com.routune.app.music.LyricLine
import com.routune.app.music.LyricsCredit
import com.routune.app.music.NowLyrics
import com.routune.app.presentation.theme.LocalReduceMotion
import kotlin.math.floor
import kotlinx.coroutines.delay

/**
 * The line being sung. A new line glides up as the old one leaves, and colour flows across it with the voice. A line
 * wider than the screen moves along, so that the word being sung stays in view.
 *
 * It keeps one height, so the buttons around it never move while someone is travelling. With [isCalm], or when the
 * phone asks for less motion, lines only fade over and nothing is redrawn in between, which also saves battery.
 */
@Composable
fun LyricsLine(now: NowLyrics, elapsed: () -> Long, modifier: Modifier = Modifier, isCalm: Boolean = false) {
    val still = isCalm || LocalReduceMotion.current
    val clock by rememberUpdatedState(elapsed)
    val position = remember { mutableLongStateOf(now.positionAt(elapsed())) }
    LaunchedEffect(now, still) {
        position.longValue = now.positionAt(clock())
        while (now.isPlaying) {
            if (still) delay(CALM_STEP_MS) else withInfiniteAnimationFrameMillis { }
            position.longValue = now.positionAt(clock())
        }
    }
    val lines = now.lyrics.lines
    // Null while only instruments play. Read here so that the screen changes with the line and not with every frame.
    val index by remember(now.lyrics) { derivedStateOf { now.lyrics.indexAt(position.longValue) } }
    val isWaiting by remember(now.lyrics) { derivedStateOf { now.lyrics.isWaiting(position.longValue) } }
    val isOutside by remember(now.lyrics) { derivedStateOf { now.lyrics.isOutside(position.longValue) } }
    val height = with(LocalDensity.current) { MaterialTheme.typography.titleSmall.lineHeight.toDp() } + 6.dp

    AnimatedContent(
        targetState = index,
        modifier = modifier.fillMaxWidth().height(if (still) height * 2 else height).clipToBounds(),
        contentAlignment = Alignment.CenterStart,
        transitionSpec = {
            if (still) {
                fadeIn(tween(200)) togetherWith fadeOut(tween(120))
            } else {
                (slideInVertically(tween(GLIDE_MS, easing = Glide)) { it } + fadeIn(tween(GLIDE_MS))) togetherWith
                    (slideOutVertically(tween(GLIDE_MS, easing = Glide)) { -it } + fadeOut(tween(GLIDE_MS * 2 / 3)))
            }
        },
        label = "lyrics",
    ) { shown ->
        val line = shown?.let(lines::getOrNull)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
            when {
                line == null && isOutside && now.lyrics.credit != null -> Credit(now.lyrics.credit)
                line == null -> if (isWaiting) Waiting(isMoving = now.isPlaying && !still)
                still -> Text(
                    line.text,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                else -> SungLine(line, position)
            }
        }
    }
}

@Composable
private fun SungLine(line: LyricLine, position: LongState) {
    val measurer = rememberTextMeasurer()
    // The song decides which way its words run, not the language of the phone.
    val style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content)
    val sung = MaterialTheme.colorScheme.primary
    val unsung = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val text = remember(line.text, style, measurer) { measurer.measure(line.text, style, maxLines = 1, softWrap = false) }
    BoxWithConstraints(
        Modifier.fillMaxSize().semantics { contentDescription = line.text },
    ) {
        val isWider = text.size.width > constraints.maxWidth
        val soft = with(LocalDensity.current) { SOFT_EDGE.toPx() }
        Canvas(Modifier.fillMaxSize().then(if (isWider) Modifier.fadedSides() else Modifier)) {
            val width = text.size.width.toFloat()
            val isRtl = text.getParagraphDirection(0) == ResolvedTextDirection.Rtl
            val along = text.xOf(line.sungLetters(position.longValue), line.text.length)
            // The soft edge starts outside the line and ends outside it, so nothing is half sung at either end.
            val share = (along / width.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val edge = along + (share * 2 - 1) * soft
            val room = size.width - width
            val left = when {
                room >= 0 -> if (isRtl) room else 0f
                isRtl -> (size.width * (1 - KEEP_AT) - along).coerceIn(room, 0f)
                else -> (size.width * KEEP_AT - along).coerceIn(room, 0f)
            }
            drawText(
                text,
                brush = Brush.horizontalGradient(
                    if (isRtl) listOf(unsung, sung) else listOf(sung, unsung), startX = edge - soft, endX = edge + soft,
                ),
                topLeft = Offset(left, (size.height - text.size.height) / 2),
            )
        }
    }
}

/** Where the voice is, from the left of the text, whichever way the text runs. */
private fun TextLayoutResult.xOf(letters: Float, length: Int): Float {
    val from = floor(letters).toInt().coerceIn(0, length)
    val to = (from + 1).coerceAtMost(length)
    val a = getHorizontalPosition(from, usePrimaryDirection = true)
    val b = getHorizontalPosition(to, usePrimaryDirection = true)
    return a + (b - a) * (letters - from)
}

private fun Modifier.fadedSides() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val fade = 16.dp.toPx() / size.width
    drawRect(
        Brush.horizontalGradient(0f to Color.Transparent, fade to Color.Black, 1f - fade to Color.Black, 1f to Color.Transparent),
        blendMode = BlendMode.DstIn,
    )
}

/** Shown before the first line and after the last one. The service's terms ask for both links next to the lyrics. */
@Composable
private fun Credit(credit: LyricsCredit) {
    val underlined = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))
    val service = stringResource(R.string.lyrics_from_unison)
    val by = credit.person?.let { stringResource(R.string.lyrics_sent_by) }
    Text(
        buildAnnotatedString {
            withLink(LinkAnnotation.Url(credit.songUrl, underlined)) { append(service) }
            if (by != null) {
                append(" · $by ")
                val name = credit.person
                if (credit.personUrl == null) append(name) else withLink(LinkAnnotation.Url(credit.personUrl, underlined)) { append(name) }
            }
        },
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Three quiet dots until the singing starts again. */
@Composable
private fun Waiting(isMoving: Boolean) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val breath = if (isMoving) {
        rememberInfiniteTransition(label = "waiting").animateFloat(
            0f, 1f, infiniteRepeatable(tween(1_400), RepeatMode.Reverse), label = "breath",
        )
    } else {
        null
    }
    Canvas(Modifier.size(width = 26.dp, height = 8.dp)) {
        repeat(3) { i ->
            val light = 0.25f + 0.45f * (((breath?.value ?: 0.5f) * 1.6f) - i * 0.3f).coerceIn(0f, 1f)
            drawCircle(color.copy(alpha = light), 2.5.dp.toPx(), Offset((4 + i * 9).dp.toPx(), size.height / 2))
        }
    }
}

private val Glide = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private const val GLIDE_MS = 480
private const val CALM_STEP_MS = 250L

/** How far across the screen the voice stays when a line is too wide. */
private const val KEEP_AT = 0.45f
private val SOFT_EDGE = 14.dp
