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
import org.json.JSONArray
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
    private val gofileResolver = GofileResolver(client, logger)
    private val probeClient = client.newBuilder()
        .callTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    /**
     * Apakah tautan mirror ini bisa diputar langsung di aplikasi.
     *
     * Hanya host yang punya alur resolve di [resolve] yang pasti menghasilkan
     * berkas media; host lain (MEGA terenkripsi, terabox, zippy, dst.) hanya
     * bisa diunduh, jadi tombol putar dimatikan supaya pemutar tidak langsung
     * gagal. Tautan yang sudah menunjuk berkas media tetap diizinkan walau
     * host-nya belum dikenali.
     */
    fun canPlay(url: String?): Boolean {
        if (url.isNullOrBlank()) {
            return false
        }
        val host = hostOf(url)
        if (host.isMegaHost()) {
            return false
        }
        if (STREAMABLE_HOSTS.any { host == it || host.endsWith(".$it") }) {
            return true
        }
        return DIRECT_MEDIA_PATH.containsMatchIn(url.lowercase())
    }

    /**
     * Waktu respons host dalam milidetik, atau null bila tidak bisa dihubungi.
     * Dipakai saat memilih server pengganti; HEAD yang ditolak server tetap
     * dihitung sebagai host yang merespons selama bukan galat server.
     */
    suspend fun latencyMs(url: String): Long? = withContext(Dispatchers.IO) {
        val started = System.nanoTime()
        runCatching {
            val request = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", SITE_USER_AGENT)
                .build()
            probeClient.newCall(request).execute().use { response ->
                response.code < 500
            }
        }.getOrNull()?.let { (System.nanoTime() - started) / 1_000_000L }
    }

    /** @throws SiteException bila tautan halaman tidak bisa diubah menjadi media. */
    suspend fun resolve(url: String): ResolvedMedia = withContext(Dispatchers.IO) {
        val host = hostOf(url)
        val resolved = when {
            host.endsWith("kuramadrive.com") -> resolveKuramaDrive(url)
            host in PIXELDRAIN_HOSTS -> resolvePixelDrain(url)
            host == "drive.google.com" || host == "docs.google.com" -> resolveGoogleDrive(url)
            host.endsWith("mediafire.com") -> resolveMediaFire(url)
            host.endsWith("dropbox.com") -> resolveDropbox(url)
            host.endsWith("gofile.io") -> gofileResolver.resolve(url)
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
        // Dropbox mengirim halaman preview bila dl=0; ganti parameternya bila
        // sudah ada, bukan menambahkan dl=1 di belakang dl=0.
        val withoutMode = url
            .replace("?dl=0", "?dl=1")
            .replace("&dl=0", "&dl=1")
        if (withoutMode.contains("dl=1")) {
            return ResolvedMedia(withoutMode)
        }
        val separator = if (withoutMode.contains('?')) "&" else "?"
        return ResolvedMedia("$withoutMode${separator}dl=1")
    }

    /**
     * Halaman Acefile -> endpoint mirror gratis -> tautan langsung.
     *
     * Acefile hanya memberi tautan bila mirror gratis sedang tersedia; bila
     * tidak, unduhan memang harus lewat login. Cookie dari halaman berkas tetap
     * dikirim karena mirror memeriksa sesi yang sama.
     */
    private fun resolveAcefile(url: String): ResolvedMedia {
        val path = runCatching { URI(url).path.orEmpty() }.getOrDefault("")
        val fileId = ACEFILE_PATH.find(path)?.groupValues?.get(1)
            ?: throw SiteException("Tautan Acefile tidak dikenali.")
        val pageUrl = "https://acefile.co/f/$fileId"

        val pageRequest = Request.Builder()
            .url(pageUrl)
            .header("User-Agent", SITE_USER_AGENT)
            .header("Accept", HTML_ACCEPT)
            .build()
        var cookies = ""
        val page = runCatching { client.newCall(pageRequest).execute() }
            .getOrElse { error ->
                throw SiteException("Gagal menghubungi Acefile: ${error.message}")
            }
        page.use { response ->
            cookies = response.headers("Set-Cookie")
                .map { it.substringBefore(';').trim() }
                .filter { it.isNotEmpty() }
                .joinToString("; ")
            if (response.code == 404 || response.code == 410 || response.code == 451) {
                throw SiteException("Berkas sudah dihapus dari Acefile.")
            }
            if (!response.isSuccessful) {
                throw SiteException("Acefile mengembalikan kode ${response.code}.")
            }
            val body = response.body?.string().orEmpty().lowercase()
            if ("no-login-dl" !in body && ACEFILE_DEAD_MARKERS.any { it in body }) {
                throw SiteException("Berkas sudah dihapus atau tautannya tidak valid di Acefile.")
            }
        }

        val mirrorRequest = Request.Builder()
            .url("https://acefile.co/service/mirror_download/$fileId")
            .header("User-Agent", SITE_USER_AGENT)
            .header("Accept", "application/json")
            .header("Referer", pageUrl)
            .header("X-Requested-With", "XMLHttpRequest")
            .apply { if (cookies.isNotEmpty()) header("Cookie", cookies) }
            .build()
        val mirror = runCatching { client.newCall(mirrorRequest).execute() }
            .getOrElse { error ->
                throw SiteException("Gagal menghubungi mirror Acefile: ${error.message}")
            }
        return mirror.use { response ->
            if (response.code == 404 || response.code == 410 || response.code == 451) {
                throw SiteException("Berkas sudah dihapus dari Acefile.")
            }
            if (response.code == 429) {
                throw SiteException("Terkena limit Acefile, coba lagi nanti.")
            }
            if (!response.isSuccessful) {
                throw SiteException("Acefile mengembalikan kode ${response.code}.")
            }
            val body = response.body?.string().orEmpty()
            val direct = runCatching { acefileDirectLink(body) }.getOrNull()
                ?: throw SiteException(
                    "Acefile hanya menyediakan unduhan lewat login " +
                        "(mirror gratis belum tersedia)."
                )
            ResolvedMedia(
                url = direct,
                headers = if (cookies.isBlank()) emptyMap() else mapOf("Cookie" to cookies)
            )
        }
    }

    /** Jawaban mirror berupa array JSON atau objek berisi kunci `AceFile`. */
    private fun acefileDirectLink(body: String): String? {
        val text = body.trim()
        if (text.isEmpty()) return null

        val direct = when {
            text.startsWith("[") -> {
                val array = JSONArray(text)
                if (array.length() == 0) null else array.optJSONObject(0)?.optString("direct")
            }
            else -> {
                val array = JSONObject(text).optJSONArray("AceFile")
                if (array == null || array.length() == 0) {
                    null
                } else {
                    array.optJSONObject(0)?.optString("direct")
                }
            }
        }
        return direct?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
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
        const val KRAKENFILES_BASE = "https://krakenfiles.com/"
        const val HTML_ACCEPT =
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"

        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val PIXELDRAIN_HOSTS = setOf("pixeldrain.com", "pixeldrain.net", "pixeldra.in")

        /** Harus sejalan dengan cabang host di [resolve]. */
        val STREAMABLE_HOSTS = PIXELDRAIN_HOSTS + setOf(
            "kuramadrive.com",
            "drive.google.com",
            "docs.google.com",
            "drive.usercontent.google.com",
            "mediafire.com",
            "dropbox.com",
            "gofile.io",
            "acefile.co",
            "krakenfiles.com"
        )
        val DIRECT_MEDIA_PATH = Regex(
            "\\.(mp4|mkv|m4v|webm|m3u8|mpd|mov|ts)(\\?|$)",
            RegexOption.IGNORE_CASE
        )
        val KURAMADRIVE_PATH = Regex(
            "^/(kdrive|kturbo)/([A-Za-z0-9_-]+)",
            RegexOption.IGNORE_CASE
        )
        val PIXELDRAIN_PATH = Regex("^/(u|d)/([A-Za-z0-9_-]+)")
        val ACEFILE_PATH = Regex("^/f/([A-Za-z0-9]+)", RegexOption.IGNORE_CASE)
        val ACEFILE_DEAD_MARKERS = listOf(
            "file has been removed",
            "file has been deleted",
            "file not found",
            "file does not exist",
            "this file was deleted"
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
