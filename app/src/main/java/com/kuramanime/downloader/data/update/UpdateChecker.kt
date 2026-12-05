package com.kuramanime.downloader.data.update

import com.kuramanime.downloader.data.log.FileLogger
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Satu rilis aplikasi dari halaman GitHub Releases. */
data class AppRelease(
    val versionName: String,
    val changelog: String,
    /** Halaman rilis yang bisa dibuka di peramban. */
    val pageUrl: String,
    /** Tautan APK langsung bila rilis menyertakannya. */
    val downloadUrl: String?
)

/**
 * Membaca rilis terbaru dari GitHub Releases.
 *
 * API publik GitHub dipakai karena aplikasi belum punya server sendiri. Repo
 * tanpa rilis (HTTP 404) bukan kesalahan: hasilnya null dan UI menampilkan
 * bahwa belum ada pembaruan. Jaringan gagal dikembalikan sebagai kegagalan
 * supaya bisa dibedakan dari "sudah versi terbaru".
 */
class UpdateChecker(
    private val client: OkHttpClient,
    private val logger: FileLogger? = null
) {
    suspend fun check(): Result<AppRelease?> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(RELEASES_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Kuramanime-Downloader")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    logger?.info(TAG, "Belum ada rilis aplikasi di GitHub.")
                    return@withContext Result.success(null)
                }
                if (!response.isSuccessful) {
                    throw IOException("GitHub membalas ${response.code}.")
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    throw IOException("Balasan rilis kosong.")
                }
                val release = parseRelease(JSONObject(body))
                logger?.info(
                    TAG,
                    "Rilis terbaru: ${release.versionName} " +
                        "(APK: ${release.downloadUrl != null})"
                )
                Result.success(release)
            }
        } catch (error: Exception) {
            logger?.warn(TAG, "Gagal memeriksa pembaruan: ${error.message}")
            Result.failure(error)
        }
    }

    private fun parseRelease(json: JSONObject): AppRelease {
        val version = json.optString("tag_name")
            .removePrefix("v")
            .removePrefix("V")
            .ifBlank { json.optString("name") }
        val notes = json.optString("body").trim()
        val pageUrl = json.optString("html_url")
        val apkUrl = json.optJSONArray("assets")
            ?.let { assets ->
                (0 until assets.length())
                    .map { assets.optJSONObject(it) }
                    .firstOrNull { asset ->
                        asset?.optString("name").orEmpty().endsWith(".apk", ignoreCase = true)
                    }
                    ?.optString("browser_download_url")
                    ?.takeIf { it.isNotBlank() }
            }
        return AppRelease(
            versionName = version,
            changelog = notes,
            pageUrl = pageUrl,
            downloadUrl = apkUrl
        )
    }

    companion object {
        private const val TAG = "Update"
        private const val RELEASES_URL =
            "https://api.github.com/repos/muhammad1505/Kuramanime-Downloader/releases/latest"

        /**
         * Membandingkan versi numerik bertingkat. Akhiran seperti `-debug`
         * diabaikan, jadi build debug tetap bisa dibandingkan dengan tag rilis.
         */
        fun isNewerVersion(candidate: String, current: String): Boolean {
            val left = numericParts(candidate)
            val right = numericParts(current)
            val size = maxOf(left.size, right.size)
            for (index in 0 until size) {
                val a = left.getOrElse(index) { 0 }
                val b = right.getOrElse(index) { 0 }
                if (a != b) {
                    return a > b
                }
            }
            return false
        }

        private fun numericParts(version: String): List<Int> =
            version.substringBefore('-')
                .removePrefix("v")
                .removePrefix("V")
                .split('.')
                .map { part -> part.filter { it.isDigit() }.toIntOrNull() ?: 0 }
    }
}
