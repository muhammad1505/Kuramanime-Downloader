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
            val detail = try {
                animeRepository.animeDetail(subscription.animeUrl)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                logger.warn(TAG, "Gagal memeriksa \"${subscription.animeTitle}\": ${error.message}")
                continue
            }
            if (subscription.posterUrl.isNullOrBlank() && !detail.posterUrl.isNullOrBlank()) {
                // Langganan dari versi lama belum menyimpan sampul; lengkapi
                // diam-diam supaya daftar dan unduhan otomatis ikut punya cover.
                runCatching { subscriptions.setPoster(subscription.id, detail.posterUrl) }
            }
            val episodes = detail.episodes

            val newest = episodes.maxOfOrNull { it.number }?.toDouble() ?: continue
            if (newest <= subscription.lastEpisode) {
                continue
            }
            val fresh = episodes.filter { it.number > subscription.lastEpisode }
            val newestEpisode = fresh.maxByOrNull { it.number } ?: continue
            withNew++
            newCount += fresh.size
            // Langganan lama belum punya poster; detail yang baru dimuat
            // menjadi sumber gambar untuk antrean dan notifikasi. String kosong
            // juga harus jatuh ke detail, bukan dianggap sudah terisi.
            val posterUrl = subscription.posterUrl?.takeIf { it.isNotBlank() }
                ?: detail.posterUrl

            val queuedHere = if (subscription.mode == SubscriptionMode.AUTO) {
                queueDownloads(
                    subscription = subscription.copy(posterUrl = posterUrl),
                    episodes = fresh,
                    defaultQuality = settings.defaultQuality,
                    defaultSource = settings.defaultSource
                )
            } else {
                0
            }
            queued += queuedHere
            updates += SubscriptionUpdate(
                animeTitle = subscription.animeTitle,
                animeUrl = subscription.animeUrl,
                newEpisodeCount = fresh.size,
                newestEpisode = newestEpisode,
                posterUrl = posterUrl,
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
        episodes: List<AnimeEpisode>,
        defaultQuality: String?,
        defaultSource: String?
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
            val wantedQuality = subscription.quality ?: defaultQuality
            val wantedSource = subscription.source ?: defaultSource
            val mirror = playable.firstOrNull { candidate ->
                qualityMatches(candidate.quality, wantedQuality) &&
                    sourceMatches(candidate.label, wantedSource)
            } ?: playable.firstOrNull { candidate ->
                qualityMatches(candidate.quality, wantedQuality)
            } ?: playable.firstOrNull { candidate ->
                sourceMatches(candidate.label, wantedSource)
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
                        episodeUrl = episode.url,
                        posterUrl = subscription.posterUrl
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

    /**
     * Kualitas default boleh hanya berisi resolusi ("1080p") atau gabungan
     * tipe dan resolusi ("MKV 1080p"). Pencocokan longgar supaya label situs
     * yang sedikit berbeda tetap terpilih.
     */
    private fun qualityMatches(mirrorQuality: String, wanted: String?): Boolean {
        if (wanted.isNullOrBlank()) return false
        val mirror = mirrorQuality.lowercase()
        val target = wanted.lowercase()
        if (mirror == target) return true
        val resolution = Regex("""\d{3,4}p""").find(target)?.value
        val type = Regex("""\b(mkv|mp4|webm)\b""").find(target)?.value
        return (resolution == null || mirror.contains(resolution)) &&
            (type == null || mirror.contains(type))
    }

    private fun sourceMatches(label: String, wanted: String?): Boolean {
        if (wanted.isNullOrBlank()) return false
        val actual = label.lowercase()
        val target = wanted.lowercase()
        return actual == target || actual.contains(target) || target.contains(actual)
    }

    private companion object {
        const val TAG = "Langganan"
        const val HOUR_MS = 60 * 60 * 1000L
    }
}
