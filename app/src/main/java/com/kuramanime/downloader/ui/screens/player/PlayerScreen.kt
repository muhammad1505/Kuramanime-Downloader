package com.kuramanime.downloader.ui.screens.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.preferences.PlaybackPositionStore
import com.kuramanime.downloader.data.remote.MediaResolver
import com.kuramanime.downloader.data.remote.ResolvedMedia
import com.kuramanime.downloader.data.remote.SITE_USER_AGENT
import com.kuramanime.downloader.ui.components.EmptyStateScreen
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.LoadingScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val REFERER = "https://kuramanime.com/"
private const val SAVE_INTERVAL_MS = 5_000L

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

private sealed interface ResolveState {
    data object Loading : ResolveState
    data class Ready(val media: ResolvedMedia) : ResolveState
    data class Failed(val message: String) : ResolveState
}

/**
 * Pemutar streaming Media3.
 *
 * Tautan mirror diubah dulu menjadi berkas media langsung oleh [MediaResolver]
 * (mis. halaman kDrive/kTurbo tidak bisa diputar apa adanya). Kegagalan
 * ditampilkan ke pengguna tanpa stack trace dan bisa dicoba ulang atau diganti
 * mirror lain.
 *
 * Posisi tontonan disimpan berkala per [resumeKey] dan dipulihkan saat episode
 * dibuka lagi; episode yang hampir selesai akan mulai dari awal.
 */
@Composable
fun PlayerScreen(
    url: String,
    title: String,
    quality: String,
    resumeKey: String,
    positions: PlaybackPositionStore,
    resolver: MediaResolver
) {
    if (url.isBlank()) {
        EmptyStateScreen(
            iconRes = R.drawable.ic_play,
            title = stringResource(R.string.player_empty_title),
            body = stringResource(R.string.player_empty_body)
        )
        return
    }

    val fallbackError = stringResource(R.string.player_resolve_failed)
    var attempt by remember(url) { mutableIntStateOf(0) }
    val state by produceState<ResolveState>(ResolveState.Loading, url, attempt) {
        value = ResolveState.Loading
        value = try {
            ResolveState.Ready(resolver.resolve(url))
        } catch (error: Exception) {
            ResolveState.Failed(error.message ?: fallbackError)
        }
    }

    when (val current = state) {
        ResolveState.Loading -> LoadingScreen()
        is ResolveState.Failed -> ErrorScreen(
            message = current.message,
            onRetry = { attempt += 1 }
        )
        is ResolveState.Ready -> PlayerContent(
            media = current.media,
            title = title,
            quality = quality,
            resumeKey = resumeKey,
            positions = positions
        )
    }
}

@Composable
private fun PlayerContent(
    media: ResolvedMedia,
    title: String,
    quality: String,
    resumeKey: String,
    positions: PlaybackPositionStore
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val failedMessage = stringResource(R.string.player_failed)
    var attempt by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var speed by remember { mutableFloatStateOf(1f) }

    val positionKey = resumeKey.ifBlank { media.url }

    val player = remember(media, attempt) {
        val headers = mapOf("Referer" to REFERER) + media.headers
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(SITE_USER_AGENT)
            .setDefaultRequestProperties(headers)
        ExoPlayer.Builder(context, DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(media.url))
                playWhenReady = true
                prepare()
            }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                errorMessage = failedMessage
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    positions.saveAsync(positionKey, 0L, 0L)
                }
            }
        }
        player.addListener(listener)
        onDispose {
            val duration = player.duration
            if (duration > 0L) {
                positions.saveAsync(positionKey, player.currentPosition, duration)
            }
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player, positionKey) {
        val saved = positions.positionMs(positionKey)
        if (saved > 0L) {
            player.seekTo(saved)
        }
    }

    LaunchedEffect(player, positionKey) {
        while (isActive) {
            delay(SAVE_INTERVAL_MS)
            val duration = player.duration
            if (player.isPlaying && duration > 0L) {
                positions.save(positionKey, player.currentPosition, duration)
            }
        }
    }

    DisposableEffect(hostView) {
        hostView.keepScreenOn = true
        onDispose { hostView.keepScreenOn = false }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        val duration = player.duration
        if (duration > 0L) {
            positions.saveAsync(positionKey, player.currentPosition, duration)
        }
        player.pause()
    }

    val error = errorMessage
    if (error != null) {
        ErrorScreen(
            message = error,
            onRetry = {
                errorMessage = null
                attempt += 1
            }
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = true
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        this.player = player
                    }
                },
                update = { playerView -> playerView.player = player },
                onReset = { playerView -> playerView.player = null }
            )
        }

        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title.ifBlank { stringResource(R.string.title_player) },
                style = MaterialTheme.typography.titleMedium
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (quality.isNotBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = quality,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                SpeedMenu(
                    speed = speed,
                    onSpeedChange = { value ->
                        speed = value
                        player.setPlaybackSpeed(value)
                    }
                )
            }
            Text(
                text = stringResource(R.string.player_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SpeedMenu(speed: Float, onSpeedChange: (Float) -> Unit) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        TextButton(onClick = { expanded = true }) {
            Text(text = stringResource(R.string.player_speed_value, speedLabel(speed)))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SPEEDS.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(stringResource(R.string.player_speed_value, speedLabel(option)))
                    },
                    onClick = {
                        expanded = false
                        onSpeedChange(option)
                    }
                )
            }
        }
    }
}

private fun speedLabel(speed: Float): String =
    if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()
