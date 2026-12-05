package com.kuramanime.downloader.data.remote

import com.kuramanime.downloader.data.log.FileLogger
import java.io.IOException
import java.net.CookieManager
import java.net.CookiePolicy
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response

/** User-Agent situs, dipakai scraper dan pemuat gambar poster. */
const val SITE_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 " +
        "Chrome/120.0 Mobile Safari/537.36"

/** Kesalahan yang bisa ditampilkan langsung ke pengguna. */
open class SiteException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Situs menjawab dengan normal tetapi belum menyiapkan tautan unduhan untuk
 * episode ini. Bisa dicoba lagi nanti tanpa mengubah pengaturan apa pun.
 */
class LinksNotReadyException(message: String, cause: Throwable? = null) :
    SiteException(message, cause)

data class SitePage(val html: String, val finalUrl: String)

/**
 * Client HTTP untuk situs sumber.
 *
 * Domain Kuramanime bisa berpindah (mis. v20 -> v21), jadi setiap permintaan
 * dicoba ke domain aktif lalu ke domain default, dan domain hasil redirect
 * disimpan untuk permintaan berikutnya.
 */
class KuramaHttpClient(
    val client: OkHttpClient = defaultClient(),
    private val logger: FileLogger? = null
) {
    /**
     * Klien khusus POST. Redirect otomatis dimatikan karena OkHttp mengubah
     * POST menjadi GET saat situs mengalihkan domain (301/302/303), sehingga
     * isi formulir hilang dan situs membalas halaman "tautan belum termuat".
     */
    private val postClient: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .build()

    @Volatile
    private var siteBase: String = DEFAULT_BASE

    fun siteBase(): String = siteBase

    suspend fun fetchPage(pathOrUrl: String, referer: String? = null): SitePage =
        get(pathOrUrl, referer)

    suspend fun get(
        pathOrUrl: String,
        referer: String? = null,
        headers: Map<String, String> = emptyMap()
    ): SitePage = executeWithFailover(pathOrUrl, referer, headers)

    suspend fun postForm(
        pathOrUrl: String,
        query: Map<String, String>,
        form: Map<String, String>,
        referer: String,
        headers: Map<String, String> = emptyMap()
    ): SitePage {
        val body = FormBody.Builder()
            .apply { form.forEach { (key, value) -> add(key, value) } }
            .build()
        return executePostWithFailover(pathOrUrl, referer, headers, query, body)
    }

    private suspend fun executeWithFailover(
        pathOrUrl: String,
        referer: String?,
        headers: Map<String, String>
    ): SitePage {
        var lastError: Throwable? = null

        for (url in candidates(pathOrUrl)) {
            // Gangguan jaringan sesaat cukup diulang ke alamat yang sama; bila
            // tetap gagal baru pindah ke domain cadangan.
            var attempt = 0
            while (true) {
                try {
                    val page = execute(url, referer, headers)
                    rememberSiteBase(page.finalUrl)
                    return page
                } catch (error: SiteException) {
                    lastError = error
                    break
                } catch (error: IOException) {
                    lastError = error
                    if (attempt >= MAX_IO_RETRIES) {
                        break
                    }
                    attempt++
                    logger?.warn(
                        TAG,
                        "GET $url gagal (${error.message}), ulangi $attempt/$MAX_IO_RETRIES"
                    )
                    delay(RETRY_DELAY_MS * attempt)
                }
            }
        }

        val failure = lastError
        if (failure is SiteException) {
            throw failure
        }
        throw SiteException(CONNECTION_MESSAGE, failure)
    }

    /**
     * POST yang tetap POST ketika situs mengalihkan domain. Setiap 301/302/
     * 303/307/308 diulang ke alamat [Location] dengan formulir yang sama.
     */
    private suspend fun executePost(
        url: String,
        referer: String?,
        headers: Map<String, String>,
        body: RequestBody
    ): SitePage {
        var target = url
        var currentReferer = referer
        var hop = 0

        while (hop <= MAX_POST_REDIRECTS) {
            val raw = fetch(postClient, newRequest(target, currentReferer, headers, body))
            val finalUrl = raw.url
            if (raw.isRedirect) {
                val location = raw.location.orEmpty()
                val next = raw.url.toHttpUrlOrNull()?.resolve(location)?.toString()
                currentReferer = finalUrl
                logger?.info(
                    TAG,
                    "POST $finalUrl -> ${raw.code}, lanjut ke ${next ?: location}"
                )
                target = next
                    ?: throw SiteException("Situs mengalihkan permintaan tautan tanpa tujuan.")
                hop++
                continue
            }

            if (raw.code !in 200..299) {
                logger?.warn(TAG, "POST $finalUrl -> ${raw.code}")
                throw SiteException("Situs mengembalikan kode ${raw.code}.")
            }

            if (raw.html.isBlank()) {
                logger?.warn(TAG, "POST $finalUrl -> halaman kosong")
                throw SiteException(
                    "Halaman tautan kosong. Struktur situs mungkin berubah."
                )
            }
            logger?.info(TAG, "POST $finalUrl -> ${raw.code} (${raw.html.length} karakter)")
            return SitePage(html = raw.html, finalUrl = finalUrl)
        }

        throw SiteException("Situs terlalu sering mengalihkan permintaan tautan.")
    }

    private suspend fun executePostWithFailover(
        pathOrUrl: String,
        referer: String?,
        headers: Map<String, String>,
        query: Map<String, String>,
        body: RequestBody
    ): SitePage {
        var lastError: Throwable? = null

        // URL dari halaman situs dicoba lebih dulu supaya POST langsung ke
        // domain yang menyajikan halaman, bukan domain lama hasil redirect.
        for (url in candidates(pathOrUrl, preferGivenUrl = true)) {
            try {
                val target = if (query.isEmpty()) url else appendQuery(url, query)
                val page = executePost(target, referer, headers, body)
                rememberSiteBase(page.finalUrl)
                return page
            } catch (error: SiteException) {
                lastError = error
            } catch (error: IOException) {
                lastError = error
            }
        }

        val failure = lastError
        if (failure is SiteException) {
            throw failure
        }
        throw SiteException(CONNECTION_MESSAGE, failure)
    }

    private fun newRequest(
        url: String,
        referer: String?,
        headers: Map<String, String>,
        body: RequestBody?
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", SITE_USER_AGENT)
            .header("Accept", ACCEPT_HTML)
            .header("Accept-Language", "en-US,en;q=0.9,id;q=0.8")

        headers.forEach { (key, value) -> builder.header(key, value) }
        if (!referer.isNullOrBlank()) {
            builder.header("Referer", referer)
        }
        if (body == null) {
            builder.get()
        } else {
            builder.post(body)
        }
        return builder.build()
    }

    private suspend fun execute(
        url: String,
        referer: String?,
        headers: Map<String, String>
    ): SitePage {
        val raw = fetch(client, newRequest(url, referer, headers, body = null))
        if (raw.code !in 200..299) {
            logger?.warn(TAG, "GET $url -> ${raw.code}")
            throw SiteException("Situs mengembalikan kode ${raw.code}.")
        }

        if (raw.html.isBlank()) {
            logger?.warn(TAG, "GET ${raw.url} -> halaman kosong")
            throw SiteException("Halaman situs kosong. Struktur situs mungkin berubah.")
        }
        logger?.info(TAG, "GET ${raw.url} -> ${raw.code} (${raw.html.length} karakter)")
        return SitePage(html = raw.html, finalUrl = raw.url)
    }

    /**
     * Satu permintaan HTTP yang bisa dibatalkan coroutine. Memakai `enqueue`
     * supaya `withTimeoutOrNull` di layar benar-benar menghentikan koneksi yang
     * menggantung di jaringan lambat, bukan menunggu `callTimeout` selesai.
     */
    private suspend fun fetch(client: OkHttpClient, request: Request): RawPage =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, error: IOException) {
                        if (!continuation.isCancelled) {
                            continuation.resumeWithException(error)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val result = runCatching {
                            response.use {
                                RawPage(
                                    code = response.code,
                                    isRedirect = response.isRedirect,
                                    url = response.request.url.toString(),
                                    location = response.header("Location"),
                                    html = response.body?.string().orEmpty()
                                )
                            }
                        }
                        if (continuation.isCancelled) {
                            return
                        }
                        result.onSuccess { page -> continuation.resume(page) }
                            .onFailure { error -> continuation.resumeWithException(error) }
                    }
                }
            )
        }

    private fun appendQuery(url: String, query: Map<String, String>): String {
        val parsed = url.toHttpUrlOrNull() ?: return url
        val builder = parsed.newBuilder()
        query.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        return builder.build().toString()
    }

    /**
     * Daftar URL yang dicoba berurutan. Path relatif memakai domain aktif,
     * URL absolut dari domain lama diganti ke domain aktif tanpa mengubah path.
     */
    private fun candidates(pathOrUrl: String, preferGivenUrl: Boolean = false): List<String> {
        val value = pathOrUrl.trim()
        if (value.isEmpty()) {
            return emptyList()
        }

        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            val path = if (value.startsWith("/")) value else "/$value"
            return listOf(siteBase + path, DEFAULT_BASE + path).distinct()
        }

        val parsed = value.toHttpUrlOrNull() ?: return listOf(value)
        if (!parsed.host.contains(HOST_KEYWORD, ignoreCase = true)) {
            return listOf(value)
        }

        val path = parsed.encodedPath + (parsed.encodedQuery?.let { "?$it" } ?: "")
        val ordered = listOf(siteBase + path, DEFAULT_BASE + path, value).distinct()
        return if (preferGivenUrl) listOf(value) + ordered else ordered
    }

    private data class RawPage(
        val code: Int,
        val isRedirect: Boolean,
        val url: String,
        val location: String?,
        val html: String
    )

    private fun rememberSiteBase(finalUrl: String) {
        val parsed = finalUrl.toHttpUrlOrNull() ?: return
        if (parsed.host.contains(HOST_KEYWORD, ignoreCase = true)) {
            siteBase = "${parsed.scheme}://${parsed.host}"
        }
    }

    private companion object {
        const val TAG = "HTTP"
        const val DEFAULT_BASE = "https://kuramanime.com"
        const val HOST_KEYWORD = "kuramanime"
        const val MAX_POST_REDIRECTS = 3
        const val MAX_IO_RETRIES = 1
        const val RETRY_DELAY_MS = 350L
        const val CONNECTION_MESSAGE = "Tidak dapat terhubung ke situs sumber."

        const val ACCEPT_HTML =
            "text/html,application/xhtml+xml,application/xml;q=0.9," +
                "image/avif,image/webp,*/*;q=0.8"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .cookieJar(SessionCookieJar())
            .build()
    }
}

/**
 * Cookie jar sederhana berbasis [CookieManager]. Situs memerlukan cookie sesi
 * dari halaman episode agar permintaan tautan unduhan (POST) diterima.
 */
private class SessionCookieJar : CookieJar {
    private val manager = CookieManager(null, CookiePolicy.ACCEPT_ALL)

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) {
            return
        }
        manager.put(url.toUri(), cookies.groupBy({ it.name }, { it.value }))
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val stored = runCatching { manager.cookieStore.get(url.toUri()) }.getOrNull()
            ?: return emptyList()
        return stored.mapNotNull { cookie -> Cookie.parse(url, "${cookie.name}=${cookie.value}") }
    }
}
