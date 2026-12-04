package com.kuramanime.downloader.data.remote

import com.kuramanime.downloader.data.log.FileLogger
import java.io.IOException
import java.net.CookieManager
import java.net.CookiePolicy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody

/** User-Agent situs, dipakai scraper dan pemuat gambar poster. */
const val SITE_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 " +
        "Chrome/120.0 Mobile Safari/537.36"

/** Kesalahan yang bisa ditampilkan langsung ke pengguna. */
class SiteException(message: String, cause: Throwable? = null) : Exception(message, cause)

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
    ): SitePage = withContext(Dispatchers.IO) {
        executeWithFailover(pathOrUrl, referer, headers)
    }

    suspend fun postForm(
        pathOrUrl: String,
        query: Map<String, String>,
        form: Map<String, String>,
        referer: String,
        headers: Map<String, String> = emptyMap()
    ): SitePage = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .apply { form.forEach { (key, value) -> add(key, value) } }
            .build()
        executePostWithFailover(pathOrUrl, referer, headers, query, body)
    }

    private fun executeWithFailover(
        pathOrUrl: String,
        referer: String?,
        headers: Map<String, String>
    ): SitePage {
        var lastError: Throwable? = null

        for (url in candidates(pathOrUrl)) {
            try {
                val page = execute(url, referer, headers)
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

    /**
     * POST yang tetap POST ketika situs mengalihkan domain. Setiap 301/302/
     * 303/307/308 diulang ke alamat [Location] dengan formulir yang sama.
     */
    private fun executePost(
        url: String,
        referer: String?,
        headers: Map<String, String>,
        body: RequestBody
    ): SitePage {
        var target = url
        var currentReferer = referer
        var hop = 0

        while (hop <= MAX_POST_REDIRECTS) {
            var next: String? = null
            val request = newRequest(target, currentReferer, headers, body)
            postClient.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                if (response.isRedirect) {
                    val location = response.header("Location").orEmpty()
                    next = response.request.url.resolve(location)?.toString()
                    currentReferer = finalUrl
                    logger?.info(
                        TAG,
                        "POST $finalUrl -> ${response.code}, lanjut ke ${next ?: location}"
                    )
                    return@use
                }

                if (!response.isSuccessful) {
                    logger?.warn(TAG, "POST $finalUrl -> ${response.code}")
                    throw SiteException("Situs mengembalikan kode ${response.code}.")
                }

                val html = response.body?.string().orEmpty()
                if (html.isBlank()) {
                    logger?.warn(TAG, "POST $finalUrl -> halaman kosong")
                    throw SiteException(
                        "Halaman tautan kosong. Struktur situs mungkin berubah."
                    )
                }
                logger?.info(TAG, "POST $finalUrl -> ${response.code} (${html.length} karakter)")
                return SitePage(html = html, finalUrl = finalUrl)
            }

            val destination = next
                ?: throw SiteException("Situs mengalihkan permintaan tautan tanpa tujuan.")
            target = destination
            hop++
        }

        throw SiteException("Situs terlalu sering mengalihkan permintaan tautan.")
    }

    private fun executePostWithFailover(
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

    private fun execute(
        url: String,
        referer: String?,
        headers: Map<String, String>
    ): SitePage {
        client.newCall(newRequest(url, referer, headers, body = null)).execute().use { response ->
            val finalUrl = response.request.url.toString()
            if (!response.isSuccessful) {
                logger?.warn(TAG, "GET $url -> ${response.code}")
                throw SiteException("Situs mengembalikan kode ${response.code}.")
            }

            val html = response.body?.string().orEmpty()
            if (html.isBlank()) {
                logger?.warn(TAG, "GET $finalUrl -> halaman kosong")
                throw SiteException("Halaman situs kosong. Struktur situs mungkin berubah.")
            }
            logger?.info(TAG, "GET $finalUrl -> ${response.code} (${html.length} karakter)")
            return SitePage(html = html, finalUrl = finalUrl)
        }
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
