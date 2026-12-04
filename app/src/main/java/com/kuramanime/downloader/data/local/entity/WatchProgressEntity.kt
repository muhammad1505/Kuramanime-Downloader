package com.kuramanime.downloader.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "watch_progress",
    indices = [Index(value = ["videoUri"], unique = true)]
)
data class WatchProgressEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val animeTitle: String,
    val episode: Double? = null,
    val videoUri: String,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    /** Sampul anime agar kartu "Lanjut Ditonton" tetap punya gambar. */
    val posterUrl: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)
