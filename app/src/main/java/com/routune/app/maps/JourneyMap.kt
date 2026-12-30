package com.routune.app.maps

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.routune.app.R
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.usecase.RouteRun
import com.routune.app.presentation.components.LocalArtworkFile
import com.routune.app.presentation.components.placeholderColors
import com.routune.app.presentation.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val LocalMapKind = staticCompositionLocalOf { MapKind.PLAIN }

/**
 * The map on every screen, with the same route, markers and camera moves whichever map is underneath.
 *
 * [lines], [head] and [songProgress] are functions so an animation can change them without recomposing the screen.
 */
@Composable
fun JourneyMap(
    lines: () -> List<RouteRun>,
    focus: MapFocus,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    head: () -> GeoPoint? = { null },
    start: GeoPoint? = null,
    end: GeoPoint? = null,
    songs: List<MapSong> = emptyList(),
    isSongVisible: (MapSong) -> Boolean = { true },
    selectedPlayId: String? = null,
    onSongClick: (String) -> Unit = {},
) {
    val currentLines by rememberUpdatedState(lines)
    val isColoured by remember { derivedStateOf { currentLines().any { it.shade != null } } }
    // Seen whole, a route can be shorter than its covers are wide, and they would hide the colours.
    val isCompact = isColoured && focus is MapFocus.Fit
    if (LocalMapKind.current == MapKind.GOOGLE) {
        GoogleJourneyMap(
            lines, focus, modifier, contentPadding, head, start, end, songs, isSongVisible, isCompact, selectedPlayId,
            onSongClick,
        )
    } else {
        DrawnJourneyMap(
            lines, focus, modifier, contentPadding, head, start, end, songs, isSongVisible, isCompact, selectedPlayId,
            onSongClick,
        )
    }
}

/** Covers decoded in advance, because a map marker is a snapshot and can't wait for an image to load. */
@Composable
internal fun rememberCovers(songs: List<MapSong>): Map<String, ImageBitmap> {
    val find = LocalArtworkFile.current
    val names = songs.mapNotNull { it.track.artworkFile }.toSet()
    val covers by produceState(emptyMap<String, ImageBitmap>(), names, find) {
        value = withContext(Dispatchers.IO) {
            names.mapNotNull { name ->
                val options = BitmapFactory.Options().apply { inSampleSize = 2 }
                find(name)?.let { BitmapFactory.decodeFile(it.path, options) }?.let { name to it.asImageBitmap() }
            }.toMap()
        }
    }
    return covers
}

@Composable
internal fun SongMarker(
    song: MapSong,
    cover: ImageBitmap?,
    isSelected: Boolean,
    isCompact: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    if (isCompact && !isSelected) {
        // The padding keeps the small dot easy to tap.
        Text(
            song.index.toString(),
            modifier
                .padding(10.dp)
                .background(palette.actionStart, CircleShape)
                .border(1.5.dp, palette.markerBorder, CircleShape)
                .padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
        )
        return
    }
    val size = if (isSelected) 60.dp else 46.dp
    val shape = RoundedCornerShape(if (isSelected) 16.dp else 13.dp)
    Box(modifier.padding(7.dp)) {
        val colors = placeholderColors(song.track.id)
        Box(
            Modifier
                .shadow(if (isSelected) 14.dp else 6.dp, shape)
                .size(size)
                .background(if (isSelected) MaterialTheme.colorScheme.primary else palette.markerBorder, shape)
                .padding(3.dp)
                .clip(RoundedCornerShape(if (isSelected) 13.dp else 10.dp))
                .background(Brush.linearGradient(listOf(colors.first, colors.second))),
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) {
                Image(cover, contentDescription = null, Modifier.fillMaxSize())
            } else {
                Icon(painterResource(R.drawable.ic_music_note), null, Modifier.size(size * 0.42f), tint = Color.White)
            }
        }
        Text(
            song.index.toString(),
            Modifier
                .align(Alignment.BottomEnd)
                .padding(start = size - 14.dp, top = size - 14.dp)
                .background(palette.actionStart, CircleShape)
                .border(1.5.dp, palette.markerBorder, CircleShape)
                .padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

/** Where the journey began or finished. */
@Composable
internal fun EndMarker(isStart: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val color = if (isStart) palette.routeStart else palette.routeEnd
    Box(
        modifier.size(24.dp).background(palette.markerBorder, CircleShape).padding(3.dp).background(color, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (isStart) {
            Box(Modifier.size(7.dp).background(Color.White, CircleShape))
        } else {
            Icon(painterResource(R.drawable.ic_flag), null, Modifier.size(12.dp), tint = Color.White)
        }
    }
}

/** The licences of the map and its data ask for this to be visible on the map. */
@Composable
internal fun MapCredit(modifier: Modifier = Modifier) {
    val links = LocalUriHandler.current
    Text(
        stringResource(R.string.map_credit),
        modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(LocalPalette.current.mapGround.copy(alpha = 0.75f))
            .clickable { links.openUri(COPYRIGHT_PAGE) }
            .padding(horizontal = 6.dp, vertical = 2.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 12.sp),
    )
}

private const val COPYRIGHT_PAGE = "https://www.openstreetmap.org/copyright"

/** The moving head of the route. */
@Composable
internal fun HeadMarker(modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Box(modifier.size(44.dp).background(palette.routeEnd.copy(alpha = 0.25f), CircleShape), Alignment.Center) {
        Box(Modifier.size(20.dp).background(Color.White, CircleShape).padding(4.dp).background(palette.routeEnd, CircleShape))
    }
}
