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
import com.kuramanime.downloader.data.remote.AnimeEpisode

/**
 * Anime langganan yang punya episode baru.
 *
 * Tiap entri menjadi satu notifikasi sendiri supaya ketukan membuka episode
 * terbarunya, bukan hanya ringkasan semua anime.
 */
data class SubscriptionUpdate(
    val animeTitle: String,
    val animeUrl: String,
    val newEpisodeCount: Int,
    val newestEpisode: AnimeEpisode,
    val posterUrl: String? = null,
    val queued: Int = 0
)

/** Notifikasi episode baru per anime, lengkap dengan pintasan ke episodenya. */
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
     * Satu notifikasi per anime. [SubscriptionUpdate.queued] adalah jumlah
     * episode yang sudah masuk antrean unduhan untuk anime tersebut.
     */
    fun notifyNewEpisodes(updates: List<SubscriptionUpdate>) {
        if (updates.isEmpty() || !canPost()) {
            return
        }
        ensureChannel()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        updates.forEach { update ->
            val text = describe(update)
            val contentIntent = PendingIntent.getActivity(
                context,
                update.animeUrl.hashCode(),
                episodeIntent(update),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_subscriptions)
                .setContentTitle(update.animeTitle)
                .setSubText(context.getString(R.string.notification_new_episodes_title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .build()

            manager.notify(update.animeUrl.hashCode(), notification)
        }
    }

    private fun describe(update: SubscriptionUpdate): String = buildString {
        append(
            context.getString(
                R.string.notification_new_episode_text,
                update.newestEpisode.number.toString()
            )
        )
        if (update.newEpisodeCount > 1) {
            append(' ')
            append(
                context.getString(
                    R.string.notification_new_episode_more,
                    update.newEpisodeCount
                )
            )
        }
        if (update.queued > 0) {
            append(' ')
            append(context.getString(R.string.notification_new_episodes_queued, update.queued))
        }
        append(' ')
        append(context.getString(R.string.notification_new_episode_open))
    }

    private fun episodeIntent(update: SubscriptionUpdate): Intent =
        Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_EPISODE_URL, update.newestEpisode.url)
            putExtra(MainActivity.EXTRA_EPISODE_TITLE, update.animeTitle)
            putExtra(MainActivity.EXTRA_EPISODE_NUMBER, update.newestEpisode.number)
            putExtra(MainActivity.EXTRA_EPISODE_POSTER, update.posterUrl)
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
    }
}
