package com.kuramanime.downloader.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "history",
    indices = [
        Index("downloadedAt"),
        Index(value = ["filePath"], unique = true)
    ]
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val animeTitle: String,
    val episode: Double? = null,
    val quality: String? = null,
    val source: String? = null,
    val filePath: String,
    val fileSize: Long? = null,
    val posterUrl: String? = null,
    val downloadedAt: Long = System.currentTimeMillis()
)
