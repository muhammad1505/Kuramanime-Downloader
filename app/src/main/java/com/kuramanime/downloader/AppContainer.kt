package com.kuramanime.downloader

import android.content.Context
import com.kuramanime.downloader.data.backup.BackupManager
import com.kuramanime.downloader.data.local.KuramaDatabase
import com.kuramanime.downloader.data.log.FileLogger
import com.kuramanime.downloader.data.log.LogRepository
import com.kuramanime.downloader.data.preferences.PlaybackPositionStore
import com.kuramanime.downloader.data.preferences.PlaybackSourceStore
import com.kuramanime.downloader.data.preferences.SettingsRepository
import com.kuramanime.downloader.data.remote.EpisodeLinkCache
import com.kuramanime.downloader.data.remote.EpisodeLinkLoader
import com.kuramanime.downloader.data.remote.KuramaHttpClient
import com.kuramanime.downloader.data.remote.MediaResolver
import com.kuramanime.downloader.data.repository.AnimeRepository
import com.kuramanime.downloader.data.repository.DashboardRepository
import com.kuramanime.downloader.data.repository.DownloadRepository
import com.kuramanime.downloader.data.repository.HistoryRepository
import com.kuramanime.downloader.data.repository.PosterBackfill
import com.kuramanime.downloader.data.repository.SubscriptionChecker
import com.kuramanime.downloader.data.repository.SubscriptionRepository
import com.kuramanime.downloader.data.repository.WatchProgressRepository
import com.kuramanime.downloader.data.smartstorage.SmartStorageManager
import com.kuramanime.downloader.data.smartstorage.WatchedFileStore
import com.kuramanime.downloader.data.update.UpdateChecker
import com.kuramanime.downloader.data.update.UpdateInstaller
import com.kuramanime.downloader.downloader.DownloadEngine
import com.kuramanime.downloader.downloader.DownloadStorage
import com.kuramanime.downloader.downloader.SubscriptionNotifications
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val logger = FileLogger(appContext)
    val database = KuramaDatabase.create(appContext)
    val settingsRepository = SettingsRepository(appContext)
    val playbackPositions = PlaybackPositionStore(appContext)
    val playbackSources = PlaybackSourceStore(appContext)
    val httpClient = KuramaHttpClient(logger = logger)
    /**
     * Transfer berkas besar tidak boleh memakai `callTimeout` 60 detik milik
     * klien halaman: unduhan 100 MB+ akan selalu diputus tepat satu menit.
     * Timeout di sini hanya untuk koneksi dan jeda antar-baca.
     */
    private val downloadClient = httpClient.client.newBuilder()
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        .writeTimeout(5, TimeUnit.MINUTES)
        .build()
    val updateChecker = UpdateChecker(
        client = httpClient.client.newBuilder()
            .callTimeout(20, TimeUnit.SECONDS)
            .build(),
        logger = logger
    )
    val updateInstaller = UpdateInstaller(
        context = appContext,
        client = downloadClient,
        logger = logger
    )
    val episodeLinkLoader = EpisodeLinkLoader(httpClient)
    val mediaResolver = MediaResolver(httpClient.client, logger)
    val animeRepository = AnimeRepository(
        http = httpClient,
        linkLoader = episodeLinkLoader,
        logger = logger,
        linkCache = EpisodeLinkCache()
    )
    val downloadEngine = DownloadEngine(
        context = appContext,
        client = downloadClient,
        downloadDao = database.downloadDao(),
        historyDao = database.historyDao(),
        settingsRepository = settingsRepository,
        logger = logger,
        resolver = mediaResolver,
        resolveMirrors = { episodeUrl -> animeRepository.episodeMirrors(episodeUrl) }
    )
    val downloadRepository = DownloadRepository(database.downloadDao(), downloadEngine)
    val downloadStorage = DownloadStorage(appContext, logger)
    val historyRepository = HistoryRepository(database.historyDao())
    val smartStorageManager = SmartStorageManager(
        store = WatchedFileStore(appContext),
        storage = downloadStorage,
        downloads = downloadRepository,
        history = historyRepository,
        settings = settingsRepository,
        logger = logger
    )
    val subscriptionRepository = SubscriptionRepository(database.subscriptionDao())
    val subscriptionNotifications = SubscriptionNotifications(appContext)
    val subscriptionChecker = SubscriptionChecker(
        subscriptions = subscriptionRepository,
        animeRepository = animeRepository,
        downloads = downloadRepository,
        settingsRepository = settingsRepository,
        notifications = subscriptionNotifications,
        logger = logger
    )
    val posterBackfill = PosterBackfill(
        downloadDao = database.downloadDao(),
        historyDao = database.historyDao(),
        animeRepository = animeRepository,
        logger = logger
    )
    val watchProgressRepository = WatchProgressRepository(database.watchProgressDao())
    val dashboardRepository = DashboardRepository(
        subscriptionDao = database.subscriptionDao(),
        downloadDao = database.downloadDao(),
        historyDao = database.historyDao()
    )
    val logRepository = LogRepository(appContext, logger)
    val backupManager = BackupManager(
        context = appContext,
        subscriptionDao = database.subscriptionDao(),
        settingsRepository = settingsRepository
    )
}
