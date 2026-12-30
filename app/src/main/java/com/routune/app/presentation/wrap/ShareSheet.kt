package com.routune.app.presentation.wrap

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.routune.app.R
import com.routune.app.presentation.components.PrimaryButton
import com.routune.app.presentation.components.RoutuneSheet
import com.routune.app.presentation.components.SecondaryButton
import com.routune.app.presentation.components.Segments
import com.routune.app.presentation.components.SheetHeading
import com.routune.app.presentation.components.SwitchRow
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.Space
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

@Composable
internal fun ShareSheet(state: ShareUiState, actions: RecapActions) {
    RoutuneSheet(actions.closeShare) {
        SheetHeading(stringResource(R.string.share_journey))
        Segments(
            listOf(false, true), state.showsVideo,
            label = { stringResource(if (it) R.string.share_video else R.string.share_picture) },
            actions.showVideo,
        )
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .height(320.dp)
                .aspectRatio(9f / 16f)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (state.showsVideo) VideoPreview(state.video) else PicturePreview(state)
        }
        SwitchRow(
            title = stringResource(R.string.share_hide_ends),
            text = stringResource(R.string.share_hide_ends_text),
            isOn = state.hideEnds,
            onChange = actions.setHideEnds,
        )
        if (!state.hideEnds) {
            Text(
                stringResource(R.string.share_warning),
                style = MaterialTheme.typography.bodySmall,
                color = LocalPalette.current.warm,
            )
        }
        if (state.showsVideo) VideoActions(state.video, actions) else ShareButton(state.image != null && !state.isWorking, actions)
    }
}

@Composable
private fun ShareButton(enabled: Boolean, actions: RecapActions, modifier: Modifier = Modifier.fillMaxWidth()) =
    PrimaryButton(stringResource(R.string.action_share), actions.share, modifier, R.drawable.ic_share, enabled)

@Composable
private fun PicturePreview(state: ShareUiState) {
    val image = state.image
    if (image != null) {
        Image(
            remember(image) { image.bitmap.asImageBitmap() },
            contentDescription = stringResource(R.string.share_preview),
            Modifier.fillMaxHeight().graphicsLayer { alpha = if (state.isWorking) 0.5f else 1f },
        )
    } else if (state.failed) {
        Text(stringResource(R.string.share_failed), Modifier.padding(Space.l), textAlign = TextAlign.Center)
    } else {
        CircularProgressIndicator()
    }
}

@Composable
private fun VideoPreview(video: VideoState) {
    when (video) {
        is VideoState.Ready -> key(video.file.lastModified()) { SilentPlayer(video.file) }
        is VideoState.Making -> {
            // Android would otherwise turn the screen off, and slow everything down, half-way.
            val view = LocalView.current
            DisposableEffect(view) {
                view.keepScreenOn = true
                onDispose { view.keepScreenOn = false }
            }
            Column(
                Modifier.padding(Space.l),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                CircularProgressIndicator({ video.progress })
                Text(
                    stringResource(R.string.video_making, (video.progress * 100).roundToInt()),
                    style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.video_making_text),
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                )
            }
        }

        VideoState.None, VideoState.Failed -> Column(
            Modifier.padding(Space.l),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Icon(painterResource(R.drawable.ic_movie), null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
            Text(
                stringResource(if (video == VideoState.Failed) R.string.video_failed else R.string.video_intro),
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun VideoActions(video: VideoState, actions: RecapActions) {
    Text(
        stringResource(R.string.video_silent),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (video !is VideoState.Ready) {
        PrimaryButton(
            stringResource(R.string.video_make), actions.makeVideo, Modifier.fillMaxWidth(), R.drawable.ic_movie,
            enabled = video !is VideoState.Making,
        )
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        SecondaryButton(
            stringResource(R.string.video_save), actions.saveVideo, Modifier.weight(1f), R.drawable.ic_download,
            enabled = video.saved != SaveState.SAVED,
        )
        ShareButton(enabled = true, actions, Modifier.weight(1f))
    }
    if (video.saved != SaveState.NOT_YET) {
        Text(
            stringResource(if (video.saved == SaveState.SAVED) R.string.video_saved else R.string.video_save_failed),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Plays the finished video over and over. It has no sound, so it never interrupts the user's music. */
@Composable
private fun SilentPlayer(file: File) {
    val player = remember { MediaPlayer() }
    val description = stringResource(R.string.video_preview)
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        { context ->
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) = try {
                        player.setDataSource(file.path)
                        player.setSurface(Surface(texture))
                        player.isLooping = true
                        player.setOnPreparedListener { it.start() }
                        player.prepareAsync()
                    } catch (e: IOException) {
                        // Only the preview is missing. The file can still be shared or saved.
                    } catch (e: IllegalStateException) {
                        // The surface came back after the player had begun or was let go.
                    }

                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture) = true
                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                }
            }
        },
        Modifier.fillMaxSize().semantics { contentDescription = description },
    )
}
