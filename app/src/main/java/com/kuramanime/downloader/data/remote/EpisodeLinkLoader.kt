package com.kuramanime.downloader.data.remote

import kotlin.random.Random

/**
 * Memuat tautan unduhan episode yang dirender JavaScript.
 *
 * Alur mengikuti `kurama-dl.py`: baca `data-kk` -> ambil process.env dari
 * `/assets/js/<data-kk>.js` -> minta token halaman -> POST ulang halaman
 * episode dengan token tersebut.
 *
 * Konstanta di [DEFAULT_ENV] dan [LOAD_AUTH] adalah nilai cadangan dari JS
 * publik situs (bukan kredensial pengguna). Nilai terbaru tetap diambil dari
 * file JS situs bila tersedia.
 */
class EpisodeLinkLoader(private val http: KuramaHttpClient) {

    suspend fun load(episodeUrl: String, html: String): List<EpisodeMirror> {
        val context = MirrorExtractor.parseLinkContext(html, episodeUrl)
        val env = fetchEnv(context, episodeUrl) ?: DEFAULT_ENV
        val token = fetchAccessToken(context, env, episodeUrl)
            ?: throw SiteException(
                "Token akses halaman tidak didapat. Situs mungkin mengubah alurnya; coba lagi."
            )
        val page = fetchCurrentPage(context, episodeUrl)

        val fetched = http.postForm(
            pathOrUrl = episodeUrl,
            query = mapOf(
                (env[PAGE_TOKEN_KEY] ?: DEFAULT_ENV.getValue(PAGE_TOKEN_KEY)) to token,
                (env[STREAM_SERVER_KEY] ?: DEFAULT_ENV.getValue(STREAM_SERVER_KEY)) to
                    STREAM_SERVER,
                "page" to page.toString()
            ),
            form = mapOf("authorization" to LOAD_AUTH, "data" to ""),
            referer = episodeUrl,
            headers = mapOf(
                "X-Requested-With" to "XMLHttpRequest",
                "Accept" to "text/html, */*; q=0.01"
            )
        )

        return MirrorExtractor.parseMirrors(fetched.html, fetched.finalUrl)
    }

    private suspend fun fetchEnv(
        context: EpisodeLinkContext,
        episodeUrl: String
    ): Map<String, String>? {
        if (context.pageKey.isBlank()) {
            return null
        }

        return runCatching {
            val fetched = http.get(
                pathOrUrl = "${context.appUrl}/assets/js/${context.pageKey}.js",
                referer = episodeUrl
            )
            MirrorExtractor.parseEnv(fetched.html, DEFAULT_ENV)
        }.getOrNull()
    }

    private suspend fun fetchAccessToken(
        context: EpisodeLinkContext,
        env: Map<String, String>,
        episodeUrl: String
    ): String? {
        val route = env[ROUTE_KEY].orEmpty()
        if (route.isBlank()) {
            return null
        }

        val tokenUrl = "${context.appUrl}/${env[PREFIX_KEY].orEmpty()}$route"
        return runCatching {
            val fetched = http.get(
                pathOrUrl = tokenUrl,
                referer = episodeUrl,
                headers = mapOf(
                    "X-Fuck-ID" to "${env[AUTH_KEY].orEmpty()}:${env[AUTH_TOKEN].orEmpty()}",
                    "X-Request-ID" to randomId(RANDOM_ID_LENGTH),
                    "X-Request-Index" to "0",
                    "X-Requested-With" to "XMLHttpRequest",
                    "Accept" to "text/plain, */*; q=0.01"
                )
            )
            fetched.html.trim().ifBlank { null }
        }.getOrElse { error ->
            throw SiteException("Gagal meminta token halaman: ${error.message}", error)
        }
    }

    private suspend fun fetchCurrentPage(
        context: EpisodeLinkContext,
        episodeUrl: String
    ): Int {
        val checkUrl = context.checkUrl ?: return 1
        val headers = mutableMapOf(
            "X-Requested-With" to "XMLHttpRequest",
            "Accept" to "application/json, text/javascript, */*; q=0.01"
        )
        context.csrfToken?.let { headers["X-CSRF-TOKEN"] = it }

        return runCatching {
            val fetched = http.get(checkUrl, referer = episodeUrl, headers = headers)
            fetched.html.trim().trim('"').toIntOrNull() ?: 1
        }.getOrDefault(1)
    }

    private fun randomId(length: Int): String = buildString(length) {
        repeat(length) { append(ID_CHARS[Random.nextInt(ID_CHARS.length)]) }
    }

    private companion object {
        const val STREAM_SERVER = "kuramadrive"
        const val LOAD_AUTH = "kJuHHkaqcBFXiGMHQf6bJw8YAyDcwGD8Ur"
        const val RANDOM_ID_LENGTH = 6

        const val PREFIX_KEY = "MIX_PREFIX_AUTH_ROUTE_PARAM"
        const val ROUTE_KEY = "MIX_AUTH_ROUTE_PARAM"
        const val AUTH_KEY = "MIX_AUTH_KEY"
        const val AUTH_TOKEN = "MIX_AUTH_TOKEN"
        const val PAGE_TOKEN_KEY = "MIX_PAGE_TOKEN_KEY"
        const val STREAM_SERVER_KEY = "MIX_STREAM_SERVER_KEY"

        const val ID_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

        val DEFAULT_ENV = mapOf(
            PREFIX_KEY to "assets/",
            ROUTE_KEY to "Ks6sqSgloPTlHMl.txt",
            AUTH_KEY to "rFj8fp1nxMuNfKq",
            AUTH_TOKEN to "ijjAwj6Jze0kscx",
            PAGE_TOKEN_KEY to "Ub3BzhijicHXZdv",
            STREAM_SERVER_KEY to "C2XAPerzX1BM7V9"
        )
    }
}
