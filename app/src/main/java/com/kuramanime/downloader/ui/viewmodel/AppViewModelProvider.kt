package com.kuramanime.downloader.ui.viewmodel

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kuramanime.downloader.AppContainer
import com.kuramanime.downloader.ui.screens.anime.AnimeDetailViewModel
import com.kuramanime.downloader.ui.screens.downloads.DownloadsViewModel
import com.kuramanime.downloader.ui.screens.episode.EpisodeLinksViewModel
import com.kuramanime.downloader.ui.screens.failed.FailedQueueViewModel
import com.kuramanime.downloader.ui.screens.history.HistoryViewModel
import com.kuramanime.downloader.ui.screens.home.HomeViewModel
import com.kuramanime.downloader.ui.screens.logs.LogsViewModel
import com.kuramanime.downloader.ui.screens.media.MediaViewModel
import com.kuramanime.downloader.ui.screens.more.MoreViewModel
import com.kuramanime.downloader.ui.screens.ongoing.OngoingViewModel
import com.kuramanime.downloader.ui.screens.search.SearchViewModel
import com.kuramanime.downloader.ui.screens.settings.SettingsViewModel
import com.kuramanime.downloader.ui.screens.stats.StatsViewModel
import com.kuramanime.downloader.ui.screens.subscriptions.SubscriptionsViewModel
import com.kuramanime.downloader.ui.screens.update.UpdateViewModel

object AppViewModelProvider {
    fun home(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            HomeViewModel(
                dashboardRepository = container.dashboardRepository,
                animeRepository = container.animeRepository,
                watchProgressRepository = container.watchProgressRepository
            )
        }
    }

    fun search(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { SearchViewModel(container.animeRepository) }
    }

    fun ongoing(
        container: AppContainer,
        fallbackError: String
    ): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            OngoingViewModel(
                repository = container.animeRepository,
                fallbackError = fallbackError
            )
        }
    }

    fun animeDetail(container: AppContainer, animeUrl: String): ViewModelProvider.Factory =
        viewModelFactory {
            initializer {
                AnimeDetailViewModel(
                    repository = container.animeRepository,
                    subscriptions = container.subscriptionRepository,
                    downloads = container.downloadRepository,
                    history = container.historyRepository,
                    animeUrl = animeUrl
                )
            }
        }

    fun episodeLinks(
        container: AppContainer,
        episodeUrl: String,
        animeTitle: String,
        episodeNumber: Int,
        posterUrl: String? = null,
        autoPlay: Boolean = false,
        preferredQuality: String = "",
        preferredMirror: String = ""
    ): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            EpisodeLinksViewModel(
                repository = container.animeRepository,
                downloads = container.downloadRepository,
                resolver = container.mediaResolver,
                animeTitle = animeTitle.ifBlank { episodeUrl },
                episodeNumber = episodeNumber,
                episodeUrl = episodeUrl,
                posterUrl = posterUrl,
                autoPlay = autoPlay,
                preferredQuality = preferredQuality,
                preferredMirror = preferredMirror
            )
        }
    }

    fun downloads(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            DownloadsViewModel(
                repository = container.downloadRepository,
                storage = container.downloadStorage,
                logger = container.logger
            )
        }
    }

    fun media(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            MediaViewModel(
                downloads = container.downloadRepository,
                watchProgress = container.watchProgressRepository,
                settingsRepository = container.settingsRepository,
                storage = container.downloadStorage,
                logger = container.logger
            )
        }
    }

    fun subscriptions(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            SubscriptionsViewModel(
                repository = container.subscriptionRepository,
                checker = container.subscriptionChecker,
                settingsRepository = container.settingsRepository
            )
        }
    }

    fun history(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { HistoryViewModel(container.historyRepository) }
    }

    fun failedQueue(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { FailedQueueViewModel(container.downloadRepository) }
    }

    fun stats(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { StatsViewModel(container.dashboardRepository) }
    }

    fun settings(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { SettingsViewModel(container.settingsRepository) }
    }

    fun logs(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { LogsViewModel(container.logRepository) }
    }

    fun more(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer { MoreViewModel(container.backupManager) }
    }

    fun update(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            UpdateViewModel(
                checker = container.updateChecker,
                installer = container.updateInstaller,
                settingsRepository = container.settingsRepository,
                logger = container.logger
            )
        }
    }
}
