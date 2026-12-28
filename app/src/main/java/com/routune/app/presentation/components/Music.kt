package com.routune.app.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.routune.app.R
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.Track
import java.io.File
import kotlin.math.absoluteValue

/** Finds a saved cover on disk. Supplied by the activity, so previews and tests need no storage. */
val LocalArtworkFile = staticCompositionLocalOf<(String) -> File?> { { null } }

/** Colours for songs without a cover. The same song always gets the same pair. */
private val PlaceholderPairs = listOf(
    0xFF7467E8 to 0xFF3C4FB8,
    0xFF4B8FE0 to 0xFF35509E,
    0xFFD98466 to 0xFF8B4A78,
    0xFF3FA38E to 0xFF2B5F86,
    0xFFB46AC4 to 0xFF5A4BB0,
    0xFFC9995A to 0xFF94505A,
)

fun placeholderColors(trackId: String): Pair<Color, Color> {
    val (from, to) = PlaceholderPairs[(trackId.hashCode() % PlaceholderPairs.size).absoluteValue]
    return Color(from) to Color(to)
}

/** The cover as the player supplied it: not cropped, tinted or blurred. */
@Composable
fun AlbumArt(track: Track?, modifier: Modifier = Modifier, size: Dp = 52.dp, corner: Dp = 8.dp) {
    val find = LocalArtworkFile.current
    val file = remember(track?.artworkFile, find) { track?.artworkFile?.let(find) }
    val colors = remember(track?.id) { placeholderColors(track?.id.orEmpty()) }
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(colors.first, colors.second))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_music_note),
            contentDescription = null,
            Modifier.size(size * 0.46f),
            tint = Color.White.copy(alpha = 0.85f),
        )
        if (file != null) {
            // Decorative: the title is always written beside it.
            AsyncImage(file, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}

@Composable
fun providerName(provider: ProviderId): String = stringResource(
    when (provider) {
        ProviderId.SPOTIFY -> R.string.provider_spotify
        ProviderId.YOUTUBE_MUSIC -> R.string.provider_youtube_music
        ProviderId.MANUAL -> R.string.provider_manual
    },
)

@Composable
fun providerColor(provider: ProviderId): Color = when (provider) {
    ProviderId.SPOTIFY -> Color(0xFF1ED760)
    ProviderId.YOUTUBE_MUSIC -> Color(0xFFFF4E45)
    ProviderId.MANUAL -> MaterialTheme.colorScheme.outline
}

/** A coloured dot and the player's name, so colour never carries the meaning alone. */
@Composable
fun ProviderLabel(provider: ProviderId, modifier: Modifier = Modifier) {
    Row(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(providerColor(provider), CircleShape))
        Text(
            providerName(provider),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
