package com.kuramanime.downloader.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.kuramanime.downloader.data.local.entity.HistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY downloadedAt DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Query("SELECT COUNT(*) FROM history")
    fun observeCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(history: HistoryEntity): Long

    /** Melengkapi sampul baris lama tanpa menimpa sampul yang sudah ada. */
    @Query(
        "UPDATE history SET posterUrl = :posterUrl " +
            "WHERE animeTitle = :animeTitle AND (posterUrl IS NULL OR posterUrl = '')"
    )
    suspend fun fillPosterByTitle(animeTitle: String, posterUrl: String)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM history WHERE filePath = :filePath")
    suspend fun deleteByPath(filePath: String)

    /** Menghapus riwayat lama; berkas video di penyimpanan tidak disentuh. */
    @Query("DELETE FROM history WHERE downloadedAt < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long): Int

    @Query("DELETE FROM history WHERE filePath LIKE '%' || :fileName")
    suspend fun deleteByFileName(fileName: String): Int

    @Query("DELETE FROM history")
    suspend fun deleteAll()
}
