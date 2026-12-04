package com.kuramanime.downloader.data.repository

import com.kuramanime.downloader.data.local.dao.WatchProgressDao
import com.kuramanime.downloader.data.local.entity.WatchProgressEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Menyimpan posisi tontonan terakhir untuk kartu "Lanjut Ditonton".
 *
 * Entri hanya dibuat untuk halaman episode yang bisa dibuka kembali. Posisi
 * yang terlalu dekat dengan awal atau akhir video tidak disimpan, mengikuti
 * aturan [PlaybackPositionStore].
 */
class WatchProgressRepository(
    private val dao: WatchProgressDao
) {
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun observeRecent(): Flow<List<WatchProgressEntity>> = dao.observeAll()

    fun saveAsync(
        animeTitle: String,
        episode: Double?,
        episodePageUrl: String,
        positionMs: Long,
        durationMs: Long
    ) {
        if (episodePageUrl.isBlank() || animeTitle.isBlank()) {
            return
        }
        val resumable = durationMs > 0L &&
            positionMs >= MIN_POSITION_MS &&
            durationMs - positionMs > FINISH_MARGIN_MS
        writes.launch {
            runCatching {
                if (resumable) {
                    dao.upsert(
                        WatchProgressEntity(
                            animeTitle = animeTitle,
                            episode = episode,
                            videoUri = episodePageUrl,
                            positionMs = positionMs,
                            durationMs = durationMs,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                } else {
                    dao.deleteByUri(episodePageUrl)
                }
            }
        }
    }

    private companion object {
        const val MIN_POSITION_MS = 5_000L
        const val FINISH_MARGIN_MS = 15_000L
    }
}
