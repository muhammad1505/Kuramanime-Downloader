package com.kuramanime.downloader.data.remote

import com.kuramanime.downloader.data.log.FileLogger
import java.io.IOException
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.jsoup.Jsoup

/**
 * Tautan media langsung beserta header yang dibutuhkan server.
 *
 * Halaman mirror (kDrive/kTurbo, pixeldrain, Google Drive, MediaFire, Dropbox)
 * bukan berkas video; pemutar dan pengunduh harus memakai tautan hasil resolve.
 */
data class ResolvedMedia(
    val url: String,
    val headers: Map<String, String> = emptyMap()
)

/**
 * Mengubah tautan halaman mirror menjadi tautan unduh/putar langsung.
 *
 * Alur kDrive/kTurbo mengikuti `kurama-dl.py`: buka halaman file, minta token
 * ke API Kuramadrive, lalu tanya URL server yang aktif. Host yang tidak
 * dikenali dibiarkan apa adanya karena biasanya sudah berupa tautan langsung.
 * MEGA ditolak dengan pesan jelas karena isinya terenkripsi AES-CTR.
 */
class MediaResolver(
    private val client: OkHttpClient,
    private val logger: FileLogger
) {
    /** @throws SiteException bila tautan halaman tidak bisa diubah menjadi media. */
    suspend fun resolve(url: String): ResolvedMedia = withContext(Dispatchers.IO) {
        val host = hostOf(url)
        val resolved = when {
            host.endsWith("kuramadrive.com") -> resolveKuramaDrive(url)
            host in PIXELDRAIN_HOSTS -> resolvePixelDrain(url)
            host == "drive.google.com" || host == "docs.google.com" -> resolveGoogleDrive(url)
            host.endsWith("mediafire.com") -> resolveMediaFire(url)
            host.endsWith("dropbox.com") -> resolveDropbox(url)
            host.endsWith("gofile.io") -> resolveGofile(url)
            host.endsWith("acefile.co") -> resolveAcefile(url)
            host.endsWith("krakenfiles.com") -> resolveKrakenfiles(url)
            host.isMegaHost() -> throw SiteException(
                "Tautan MEGA terenkripsi dan belum bisa diputar di aplikasi. " +
                    "Pakai server lain seperti kDrive atau kTurbo."
            )
            else -> ResolvedMedia(url)
        }
        logger.info(TAG, "Resolusi $host -> ${hostOf(resolved.url)}")
        resolved
    }

    private fun resolveKuramaDrive(url: String): ResolvedMedia {
        val path = runCatching { URI(url).path.orEmpty() }.getOrDefault("")
        val match = KURAMADRIVE_PATH.find(path)
            ?: throw SiteException("Format tautan kuramadrive tidak dikenali.")
        val turbo = match.groupValues[1].equals("kturbo", ignoreCase = true)
        val fileId = match.groupValues[2]

        val html = runCatching { get(url) }.getOrDefault("")
        val document = if (html.isBlank()) null else Jsoup.parse(html, url)
        val servers = document?.select(".check-status")?.mapNotNull { button ->
            val domain = button.attr("data-domain").trim()
            val domainDrive = button.attr("data-domain-drive").trim()
            if (domain.isBlank() && domainDrive.isBlank()) {
                null
            } else {
                DriveServer(domain, domainDrive, button.attr("data-label").trim())
            }
        }.orEmpty().ifEmpty { defaultServers(turbo) }

        val tokenUrl = "https://v1.kuramadrive.com/api/v1/drive/file/$fileId/token"
        val tokens = runCatching {
            JSONObject(postJson(tokenUrl, "{}", apiHeaders(url))).optJSONObject("data")
        }.getOrElse { error ->
            throw SiteException("Gagal mengambil token kuramadrive: ${error.message}")
        } ?: throw SiteException("Token kuramadrive kosong.")
        if (tokens.optString("access_token").isBlank()) {
            throw SiteException("Token kuramadrive tidak berisi access_token.")
        }

        val mode = if (turbo) "turbo" else "drive"
        val checkUrl = "https://v1.kuramadrive.com/api/v1/$mode/file/$fileId/check"
        val errors = mutableListOf<String>()

        for (server in servers) {
            val payload = JSONObject().put("gtokens", tokens).apply {
                if (server.domain.isNotBlank()) put("domain", server.domain)
                if (server.domainDrive.isNotBlank()) put("domain_drive", server.domainDrive)
            }
            val direct = runCatching {
                val data = JSONObject(postJson(checkUrl, payload.toString(), apiHeaders(url)))
                    .optJSONObject("data")
                    ?: throw SiteException("jawaban server kosong")
                val rawStatus = data.opt("status")
                val status = if (rawStatus is JSONObject) {
                    rawStatus.optString("status")
                } else {
                    rawStatus?.toString().orEmpty()
                }
                val candidate = data.optString("url")
                if (status.equals("ok", ignoreCase = true) &&
                    candidate.startsWith("http") &&
                    !candidate.contains("/view/")
                ) {
                    val headers = if (turbo) {
                        mapOf("Authorization" to "Bearer ${tokens.optString("access_token")}")
                    } else {
                        emptyMap()
                    }
                    ResolvedMedia(candidate, headers)
                } else {
                    throw SiteException("server menjawab $status")
                }
            }
            direct.getOrNull()?.let { return it }
            errors += "${server.label.ifBlank { server.domain }}: " +
                "${direct.exceptionOrNull()?.message}"
        }

        throw SiteException("Semua server kuramadrive gagal (${errors.joinToString()}).")
    }

    private fun defaultServers(turbo: Boolean): List<DriveServer> =
        if (turbo) {
            listOf(DriveServer("kuramadrive-turbo", "https://amiya.my.id", "kTurbo"))
        } else {
            listOf(DriveServer("https://horikita.my.id", "", "kDrive"))
        }

    private fun resolvePixelDrain(url: String): ResolvedMedia {
        val match = PIXELDRAIN_PATH.find(runCatching { URI(url).path.orEmpty() }.getOrDefault(""))
            ?: throw SiteException("Format tautan pixeldrain tidak dikenali.")
        val api = if (match.groupValues[1].equals("u", ignoreCase = true)) "file" else "filesystem"
        return ResolvedMedia(
            "https://pixeldrain.com/api/$api/${match.groupValues[2]}?download"
        )
    }

    private fun resolveGoogleDrive(url: String): ResolvedMedia {
        val fileId = runCatching {
            val uri = URI(url)
            GDRIVE_PATH.find(uri.path.orEmpty())?.groupValues?.get(1)
                ?: uri.query.orEmpty().split('&')
                    .firstOrNull { it.startsWith("id=") }
                    ?.substringAfter("id=")
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: throw SiteException("ID berkas Google Drive tidak ditemukan.")
        return ResolvedMedia(
            "https://drive.usercontent.google.com/download" +
                "?id=$fileId&export=download&confirm=t",
            mapOf("Referer" to "https://drive.google.com/")
        )
    }

    private fun resolveMediaFire(url: String): ResolvedMedia {
        val html = runCatching { get(url) }
            .getOrElse { error -> throw SiteException("Gagal membuka MediaFire: ${error.message}") }
        val direct = MEDIAFIRE_LINK.find(html)
            ?.groupValues?.get(1)
            ?.replace("&amp;", "&")
            ?.takeIf { it.startsWith("http") && !it.contains("/file/") }
            ?: throw SiteException("Tautan unduh MediaFire tidak ditemukan.")
        return ResolvedMedia(direct, mapOf("Referer" to url))
    }

    private fun resolveDropbox(url: String): ResolvedMedia {
        val separator = if (url.contains('?')) "&" else "?"
        return ResolvedMedia("$url${separator}dl=1")
    }

    /** Ambil berkas terbesar dari folder publik Gofile. */
    private fun resolveGofile(url: String): ResolvedMedia {
        val uri = runCatching { URI(url) }.getOrNull()
            ?: throw SiteException("Tautan Gofile tidak dikenali.")
        val code = GOFILE_PATH.find(uri.path.orEmpty())?.groupValues?.get(1)
            ?: uri.query.orEmpty().split('&')
                .firstOrNull { it.startsWith("c=") }
                ?.substringAfter("c=")
                ?.takeIf { it.isNotBlank() }
            ?: throw SiteException("Kode folder Gofile tidak ditemukan.")

        val body = runCatching {
            get(
                "https://api.gofile.io/contents/$code?wt=$GOFILE_TOKEN",
                mapOf("Accept" to "application/json")
            )
        }.getOrElse { error -> throw SiteException("API Gofile gagal: ${error.message}") }
        val children = runCatching {
            JSONObject(body).optJSONObject("data")?.optJSONObject("children")
        }.getOrNull() ?: throw SiteException("Jawaban Gofile tidak berisi daftar berkas.")

        var bestUrl: String? = null
        var bestSize = -1L
        for (key in children.keys()) {
            val item = children.optJSONObject(key) ?: continue
            if (!item.optString("type").equals("file", ignoreCase = true)) {
                continue
            }
            val link = item.optString("link")
            if (!link.startsWith("http")) {
                continue
            }
            val size = item.optString("size").toLongOrNull() ?: 0L
            if (size > bestSize) {
                bestSize = size
                bestUrl = link
            }
        }

        val direct = bestUrl ?: throw SiteException("Berkas Gofile tidak ditemukan atau folder kosong.")
        return ResolvedMedia(direct, mapOf("Referer" to url))
    }

    private fun resolveAcefile(url: String): ResolvedMedia {
        val html = runCatching { get(url) }
            .getOrElse { error -> throw SiteException("Gagal membuka Acefile: ${error.message}") }
        val direct = firstLink(html, ACEFILE_PATTERNS)?.takeIf { it.startsWith("http") }
            ?: throw SiteException("Tautan unduh Acefile tidak ditemukan.")
        return ResolvedMedia(direct, mapOf("Referer" to url))
    }

    private fun resolveKrakenfiles(url: String): ResolvedMedia {
        val html = runCatching { get(url) }
            .getOrElse { error -> throw SiteException("Gagal membuka Krakenfiles: ${error.message}") }
        val candidate = firstLink(html, KRAKENFILES_PATTERNS)
            ?: throw SiteException("Tautan unduh Krakenfiles tidak ditemukan.")
        val direct = runCatching { URI(KRAKENFILES_BASE).resolve(candidate).toString() }
            .getOrDefault(candidate)
        return ResolvedMedia(direct, mapOf("Referer" to url))
    }

    private fun firstLink(html: String, patterns: List<Regex>): String? {
        for (pattern in patterns) {
            val match = pattern.find(html) ?: continue
            return match.groupValues[1].replace("&amp;", "&")
        }
        return null
    }

    private fun String.isMegaHost(): Boolean =
        this == "mega.nz" || this.endsWith(".mega.nz") ||
            this == "mega.co.nz" || this.endsWith(".mega.co.nz") ||
            this == "mega.io" || this.endsWith(".mega.io")

    private fun get(url: String, headers: Map<String, String> = emptyMap()): String {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", SITE_USER_AGENT)
            .header("Accept", HTML_ACCEPT)
        headers.forEach { (key, value) -> builder.header(key, value) }
        client.newCall(builder.get().build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("halaman menjawab kode ${response.code}")
            }
            return response.body?.string().orEmpty()
        }
    }

    private fun postJson(url: String, json: String, headers: Map<String, String>): String {
        val body = json.toRequestBody(JSON_MEDIA_TYPE)
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", SITE_USER_AGENT)
            .post(body)
        headers.forEach { (key, value) -> builder.header(key, value) }
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("API menjawab kode ${response.code}")
            }
            return response.body?.string().orEmpty()
        }
    }

    private fun apiHeaders(referer: String): Map<String, String> = mapOf(
        "Accept" to "application/json",
        "Content-Type" to "application/json",
        "Authorization" to "Bearer $KURAMADRIVE_AUTH",
        "Origin" to "https://v1.kuramadrive.com",
        "Referer" to referer
    )

    private fun hostOf(url: String): String =
        runCatching { URI(url).host.orEmpty().lowercase() }.getOrDefault("")

    private data class DriveServer(
        val domain: String,
        val domainDrive: String,
        val label: String
    )

    private companion object {
        const val TAG = "Resolver"
        const val KURAMADRIVE_AUTH = "Dll5gl7Vo8MyAKbGotIhr5OFi8JxMo4JD0oPS"
        const val GOFILE_TOKEN = "4fd6sg89d7s6"
        const val KRAKENFILES_BASE = "https://krakenfiles.com/"
        const val HTML_ACCEPT =
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"

        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val PIXELDRAIN_HOSTS = setOf("pixeldrain.com", "pixeldrain.net", "pixeldra.in")
        val KURAMADRIVE_PATH = Regex(
            "^/(kdrive|kturbo)/([A-Za-z0-9_-]+)",
            RegexOption.IGNORE_CASE
        )
        val PIXELDRAIN_PATH = Regex("^/(u|d)/([A-Za-z0-9_-]+)")
        val GOFILE_PATH = Regex("^/d/([A-Za-z0-9_-]+)")
        val ACEFILE_PATTERNS = listOf(
            Regex(
                """href="(https?://[^"]*acefile[^"]*/download/[^"]+)""",
                RegexOption.IGNORE_CASE
            ),
            Regex(
                """"(https?://[^"]*dl\d*\.acefile\.co/[^"]+)"""",
                RegexOption.IGNORE_CASE
            ),
            Regex(
                """data-url="(https?://[^"]*acefile[^"]+)""",
                RegexOption.IGNORE_CASE
            )
        )
        val KRAKENFILES_PATTERNS = listOf(
            Regex(
                """href="(https?://[^"]*krakenfiles\.com/download/[^"]+)""",
                RegexOption.IGNORE_CASE
            ),
            Regex(
                """"(https?://[^"]*krakenfiles\.com/download/[^"]+)"""",
                RegexOption.IGNORE_CASE
            ),
            Regex(
                """href="(/download/[^"]+)""",
                RegexOption.IGNORE_CASE
            )
        )
        val GDRIVE_PATH = Regex("/file/d/([A-Za-z0-9_-]+)")
        val MEDIAFIRE_LINK = Regex(
            "href=\"(https://download[^\"]*mediafire\\.com/[^\"]+)\"",
            RegexOption.IGNORE_CASE
        )
    }
}
