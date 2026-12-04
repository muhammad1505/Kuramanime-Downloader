package com.kuramanime.downloader.data.repository

import com.kuramanime.downloader.data.log.FileLogger
import com.kuramanime.downloader.data.remote.AnimeCard
import com.kuramanime.downloader.data.remote.AnimeDetail
import com.kuramanime.downloader.data.remote.AnimeEpisode
import com.kuramanime.downloader.data.remote.AnimeInfoItem
import com.kuramanime.downloader.data.remote.AnimeScraper
import com.kuramanime.downloader.data.remote.AnimeSearchPage
import com.kuramanime.downloader.data.remote.EpisodeLinkCache
import com.kuramanime.downloader.data.remote.EpisodeLinkLoader
import com.kuramanime.downloader.data.remote.EpisodeLoadStage
import com.kuramanime.downloader.data.remote.EpisodeMirror
import com.kuramanime.downloader.data.remote.KuramaHttpClient
import com.kuramanime.downloader.data.remote.LinksNotReadyException
import com.kuramanime.downloader.data.remote.MirrorExtractor
import com.kuramanime.downloader.data.remote.SiteException
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException

/** Akses data anime dari situs sumber. */
class AnimeRepository(
    private val http: KuramaHttpClient,
    private val linkLoader: EpisodeLinkLoader,
    private val logger: FileLogger,
    private val linkCache: EpisodeLinkCache = EpisodeLinkCache()
) {
    /**
     * Anime terbaru diambil dari daftar "Sedang Tayang" yang diurutkan
     * berdasarkan update terakhir, bukan dari kartu sidebar beranda.
     */
    suspend fun latestAnime(): List<AnimeCard> {
        val page = ongoingAnime(page = 1)
        val cards = page.results.map { result ->
            AnimeCard(
                title = result.title,
                animeUrl = result.url,
                posterUrl = result.posterUrl,
                meta = listOf(result.meta, result.status)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
            )
        }
        logger.info(TAG, "Beranda: ${cards.size} anime terbaru dari daftar ongoing")
        return cards
    }

    /** Daftar anime yang sedang tayang, diurutkan dari update terakhir. */
    suspend fun ongoingAnime(page: Int = 1): AnimeSearchPage {
        val safePage = page.coerceAtLeast(1)
        val fetched = http.fetchPage(
            pathOrUrl = "/quick/ongoing?order_by=updated&page=$safePage",
            referer = "${http.siteBase()}/quick/ongoing?order_by=updated"
        )
        val result = AnimeScraper.parseOngoingPage(fetched.html, fetched.finalUrl, safePage)
        logger.info(TAG, "Anime terbaru halaman $safePage: ${result.results.size} anime")
        return result
    }

    suspend fun search(keyword: String, page: Int = 1): AnimeSearchPage {
        val query = URLEncoder.encode(keyword, Charsets.UTF_8.name())
        val fetched = http.fetchPage(
            pathOrUrl = "/anime?search=$query&page=$page",
            referer = "${http.siteBase()}/anime"
        )
        val result = AnimeScraper.parseSearchPage(fetched.html, fetched.finalUrl, page)
        logger.info(TAG, "Pencarian \"$keyword\" halaman $page: ${result.results.size} hasil")
        return result
    }

    /**
     * Sampul untuk baris unduhan lama yang belum menyimpan poster. Halaman
     * episode hanya membawa `og:image`; halaman anime yang sama punya gambar
     * situs, jadi URL anime diturunkan dari URL episode lebih dulu.
     */
    suspend fun posterForEpisode(episodeUrl: String): String? {
        val animeUrl = episodeUrl.substringBefore("/episode/", episodeUrl)
        val target = if (animeUrl != episodeUrl) animeUrl else episodeUrl
        val fetched = http.fetchPage(target, referer = episodeUrl)
        return AnimeScraper.parsePosterPage(fetched.html, fetched.finalUrl)
            ?: if (target != episodeUrl) {
                val fallback = http.fetchPage(episodeUrl, referer = episodeUrl)
                AnimeScraper.parsePosterPage(fallback.html, fallback.finalUrl)
            } else {
                null
            }
    }

    suspend fun animeDetail(animeUrl: String): AnimeDetail {
        val episodes = LinkedHashMap<Int, String>()
        val visited = mutableSetOf<String>()
        var pageUrl = animeUrl
        var title = ""
        var posterUrl: String? = null
        var synopsis = ""
        var info: List<AnimeInfoItem> = emptyList()
        var genres: List<String> = emptyList()
        var pages = 0

        while (pageUrl.isNotBlank() && pages < MAX_EPISODE_PAGES && visited.add(pageUrl)) {
            val fetched = http.fetchPage(pageUrl, referer = animeUrl)
            val parsed = AnimeScraper.parseAnimePage(fetched.html, fetched.finalUrl)

            if (title.isBlank()) {
                title = parsed.title
                posterUrl = parsed.posterUrl
                synopsis = parsed.synopsis
                info = parsed.info
                genres = parsed.genres
            }
            parsed.episodes.forEach { episodes.putIfAbsent(it.number, it.url) }

            pages++
            pageUrl = parsed.nextPageUrl.orEmpty()
        }

        val detail = AnimeDetail(
            title = title.ifBlank { animeUrl },
            url = animeUrl,
            posterUrl = posterUrl,
            synopsis = synopsis,
            type = info.firstOrNull { it.label == "Tipe" }?.value.orEmpty(),
            status = info.firstOrNull { it.label == "Status" }?.value.orEmpty(),
            score = info.firstOrNull { it.label == "Skor" }?.value,
            genres = genres,
            info = info,
            episodes = episodes.entries
                .sortedBy { it.key }
                .map { AnimeEpisode(number = it.key, url = it.value) }
        )
        logger.info(
            TAG,
            "Detail anime \"${detail.title}\": ${detail.episodes.size} episode dari $pages halaman"
        )
        return detail
    }

    /**
     * Tautan mirror satu episode. Bila tautan belum ada di HTML awal, alur
     * token situs dijalankan lewat [EpisodeLinkLoader].
     */
    suspend fun episodeMirrors(
        episodeUrl: String,
        onStage: (EpisodeLoadStage) -> Unit = {}
    ): List<EpisodeMirror> {
        linkCache.get(episodeUrl)?.let { cached ->
            logger.info(TAG, "Tautan episode $episodeUrl: ${cached.size} tautan dari cache")
            return cached
        }

        onStage(EpisodeLoadStage.CONNECTING)
        val fetched = http.fetchPage(episodeUrl, referer = episodeUrl)
        val staticMirrors = MirrorExtractor.parseMirrors(fetched.html, fetched.finalUrl)

        val needsDynamic = staticMirrors.none { it.url != null } ||
            fetched.html.contains(ERROR_MARKER) ||
            fetched.html.contains(READY_MARKER)

        var dynamicFailure: Throwable? = null
        val dynamicMirrors = if (needsDynamic) {
            try {
                linkLoader.load(episodeUrl, fetched.html, onStage)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                dynamicFailure = error
                logger.warn(
                    TAG,
                    "Gagal memuat tautan dinamis: ${error.message ?: error.javaClass.simpleName}"
                )
                emptyList()
            }
        } else {
            emptyList()
        }
        val dynamicError = dynamicFailure?.message

        // Tombol pada HTML awal belum tentu punya tautan. Entri tanpa URL hanya
        // dipertahankan bila tidak ada tautan sama sekali untuk kualitas dan
        // label yang sama, supaya daftar tidak berisi baris ganda yang sebagian
        // kosong dan sebagian bertautan.
        val all = staticMirrors + dynamicMirrors
        val labelsWithUrl = all.filter { it.url != null }
            .map { mirror -> mirror.quality to mirror.label }
            .toSet()
        val seenUrls = mutableSetOf<String>()
        val mirrors = all.filter { mirror ->
            val url = mirror.url
            if (url == null) {
                (mirror.quality to mirror.label) !in labelsWithUrl
            } else {
                seenUrls.add(url)
            }
        }
        logger.info(
            TAG,
            "Tautan episode $episodeUrl: statis ${staticMirrors.size}, " +
                "dinamis ${dynamicMirrors.size}, dengan URL ${mirrors.count { it.url != null }}" +
                (dynamicError?.let { ", gagal: $it" } ?: "")
        )
        // Kegagalan tidak disimpan; hanya hasil yang punya tautan.
        linkCache.put(episodeUrl, mirrors)

        if (mirrors.none { it.url != null }) {
            val failure = dynamicFailure
            // Kegagalan jaringan/token diteruskan apa adanya supaya layar bisa
            // membedakannya dari "situs memang belum menyiapkan tautan".
            if (failure is SiteException) {
                throw failure
            }
            val reason = dynamicError?.let { " ($it)" }.orEmpty()
            throw LinksNotReadyException(NOT_READY_MESSAGE + reason)
        }
        return mirrors
    }

    private companion object {
        const val TAG = "Scraper"
        const val MAX_EPISODE_PAGES = 30
        const val ERROR_MARKER = "Terjadi kesalahan saat mengambil tautan unduh"
        const val READY_MARKER = "Tautan unduh sudah tersedia"
        const val NOT_READY_MESSAGE =
            "Situs belum memuat tautan unduhan untuk episode ini. Episode baru " +
                "biasanya butuh beberapa menit; tekan coba lagi sebentar lagi."
    }
}
