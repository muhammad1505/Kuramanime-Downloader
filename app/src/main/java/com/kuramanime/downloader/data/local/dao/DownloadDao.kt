package com.kuramanime.downloader.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.kuramanime.downloader.data.local.entity.DownloadEntity
import com.kuramanime.downloader.data.local.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status = :status ORDER BY createdAt DESC")
    fun observeByStatus(status: DownloadStatus): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status IN (:statuses) ORDER BY createdAt ASC")
    fun observeByStatuses(statuses: List<DownloadStatus>): Flow<List<DownloadEntity>>

    @Query("SELECT COUNT(*) FROM downloads WHERE status IN (:statuses)")
    fun observeCountByStatuses(statuses: List<DownloadStatus>): Flow<Int>

    @Query("SELECT COUNT(*) FROM downloads WHERE status = :status")
    fun observeCountByStatus(status: DownloadStatus): Flow<Int>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): DownloadEntity?

    @Query("SELECT COUNT(*) FROM downloads WHERE fileName = :fileName")
    suspend fun countByFileName(fileName: String): Int

    /** Mencegah permintaan ganda untuk tautan yang sama. */
    @Query(
        "SELECT * FROM downloads WHERE url = :url AND status IN (:statuses) " +
            "ORDER BY createdAt DESC LIMIT 1"
    )
    suspend fun findActiveByUrl(url: String, statuses: List<DownloadStatus>): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(download: DownloadEntity): Long

    @Query(
        "UPDATE downloads SET status = :status, errorMessage = :message, " +
            "updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updateStatus(id: Long, status: DownloadStatus, message: String?, updatedAt: Long)

    @Query(
        "UPDATE downloads SET status = :status, errorMessage = :message, " +
            "attempts = :attempts, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updateFailure(
        id: Long,
        status: DownloadStatus,
        message: String?,
        attempts: Int,
        updatedAt: Long
    )

    @Query(
        "UPDATE downloads SET bytesDownloaded = :bytes, totalBytes = :total, " +
            "updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updateProgress(id: Long, bytes: Long, total: Long?, updatedAt: Long)

    @Query("UPDATE downloads SET status = :to, updatedAt = :updatedAt WHERE status = :from")
    suspend fun replaceStatus(from: DownloadStatus, to: DownloadStatus, updatedAt: Long)

    @Query("UPDATE downloads SET url = :url, source = :source, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateSource(id: Long, url: String, source: String?, updatedAt: Long)

    /** Melengkapi sampul baris lama tanpa menimpa sampul yang sudah ada. */
    @Query(
        "UPDATE downloads SET posterUrl = :posterUrl " +
            "WHERE animeTitle = :animeTitle AND (posterUrl IS NULL OR posterUrl = '')"
    )
    suspend fun fillPosterByTitle(animeTitle: String, posterUrl: String)

    @Query(
        "SELECT * FROM downloads WHERE (posterUrl IS NULL OR posterUrl = '') " +
            "AND episodeUrl IS NOT NULL AND episodeUrl != '' " +
            "ORDER BY createdAt DESC LIMIT :limit"
    )
    suspend fun missingPosters(limit: Int): List<DownloadEntity>

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads WHERE status = :status")
    suspend fun deleteByStatus(status: DownloadStatus)

    /** Baris unduhan selesai yang lebih lama dari batas retensi. */
    @Query("DELETE FROM downloads WHERE status = :status AND updatedAt < :cutoff")
    suspend fun deleteOlderThan(status: DownloadStatus, cutoff: Long): Int

    @Query("DELETE FROM downloads WHERE status = :status AND fileName = :fileName")
    suspend fun deleteByFileName(status: DownloadStatus, fileName: String): Int
}
