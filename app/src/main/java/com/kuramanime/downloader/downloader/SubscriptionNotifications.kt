package com.kuramanime.downloader.downloader

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.kuramanime.downloader.MainActivity
import com.kuramanime.downloader.R

/** Notifikasi ringkasan saat anime langganan punya episode baru. */
class SubscriptionNotifications(private val context: Context) {

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_subscriptions),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notification_channel_subscriptions_desc)
        }
        context.getSystemService(NotificationManager::class.java)
            ?.createNotificationChannel(channel)
    }

    /**
     * [updates] berisi judul anime dan jumlah episode barunya.
     * [queued] adalah jumlah episode yang sudah masuk antrean unduhan.
     */
    fun notifyNewEpisodes(updates: List<Pair<String, Int>>, queued: Int) {
        if (updates.isEmpty() || !canPost()) {
            return
        }
        ensureChannel()

        val total = updates.sumOf { it.second }
        val animeList = updates
            .sortedByDescending { it.second }
            .take(MAX_LISTED)
            .joinToString(", ") { (title, count) -> "$title ($count)" }
        val text = buildString {
            append(context.getString(R.string.notification_new_episodes_text, total, animeList))
            if (queued > 0) {
                append(' ')
                append(context.getString(R.string.notification_new_episodes_queued, queued))
            }
        }

        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_subscriptions)
            .setContentTitle(context.getString(R.string.notification_new_episodes_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()

        context.getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, notification)
    }

    private fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true
        }
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private companion object {
        const val CHANNEL_ID = "subscriptions"
        const val NOTIFICATION_ID = 4332
        const val MAX_LISTED = 3
    }
}
