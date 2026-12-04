package com.kuramanime.downloader.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.kuramanime.downloader.data.local.model.SubscriptionMode

@Entity(
    tableName = "subscriptions",
    indices = [
        Index(value = ["animeUrl"], unique = true),
        Index("enabled")
    ]
)
data class SubscriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val animeTitle: String,
    val animeUrl: String,
    /** Sampul anime agar daftar langganan dan unduhan otomatis punya gambar. */
    val posterUrl: String? = null,
    val lastEpisode: Double = 0.0,
    val quality: String? = null,
    val source: String? = null,
    val mode: SubscriptionMode = SubscriptionMode.AUTO,
    val maxNewEpisodes: Int = 0,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
