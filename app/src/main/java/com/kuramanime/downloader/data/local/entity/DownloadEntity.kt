package com.kuramanime.downloader.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.kuramanime.downloader.data.local.model.DownloadStatus

@Entity(
    tableName = "downloads",
    indices = [
        Index("status"),
        Index("createdAt")
    ]
)
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val animeTitle: String,
    val episode: Double? = null,
    val quality: String? = null,
    val source: String? = null,
    val url: String,
    val fileName: String? = null,
    val episodeUrl: String? = null,
    /** Poster anime agar antrean dan daftar selesai tetap punya sampul. */
    val posterUrl: String? = null,
    val folderUri: String? = null,
    val status: DownloadStatus = DownloadStatus.PENDING,
    val bytesDownloaded: Long = 0,
    val totalBytes: Long? = null,
    val errorMessage: String? = null,
    val attempts: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
