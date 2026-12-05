package com.kuramanime.downloader.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kuramanime.downloader.KuramaApplication
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/**
 * Pengecekan episode baru saat aplikasi tertutup.
 *
 * Hanya langganan bermode Notifikasi yang diproses. Memulai unduhan dari latar
 * belakang dibatasi Android, jadi langganan Otomatis diunduh saat aplikasi
 * dibuka.
 */
class SubscriptionCheckWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? KuramaApplication)?.container
            ?: return Result.failure()
        return try {
            container.subscriptionChecker.check(force = true, notificationsOnly = true)
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            container.logger.warn(TAG, "Pengecekan latar belakang gagal: ${error.message}")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "Worker"
        private const val UNIQUE_WORK = "subscription-check"
        private const val BACKOFF_MINUTES = 10L

        /**
         * Aman dipanggil berulang; jadwal lama diperbarui, bukan digandakan.
         * [intervalHours] berasal dari pengaturan pengguna, minimal satu jam.
         */
        fun schedule(context: Context, intervalHours: Int) {
            val request = PeriodicWorkRequestBuilder<SubscriptionCheckWorker>(
                intervalHours.coerceAtLeast(1).toLong(),
                TimeUnit.HOURS
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        // Pengecekan ditunda saat baterai lemah agar tidak ikut
                        // menghabiskan sisa daya hanya untuk membaca halaman.
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    BACKOFF_MINUTES,
                    TimeUnit.MINUTES
                )
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
