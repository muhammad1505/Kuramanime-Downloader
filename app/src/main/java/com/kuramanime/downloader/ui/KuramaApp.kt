package com.kuramanime.downloader.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.local.entity.DownloadEntity
import com.kuramanime.downloader.data.local.entity.WatchProgressEntity
import com.kuramanime.downloader.ui.components.UpdateAvailableDialog
import com.kuramanime.downloader.ui.navigation.EpisodeTarget
import com.kuramanime.downloader.ui.navigation.KuramaDestination
import com.kuramanime.downloader.ui.screens.about.AboutScreen
import com.kuramanime.downloader.ui.screens.anime.AnimeDetailScreen
import com.kuramanime.downloader.ui.screens.downloads.DownloadsScreen
import com.kuramanime.downloader.ui.screens.episode.EpisodeLinksScreen
import com.kuramanime.downloader.ui.screens.failed.FailedQueueScreen
import com.kuramanime.downloader.ui.screens.history.HistoryScreen
import com.kuramanime.downloader.ui.screens.home.HomeScreen
import com.kuramanime.downloader.ui.screens.logs.LogsScreen
import com.kuramanime.downloader.ui.screens.media.MediaScreen
import com.kuramanime.downloader.ui.screens.more.MoreScreen
import com.kuramanime.downloader.ui.screens.ongoing.OngoingScreen
import com.kuramanime.downloader.ui.screens.player.PlayerScreen
import com.kuramanime.downloader.ui.screens.search.SearchScreen
import com.kuramanime.downloader.ui.screens.settings.SettingsScreen
import com.kuramanime.downloader.ui.screens.stats.StatsScreen
import com.kuramanime.downloader.ui.screens.subscriptions.SubscriptionsScreen
import com.kuramanime.downloader.ui.screens.update.UpdateViewModel
import com.kuramanime.downloader.ui.viewmodel.AppViewModelProvider
import kotlinx.coroutines.launch

private val BRAND_LOGO_SIZE = 38.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KuramaApp(
    container: AppContainer,
    pendingEpisode: EpisodeTarget? = null,
    onPendingEpisodeHandled: () -> Unit = {}
) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val updateViewModel: UpdateViewModel = viewModel(
        factory = AppViewModelProvider.update(container)
    )
    val updateState by updateViewModel.uiState.collectAsStateWithLifecycle()
    val backStack by navController.currentBackStack.collectAsState()
    val currentDestination = KuramaDestination.fromRoute(backStack.lastOrNull()?.destination?.route)
    val isHome = currentDestination?.route == KuramaDestination.Home.route
    val isPlayer = currentDestination?.route == KuramaDestination.Player.route
    // Bottom bar tetap tampil di layar turunan agar pengguna bisa berpindah
    // tab tanpa harus menekan kembali berulang kali. Hanya pemutar yang tampil
    // penuh karena kontrol video memakai seluruh layar.
    val showBottomBar = !isPlayer

    // Tab aktif mengikuti layar tingkat atas terakhir pada back stack, sehingga
    // layar turunan (detail episode, pemutar, Log, ...) tetap menandai tab
    // asalnya dan tidak dipaksa ke Beranda.
    val selectedTab = backStack.asReversed().firstNotNullOfOrNull { entry ->
        KuramaDestination.topLevel.firstOrNull { it.route == entry.destination.route }
    }

    fun navigate(destination: KuramaDestination) {
        if (destination.isTopLevel) {
            // Setiap ketukan tab membuka layar utama tab itu, bukan layar turunan
            // terakhir yang tersimpan (mis. Pengaturan -> Log).
            navController.navigate(destination.route) {
                popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
                launchSingleTop = true
            }
        } else {
            navController.navigate(destination.route) { launchSingleTop = true }
        }
    }

    fun openAnime(animeUrl: String) {
        navController.navigate("anime?url=${Uri.encode(animeUrl)}") {
            launchSingleTop = true
        }
    }

    fun openEpisode(
        episodeUrl: String,
        animeTitle: String,
        episodeNumber: Int,
        posterUrl: String? = null,
        animeUrl: String? = null,
        autoPlay: Boolean = false,
        preferredQuality: String = "",
        preferredMirror: String = ""
    ) {
        navController.navigate(
            "episode?url=${Uri.encode(episodeUrl)}" +
                "&title=${Uri.encode(animeTitle)}&ep=$episodeNumber" +
                (posterUrl?.takeIf { it.isNotBlank() }
                    ?.let { "&poster=${Uri.encode(it)}" }
                    ?: "") +
                (animeUrl?.takeIf { it.isNotBlank() }
                    ?.let { "&anime=${Uri.encode(it)}" }
                    ?: "") +
                "&autoplay=${if (autoPlay) 1 else 0}" +
                "&quality=${Uri.encode(preferredQuality)}" +
                "&mirror=${Uri.encode(preferredMirror)}"
        ) {
            launchSingleTop = true
        }
    }

    fun openPlayer(
        url: String,
        animeTitle: String,
        episodeNumber: Int,
        quality: String = "",
        resumeKey: String = "",
        posterUrl: String? = null,
        animeUrl: String? = null,
        isLocal: Boolean = false,
        fileSizeBytes: Long = 0L,
        mirrorLabel: String = "",
        downloadId: Long = 0L,
        replaceCurrentPlayer: Boolean = false
    ) {
        // Ingat server yang dipakai agar melanjutkan tontonan dan episode
        // berikutnya tidak perlu memilih mirror lagi.
        if (!isLocal && resumeKey.isNotBlank()) {
            container.playbackSources.saveAsync(resumeKey, url, quality, mirrorLabel)
        }
        navController.navigate(
            "player?url=${Uri.encode(url)}" +
                "&title=${Uri.encode(animeTitle)}" +
                "&quality=${Uri.encode(quality)}" +
                "&page=${Uri.encode(resumeKey)}" +
                "&ep=$episodeNumber" +
                "&poster=${Uri.encode(posterUrl.orEmpty())}" +
                "&anime=${Uri.encode(animeUrl.orEmpty())}" +
                "&local=${if (isLocal) 1 else 0}" +
                "&size=$fileSizeBytes" +
                "&mirror=${Uri.encode(mirrorLabel)}" +
                "&download=$downloadId"
        ) {
            if (replaceCurrentPlayer) {
                popUpTo(KuramaDestination.Player.route) { inclusive = true }
            }
            launchSingleTop = true
        }
    }

    fun resumeProgress(progress: WatchProgressEntity) {
        val uri = progress.videoUri
        val isLocal = uri.startsWith("content://") ||
            uri.startsWith("file://") ||
            uri.startsWith("/")
        val episodeNumber = progress.episode?.toInt() ?: 0
        if (isLocal) {
            openPlayer(
                url = uri,
                animeTitle = progress.animeTitle,
                episodeNumber = episodeNumber,
                resumeKey = uri,
                posterUrl = progress.posterUrl,
                isLocal = true
            )
        } else {
            // Halaman episode membawa URL anime induk; turunkan lagi agar panel
            // daftar episode di pemutar tetap terisi saat melanjutkan tontonan.
            val derivedAnimeUrl = uri.substringBefore("/episode/", "")
                .takeIf { it.isNotBlank() && it != uri }
            scope.launch {
                val source = container.playbackSources.source(uri)
                if (source != null) {
                    // Langsung ke pemutar pada posisi tersimpan; halaman tautan
                    // hanya dibuka bila server terakhir belum pernah tercatat.
                    openPlayer(
                        url = source.url,
                        animeTitle = progress.animeTitle,
                        episodeNumber = episodeNumber,
                        quality = source.quality,
                        resumeKey = uri,
                        posterUrl = progress.posterUrl,
                        animeUrl = derivedAnimeUrl,
                        mirrorLabel = source.mirror
                    )
                } else {
                    openEpisode(
                        episodeUrl = uri,
                        animeTitle = progress.animeTitle,
                        episodeNumber = episodeNumber,
                        posterUrl = progress.posterUrl,
                        animeUrl = derivedAnimeUrl
                    )
                }
            }
        }
    }

    fun playDownload(download: DownloadEntity, uri: String) {
        container.logger.info(
            "Media",
            "Memutar unduhan ${download.fileName} dari $uri"
        )
        openPlayer(
            url = uri,
            animeTitle = download.animeTitle,
            episodeNumber = download.episode?.toInt() ?: 0,
            quality = download.quality.orEmpty(),
            resumeKey = uri,
            posterUrl = download.posterUrl,
            isLocal = true,
            fileSizeBytes = download.totalBytes ?: 0L,
            downloadId = download.id
        )
    }

    /** Memutar berkas yang ditemukan langsung dari folder akses penyimpanan. */
    fun playStorageFile(uri: String, title: String, posterUrl: String?, sizeBytes: Long) {
        container.logger.info("Media", "Memutar berkas folder $title dari $uri")
        openPlayer(
            url = uri,
            animeTitle = title,
            episodeNumber = 0,
            resumeKey = uri,
            posterUrl = posterUrl,
            isLocal = true,
            fileSizeBytes = sizeBytes
        )
    }

    // Notifikasi episode baru membawa satu episode tertentu. Tab Langganan
    // ditaruh di bawahnya supaya tombol kembali mengarah ke daftar langganan,
    // bukan langsung keluar aplikasi.
    LaunchedEffect(pendingEpisode) {
        val target = pendingEpisode ?: return@LaunchedEffect
        navController.navigate(KuramaDestination.Subscriptions.route) {
            popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
            launchSingleTop = true
        }
        openEpisode(
            target.episodeUrl,
            target.animeTitle,
            target.episodeNumber,
            target.posterUrl
        )
        onPendingEpisodeHandled()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = if (isPlayer) {
            WindowInsets(0, 0, 0, 0)
        } else {
            ScaffoldDefaults.contentWindowInsets
        },
        topBar = {
            if (!isPlayer) {
                TopAppBar(
                    title = {
                        if (isHome) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = painterResource(R.drawable.brand_logo),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(BRAND_LOGO_SIZE)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = stringResource(R.string.app_brand_name),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        fontStyle = FontStyle.Italic
                                    )
                                    Text(
                                        text = stringResource(R.string.app_brand_subtitle),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontStyle = FontStyle.Italic,
                                        letterSpacing = 1.2.sp
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = stringResource(
                                    currentDestination?.titleRes ?: R.string.app_name
                                ),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    navigationIcon = {
                        if (currentDestination != null && !currentDestination.isTopLevel) {
                            IconButton(onClick = { navController.navigateUp() }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_arrow_back),
                                    contentDescription = stringResource(R.string.action_back)
                                )
                            }
                        }
                    },
                    actions = {
                        // Aksi app bar disamakan untuk semua tab utama supaya
                        // menu Lainnya selalu bisa dibuka dari layar mana pun.
                        val destination = currentDestination
                        if (destination != null && destination.isTopLevel) {
                            val showSearch = destination.route in setOf(
                                KuramaDestination.Home.route,
                                KuramaDestination.Downloads.route,
                                KuramaDestination.Media.route,
                                KuramaDestination.Subscriptions.route
                            )
                            if (showSearch) {
                                IconButton(onClick = { navigate(KuramaDestination.Search) }) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_search),
                                        contentDescription = stringResource(R.string.nav_search)
                                    )
                                }
                            }
                            IconButton(onClick = { navigate(KuramaDestination.More) }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_more_vert),
                                    contentDescription = stringResource(R.string.action_more)
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        },
        bottomBar = {
            if (showBottomBar) {
                Column {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                    )
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        KuramaDestination.topLevel.forEach { destination ->
                            NavigationBarItem(
                                selected = selectedTab?.route == destination.route,
                                onClick = { navigate(destination) },
                                icon = {
                                    Icon(
                                        painter = painterResource(destination.iconRes),
                                        contentDescription = null
                                    )
                                },
                                label = { Text(stringResource(destination.titleRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = Color.Transparent,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = KuramaDestination.Home.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(KuramaDestination.Home.route) {
                HomeScreen(
                    container = container,
                    onNavigate = { navigate(it) },
                    onOpenAnime = { animeUrl -> openAnime(animeUrl) },
                    onContinueWatching = ::resumeProgress
                )
            }
            composable(KuramaDestination.Search.route) {
                SearchScreen(
                    container = container,
                    onOpenAnime = { animeUrl -> openAnime(animeUrl) }
                )
            }
            composable(KuramaDestination.Ongoing.route) {
                OngoingScreen(
                    container = container,
                    onOpenAnime = { animeUrl -> openAnime(animeUrl) }
                )
            }
            composable(
                route = KuramaDestination.AnimeDetail.route,
                arguments = listOf(navArgument("url") { type = NavType.StringType })
            ) { entry ->
                AnimeDetailScreen(
                    container = container,
                    animeUrl = entry.arguments?.getString("url").orEmpty(),
                    onOpenEpisode = { episode, title, posterUrl, detailUrl ->
                        openEpisode(episode.url, title, episode.number, posterUrl, detailUrl)
                    }
                )
            }
            composable(
                route = KuramaDestination.EpisodeLinks.route,
                arguments = listOf(
                    navArgument("url") { type = NavType.StringType },
                    navArgument("title") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("ep") {
                        type = NavType.StringType
                        defaultValue = "0"
                    },
                    navArgument("poster") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("anime") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("autoplay") {
                        type = NavType.StringType
                        defaultValue = "0"
                    },
                    navArgument("quality") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("mirror") {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { entry ->
                val episodeAnimeTitle = entry.arguments?.getString("title").orEmpty()
                val episodePageUrl = entry.arguments?.getString("url").orEmpty()
                val episodeNumber = entry.arguments?.getString("ep")?.toIntOrNull() ?: 0
                val posterUrl = entry.arguments?.getString("poster")?.takeIf { it.isNotBlank() }
                val animeUrl = entry.arguments?.getString("anime")?.takeIf { it.isNotBlank() }
                val autoPlay = entry.arguments?.getString("autoplay") == "1"
                val preferredQuality = entry.arguments?.getString("quality").orEmpty()
                val preferredMirror = entry.arguments?.getString("mirror").orEmpty()
                EpisodeLinksScreen(
                    container = container,
                    episodeUrl = episodePageUrl,
                    animeTitle = episodeAnimeTitle,
                    episodeNumber = episodeNumber,
                    posterUrl = posterUrl,
                    autoPlay = autoPlay,
                    preferredQuality = preferredQuality,
                    preferredMirror = preferredMirror,
                    onPlay = { mirror ->
                        mirror.url?.let { streamUrl ->
                            openPlayer(
                                url = streamUrl,
                                animeTitle = episodeAnimeTitle,
                                episodeNumber = episodeNumber,
                                quality = mirror.quality,
                                resumeKey = episodePageUrl,
                                posterUrl = posterUrl,
                                animeUrl = animeUrl,
                                mirrorLabel = mirror.label,
                                replaceCurrentPlayer = autoPlay
                            )
                        }
                    }
                )
            }
            composable(
                route = KuramaDestination.Player.route,
                arguments = listOf(
                    navArgument("url") { type = NavType.StringType },
                    navArgument("title") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("quality") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("page") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("ep") {
                        type = NavType.StringType
                        defaultValue = "0"
                    },
                    navArgument("poster") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("anime") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("local") {
                        type = NavType.StringType
                        defaultValue = "0"
                    },
                    navArgument("size") {
                        type = NavType.StringType
                        defaultValue = "0"
                    },
                    navArgument("mirror") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("download") {
                        type = NavType.StringType
                        defaultValue = "0"
                    }
                )
            ) { entry ->
                val playerAnimeUrl = entry.arguments?.getString("anime").orEmpty()
                val playerTitle = entry.arguments?.getString("title").orEmpty()
                val playerPoster = entry.arguments?.getString("poster").orEmpty()
                val playerQuality = entry.arguments?.getString("quality").orEmpty()
                val playerMirror = entry.arguments?.getString("mirror").orEmpty()
                PlayerScreen(
                    url = entry.arguments?.getString("url").orEmpty(),
                    title = playerTitle,
                    quality = playerQuality,
                    resumeKey = entry.arguments?.getString("page").orEmpty(),
                    episodeNumber = entry.arguments?.getString("ep")?.toIntOrNull() ?: 0,
                    posterUrl = playerPoster,
                    animeUrl = playerAnimeUrl,
                    isLocal = entry.arguments?.getString("local") == "1",
                    fileSizeBytes = entry.arguments?.getString("size")?.toLongOrNull() ?: 0L,
                    mirrorLabel = playerMirror,
                    downloadId = entry.arguments?.getString("download")?.toLongOrNull() ?: 0L,
                    positions = container.playbackPositions,
                    playbackSources = container.playbackSources,
                    watchProgress = container.watchProgressRepository,
                    smartStorage = container.smartStorageManager,
                    resolver = container.mediaResolver,
                    animeRepository = container.animeRepository,
                    logger = container.logger,
                    onPlayEpisode = { episode ->
                        // Episode berikutnya memakai server dan kualitas yang
                        // sama; bila tidak tersedia, layar tautan memilih
                        // server playable tercepat lalu langsung memutar.
                        openEpisode(
                            episodeUrl = episode.url,
                            animeTitle = playerTitle,
                            episodeNumber = episode.number,
                            posterUrl = playerPoster.takeIf { it.isNotBlank() },
                            animeUrl = playerAnimeUrl,
                            autoPlay = true,
                            preferredQuality = playerQuality,
                            preferredMirror = playerMirror
                        )
                    },
                    onBack = { navController.navigateUp() }
                )
            }
            composable(KuramaDestination.Downloads.route) {
                DownloadsScreen(
                    container = container,
                    onPlayDownload = ::playDownload
                )
            }
            composable(KuramaDestination.Media.route) {
                MediaScreen(
                    container = container,
                    onPlayDownload = ::playDownload,
                    onPlayFile = ::playStorageFile,
                    onContinueWatching = ::resumeProgress
                )
            }
            composable(KuramaDestination.Subscriptions.route) {
                SubscriptionsScreen(container = container)
            }
            composable(KuramaDestination.More.route) {
                MoreScreen(
                    container = container,
                    onNavigate = { navigate(it) },
                    updateState = updateState,
                    onCheckUpdate = updateViewModel::checkManually
                )
            }
            composable(KuramaDestination.History.route) { HistoryScreen(container = container) }
            composable(KuramaDestination.FailedQueue.route) {
                FailedQueueScreen(container = container)
            }
            composable(KuramaDestination.Stats.route) { StatsScreen(container = container) }
            composable(KuramaDestination.Logs.route) { LogsScreen(container = container) }
            composable(KuramaDestination.Settings.route) {
                SettingsScreen(
                    container = container,
                    onNavigate = { navigate(it) },
                    updateState = updateState,
                    onCheckUpdate = updateViewModel::checkManually,
                    onAutoUpdateChange = updateViewModel::setAutoUpdateCheck
                )
            }
            composable(KuramaDestination.About.route) {
                AboutScreen(logFilePath = container.logRepository.logFilePath)
            }
        }
    }

    val availableRelease = updateState.latest
    if (availableRelease != null && updateState.showDialog) {
        UpdateAvailableDialog(
            release = availableRelease,
            state = updateState,
            onOpenRelease = {
                // APK tidak diunduh/dipasang oleh aplikasi; halaman rilis
                // dibuka di peramban agar sistem yang menangani pemasangan.
                val url = availableRelease.pageUrl
                    .takeIf { it.isNotBlank() }
                    ?: availableRelease.downloadUrl
                if (url != null) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }
            },
            onDismiss = updateViewModel::dismissDialog
        )
    }
}
