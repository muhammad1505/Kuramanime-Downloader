package com.kuramanime.downloader.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.kuramanime.downloader.R

/**
 * Episode yang diminta dibuka dari notifikasi episode baru.
 *
 * [MainActivity] mengambilnya dari intent lalu meneruskannya ke `KuramaApp`
 * supaya aplikasi langsung membuka layar tautan episode tersebut.
 */
data class EpisodeTarget(
    val episodeUrl: String,
    val animeTitle: String,
    val episodeNumber: Int,
    val posterUrl: String? = null
)

sealed class KuramaDestination(
    val route: String,
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int,
    val isTopLevel: Boolean = false
) {
    data object Home : KuramaDestination("home", R.string.nav_home, R.drawable.ic_home, true)
    data object Search : KuramaDestination("search", R.string.nav_search, R.drawable.ic_search)
    data object Ongoing : KuramaDestination(
        "ongoing",
        R.string.title_ongoing,
        R.drawable.ic_fire
    )
    data object Downloads : KuramaDestination(
        "downloads",
        R.string.nav_downloads,
        R.drawable.ic_download,
        true
    )
    data object Media : KuramaDestination(
        "media",
        R.string.nav_media,
        R.drawable.ic_play,
        true
    )
    data object Subscriptions : KuramaDestination(
        "subscriptions",
        R.string.nav_subscriptions,
        R.drawable.ic_subscriptions,
        true
    )
    data object More : KuramaDestination("more", R.string.nav_more, R.drawable.ic_more)
    data object AnimeDetail : KuramaDestination(
        "anime?url={url}",
        R.string.title_anime_detail,
        R.drawable.ic_search
    )
    data object EpisodeLinks : KuramaDestination(
        "episode?url={url}&title={title}&ep={ep}&poster={poster}&anime={anime}",
        R.string.title_episode_links,
        R.drawable.ic_download
    )
    data object Player : KuramaDestination(
        "player?url={url}&title={title}&quality={quality}&page={page}&ep={ep}" +
            "&poster={poster}&anime={anime}&local={local}&size={size}",
        R.string.title_player,
        R.drawable.ic_play
    )
    data object History : KuramaDestination(
        "history",
        R.string.title_history,
        R.drawable.ic_history
    )
    data object FailedQueue : KuramaDestination(
        "failed_queue",
        R.string.title_failed,
        R.drawable.ic_failed
    )
    data object Stats : KuramaDestination("stats", R.string.title_stats, R.drawable.ic_stats)
    data object Logs : KuramaDestination("logs", R.string.title_logs, R.drawable.ic_logs)
    data object Settings : KuramaDestination(
        "settings",
        R.string.title_settings,
        R.drawable.ic_settings,
        true
    )
    data object About : KuramaDestination("about", R.string.title_about, R.drawable.ic_about)

    companion object {
        val topLevel: List<KuramaDestination> = listOf(
            Home,
            Downloads,
            Media,
            Subscriptions,
            Settings
        )

        val all: List<KuramaDestination> = listOf(
            Home,
            Search,
            Ongoing,
            Downloads,
            Media,
            Subscriptions,
            More,
            AnimeDetail,
            EpisodeLinks,
            Player,
            History,
            FailedQueue,
            Stats,
            Logs,
            Settings,
            About
        )

        fun fromRoute(route: String?): KuramaDestination? =
            all.firstOrNull { it.route == route }
    }
}
