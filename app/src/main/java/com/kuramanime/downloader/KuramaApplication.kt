package com.kuramanime.downloader

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.kuramanime.downloader.data.remote.SITE_USER_AGENT
import com.kuramanime.downloader.ui.screens.player.CinemaDnd
import com.kuramanime.downloader.work.SubscriptionCheckWorker
import java.io.File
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
        // Retensi riwayat dan Smart Storage dijalankan saat aplikasi dibuka,
        // lalu diulang begitu pengaturan pembersihan berubah.
        appScope.launch {
            container.settingsRepository.settings
                .map {
                    Triple(
                        it.historyRetentionHours,
                        it.smartStorageEnabled,
                        it.smartStorageGraceHours
                    )
                }
                .distinctUntilChanged()
                .collect {
                    runCatching { container.smartStorageManager.runCleanup() }
                        .onFailure {
                            container.logger.error("App", "Pembersihan penyimpanan gagal.", it)
                        }
                }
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

        // Batasi cache gambar supaya RAM dan penyimpanan tetap wajar di
        // perangkat 4 GB. Coil secara bawaan memakai persentase ruang yang
        // bisa membesar mengikuti kapasitas penyimpanan perangkat.
        val memoryCacheBytes = (Runtime.getRuntime().maxMemory() / 5)
            .coerceAtMost(MAX_MEMORY_CACHE_BYTES)
            .toInt()
        return ImageLoader.Builder(this)
            .okHttpClient(client)
            .crossfade(true)
            .memoryCache {
                MemoryCache.Builder(this@KuramaApplication)
                    .maxSizeBytes(memoryCacheBytes)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(this@KuramaApplication.cacheDir, IMAGE_CACHE_DIR))
                    .maxSizeBytes(MAX_DISK_CACHE_BYTES)
                    .build()
            }
            .build()
    }

    private companion object {
        const val IMAGE_CACHE_DIR = "image_cache"
        const val MAX_MEMORY_CACHE_BYTES = 32L * 1024 * 1024
        const val MAX_DISK_CACHE_BYTES = 100L * 1024 * 1024
    }
}
