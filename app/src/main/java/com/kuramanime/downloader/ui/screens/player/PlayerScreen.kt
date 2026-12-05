package com.kuramanime.downloader.ui.screens.player

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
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
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.log.FileLogger
import com.kuramanime.downloader.data.preferences.PlaybackPositionStore
import com.kuramanime.downloader.data.preferences.PlaybackSourceStore
import com.kuramanime.downloader.data.remote.AnimeEpisode
import com.kuramanime.downloader.data.remote.MediaResolver
import com.kuramanime.downloader.data.remote.ResolvedMedia
import com.kuramanime.downloader.data.remote.SITE_USER_AGENT
import com.kuramanime.downloader.data.repository.AnimeRepository
import com.kuramanime.downloader.data.repository.WatchProgressRepository
import com.kuramanime.downloader.data.smartstorage.SmartStorageManager
import com.kuramanime.downloader.ui.components.EmptyStateScreen
import com.kuramanime.downloader.ui.components.PermissionPrompt
import com.kuramanime.downloader.ui.components.ErrorScreen
import com.kuramanime.downloader.ui.components.LoadingScreen
import com.kuramanime.downloader.ui.components.PosterImage
import com.kuramanime.downloader.util.formatFileSize
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val REFERER = "https://kuramanime.com/"
private const val SAVE_INTERVAL_MS = 5_000L
private const val CONTROLS_TIMEOUT_MS = 4_000L
private const val SEEK_STEP_MS = 10_000L
private const val SEEK_SWIPE_MS = 90_000f
private const val LANDSCAPE_START_MS = 1_500L
private const val MAX_SUBTITLE_SYNC_MS = 5_000L
// Dianggap selesai ditonton saat tersisa paling banyak 15 detik.
private const val FINISH_MARGIN_MS = 15_000L
private const val TAG = "Player"

/** Label singkat untuk log tanpa menulis URL panjang berulang kali. */
private fun mediaLabel(url: String, isLocal: Boolean): String =
    if (isLocal) "berkas lokal" else url

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private val SLEEP_PRESETS = listOf(0, 15, 30, 45, 60, 90, 120)
private val SUBTITLE_SIZES = listOf(0.85f, 1f, 1.3f)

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

private enum class PlayerTab {
    Subtitle,
    Audio,
    Settings
}

private enum class DragAxis {
    NONE,
    SEEK,
    BRIGHTNESS,
    VOLUME
}

private enum class LevelKind {
    BRIGHTNESS,
    VOLUME
}

private data class LevelOverlay(val kind: LevelKind, val value: Float)

private data class SeekPreview(val targetMs: Long, val deltaMs: Long)

private data class PlayerBanner(
    val iconRes: Int,
    val title: String,
    val message: String? = null
)

private data class TrackOption(
    val label: String,
    val group: Tracks.Group,
    val index: Int
) {
    fun sameAs(other: TrackOption?): Boolean =
        other != null && index == other.index && group == other.group
}

/**
 * Pemutar streaming Media3 bergaya layar penuh.
 *
 * Tautan mirror diubah dulu menjadi berkas media langsung oleh [MediaResolver].
 * Kontrol memakai deck ala pemutar SamehadakuDL: top bar, transport tengah,
 * scrubber tipis, panel subtitle/audio/setelan, subtitle eksternal dengan
 * sinkronisasi, gestur kecerahan-volume-seek, timer tidur, Cinema DND,
 * tangkapan layar, dan Picture-in-Picture.
 *
 * Posisi tontonan disimpan ke [PlaybackPositionStore] dan
 * [WatchProgressRepository] agar episode yang sama bisa dilanjutkan.
 */
@Composable
fun PlayerScreen(
    url: String,
    title: String,
    quality: String,
    resumeKey: String,
    episodeNumber: Int,
    posterUrl: String = "",
    animeUrl: String = "",
    isLocal: Boolean = false,
    fileSizeBytes: Long = 0L,
    mirrorLabel: String = "",
    downloadId: Long = 0L,
    positions: PlaybackPositionStore,
    playbackSources: PlaybackSourceStore,
    watchProgress: WatchProgressRepository,
    smartStorage: SmartStorageManager,
    resolver: MediaResolver,
    animeRepository: AnimeRepository,
    logger: FileLogger,
    onPlayEpisode: (AnimeEpisode) -> Unit,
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
            if (isLocal) {
                // Berkas hasil unduhan tidak perlu melewati resolver tautan.
                ResolveState.Ready(ResolvedMedia(url = url))
            } else {
                ResolveState.Ready(resolver.resolve(url))
            }
        } catch (error: Exception) {
            logger.error(
                TAG,
                "Gagal menyiapkan media ${mediaLabel(url, isLocal)}.",
                error
            )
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
            posterUrl = posterUrl,
            animeUrl = animeUrl,
            isLocal = isLocal,
            fileSizeBytes = fileSizeBytes,
            mirrorLabel = mirrorLabel,
            downloadId = downloadId,
            positions = positions,
            playbackSources = playbackSources,
            watchProgress = watchProgress,
            smartStorage = smartStorage,
            animeRepository = animeRepository,
            logger = logger,
            onPlayEpisode = onPlayEpisode,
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
    posterUrl: String,
    animeUrl: String,
    isLocal: Boolean,
    fileSizeBytes: Long,
    mirrorLabel: String,
    downloadId: Long,
    positions: PlaybackPositionStore,
    playbackSources: PlaybackSourceStore,
    watchProgress: WatchProgressRepository,
    smartStorage: SmartStorageManager,
    animeRepository: AnimeRepository,
    logger: FileLogger,
    onPlayEpisode: (AnimeEpisode) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val hostView = LocalView.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val failedMessage = stringResource(R.string.player_failed)
    val trackFallback = stringResource(R.string.player_track_fallback)
    val offLabel = stringResource(R.string.player_track_off)
    val autoLabel = stringResource(R.string.player_track_auto)
    val playerTitle = title.ifBlank { stringResource(R.string.title_player) }
    val sleepTimerLabel = stringResource(R.string.player_sleep_timer)
    val sleepOffLabel = stringResource(R.string.player_sleep_off)
    val sleepFinishedLabel = stringResource(R.string.player_sleep_finished)
    val screenshotLabel = stringResource(R.string.player_screenshot)
    val screenshotFailedLabel = stringResource(R.string.player_screenshot_failed)
    val pipLabel = stringResource(R.string.player_pip)
    val pipFailedLabel = stringResource(R.string.player_pip_failed)
    val lockedHint = stringResource(R.string.player_locked_hint)
    val lockLabel = stringResource(R.string.player_lock)
    val unlockLabel = stringResource(R.string.player_unlock)
    val replayLabel = stringResource(R.string.player_replay)
    val endedLabel = stringResource(R.string.player_ended)

    val preferences = remember(context) { PlayerPreferences(context) }
    val scope = rememberCoroutineScope()
    val dnd = remember(context) { CinemaDnd(context) }

    var attempt by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var speed by remember { mutableFloatStateOf(preferences.speed) }
    var aspectMode by remember {
        mutableStateOf(
            AspectMode.entries.firstOrNull { it.name == preferences.aspectMode }
                ?: AspectMode.Fit
        )
    }
    var subtitleSize by remember { mutableFloatStateOf(preferences.subtitleSize) }
    var subtitleSyncMs by remember { mutableLongStateOf(preferences.subtitleSyncMs) }
    var subtitleOffsetDp by remember { mutableIntStateOf(preferences.subtitleOffsetDp) }
    var subtitlePositionOpen by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var fullscreen by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedMs by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableLongStateOf(0L) }
    var tracks by remember { mutableStateOf<Tracks?>(null) }
    var panelOpen by remember { mutableStateOf(false) }
    var panelTab by remember { mutableStateOf(PlayerTab.Subtitle) }
    var banner by remember { mutableStateOf<PlayerBanner?>(null) }
    var bannerToken by remember { mutableIntStateOf(0) }
    var levelOverlay by remember { mutableStateOf<LevelOverlay?>(null) }
    var seekPreview by remember { mutableStateOf<SeekPreview?>(null) }
    var sleepMinutes by remember { mutableIntStateOf(0) }
    var sleepDeadlineMs by remember { mutableLongStateOf(0L) }
    var sleepRemainingMs by remember { mutableLongStateOf(0L) }
    var selectedTextOption by remember { mutableStateOf<TrackOption?>(null) }
    var selectedAudioOption by remember { mutableStateOf<TrackOption?>(null) }
    var subtitlesEnabled by remember { mutableStateOf(true) }
    var externalSubtitleName by remember { mutableStateOf<String?>(null) }
    var externalSubtitleCues by remember { mutableStateOf<List<SubtitleCue>>(emptyList()) }
    // Teks softsub ditangkap dari renderer Media3 lalu digambar ulang oleh
    // lapisan Compose. Dengan cara ini ukuran dan ketinggian subtitle berlaku
    // untuk softsub maupun subtitle eksternal. Renderer Media3 sendiri
    // disembunyikan agar teks tidak tampil dua kali.
    var embeddedCueText by remember { mutableStateOf("") }
    var subtitleLoading by remember { mutableStateOf(false) }
    var dndActive by remember { mutableStateOf(dnd.isActive()) }
    var screenshotToken by remember { mutableIntStateOf(0) }
    var screenshotSaving by remember { mutableStateOf(false) }
    // Dialog konfirmasi ditampilkan lebih dulu; dialog izin sistem baru dibuka
    // setelah pengguna menyetujui.
    var pendingScreenshotPermission by remember { mutableStateOf(false) }
    var pendingDndAccess by remember { mutableStateOf(false) }
    var episodes by remember { mutableStateOf<List<AnimeEpisode>>(emptyList()) }
    var episodesLoading by remember { mutableStateOf(animeUrl.isNotBlank()) }
    var episodesFailed by remember { mutableStateOf(false) }
    var episodesOpen by remember { mutableStateOf(false) }
    var videoAspect by remember { mutableFloatStateOf(16f / 9f) }
    // Satu berkas cukup ditandai sekali per pemutaran agar waktu tonton tidak
    // terus diperbarui selama pemutar masih terbuka.
    var watchedMarked by remember(media.url) { mutableStateOf(false) }
    var rotationHandedOff by rememberSaveable { mutableStateOf(false) }
    val playerViewRef = remember { mutableStateOf<PlayerView?>(null) }

    val episodeValue = episodeNumber.takeIf { it > 0 }?.toDouble()
    val positionKey = resumeKey.ifBlank { media.url }
    val externalSubtitleActive = externalSubtitleCues.isNotEmpty()
    val sortedEpisodes = remember(episodes) { episodes.sortedBy { it.number } }
    val currentEpisodeIndex = sortedEpisodes.indexOfFirst { it.number == episodeNumber }
    val previousEpisode = currentEpisodeIndex.takeIf { it > 0 }?.let { sortedEpisodes[it - 1] }
    val nextEpisode = currentEpisodeIndex.takeIf { it >= 0 && it < sortedEpisodes.lastIndex }
        ?.let { sortedEpisodes[it + 1] }
    val subtitleOffsetFraction = (subtitleOffsetDp / 720f).coerceIn(0f, 0.35f)

    val exoPlayer = remember(media, attempt) {
        val dataSourceFactory = if (isLocal) {
            DefaultDataSource.Factory(context)
        } else {
            val headers = mapOf("Referer" to REFERER) + media.headers
            DefaultHttpDataSource.Factory()
                .setUserAgent(SITE_USER_AGENT)
                .setDefaultRequestProperties(headers)
        }
        ExoPlayer.Builder(context, DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(media.url))
                playWhenReady = true
                prepare()
            }
    }

    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val maxVolume = remember {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }
    var volumeLevel by remember {
        mutableFloatStateOf(
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
        )
    }
    var lastAudibleVolume by remember { mutableFloatStateOf(0.5f) }
    var brightness by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f
        )
    }

    fun showBanner(iconRes: Int, bannerTitle: String, message: String? = null) {
        banner = PlayerBanner(iconRes, bannerTitle, message)
        bannerToken++
    }

    fun clearExternalSubtitle() {
        externalSubtitleName = null
        externalSubtitleCues = emptyList()
    }

    fun enableEmbeddedSubtitles() {
        subtitlesEnabled = true
        selectedTextOption = null
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
    }

    fun toggleDnd() {
        if (dndActive) {
            dnd.wanted = false
            dnd.release()
            dndActive = false
            showBanner(
                R.drawable.ic_bell,
                context.getString(R.string.player_dnd),
                context.getString(R.string.player_dnd_off)
            )
            return
        }
        if (!dnd.hasAccess()) {
            pendingDndAccess = true
            return
        }
        if (dnd.activate()) {
            dnd.wanted = true
            dndActive = true
            showBanner(
                R.drawable.ic_bell,
                context.getString(R.string.player_dnd),
                context.getString(R.string.player_dnd_on)
            )
        } else {
            showBanner(
                R.drawable.ic_bell,
                context.getString(R.string.player_dnd),
                context.getString(R.string.player_dnd_failed)
            )
        }
    }

    fun setBrightness(value: Float) {
        val window = activity?.window ?: return
        val clamped = value.coerceIn(0.01f, 1f)
        val attributes = window.attributes
        attributes.screenBrightness = clamped
        window.attributes = attributes
        brightness = clamped
    }

    fun setVolume(value: Float) {
        val target = (value.coerceIn(0f, 1f) * maxVolume).roundToInt()
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        volumeLevel = target.toFloat() / maxVolume
    }

    fun toggleMute() {
        if (volumeLevel > 0f) {
            lastAudibleVolume = volumeLevel
            setVolume(0f)
        } else {
            setVolume(lastAudibleVolume.coerceAtLeast(0.15f))
        }
    }

    fun seekTo(targetMs: Long) {
        val duration = exoPlayer.duration
        val target = if (duration > 0L) {
            targetMs.coerceIn(0L, duration)
        } else {
            targetMs.coerceAtLeast(0L)
        }
        exoPlayer.seekTo(target)
        positionMs = target
    }

    fun markWatchedIfNeeded() {
        if (!isLocal || watchedMarked) return
        watchedMarked = true
        smartStorage.markWatchedAsync(
            uri = media.url,
            title = title,
            sizeBytes = fileSizeBytes,
            downloadId = downloadId
        )
    }

    fun saveProgress(force: Boolean = false) {
        val duration = exoPlayer.duration
        if (duration <= 0L) {
            return
        }
        val position = exoPlayer.currentPosition
        if (!force && !exoPlayer.isPlaying) {
            return
        }
        if (isLocal && duration - position <= FINISH_MARGIN_MS) {
            markWatchedIfNeeded()
        }
        positions.saveAsync(positionKey, position, duration)
        if (resumeKey.isNotBlank() && title.isNotBlank()) {
            watchProgress.saveAsync(
                animeTitle = title,
                episode = episodeValue,
                episodePageUrl = resumeKey,
                positionMs = position,
                durationMs = duration,
                posterUrl = posterUrl.takeIf { it.isNotBlank() }
            )
        }
    }

    fun saveCompleted() {
        if (isLocal) {
            markWatchedIfNeeded()
        }
        positions.saveAsync(positionKey, 0L, 0L)
        if (resumeKey.isNotBlank() && title.isNotBlank()) {
            watchProgress.saveAsync(
                animeTitle = title,
                episode = episodeValue,
                episodePageUrl = resumeKey,
                positionMs = 0L,
                durationMs = 0L,
                posterUrl = posterUrl.takeIf { it.isNotBlank() }
            )
        }
    }

    fun updateSubtitleOffset(value: Int) {
        val clamped = value.coerceIn(0, 220)
        subtitleOffsetDp = clamped
        preferences.subtitleOffsetDp = clamped
    }

    fun playEpisode(episode: AnimeEpisode) {
        onPlayEpisode(episode)
    }

    fun setSleep(minutes: Int) {
        sleepMinutes = minutes.coerceAtLeast(0)
        if (sleepMinutes <= 0) {
            sleepDeadlineMs = 0L
            sleepRemainingMs = 0L
            showBanner(R.drawable.ic_bedtime, sleepTimerLabel, sleepOffLabel)
            return
        }
        val millis = sleepMinutes * 60_000L
        sleepDeadlineMs = System.currentTimeMillis() + millis
        sleepRemainingMs = millis
        showBanner(
            R.drawable.ic_bedtime,
            sleepTimerLabel,
            context.getString(R.string.player_sleep_active, sleepMinutes)
        )
    }

    val screenshotPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            screenshotToken++
        } else {
            showBanner(
                R.drawable.ic_screenshot,
                screenshotLabel,
                context.getString(R.string.player_screenshot_permission)
            )
        }
    }

    fun takeScreenshot() {
        if (screenshotSaving) {
            return
        }
        val needsLegacyPermission = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        if (needsLegacyPermission) {
            pendingScreenshotPermission = true
        } else {
            screenshotToken++
        }
    }

    val subtitlePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) {
            return@rememberLauncherForActivityResult
        }
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        scope.launch {
            subtitleLoading = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val name = subtitleDisplayName(context, uri)
                    val text = context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        ?: error("Berkas subtitle tidak bisa dibaca")
                    name to parseSubtitleContent(name, text)
                }
            }
            subtitleLoading = false
            result.onSuccess { (name, cues) ->
                if (cues.isEmpty()) {
                    showBanner(
                        R.drawable.ic_subtitles,
                        context.getString(R.string.player_subtitle_empty),
                        context.getString(R.string.player_subtitle_empty_note)
                    )
                } else {
                    externalSubtitleName = name
                    externalSubtitleCues = cues
                    embeddedCueText = ""
                    subtitlesEnabled = false
                    selectedTextOption = null
                    exoPlayer.trackSelectionParameters =
                        exoPlayer.trackSelectionParameters.buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                    showBanner(
                        R.drawable.ic_subtitles,
                        context.getString(R.string.player_subtitle_loaded),
                        context.getString(
                            R.string.player_subtitle_loaded_detail,
                            name,
                            cues.size
                        )
                    )
                }
            }.onFailure {
                showBanner(
                    R.drawable.ic_subtitles,
                    context.getString(R.string.player_subtitle_failed),
                    context.getString(R.string.player_subtitle_failed_note)
                )
            }
        }
    }

    val pipSupported = remember(context) { PlayerPip.isSupported(context) }

    fun enterPip() {
        if (!PlayerPip.enter(activity)) {
            showBanner(R.drawable.ic_pip, pipLabel, pipFailedLabel)
        }
    }

    fun leave() {
        saveProgress(force = true)
        onBack()
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                logger.error(
                    TAG,
                    "Pemutaran gagal (${error.errorCodeName}) untuk " +
                        "${mediaLabel(media.url, isLocal)}.",
                    error
                )
                errorMessage = failedMessage
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) {
                    controlsVisible = true
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
                buffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_ENDED) {
                    ended = true
                    controlsVisible = true
                    saveCompleted()
                }
            }

            override fun onTracksChanged(currentTracks: Tracks) {
                tracks = currentTracks
            }

            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                embeddedCueText = cueGroup.cues
                    .mapNotNull { cue ->
                        cue.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    .joinToString("\n")
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoAspect = videoSize.width.toFloat() / videoSize.height
                    PlayerPip.aspectRatio = videoAspect
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            saveProgress(force = true)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(media.url, resumeKey) {
        if (!isLocal && resumeKey.isNotBlank()) {
            playbackSources.saveAsync(
                episodeUrl = resumeKey,
                url = media.url,
                quality = quality,
                mirror = mirrorLabel
            )
        }
    }

    LaunchedEffect(exoPlayer, positionKey) {
        tracks = exoPlayer.currentTracks
        durationMs = exoPlayer.duration.coerceAtLeast(0L)
        selectedTextOption = null
        selectedAudioOption = null
        subtitlesEnabled = true
        clearExternalSubtitle()
        embeddedCueText = ""
        subtitleLoading = false
        val saved = positions.positionMs(positionKey)
        if (saved > 0L) {
            exoPlayer.seekTo(saved)
        }
    }

    // Daftar episode dipakai untuk tombol episode sebelumnya/berikutnya dan
    // panel daftar episode. Kegagalan memuat tidak mengganggu pemutaran.
    LaunchedEffect(animeUrl) {
        if (animeUrl.isBlank()) {
            episodesLoading = false
            return@LaunchedEffect
        }
        episodesLoading = true
        episodesFailed = false
        try {
            episodes = animeRepository.animeDetail(animeUrl).episodes
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (_: Exception) {
            episodesFailed = true
        } finally {
            episodesLoading = false
        }
    }

    LaunchedEffect(exoPlayer) {
        while (isActive) {
            if (!scrubbing) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            bufferedMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            delay(250L)
        }
    }

    LaunchedEffect(exoPlayer) {
        while (isActive) {
            delay(SAVE_INTERVAL_MS)
            saveProgress()
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, panelOpen, locked, ended) {
        if (controlsVisible && isPlaying && !panelOpen && !locked && !ended) {
            delay(CONTROLS_TIMEOUT_MS)
            controlsVisible = false
        }
    }

    LaunchedEffect(bannerToken) {
        if (bannerToken > 0) {
            delay(1_800L)
            banner = null
        }
    }

    LaunchedEffect(dnd) {
        if (dnd.wanted && dnd.hasAccess()) {
            dndActive = dnd.activate()
        }
    }

    DisposableEffect(dnd) {
        onDispose { dnd.release() }
    }

    LaunchedEffect(sleepDeadlineMs) {
        val deadline = sleepDeadlineMs
        if (deadline <= 0L) {
            sleepRemainingMs = 0L
            return@LaunchedEffect
        }
        while (isActive) {
            val remaining = deadline - System.currentTimeMillis()
            sleepRemainingMs = remaining.coerceAtLeast(0L)
            if (remaining <= 0L) {
                exoPlayer.pause()
                sleepDeadlineMs = 0L
                sleepMinutes = 0
                sleepRemainingMs = 0L
                showBanner(R.drawable.ic_bedtime, sleepTimerLabel, sleepFinishedLabel)
                break
            }
            delay(1_000L)
        }
    }

    LaunchedEffect(screenshotToken) {
        if (screenshotToken == 0) {
            return@LaunchedEffect
        }
        val texture = playerViewRef.value?.videoSurfaceView as? TextureView
        val bitmap = texture?.bitmap
        if (bitmap == null) {
            showBanner(R.drawable.ic_screenshot, screenshotLabel, screenshotFailedLabel)
            return@LaunchedEffect
        }
        screenshotSaving = true
        val saved = try {
            withContext(Dispatchers.IO) {
                PlayerScreenshots.save(context, bitmap, playerTitle)
            }
        } finally {
            bitmap.recycle()
            screenshotSaving = false
        }
        if (saved != null) {
            showBanner(
                R.drawable.ic_screenshot,
                screenshotLabel,
                context.getString(
                    R.string.player_screenshot_saved_path,
                    PlayerScreenshots.GALLERY_PATH
                )
            )
        } else {
            showBanner(R.drawable.ic_screenshot, screenshotLabel, screenshotFailedLabel)
        }
    }

    DisposableEffect(hostView) {
        onDispose { hostView.keepScreenOn = false }
    }
    SideEffect {
        hostView.keepScreenOn = isPlaying || buffering
    }

    DisposableEffect(activity) {
        if (activity == null) {
            return@DisposableEffect onDispose { }
        }
        val previousOrientation = activity.requestedOrientation
        activity.requestedOrientation =
            if (rotationHandedOff) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        setSystemBarsHidden(activity, true)
        onDispose {
            setSystemBarsHidden(activity, false)
            activity.requestedOrientation =
                previousOrientation.takeIf { it != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
                    ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            val window = activity.window
            val attributes = window.attributes
            attributes.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = attributes
        }
    }

    LaunchedEffect(activity) {
        if (rotationHandedOff) {
            return@LaunchedEffect
        }
        delay(LANDSCAPE_START_MS)
        rotationHandedOff = true
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
    }

    LaunchedEffect(activity, fullscreen) {
        activity?.let { setSystemBarsHidden(it, fullscreen) }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        saveProgress(force = true)
        if (!PlayerPip.inPip) {
            exoPlayer.pause()
            // Filter sistem dipulihkan saat aplikasi ditinggalkan; preferensi
            // pengguna tetap tersimpan untuk pemutaran berikutnya.
            dnd.release()
            dndActive = false
        }
    }

    BackHandler {
        when {
            locked -> {
                locked = false
                controlsVisible = true
            }
            panelOpen -> panelOpen = false
            else -> leave()
        }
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

    val selectedTextLabel = when {
        externalSubtitleActive -> externalSubtitleName
            ?: stringResource(R.string.player_subtitle_external)
        !subtitlesEnabled -> offLabel
        else -> tracks.selectedTextLabel(autoLabel, trackFallback)
    }
    val selectedAudioLabel = tracks.selectedAudioLabel(autoLabel, trackFallback)
    val displayPosition = if (scrubbing) scrubPosition else positionMs
    val fileInfoLabel = listOfNotNull(
        quality.takeIf { it.isNotBlank() },
        fileSizeBytes.takeIf { it > 0L }?.let(::formatFileSize),
        if (isLocal) context.getString(R.string.player_info_local) else null
    ).joinToString(" · ").takeIf { it.isNotBlank() }
    val subtitlePositionPercent = (subtitleOffsetDp * 100 / 220).coerceIn(0, 100)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.view_player, null) as PlayerView).apply {
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    setBackgroundColor(android.graphics.Color.BLACK)
                    // Teks subtitle digambar lapisan Compose; renderer Media3
                    // hanya dipakai saat Picture-in-Picture.
                    subtitleView?.visibility = View.GONE
                    player = exoPlayer
                }
            },
            update = { playerView ->
                playerViewRef.value = playerView
                playerView.player = exoPlayer
                playerView.resizeMode = when (aspectMode) {
                    AspectMode.Fit -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    AspectMode.Fill -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    AspectMode.Zoom -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
                playerView.styleEmbeddedSubtitles(subtitleSize, subtitleOffsetFraction)
                playerView.subtitleView?.visibility =
                    if (PlayerPip.inPip) View.VISIBLE else View.GONE
                playerView.keepScreenOn = isPlaying || buffering
            },
            onReset = { playerView -> playerView.player = null }
        )

        if (!PlayerPip.inPip) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(locked, panelOpen, exoPlayer) {
                        if (locked || panelOpen) return@pointerInput
                        var axis = DragAxis.NONE
                        var accumulatedX = 0f
                        var accumulatedY = 0f
                        var startPosition = 0L
                        var startBrightness = 0f
                        var startVolume = 0f
                        var startX = 0f
                        var targetPosition = 0L
                        detectDragGestures(
                            onDragStart = { offset ->
                                axis = DragAxis.NONE
                                accumulatedX = 0f
                                accumulatedY = 0f
                                startX = offset.x
                                startPosition = exoPlayer.currentPosition
                                startBrightness = brightness
                                startVolume = volumeLevel
                                targetPosition = startPosition
                            },
                            onDragEnd = {
                                if (axis == DragAxis.SEEK) {
                                    seekTo(targetPosition)
                                }
                                scrubbing = false
                                axis = DragAxis.NONE
                                levelOverlay = null
                                seekPreview = null
                            },
                            onDragCancel = {
                                scrubbing = false
                                axis = DragAxis.NONE
                                levelOverlay = null
                                seekPreview = null
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                accumulatedX += dragAmount.x
                                accumulatedY += dragAmount.y
                                if (axis == DragAxis.NONE) {
                                    val threshold = 14.dp.toPx()
                                    if (abs(accumulatedX) > threshold ||
                                        abs(accumulatedY) > threshold
                                    ) {
                                        axis = if (abs(accumulatedX) > abs(accumulatedY)) {
                                            DragAxis.SEEK
                                        } else if (startX < size.width / 2f) {
                                            DragAxis.BRIGHTNESS
                                        } else {
                                            DragAxis.VOLUME
                                        }
                                    }
                                }
                                when (axis) {
                                    DragAxis.SEEK -> {
                                        val delta = (accumulatedX / size.width * SEEK_SWIPE_MS).toLong()
                                        val duration = exoPlayer.duration.coerceAtLeast(0L)
                                        targetPosition = (startPosition + delta).coerceIn(
                                            0L,
                                            if (duration > 0L) duration else Long.MAX_VALUE
                                        )
                                        scrubbing = true
                                        scrubPosition = targetPosition
                                        seekPreview = SeekPreview(
                                            targetPosition,
                                            targetPosition - startPosition
                                        )
                                        controlsVisible = true
                                    }
                                    DragAxis.BRIGHTNESS -> {
                                        setBrightness(startBrightness - accumulatedY / size.height)
                                        levelOverlay = LevelOverlay(
                                            LevelKind.BRIGHTNESS,
                                            brightness
                                        )
                                    }
                                    DragAxis.VOLUME -> {
                                        val value = (startVolume - accumulatedY / size.height)
                                            .coerceIn(0f, 1f)
                                        setVolume(value)
                                        levelOverlay = LevelOverlay(LevelKind.VOLUME, value)
                                    }
                                    DragAxis.NONE -> Unit
                                }
                            }
                        )
                    }
                    .pointerInput(locked, panelOpen) {
                        if (locked || panelOpen) return@pointerInput
                        detectTapGestures(
                            onTap = {
                                controlsVisible = !controlsVisible
                            },
                            onDoubleTap = { offset ->
                                val forward = offset.x > size.width / 2f
                                seekTo(
                                    exoPlayer.currentPosition +
                                        if (forward) SEEK_STEP_MS else -SEEK_STEP_MS
                                )
                                showBanner(
                                    if (forward) R.drawable.ic_forward_10 else R.drawable.ic_replay_10,
                                    if (forward) {
                                        context.getString(R.string.player_seek_forward, 10)
                                    } else {
                                        context.getString(R.string.player_seek_backward, 10)
                                    },
                                    formatTime(positionMs)
                                )
                            }
                        )
                    }
            )

            if (buffering && !ended) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White
                )
            }

            val subtitleLine = when {
                ended -> null
                externalSubtitleActive -> activeSubtitleCue(
                    cues = externalSubtitleCues,
                    positionMs = displayPosition,
                    offsetMs = subtitleSyncMs
                )?.text
                subtitlesEnabled -> embeddedCueText.takeIf { it.isNotBlank() }
                else -> null
            }
            if (subtitleLine != null) {
                Text(
                    text = subtitleLine,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(
                            start = 24.dp,
                            end = 24.dp,
                            bottom = (if (controlsVisible) {
                                if (isLandscape) 136.dp else 186.dp
                            } else {
                                44.dp
                            }) + subtitleOffsetDp.dp
                        ),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        fontSize = (16f * subtitleSize).sp,
                        fontWeight = FontWeight.Medium,
                        shadow = Shadow(Color.Black, blurRadius = 8f)
                    )
                )
            }

            banner?.let { current ->
                PlayerBannerView(
                    banner = current,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 88.dp)
                )
            }

            levelOverlay?.let { overlay ->
                LevelOverlayView(
                    overlay = overlay,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 88.dp)
                )
            }

            seekPreview?.let { preview ->
                SeekPreviewView(
                    preview = preview,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            if (locked) {
                UnlockCapsule(
                    hint = lockedHint,
                    description = unlockLabel,
                    onUnlock = {
                        locked = false
                        controlsVisible = true
                        showBanner(R.drawable.ic_lock_open, unlockLabel)
                    },
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 18.dp)
                )
            } else {
                if (controlsVisible) {
                    PlayerTopBar(
                        title = playerTitle,
                        posterUrl = posterUrl.takeIf { it.isNotBlank() && isLandscape },
                        episodeLabel = if (episodeNumber > 0) {
                            stringResource(R.string.player_episode, episodeNumber)
                        } else {
                            null
                        },
                        quality = quality,
                        fileInfoLabel = fileInfoLabel.takeIf { isLandscape },
                        sleepRemainingMs = sleepRemainingMs,
                        pipSupported = pipSupported,
                        screenshotSaving = screenshotSaving,
                        onBack = ::leave,
                        onToggleLock = {
                            locked = true
                            controlsVisible = false
                            panelOpen = false
                        },
                        onScreenshot = ::takeScreenshot,
                        onPip = ::enterPip,
                        onOpenSettings = {
                            panelTab = PlayerTab.Settings
                            panelOpen = true
                        },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )

                    if (ended) {
                        EndedOverlay(
                            title = endedLabel,
                            replayLabel = replayLabel,
                            onReplay = {
                                ended = false
                                seekTo(0L)
                                exoPlayer.play()
                            },
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        PlayerCenterControls(
                            isPlaying = isPlaying,
                            onRewind = {
                                seekTo(exoPlayer.currentPosition - SEEK_STEP_MS)
                            },
                            onPlayPause = {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            },
                            onForward = {
                                seekTo(exoPlayer.currentPosition + SEEK_STEP_MS)
                            },
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }

                    Column(modifier = Modifier.align(Alignment.BottomCenter)) {
                        if (isLandscape) {
                            PlayerInfoPanel(
                                title = playerTitle,
                                posterUrl = posterUrl.takeIf { it.isNotBlank() },
                                episodeNumber = episodeNumber,
                                nextEpisodeNumber = nextEpisode?.number,
                                durationMs = durationMs,
                                fileSizeBytes = fileSizeBytes,
                                onOpenEpisodes = { episodesOpen = true },
                                onNext = nextEpisode?.let { episode ->
                                    { playEpisode(episode) }
                                }
                            )
                        }
                        PlayerBottomBar(
                            positionMs = displayPosition,
                            durationMs = durationMs,
                            bufferedMs = bufferedMs,
                            speed = speed,
                            aspectMode = aspectMode,
                            isPlaying = isPlaying,
                            hasPrevious = previousEpisode != null,
                            hasNext = nextEpisode != null,
                            selectedTextLabel = selectedTextLabel,
                            selectedAudioLabel = selectedAudioLabel,
                            onScrub = { value ->
                                scrubbing = true
                                scrubPosition = value.toLong()
                            },
                            onScrubFinished = {
                                exoPlayer.seekTo(scrubPosition)
                                scrubbing = false
                            },
                            onOpenSpeed = {
                                panelTab = PlayerTab.Settings
                                panelOpen = true
                            },
                            onOpenSubtitles = {
                                panelTab = PlayerTab.Subtitle
                                panelOpen = true
                            },
                            onOpenAudio = {
                                panelTab = PlayerTab.Audio
                                panelOpen = true
                            },
                            onPrevious = {
                                previousEpisode?.let { episode -> playEpisode(episode) }
                            },
                            onPlayPause = {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            },
                            onNext = { nextEpisode?.let { episode -> playEpisode(episode) } },
                            onCycleAspect = {
                                val next = AspectMode.entries[
                                    (aspectMode.ordinal + 1) % AspectMode.entries.size
                                ]
                                aspectMode = next
                                preferences.aspectMode = next.name
                                showBanner(
                                    R.drawable.ic_aspect_ratio,
                                    context.getString(R.string.player_aspect_ratio),
                                    context.getString(
                                        R.string.player_ratio_changed,
                                        context.getString(next.labelRes())
                                    )
                                )
                            },
                            fullscreen = fullscreen,
                            onToggleFullscreen = {
                                fullscreen = !fullscreen
                                showBanner(
                                    if (fullscreen) {
                                        R.drawable.ic_fullscreen
                                    } else {
                                        R.drawable.ic_fullscreen_exit
                                    },
                                    context.getString(
                                        if (fullscreen) {
                                            R.string.player_fullscreen
                                        } else {
                                            R.string.player_exit_fullscreen
                                        }
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (!panelOpen) {
                        SubtitlePositionPill(
                            percent = subtitlePositionPercent,
                            onClick = { subtitlePositionOpen = true },
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 12.dp)
                        )
                    }
                }

                if (panelOpen) {
                    PlayerPanel(
                        isLandscape = isLandscape,
                        tab = panelTab,
                        onTabChange = { panelTab = it },
                        onClose = { panelOpen = false },
                        tracks = tracks,
                        trackFallback = trackFallback,
                        offLabel = offLabel,
                        autoLabel = autoLabel,
                        subtitlesEnabled = subtitlesEnabled,
                        selectedTextOption = selectedTextOption,
                        selectedAudioOption = selectedAudioOption,
                        externalSubtitleName = externalSubtitleName,
                        externalSubtitleActive = externalSubtitleActive,
                        externalCueCount = externalSubtitleCues.size,
                        subtitleSyncMs = subtitleSyncMs,
                        subtitleLoading = subtitleLoading,
                        dndActive = dndActive,
                        subtitleSize = subtitleSize,
                        speed = speed,
                        aspectMode = aspectMode,
                        sleepMinutes = sleepMinutes,
                        sleepRemainingMs = sleepRemainingMs,
                        pipSupported = pipSupported,
                        onSelectText = { option ->
                            clearExternalSubtitle()
                            selectedTextOption = option
                            subtitlesEnabled = true
                            if (option == null) {
                                exoPlayer.trackSelectionParameters =
                                    exoPlayer.trackSelectionParameters.buildUpon()
                                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        .build()
                            } else {
                                exoPlayer.trackSelectionParameters =
                                    exoPlayer.trackSelectionParameters.buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        .setOverrideForType(
                                            TrackSelectionOverride(
                                                option.group.mediaTrackGroup,
                                                option.index
                                            )
                                        )
                                        .build()
                            }
                        },
                        onDisableText = {
                            clearExternalSubtitle()
                            embeddedCueText = ""
                            subtitlesEnabled = false
                            selectedTextOption = null
                            exoPlayer.trackSelectionParameters =
                                exoPlayer.trackSelectionParameters.buildUpon()
                                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                    .build()
                        },
                        onPickSubtitle = {
                            runCatching { subtitlePicker.launch(arrayOf("*/*")) }
                                .onFailure {
                                    showBanner(
                                        R.drawable.ic_subtitles,
                                        context.getString(R.string.player_subtitle_failed),
                                        context.getString(R.string.player_subtitle_failed_note)
                                    )
                                }
                        },
                        onUseExternal = {
                            if (externalSubtitleCues.isNotEmpty()) {
                                subtitlesEnabled = false
                                selectedTextOption = null
                                exoPlayer.trackSelectionParameters =
                                    exoPlayer.trackSelectionParameters.buildUpon()
                                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                        .build()
                            }
                        },
                        onRemoveExternal = {
                            clearExternalSubtitle()
                            enableEmbeddedSubtitles()
                        },
                        onSubtitleSync = { delta ->
                            val next = (subtitleSyncMs + delta)
                                .coerceIn(-MAX_SUBTITLE_SYNC_MS, MAX_SUBTITLE_SYNC_MS)
                            subtitleSyncMs = next
                            preferences.subtitleSyncMs = next
                        },
                        onSubtitleSyncReset = {
                            subtitleSyncMs = 0L
                            preferences.subtitleSyncMs = 0L
                        },
                        onToggleDnd = ::toggleDnd,
                        onSelectAudio = { option ->
                            selectedAudioOption = option
                            exoPlayer.trackSelectionParameters = if (option == null) {
                                exoPlayer.trackSelectionParameters.buildUpon()
                                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                    .build()
                            } else {
                                exoPlayer.trackSelectionParameters.buildUpon()
                                    .setOverrideForType(
                                        TrackSelectionOverride(
                                            option.group.mediaTrackGroup,
                                            option.index
                                        )
                                    )
                                    .build()
                            }
                        },
                        onSubtitleSize = {
                            subtitleSize = it
                            preferences.subtitleSize = it
                        },
                        onSpeed = { value ->
                            speed = value
                            preferences.speed = value
                            exoPlayer.setPlaybackSpeed(value)
                            showBanner(
                                R.drawable.ic_speed,
                                context.getString(R.string.player_speed_label),
                                context.getString(
                                    R.string.player_speed_changed,
                                    speedLabel(value)
                                )
                            )
                        },
                        onAspect = { mode ->
                            aspectMode = mode
                            preferences.aspectMode = mode.name
                            showBanner(
                                R.drawable.ic_aspect_ratio,
                                context.getString(R.string.player_aspect_ratio),
                                context.getString(
                                    R.string.player_ratio_changed,
                                    context.getString(mode.labelRes())
                                )
                            )
                        },
                        onSleep = ::setSleep,
                        onScreenshot = ::takeScreenshot,
                        onPip = ::enterPip,
                        onLock = {
                            locked = true
                            controlsVisible = false
                            panelOpen = false
                        }
                    )
                }

                if (pendingScreenshotPermission) {
                    PermissionPrompt(
                        title = stringResource(R.string.permission_storage_title),
                        message = stringResource(R.string.permission_screenshot_body),
                        onConfirm = {
                            pendingScreenshotPermission = false
                            screenshotPermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        },
                        onDismiss = { pendingScreenshotPermission = false }
                    )
                }

                if (pendingDndAccess) {
                    PermissionPrompt(
                        title = stringResource(R.string.permission_dnd_title),
                        message = stringResource(R.string.permission_dnd_body),
                        confirmLabel = stringResource(R.string.permission_open_settings),
                        onConfirm = {
                            pendingDndAccess = false
                            dnd.requestAccess()
                            showBanner(
                                R.drawable.ic_bell,
                                context.getString(R.string.player_dnd_permission),
                                context.getString(R.string.player_dnd_permission_note)
                            )
                        },
                        onDismiss = { pendingDndAccess = false }
                    )
                }

                if (subtitlePositionOpen) {
                    SubtitlePositionDialog(
                        offsetDp = subtitleOffsetDp,
                        percent = subtitlePositionPercent,
                        onOffsetChange = ::updateSubtitleOffset,
                        onReset = { updateSubtitleOffset(40) },
                        onClose = { subtitlePositionOpen = false }
                    )
                }

                if (episodesOpen) {
                    EpisodeListDialog(
                        episodes = sortedEpisodes,
                        loading = episodesLoading,
                        failed = episodesFailed,
                        currentEpisode = episodeNumber,
                        onSelect = { episode ->
                            episodesOpen = false
                            playEpisode(episode)
                        },
                        onClose = { episodesOpen = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerInfoPanel(
    title: String,
    posterUrl: String?,
    episodeNumber: Int,
    nextEpisodeNumber: Int?,
    durationMs: Long,
    fileSizeBytes: Long,
    onOpenEpisodes: () -> Unit,
    onNext: (() -> Unit)?
) {
    val nextAction = onNext
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xCC0B0714), Color(0xF20B0714))
                )
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PosterImage(
            url = posterUrl,
            contentDescription = title,
            modifier = Modifier
                .size(width = 78.dp, height = 48.dp)
                .clip(RoundedCornerShape(10.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (episodeNumber > 0) {
                        stringResource(R.string.player_episode, episodeNumber)
                    } else {
                        stringResource(R.string.player_info_local)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                if (nextAction != null && nextEpisodeNumber != null) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = nextAction),
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = stringResource(R.string.player_next_badge),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.86f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (durationMs > 0L) {
            PlayerInfoChip(
                text = stringResource(R.string.player_info_duration, formatTime(durationMs))
            )
            Spacer(Modifier.width(6.dp))
        }
        if (fileSizeBytes > 0L) {
            PlayerInfoChip(
                text = stringResource(
                    R.string.player_info_size,
                    formatFileSize(fileSizeBytes)
                )
            )
            Spacer(Modifier.width(6.dp))
        }
        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onOpenEpisodes),
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.primary
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_list),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = Color.White
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.player_episode_list),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun PlayerInfoChip(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.1f),
        contentColor = Color.White
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1
        )
    }
}

@Composable
private fun SubtitlePositionPill(
    percent: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = Color.Black.copy(alpha = 0.62f),
        contentColor = Color.White
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_subtitles),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = Color.White
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.player_subtitle_position_action, percent),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun SubtitlePositionDialog(
    offsetDp: Int,
    percent: Int,
    onOffsetChange: (Int) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.player_subtitle_position)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.player_subtitle_position_value, percent),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Slider(
                    value = offsetDp.toFloat(),
                    onValueChange = { onOffsetChange(it.roundToInt()) },
                    valueRange = 0f..220f
                )
                Text(
                    text = stringResource(R.string.player_subtitle_position_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onReset) {
                    Text(stringResource(R.string.player_subtitle_position_reset))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) {
                Text(stringResource(R.string.player_done))
            }
        }
    )
}

@Composable
private fun EpisodeListDialog(
    episodes: List<AnimeEpisode>,
    loading: Boolean,
    failed: Boolean,
    currentEpisode: Int,
    onSelect: (AnimeEpisode) -> Unit,
    onClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.player_episode_list_title)) },
        text = {
            when {
                loading -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.player_episode_list_loading))
                }
                failed || episodes.isEmpty() -> Text(
                    stringResource(R.string.player_episode_list_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> LazyColumn(
                    modifier = Modifier.heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(episodes, key = { it.number }) { episode ->
                        val current = episode.number == currentEpisode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (current) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .clickable { onSelect(episode) }
                                .padding(horizontal = 10.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.player_episode, episode.number),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (current) FontWeight.Bold else FontWeight.Normal
                            )
                            if (current) {
                                Text(
                                    text = stringResource(R.string.player_episode_current),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun PlayerTopBar(
    title: String,
    posterUrl: String?,
    episodeLabel: String?,
    quality: String,
    fileInfoLabel: String?,
    sleepRemainingMs: Long,
    pipSupported: Boolean,
    screenshotSaving: Boolean,
    onBack: () -> Unit,
    onToggleLock: () -> Unit,
    onScreenshot: () -> Unit,
    onPip: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xE6000000), Color(0x88000000), Color.Transparent)
                )
            )
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .size(40.dp)
                .background(Color.Black.copy(alpha = 0.32f), CircleShape)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.action_back),
                tint = Color.White,
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        if (posterUrl != null) {
            PosterImage(
                url = posterUrl,
                contentDescription = title,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (episodeLabel != null) {
                    Text(
                        text = episodeLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.76f),
                        maxLines = 1
                    )
                }
                if (quality.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = quality,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
                if (sleepRemainingMs > 0L) {
                    Text(
                        text = stringResource(
                            R.string.player_sleep_remaining,
                            formatTime(sleepRemainingMs)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        if (!fileInfoLabel.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = 0.12f),
                contentColor = Color.White
            ) {
                Text(
                    text = fileInfoLabel,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        PlayerIconButton(
            iconRes = R.drawable.ic_lock,
            description = stringResource(R.string.player_lock),
            onClick = onToggleLock
        )
        PlayerIconButton(
            iconRes = R.drawable.ic_screenshot,
            description = stringResource(R.string.player_screenshot),
            enabled = !screenshotSaving,
            onClick = onScreenshot
        )
        if (pipSupported) {
            PlayerIconButton(
                iconRes = R.drawable.ic_pip,
                description = stringResource(R.string.player_pip),
                onClick = onPip
            )
        }
        PlayerIconButton(
            iconRes = R.drawable.ic_more_vert,
            description = stringResource(R.string.player_settings),
            onClick = onOpenSettings
        )
    }
}

@Composable
private fun PlayerIconButton(
    iconRes: Int,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(40.dp)
            .background(Color.Black.copy(alpha = 0.26f), CircleShape)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = description,
            tint = Color.White.copy(alpha = if (enabled) 0.94f else 0.4f),
            modifier = Modifier.size(21.dp)
        )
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
        horizontalArrangement = Arrangement.spacedBy(34.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircleControl(
            iconRes = R.drawable.ic_replay_10,
            description = stringResource(R.string.player_rewind),
            size = 56,
            onClick = onRewind
        )
        CircleControl(
            iconRes = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
            description = stringResource(
                if (isPlaying) R.string.player_pause else R.string.player_play
            ),
            size = 76,
            onClick = onPlayPause
        )
        CircleControl(
            iconRes = R.drawable.ic_forward_10,
            description = stringResource(R.string.player_forward),
            size = 56,
            onClick = onForward
        )
    }
}

@Composable
private fun CircleControl(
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
private fun EndedOverlay(
    title: String,
    replayLabel: String,
    onReplay: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White
        )
        CircleControl(
            iconRes = R.drawable.ic_refresh,
            description = replayLabel,
            size = 76,
            onClick = onReplay
        )
        Text(
            text = replayLabel,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.78f)
        )
    }
}

@Composable
private fun PlayerBottomBar(
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    speed: Float,
    aspectMode: AspectMode,
    isPlaying: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    selectedTextLabel: String,
    selectedAudioLabel: String,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenSubtitles: () -> Unit,
    onOpenAudio: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onCycleAspect: () -> Unit,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color(0xAA000000), Color(0xF2000000))
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 8.dp)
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
                color = Color.White.copy(alpha = 0.72f)
            )
        }
        PlayerScrubber(
            value = positionMs.toFloat(),
            duration = durationMs.toFloat(),
            buffered = bufferedMs.toFloat(),
            onScrub = onScrub,
            onScrubFinished = onScrubFinished,
            enabled = durationMs > 0L,
            contentDescription = stringResource(R.string.player_seek_position),
            activeColor = MaterialTheme.colorScheme.primary,
            thumbColor = Color.White
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top
        ) {
            QuickAction(
                iconRes = R.drawable.ic_speed,
                label = stringResource(R.string.player_speed_label),
                value = speedLabel(speed),
                onClick = onOpenSpeed
            )
            QuickAction(
                iconRes = R.drawable.ic_subtitles,
                label = stringResource(R.string.player_subtitle_label),
                value = selectedTextLabel,
                onClick = onOpenSubtitles
            )
            QuickAction(
                iconRes = R.drawable.ic_skip_previous,
                label = stringResource(R.string.player_previous_badge),
                value = null,
                enabled = hasPrevious,
                onClick = onPrevious
            )
            QuickAction(
                iconRes = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                label = stringResource(
                    if (isPlaying) R.string.player_pause else R.string.player_play
                ),
                value = null,
                highlight = true,
                onClick = onPlayPause
            )
            QuickAction(
                iconRes = R.drawable.ic_skip_next,
                label = stringResource(R.string.player_next_badge),
                value = null,
                enabled = hasNext,
                onClick = onNext
            )
            QuickAction(
                iconRes = R.drawable.ic_audio,
                label = stringResource(R.string.player_audio_label),
                value = selectedAudioLabel,
                onClick = onOpenAudio
            )
            QuickAction(
                iconRes = R.drawable.ic_aspect_ratio,
                label = stringResource(R.string.player_aspect_ratio),
                value = stringResource(aspectMode.labelRes()),
                onClick = onCycleAspect
            )
            QuickAction(
                iconRes = if (fullscreen) {
                    R.drawable.ic_fullscreen_exit
                } else {
                    R.drawable.ic_fullscreen
                },
                label = stringResource(
                    if (fullscreen) {
                        R.string.player_exit_fullscreen
                    } else {
                        R.string.player_fullscreen
                    }
                ),
                value = null,
                onClick = onToggleFullscreen
            )
        }
    }
}

@Composable
private fun RowScope.QuickAction(
    iconRes: Int,
    label: String,
    value: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlight: Boolean = false
) {
    val tint = if (enabled) Color.White.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.34f)
    Column(
        modifier = modifier
            .weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = if (highlight) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
            } else {
                Color.Transparent
            }
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier
                    .padding(if (highlight) 4.dp else 0.dp)
                    .size(if (highlight) 24.dp else 20.dp),
                tint = tint
            )
        }
        Text(
            text = label,
            fontSize = 10.sp,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (value != null) {
            Text(
                text = value,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    tint
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlayerPanel(
    isLandscape: Boolean,
    tab: PlayerTab,
    onTabChange: (PlayerTab) -> Unit,
    onClose: () -> Unit,
    tracks: Tracks?,
    trackFallback: String,
    offLabel: String,
    autoLabel: String,
    subtitlesEnabled: Boolean,
    selectedTextOption: TrackOption?,
    selectedAudioOption: TrackOption?,
    externalSubtitleName: String?,
    externalSubtitleActive: Boolean,
    externalCueCount: Int,
    subtitleSyncMs: Long,
    subtitleLoading: Boolean,
    dndActive: Boolean,
    subtitleSize: Float,
    speed: Float,
    aspectMode: AspectMode,
    sleepMinutes: Int,
    sleepRemainingMs: Long,
    pipSupported: Boolean,
    onSelectText: (TrackOption?) -> Unit,
    onDisableText: () -> Unit,
    onSelectAudio: (TrackOption?) -> Unit,
    onPickSubtitle: () -> Unit,
    onUseExternal: () -> Unit,
    onRemoveExternal: () -> Unit,
    onSubtitleSync: (Long) -> Unit,
    onSubtitleSyncReset: () -> Unit,
    onToggleDnd: () -> Unit,
    onSubtitleSize: (Float) -> Unit,
    onSpeed: (Float) -> Unit,
    onAspect: (AspectMode) -> Unit,
    onSleep: (Int) -> Unit,
    onScreenshot: () -> Unit,
    onPip: () -> Unit,
    onLock: () -> Unit
) {
    val textOptions = remember(tracks, trackFallback) {
        tracks.trackOptions(C.TRACK_TYPE_TEXT, trackFallback)
    }
    val audioOptions = remember(tracks, trackFallback) {
        tracks.trackOptions(C.TRACK_TYPE_AUDIO, trackFallback)
    }
    val shape = if (isLandscape) {
        RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
    } else {
        RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    }
    Box(modifier = Modifier.fillMaxSize()) {
        val panelModifier = if (isLandscape) {
            Modifier
                .fillMaxHeight()
                .width(342.dp)
                .align(Alignment.CenterEnd)
        } else {
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.68f)
                .align(Alignment.BottomCenter)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.48f))
                .clickable(onClick = onClose)
        )
        Surface(
            modifier = panelModifier,
            shape = shape,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.player_settings),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onClose) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.player_close_panel)
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PlayerTab.entries.forEach { item ->
                        FilterChip(
                            selected = item == tab,
                            onClick = { onTabChange(item) },
                            label = { Text(stringResource(item.labelRes())) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (tab) {
                        PlayerTab.Subtitle -> {
                            Text(
                                text = stringResource(R.string.player_panel_subtitle),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            SettingsActionRow(
                                iconRes = R.drawable.ic_subtitles,
                                label = stringResource(R.string.player_subtitle_pick),
                                onClick = onPickSubtitle
                            )
                            if (subtitleLoading) {
                                Text(
                                    text = stringResource(R.string.player_subtitle_loading),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            TrackChoiceRow(
                                label = offLabel,
                                selected = !subtitlesEnabled && !externalSubtitleActive,
                                onClick = onDisableText
                            )
                            TrackChoiceRow(
                                label = autoLabel,
                                selected = subtitlesEnabled &&
                                    !externalSubtitleActive &&
                                    selectedTextOption == null,
                                onClick = { onSelectText(null) }
                            )
                            if (textOptions.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.player_subtitle_none),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            textOptions.forEach { option ->
                                TrackChoiceRow(
                                    label = option.label,
                                    selected = subtitlesEnabled &&
                                        !externalSubtitleActive &&
                                        option.sameAs(selectedTextOption),
                                    onClick = { onSelectText(option) }
                                )
                            }
                            if (externalSubtitleName != null) {
                                Spacer(Modifier.height(4.dp))
                                TrackChoiceRow(
                                    label = stringResource(
                                        R.string.player_subtitle_external_active,
                                        externalSubtitleName
                                    ),
                                    selected = externalSubtitleActive,
                                    onClick = onUseExternal
                                )
                                Text(
                                    text = stringResource(
                                        R.string.player_subtitle_loaded_detail,
                                        externalSubtitleName,
                                        externalCueCount
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stringResource(R.string.player_subtitle_sync),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    TextButton(onClick = { onSubtitleSync(-100L) }) {
                                        Text(stringResource(R.string.player_subtitle_sync_earlier))
                                    }
                                    Text(
                                        text = formatSubtitleSync(subtitleSyncMs),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    TextButton(onClick = { onSubtitleSync(100L) }) {
                                        Text(stringResource(R.string.player_subtitle_sync_later))
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = onSubtitleSyncReset) {
                                        Text(stringResource(R.string.player_subtitle_sync_reset))
                                    }
                                    TextButton(onClick = onRemoveExternal) {
                                        Text(stringResource(R.string.player_subtitle_remove))
                                    }
                                }
                                PanelNote(stringResource(R.string.player_subtitle_sync_note))
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.player_subtitle_size),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SUBTITLE_SIZES.forEach { factor ->
                                    FilterChip(
                                        selected = subtitleSize == factor,
                                        onClick = { onSubtitleSize(factor) },
                                        label = {
                                            Text(
                                                stringResource(
                                                    when (factor) {
                                                        0.85f -> R.string.player_subtitle_size_small
                                                        1.3f -> R.string.player_subtitle_size_large
                                                        else -> R.string.player_subtitle_size_normal
                                                    }
                                                )
                                            )
                                        }
                                    )
                                }
                            }
                            PanelNote(stringResource(R.string.player_subtitle_pick_note))
                            PanelNote(stringResource(R.string.player_panel_note))
                        }
                        PlayerTab.Audio -> {
                            Text(
                                text = stringResource(R.string.player_panel_audio),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            TrackChoiceRow(
                                label = autoLabel,
                                selected = selectedAudioOption == null,
                                onClick = { onSelectAudio(null) }
                            )
                            if (audioOptions.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.player_audio_none),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            audioOptions.forEach { option ->
                                TrackChoiceRow(
                                    label = option.label,
                                    selected = option.sameAs(selectedAudioOption),
                                    onClick = { onSelectAudio(option) }
                                )
                            }
                            PanelNote(stringResource(R.string.player_panel_note))
                        }
                        PlayerTab.Settings -> {
                            Text(
                                text = stringResource(R.string.player_panel_settings),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.player_speed_label),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SPEEDS.forEach { option ->
                                    FilterChip(
                                        selected = speed == option,
                                        onClick = { onSpeed(option) },
                                        label = { Text(stringResource(R.string.player_speed_value, speedLabel(option))) }
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.player_aspect_ratio),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AspectMode.entries.forEach { option ->
                                    FilterChip(
                                        selected = aspectMode == option,
                                        onClick = { onAspect(option) },
                                        label = { Text(stringResource(option.labelRes())) }
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.player_sleep_timer),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SLEEP_PRESETS.forEach { minutes ->
                                    FilterChip(
                                        selected = sleepMinutes == minutes,
                                        onClick = { onSleep(minutes) },
                                        label = {
                                            Text(
                                                if (minutes == 0) {
                                                    stringResource(R.string.player_sleep_off)
                                                } else {
                                                    stringResource(R.string.player_sleep_value, minutes)
                                                }
                                            )
                                        }
                                    )
                                }
                            }
                            if (sleepRemainingMs > 0L) {
                                Text(
                                    text = stringResource(
                                        R.string.player_sleep_remaining,
                                        formatTime(sleepRemainingMs)
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onToggleDnd)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_bell),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.player_dnd),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = stringResource(
                                            if (dndActive) {
                                                R.string.player_dnd_on
                                            } else {
                                                R.string.player_dnd_off
                                            }
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = dndActive,
                                    onCheckedChange = { onToggleDnd() }
                                )
                            }
                            PanelNote(stringResource(R.string.player_dnd_note))
                            Text(
                                text = stringResource(R.string.player_panel_actions),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            SettingsActionRow(
                                iconRes = R.drawable.ic_screenshot,
                                label = stringResource(R.string.player_screenshot),
                                onClick = onScreenshot
                            )
                            if (pipSupported) {
                                SettingsActionRow(
                                    iconRes = R.drawable.ic_pip,
                                    label = stringResource(R.string.player_pip),
                                    onClick = onPip
                                )
                            }
                            SettingsActionRow(
                                iconRes = R.drawable.ic_lock,
                                label = stringResource(R.string.player_lock),
                                onClick = onLock
                            )
                            PanelNote(stringResource(R.string.player_panel_note))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsActionRow(
    iconRes: Int,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PanelNote(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(top = 6.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun PlayerBannerView(
    banner: PlayerBanner,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = Color.Black.copy(alpha = 0.78f),
        contentColor = Color.White
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(banner.iconRes),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = banner.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                banner.message?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
            }
        }
    }
}

@Composable
private fun LevelOverlayView(
    overlay: LevelOverlay,
    modifier: Modifier = Modifier
) {
    val label = when (overlay.kind) {
        LevelKind.BRIGHTNESS -> stringResource(R.string.player_brightness)
        LevelKind.VOLUME -> stringResource(R.string.player_volume)
    }
    val iconRes = when (overlay.kind) {
        LevelKind.BRIGHTNESS -> R.drawable.ic_brightness
        LevelKind.VOLUME -> R.drawable.ic_volume
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = Color.Black.copy(alpha = 0.78f),
        contentColor = Color.White
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.width(150.dp)) {
                Text(text = label, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(5.dp))
                LinearProgressIndicator(
                    progress = { overlay.value.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(alpha = 0.22f)
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = "${(overlay.value * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun SeekPreviewView(
    preview: SeekPreview,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = Color.Black.copy(alpha = 0.78f),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = formatTime(preview.targetMs),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = formatDelta(preview.deltaMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun UnlockCapsule(
    hint: String,
    description: String,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onUnlock),
        shape = RoundedCornerShape(50),
        color = Color.Black.copy(alpha = 0.68f),
        contentColor = Color.White
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_lock),
                contentDescription = description,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2
            )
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

private fun PlayerTab.labelRes(): Int = when (this) {
    PlayerTab.Subtitle -> R.string.player_panel_subtitle
    PlayerTab.Audio -> R.string.player_panel_audio
    PlayerTab.Settings -> R.string.player_panel_settings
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

private fun formatDelta(ms: Long): String {
    val sign = if (ms >= 0L) "+" else "-"
    return sign + formatTime(abs(ms))
}

private fun formatSubtitleSync(ms: Long): String =
    if (ms == 0L) "0 ms" else String.format(Locale.US, "%+d ms", ms)

private fun subtitleDisplayName(context: Context, uri: Uri): String {
    val queried = runCatching {
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()
    return queried?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "subtitle"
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
