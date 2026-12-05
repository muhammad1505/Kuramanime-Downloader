package com.kuramanime.downloader.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import com.kuramanime.downloader.data.log.FileLogger
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

enum class InstallResult {
    /** Pemasang Android dibuka. */
    LAUNCHED,

    /** Izin "instal dari sumber tidak dikenal" belum diberikan. */
    NEED_PERMISSION,

    /** Pemasang tidak bisa dibuka. */
    FAILED
}

/**
 * Mengunduh APK rilis ke cache aplikasi lalu membuka pemasang Android langsung.
 *
 * Pengguna tidak perlu berpindah ke peramban: berkas diunduh di latar belakang,
 * dibagikan lewat [FileProvider], lalu `ACTION_VIEW` membuka layar pemasangan.
 * Bila izin sumber tidak dikenal belum aktif, pengaturan izin dibuka sekali dan
 * pengguna bisa menekan pasang lagi tanpa mengunduh ulang.
 */
class UpdateInstaller(
    private val context: Context,
    private val client: OkHttpClient,
    private val logger: FileLogger
) {

    suspend fun download(
        release: AppRelease,
        onProgress: (Float?) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val url = release.downloadUrl
            ?: return@withContext Result.failure(
                IOException("Rilis ini tidak menyertakan berkas APK.")
            )
        var target: File? = null
        try {
            val directory = File(context.cacheDir, UPDATE_DIRECTORY).apply {
                if (!isDirectory) {
                    mkdirs()
                }
            }
            // Sisa unduhan versi lama tidak perlu disimpan.
            directory.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".apk", ignoreCase = true)) {
                    file.delete()
                }
            }
            val safeVersion = release.versionName
                .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
                .take(40)
                .ifBlank { "terbaru" }
            val file = File(directory, "kuramanime-$safeVersion.apk")
            target = file

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Kuramanime-Downloader")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Server APK membalas ${response.code}.")
                }
                val body = response.body ?: throw IOException("Berkas APK kosong.")
                val totalBytes = body.contentLength()
                var written = 0L
                var lastNotified = 0L
                body.byteStream().use { input ->
                    FileOutputStream(file).use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) {
                                break
                            }
                            output.write(buffer, 0, read)
                            written += read
                            val now = SystemClock.elapsedRealtime()
                            if (totalBytes > 0L && now - lastNotified >= PROGRESS_INTERVAL_MS) {
                                lastNotified = now
                                onProgress(written.toFloat() / totalBytes)
                            }
                        }
                    }
                }
                if (totalBytes > 0L && written != totalBytes) {
                    throw IOException("Unduhan APK terputus sebelum selesai.")
                }
            }
            onProgress(1f)
            logger.info(TAG, "APK ${release.versionName} terunduh (${file.length()} byte).")
            Result.success(file)
        } catch (error: Exception) {
            target?.delete()
            logger.warn(TAG, "Gagal mengunduh APK pembaruan: ${error.message}")
            Result.failure(error)
        }
    }

    /** Membuka pemasang Android untuk APK yang sudah terunduh. */
    fun install(file: File): InstallResult {
        if (!file.isFile) {
            logger.warn(TAG, "APK pembaruan tidak ditemukan: ${file.absolutePath}")
            return InstallResult.FAILED
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            logger.info(TAG, "Izin instal sumber tidak dikenal belum diberikan.")
            openUnknownSourcesSettings()
            return InstallResult.NEED_PERMISSION
        }
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, APK_MIME)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            InstallResult.LAUNCHED
        } catch (error: Exception) {
            logger.warn(TAG, "Pemasang Android tidak bisa dibuka: ${error.message}")
            InstallResult.FAILED
        }
    }

    private fun openUnknownSourcesSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { logger.warn(TAG, "Pengaturan izin instal tidak bisa dibuka.") }
    }

    private companion object {
        const val TAG = "Update"
        const val UPDATE_DIRECTORY = "updates"
        const val APK_MIME = "application/vnd.android.package-archive"
        const val BUFFER_SIZE = 64 * 1024
        const val PROGRESS_INTERVAL_MS = 250L
    }
}
