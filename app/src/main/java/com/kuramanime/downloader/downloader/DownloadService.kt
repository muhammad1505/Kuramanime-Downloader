package com.kuramanime.downloader.downloader

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kuramanime.downloader.KuramaApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Menjaga progres unduhan tetap berjalan saat aplikasi di latar belakang. */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notifications: DownloadNotifications
    private var observing = false
    private var lastNotifiedAt = 0L
    private var lastActiveCount = -1

    override fun onCreate() {
        super.onCreate()
        notifications = DownloadNotifications(this)
        notifications.ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(
            DownloadNotifications.NOTIFICATION_ID,
            notifications.build(emptyList(), 0)
        )

        if (!observing) {
            observing = true
            val container = (application as KuramaApplication).container
            scope.launch {
                combine(
                    container.downloadRepository.activeDownloads,
                    container.downloadEngine.downloading
                ) { downloads, running -> downloads to running }
                    .collect { (downloads, running) ->
                        val active = DownloadNotifications.activeDownloads(downloads)
                        if (active.isEmpty() && running == 0) {
                            stopSelf()
                            return@collect
                        }
                        // Progres tersimpan tiap 500 ms; notifikasi cukup diperbarui
                        // sekali per detik kecuali jumlah unduhan berubah.
                        val now = System.currentTimeMillis()
                        val countChanged = active.size != lastActiveCount
                        if (!countChanged && now - lastNotifiedAt < NOTIFY_INTERVAL_MS) {
                            return@collect
                        }
                        lastNotifiedAt = now
                        lastActiveCount = active.size
                        runCatching {
                            NotificationManagerCompat.from(this@DownloadService).notify(
                                DownloadNotifications.NOTIFICATION_ID,
                                notifications.build(active, running)
                            )
                        }
                    }
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIFY_INTERVAL_MS = 1_000L

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, DownloadService::class.java)
                )
            }
        }
    }
}
