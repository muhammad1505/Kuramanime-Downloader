package com.kuramanime.downloader.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.kuramanime.downloader.data.local.entity.SubscriptionEntity
import com.kuramanime.downloader.data.local.model.SubscriptionMode
import kotlinx.coroutines.flow.Flow

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions ORDER BY animeTitle COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT COUNT(*) FROM subscriptions")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM subscriptions WHERE animeUrl = :animeUrl LIMIT 1")
    fun observeByUrl(animeUrl: String): Flow<SubscriptionEntity?>

    @Query("SELECT * FROM subscriptions ORDER BY animeTitle COLLATE NOCASE ASC")
    suspend fun getAll(): List<SubscriptionEntity>

    @Query("UPDATE subscriptions SET enabled = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean, updatedAt: Long)

    @Query("UPDATE subscriptions SET mode = :mode, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setMode(id: Long, mode: SubscriptionMode, updatedAt: Long)

    @Query("UPDATE subscriptions SET maxNewEpisodes = :maxNewEpisodes, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setMaxNewEpisodes(id: Long, maxNewEpisodes: Int, updatedAt: Long)

    @Query("UPDATE subscriptions SET lastEpisode = :lastEpisode, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setLastEpisode(id: Long, lastEpisode: Double, updatedAt: Long)

    @Query("UPDATE subscriptions SET posterUrl = :posterUrl, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPoster(id: Long, posterUrl: String, updatedAt: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(subscription: SubscriptionEntity): Long

    @Query("DELETE FROM subscriptions WHERE id = :id")
    suspend fun deleteById(id: Long)
}
