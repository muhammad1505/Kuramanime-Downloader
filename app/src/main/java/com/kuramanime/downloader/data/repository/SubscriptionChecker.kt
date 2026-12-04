package com.kuramanime.downloader.data.repository

import com.kuramanime.downloader.data.local.entity.SubscriptionEntity
import com.kuramanime.downloader.data.local.model.SubscriptionMode
import com.kuramanime.downloader.data.log.FileLogger
import com.kuramanime.downloader.data.preferences.SettingsRepository
import com.kuramanime.downloader.data.remote.AnimeEpisode
import com.kuramanime.downloader.downloader.SubscriptionNotifications
import com.kuramanime.downloader.downloader.SubscriptionUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Ringkasan satu kali pengecekan episode baru. */
data class SubscriptionCheckResult(
    val checked: Int = 0,
    val animeWithNewEpisodes: Int = 0,
    val newEpisodes: Int = 0,
    val queuedDownloads: Int = 0
)

/**
 * Memeriksa episode baru pada anime langganan, lalu menjalankan aksi sesuai
 * [SubscriptionMode]: notifikasi saja atau sekaligus mengunduhnya.
 *
 * Pengecekan biasa dibatasi satu kali per interval pengaturan (bawaan 3 jam)
 * agar pembukaan aplikasi berulang tidak membanjiri situs sumber. Pengecekan manual
 * ([force]) mengabaikan batas tersebut. Waktu percobaan dicatat sebelum
 * jaringan dipakai, supaya kegagalan tidak memicu percobaan beruntun.
 */
class SubscriptionChecker(
    private val subscriptions: SubscriptionRepository,
    private val animeRepository: AnimeRepository,
    private val downloads: DownloadRepository,
    private val settingsRepository: SettingsRepository,
    private val notifications: SubscriptionNotifications,
    private val logger: FileLogger
) {
    private val mutex = Mutex()

    /**
     * `null` berarti dilewati karena batas interval belum terlewati.
     *
     * [notificationsOnly] dipakai pengecekan latar belakang: hanya langganan
     * bermode Notifikasi yang diproses, karena memulai unduhan dari latar
     * belakang dibatasi Android. Langganan Otomatis menunggu aplikasi dibuka.
     */
    suspend fun check(
        force: Boolean = false,
        notificationsOnly: Boolean = false
    ): SubscriptionCheckResult? = mutex.withLock<SubscriptionCheckResult?> {
        val settings = settingsRepository.settings.first()
        val now = System.currentTimeMillis()
        val minIntervalMs = settings.subscriptionIntervalHours * HOUR_MS
        if (!force && now - settings.lastSubscriptionCheck < minIntervalMs) {
            return@withLock null
        }
        settingsRepository.setLastSubscriptionCheck(now)

        val active = subscriptions.activeForCheck().filter { subscription ->
            !notificationsOnly || subscription.mode == SubscriptionMode.NOTIFY
        }
        if (active.isEmpty()) {
            return@withLock SubscriptionCheckResult()
        }

        var withNew = 0
        var newCount = 0
        var queued = 0
        val updates = mutableListOf<SubscriptionUpdate>()

        for (subscription in active) {
            val episodes = try {
                animeRepository.animeDetail(subscription.animeUrl).episodes
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                logger.warn(TAG, "Gagal memeriksa \"${subscription.animeTitle}\": ${error.message}")
                continue
            }

            val newest = episodes.maxOfOrNull { it.number }?.toDouble() ?: continue
            if (newest <= subscription.lastEpisode) {
                continue
            }
            val fresh = episodes.filter { it.number > subscription.lastEpisode }
            val newestEpisode = fresh.maxByOrNull { it.number } ?: continue
            withNew++
            newCount += fresh.size

            val queuedHere = if (subscription.mode == SubscriptionMode.AUTO) {
                queueDownloads(subscription, fresh)
            } else {
                0
            }
            queued += queuedHere
            updates += SubscriptionUpdate(
                animeTitle = subscription.animeTitle,
                animeUrl = subscription.animeUrl,
                newEpisodeCount = fresh.size,
                newestEpisode = newestEpisode,
                queued = queuedHere
            )
            subscriptions.setLastEpisode(subscription.id, newest)
            logger.info(
                TAG,
                "\"${subscription.animeTitle}\": ${fresh.size} episode baru s.d. ${fresh.last().number}"
            )
        }

        if (updates.isNotEmpty() && settings.notificationsEnabled) {
            notifications.notifyNewEpisodes(updates)
        }

        val result = SubscriptionCheckResult(
            checked = active.size,
            animeWithNewEpisodes = withNew,
            newEpisodes = newCount,
            queuedDownloads = queued
        )
        logger.info(
            TAG,
            "Pengecekan ${active.size} langganan: $newCount episode baru, $queued masuk antrean"
        )
        result
    }

    private suspend fun queueDownloads(
        subscription: SubscriptionEntity,
        episodes: List<AnimeEpisode>
    ): Int {
        val selected = if (subscription.maxNewEpisodes > 0) {
            episodes.takeLast(subscription.maxNewEpisodes)
        } else {
            episodes
        }
        var queued = 0
        for (episode in selected) {
            val mirrors = try {
                animeRepository.episodeMirrors(episode.url)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                logger.warn(TAG, "Gagal memuat mirror episode ${episode.number}: ${error.message}")
                continue
            }
            val playable = mirrors.filter { it.url != null }
            val mirror = playable.firstOrNull { mirror ->
                subscription.quality?.equals(mirror.quality, ignoreCase = true) == true
            } ?: playable.firstOrNull() ?: continue
            val url = mirror.url ?: continue

            try {
                downloads.enqueue(
                    DownloadRequest(
                        animeTitle = subscription.animeTitle,
                        episode = episode.number.toDouble(),
                        quality = mirror.quality,
                        source = mirror.label,
                        url = url,
                        episodeUrl = episode.url
                    )
                )
                queued++
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                logger.warn(TAG, "Gagal mengantre episode ${episode.number}: ${error.message}")
            }
        }
        return queued
    }

    private companion object {
        const val TAG = "Langganan"
        const val HOUR_MS = 60 * 60 * 1000L
    }
}
