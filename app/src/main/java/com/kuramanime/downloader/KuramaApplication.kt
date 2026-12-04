package com.kuramanime.downloader

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.kuramanime.downloader.data.remote.SITE_USER_AGENT
import com.kuramanime.downloader.ui.screens.player.CinemaDnd
import com.kuramanime.downloader.work.SubscriptionCheckWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class KuramaApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.logger.installCrashHandler()
        container.logger.info(
            "App",
            "Kuramanime Downloader ${BuildConfig.VERSION_NAME} dimulai " +
                "(Android ${android.os.Build.VERSION.SDK_INT})"
        )
        // Pemutar bisa berhenti mendadak saat DND aktif; pulihkan filter
        // sebelum layar berikutnya sempat memakai ponsel dalam mode senyap.
        CinemaDnd.restoreIfNeeded(this)
        // Baris unduhan dari versi lama bisa belum punya sampul. Lengkapi
        // diam-diam sekali per proses tanpa menahan pemeriksaan langganan.
        appScope.launch {
            runCatching { container.posterBackfill.runOnce() }
                .onFailure { container.logger.error("App", "Gagal melengkapi sampul lama.", it) }
        }
        // Pemeriksaan episode langganan berjalan saat aplikasi dibuka dan
        // dibatasi intervalnya oleh SubscriptionChecker.
        appScope.launch {
            runCatching { container.subscriptionChecker.check() }
                .onFailure { container.logger.error("App", "Gagal memeriksa langganan.", it) }
        }
        // Pemeriksaan latar belakang untuk mode Notifikasi, mengikuti jadwal
        // yang dipilih di Pengaturan; perubahan jadwal langsung dijadwalkan ulang.
        appScope.launch {
            container.settingsRepository.settings
                .map { it.subscriptionIntervalHours }
                .distinctUntilChanged()
                .collect { hours ->
                    runCatching { SubscriptionCheckWorker.schedule(this@KuramaApplication, hours) }
                }
        }
    }

    override fun newImageLoader(): ImageLoader {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("User-Agent", SITE_USER_AGENT)
                        .header("Referer", "https://kuramanime.com/")
                        .build()
                )
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(client)
            .crossfade(true)
            .build()
    }
}
