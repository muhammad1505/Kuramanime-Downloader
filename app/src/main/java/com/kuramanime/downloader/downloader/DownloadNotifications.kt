package com.kuramanime.downloader.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.kuramanime.downloader.MainActivity
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.local.entity.DownloadEntity
import com.kuramanime.downloader.data.local.model.DownloadStatus

class DownloadNotifications(private val context: Context) {

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_downloads),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_downloads_desc)
            setShowBadge(false)
        }
        context.getSystemService(NotificationManager::class.java)
            ?.createNotificationChannel(channel)
    }

    fun build(active: List<DownloadEntity>, running: Int): Notification {
        // Hanya unduhan yang ukuran totalnya diketahui yang dihitung, agar
        // persentase tidak pernah mencakup byte dari unduhan tanpa total.
        val measurable = active.filter { it.totalBytes != null && it.totalBytes > 0L }
        val knownTotal = measurable.sumOf { it.totalBytes ?: 0L }
        val downloaded = measurable.sumOf { it.bytesDownloaded }
        val progress = if (knownTotal > 0L) {
            ((downloaded * 100L) / knownTotal).toInt().coerceIn(0, 100)
        } else {
            0
        }
        val count = active.size.coerceAtLeast(running)

        val title = if (count > 0) {
            context.getString(R.string.notification_download_title, count)
        } else {
            context.getString(R.string.notification_download_idle)
        }
        val text = if (knownTotal > 0L) {
            context.getString(R.string.notification_download_progress, progress)
        } else {
            context.getString(R.string.notification_download_waiting)
        }

        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(count > 0)
            .setProgress(100, progress, knownTotal <= 0L && count > 0)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "downloads"
        const val NOTIFICATION_ID = 4331

        fun activeDownloads(downloads: List<DownloadEntity>): List<DownloadEntity> =
            downloads.filter {
                it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PENDING
            }
    }
}
