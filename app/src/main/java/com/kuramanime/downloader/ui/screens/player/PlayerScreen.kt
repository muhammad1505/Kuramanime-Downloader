package com.kuramanime.downloader.ui.screens.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.preferences.PlaybackPositionStore
import com.kuramanime.downloader.data.remote.MediaResolver
import com.kuramanime.downloader.data.remote.ResolvedMedia
import com.kuramanime.downloader.data.remote.SITE_USER_AGENT
import com.kuramanime.downloader.data.repository.WatchProgressRepository
import com.kuramanime.downloader.ui.components.EmptyStateScreen
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.LoadingScreen
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val REFERER = "https://kuramanime.com/"
private const val SAVE_INTERVAL_MS = 5_000L
private const val CONTROLS_TIMEOUT_MS = 4_000L

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

private sealed interface ResolveState {
    data object Loading : ResolveState
    data class Ready(val media: ResolvedMedia) : ResolveState
    data class Failed(val message: String) : ResolveState
}

private enum class AspectMode {
    Fit,
    Fill,
    Zoom
}

private data class TrackOption(
    val label: String,
    val group: Tracks.Group,
    val index: Int
)

/**
 * Pemutar streaming Media3 bergaya layar penuh.
 *
 * Tautan mirror diubah dulu menjadi berkas media langsung oleh [MediaResolver].
 * Posisi tontonan disimpan ke [PlaybackPositionStore] untuk melanjutkan
 * pemutaran dan ke [WatchProgressRepository] untuk kartu "Lanjut Ditonton"
 * di Beranda.
 */
@Composable
fun PlayerScreen(
    url: String,
    title: String,
    quality: String,
    resumeKey: String,
    episodeNumber: Int,
    positions: PlaybackPositionStore,
    watchProgress: WatchProgressRepository,
    resolver: MediaResolver,
    onBack: () -> Unit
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
    val state by androidx.compose.runtime.produceState<ResolveState>(
        ResolveState.Loading,
        url,
        attempt
    ) {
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
            episodeNumber = episodeNumber,
            positions = positions,
            watchProgress = watchProgress,
            onBack = onBack
        )
    }
}

@Composable
private fun PlayerContent(
    media: ResolvedMedia,
    title: String,
    quality: String,
    resumeKey: String,
    episodeNumber: Int,
    positions: PlaybackPositionStore,
    watchProgress: WatchProgressRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val hostView = LocalView.current
    val failedMessage = stringResource(R.string.player_failed)

    var attempt by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var speed by remember { mutableFloatStateOf(1f) }
    var aspectMode by remember { mutableStateOf(AspectMode.Fit) }
    var controlsVisible by remember { mutableStateOf(true) }
    var immersive by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf<Tracks?>(null) }

    val positionKey = resumeKey.ifBlank { media.url }
    val episodeValue = episodeNumber.takeIf { it > 0 }?.toDouble()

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

    fun saveProgress(force: Boolean = false) {
        val duration = player.duration
        if (duration <= 0L) {
            return
        }
        val position = player.currentPosition
        if (!force && !player.isPlaying) {
            return
        }
        positions.saveAsync(positionKey, position, duration)
        if (resumeKey.isNotBlank() && title.isNotBlank()) {
            watchProgress.saveAsync(
                animeTitle = title,
                episode = episodeValue,
                episodePageUrl = resumeKey,
                positionMs = position,
                durationMs = duration
            )
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                errorMessage = failedMessage
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) {
                    controlsVisible = true
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                durationMs = player.duration.coerceAtLeast(0L)
                if (playbackState == Player.STATE_ENDED) {
                    positions.saveAsync(positionKey, 0L, 0L)
                    if (resumeKey.isNotBlank()) {
                        watchProgress.saveAsync(
                            animeTitle = title,
                            episode = episodeValue,
                            episodePageUrl = resumeKey,
                            positionMs = 0L,
                            durationMs = 0L
                        )
                    }
                }
            }

            override fun onTracksChanged(currentTracks: Tracks) {
                tracks = currentTracks
            }
        }
        player.addListener(listener)
        onDispose {
            saveProgress(force = true)
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player, positionKey) {
        tracks = player.currentTracks
        durationMs = player.duration.coerceAtLeast(0L)
        val saved = positions.positionMs(positionKey)
        if (saved > 0L) {
            player.seekTo(saved)
        }
    }

    LaunchedEffect(player) {
        while (isActive) {
            if (!scrubbing) {
                positionMs = player.currentPosition.coerceAtLeast(0L)
                durationMs = player.duration.coerceAtLeast(0L)
            }
            delay(500L)
        }
    }

    LaunchedEffect(player) {
        while (isActive) {
            delay(SAVE_INTERVAL_MS)
            saveProgress()
        }
    }

    LaunchedEffect(controlsVisible, isPlaying) {
        if (controlsVisible && isPlaying) {
            delay(CONTROLS_TIMEOUT_MS)
            controlsVisible = false
        }
    }

    DisposableEffect(hostView) {
        hostView.keepScreenOn = true
        onDispose { hostView.keepScreenOn = false }
    }

    DisposableEffect(activity) {
        if (activity == null) {
            return@DisposableEffect onDispose { }
        }
        val previousOrientation = activity.requestedOrientation
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        setSystemBarsHidden(activity, true)
        onDispose {
            setSystemBarsHidden(activity, false)
            activity.requestedOrientation = previousOrientation
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        saveProgress(force = true)
        player.pause()
    }

    BackHandler(onBack = onBack)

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

    val bigTitle = title.ifBlank { stringResource(R.string.title_player) }
    val subtitle = if (title.isNotBlank() && episodeNumber > 0) {
        stringResource(R.string.player_episode, episodeNumber)
    } else if (quality.isNotBlank()) {
        quality
    } else {
        null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setBackgroundColor(android.graphics.Color.BLACK)
                    this.player = player
                }
            },
            update = { playerView ->
                playerView.player = player
                playerView.resizeMode = when (aspectMode) {
                    AspectMode.Fit -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    AspectMode.Fill -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    AspectMode.Zoom -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
            },
            onReset = { playerView -> playerView.player = null }
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    controlsVisible = !controlsVisible
                }
        )

        if (controlsVisible) {
            PlayerTopBar(
                title = bigTitle,
                subtitle = subtitle,
                quality = quality,
                onBack = onBack
            )
            PlayerCenterControls(
                isPlaying = isPlaying,
                onRewind = {
                    player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L))
                },
                onPlayPause = {
                    if (player.isPlaying) player.pause() else player.play()
                },
                onForward = {
                    val duration = player.duration
                    val target = player.currentPosition + 10_000L
                    player.seekTo(
                        if (duration > 0L) target.coerceAtMost(duration) else target
                    )
                },
                modifier = Modifier.align(Alignment.Center)
            )
            PlayerBottomBar(
                positionMs = positionMs,
                durationMs = durationMs,
                speed = speed,
                aspectMode = aspectMode,
                immersive = immersive,
                tracks = tracks,
                onScrub = { value ->
                    scrubbing = true
                    positionMs = value
                },
                onScrubFinished = {
                    player.seekTo(positionMs)
                    scrubbing = false
                },
                onSpeedChange = { value ->
                    speed = value
                    player.setPlaybackSpeed(value)
                },
                onAspectChange = { mode -> aspectMode = mode },
                onToggleImmersive = {
                    immersive = !immersive
                    activity?.let { setSystemBarsHidden(it, immersive) }
                },
                onSelectAudio = { option ->
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                        .setOverrideForType(
                            TrackSelectionOverride(option.group.mediaTrackGroup, option.index)
                        )
                        .build()
                },
                onSelectText = { option ->
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setOverrideForType(
                            TrackSelectionOverride(option.group.mediaTrackGroup, option.index)
                        )
                        .build()
                },
                onDisableText = {
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                },
                onEnableText = {
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .build()
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

@Composable
private fun PlayerTopBar(
    title: String,
    subtitle: String?,
    quality: String,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xD9000000), Color(0x66000000), Color.Transparent)
                )
            )
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.action_back),
                tint = Color.White
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (quality.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = 0.14f),
                contentColor = Color.White
            ) {
                Text(
                    text = quality,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun PlayerCenterControls(
    isPlaying: Boolean,
    onRewind: () -> Unit,
    onPlayPause: () -> Unit,
    onForward: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(30.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CenterCircleButton(
            iconRes = R.drawable.ic_replay_10,
            description = stringResource(R.string.player_rewind),
            size = 54,
            onClick = onRewind
        )
        CenterCircleButton(
            iconRes = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
            description = stringResource(
                if (isPlaying) R.string.player_pause else R.string.player_play
            ),
            size = 72,
            onClick = onPlayPause
        )
        CenterCircleButton(
            iconRes = R.drawable.ic_forward_10,
            description = stringResource(R.string.player_forward),
            size = 54,
            onClick = onForward
        )
    }
}

@Composable
private fun CenterCircleButton(
    iconRes: Int,
    description: String,
    size: Int,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(size.dp)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.42f),
        contentColor = Color.White
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = description,
                modifier = Modifier.size((size * 0.46f).dp)
            )
        }
    }
}

@Composable
private fun PlayerBottomBar(
    positionMs: Long,
    durationMs: Long,
    speed: Float,
    aspectMode: AspectMode,
    immersive: Boolean,
    tracks: Tracks?,
    onScrub: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onAspectChange: (AspectMode) -> Unit,
    onToggleImmersive: () -> Unit,
    onSelectAudio: (TrackOption) -> Unit,
    onSelectText: (TrackOption) -> Unit,
    onDisableText: () -> Unit,
    onEnableText: () -> Unit,
    modifier: Modifier = Modifier
) {
    val trackFallback = stringResource(R.string.player_track_fallback)
    val audioOptions = remember(tracks, trackFallback) {
        tracks.trackOptions(C.TRACK_TYPE_AUDIO, trackFallback)
    }
    val textOptions = remember(tracks, trackFallback) {
        tracks.trackOptions(C.TRACK_TYPE_TEXT, trackFallback)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color(0x99000000), Color(0xF2000000))
                )
            )
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatTime(positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = formatTime(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.8f)
            )
        }
        Slider(
            value = positionMs.coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat(),
            onValueChange = { onScrub(it.toLong()) },
            onValueChangeFinished = onScrubFinished,
            valueRange = 0f..durationMs.coerceAtLeast(1L).toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f)
            )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top
        ) {
            PlayerControlItem(
                iconRes = R.drawable.ic_speed,
                label = stringResource(R.string.player_speed_label),
                value = speedLabel(speed),
                modifier = Modifier.weight(1f)
            ) { dismiss ->
                SPEEDS.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.player_speed_value, speedLabel(option))) },
                        onClick = {
                            onSpeedChange(option)
                            dismiss()
                        }
                    )
                }
            }
            PlayerControlItem(
                iconRes = R.drawable.ic_subtitles,
                label = stringResource(R.string.player_subtitle_label),
                value = tracks.selectedTextLabel(
                    emptyFallback = stringResource(R.string.player_track_off),
                    trackFallback = trackFallback
                ),
                enabled = tracks != null,
                modifier = Modifier.weight(1f)
            ) { dismiss ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.player_track_off)) },
                    onClick = {
                        onDisableText()
                        dismiss()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.player_track_auto)) },
                    onClick = {
                        onEnableText()
                        dismiss()
                    }
                )
                textOptions.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            onSelectText(option)
                            dismiss()
                        }
                    )
                }
            }
            PlayerControlItem(
                iconRes = R.drawable.ic_audio,
                label = stringResource(R.string.player_audio_label),
                value = tracks.selectedAudioLabel(
                    emptyFallback = stringResource(R.string.player_track_auto),
                    trackFallback = trackFallback
                ),
                enabled = audioOptions.isNotEmpty(),
                modifier = Modifier.weight(1f)
            ) { dismiss ->
                audioOptions.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            onSelectAudio(option)
                            dismiss()
                        }
                    )
                }
            }
            PlayerControlItem(
                iconRes = R.drawable.ic_aspect_ratio,
                label = stringResource(R.string.player_aspect_ratio),
                value = stringResource(aspectMode.labelRes()),
                modifier = Modifier.weight(1f)
            ) { dismiss ->
                AspectMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = { Text(stringResource(mode.labelRes())) },
                        onClick = {
                            onAspectChange(mode)
                            dismiss()
                        }
                    )
                }
            }
            PlayerControlItem(
                iconRes = if (immersive) {
                    R.drawable.ic_fullscreen_exit
                } else {
                    R.drawable.ic_fullscreen
                },
                label = stringResource(R.string.player_fullscreen),
                value = null,
                modifier = Modifier.weight(1f),
                action = onToggleImmersive
            )
        }
    }
}

@Composable
private fun PlayerControlItem(
    iconRes: Int,
    label: String,
    value: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    action: (() -> Unit)? = null,
    content: @Composable (dismiss: () -> Unit) -> Unit = {}
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled) {
                    if (action != null) action() else expanded = true
                }
                .padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(21.dp),
                tint = Color.White.copy(alpha = if (enabled) 0.95f else 0.4f)
            )
            Text(
                text = label,
                fontSize = 10.sp,
                color = Color.White.copy(alpha = if (enabled) 0.95f else 0.4f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (value != null) {
                Text(
                    text = value,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary.copy(
                        alpha = if (enabled) 1f else 0.4f
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (action == null) {
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                content { expanded = false }
            }
        }
    }
}

private fun Tracks?.selectedAudioLabel(
    emptyFallback: String,
    trackFallback: String
): String = selectedTrackLabel(C.TRACK_TYPE_AUDIO, emptyFallback, trackFallback)

private fun Tracks?.selectedTextLabel(
    emptyFallback: String,
    trackFallback: String
): String = selectedTrackLabel(C.TRACK_TYPE_TEXT, emptyFallback, trackFallback)

private fun Tracks?.selectedTrackLabel(
    type: Int,
    emptyFallback: String,
    trackFallback: String
): String {
    val groups = this?.groups?.filter { it.type == type }.orEmpty()
    groups.forEach { group ->
        for (index in 0 until group.length) {
            if (group.isTrackSelected(index)) {
                return group.getTrackFormat(index).trackLabel(index, trackFallback)
            }
        }
    }
    return emptyFallback
}

private fun Tracks?.trackOptions(type: Int, trackFallback: String): List<TrackOption> {
    val result = mutableListOf<TrackOption>()
    this?.groups
        ?.filter { it.type == type }
        ?.forEach { group ->
            for (index in 0 until group.length) {
                if (group.isTrackSupported(index)) {
                    result += TrackOption(
                        label = group.getTrackFormat(index).trackLabel(index, trackFallback),
                        group = group,
                        index = index
                    )
                }
            }
        }
    return result
}

private fun androidx.media3.common.Format.trackLabel(
    index: Int,
    trackFallback: String
): String {
    label?.takeIf { it.isNotBlank() }?.let { return it }
    language?.takeIf { it.isNotBlank() }?.let { return it.uppercase(Locale.ROOT) }
    return "$trackFallback ${index + 1}"
}

private fun AspectMode.labelRes(): Int = when (this) {
    AspectMode.Fit -> R.string.player_aspect_fit
    AspectMode.Fill -> R.string.player_aspect_fill
    AspectMode.Zoom -> R.string.player_aspect_zoom
}

private fun speedLabel(speed: Float): String =
    if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

private fun setSystemBarsHidden(activity: Activity, hidden: Boolean) {
    val controller = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
    if (hidden) {
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
        controller.show(WindowInsetsCompat.Type.systemBars())
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
