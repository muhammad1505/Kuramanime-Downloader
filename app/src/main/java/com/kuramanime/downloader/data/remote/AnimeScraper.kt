package com.kuramanime.downloader.data.remote

import java.net.URI
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * Parser HTML situs sumber. Selector mengikuti struktur yang dipakai
 * `kurama-dl.py`: kartu `.product__item` (desktop) atau
 * `.product__sidebar__view__item` / `.filter__gallery` (mobile).
 */
object AnimeScraper {

    /** Kartu "Anime Terbaru" pada beranda. */
    fun parseLatestPage(html: String, pageUrl: String): List<AnimeCard> {
        val document = Jsoup.parse(html, pageUrl)
        val cards = LinkedHashMap<String, AnimeCard>()

        for (node in document.select(".product__sidebar__view__item")) {
            val link = node.parents().firstOrNull { it.tagName() == "a" && it.hasAttr("href") }
                ?: node.selectFirst("a[href]")
                ?: continue
            val href = link.absUrl("href").substringBefore('#')
            val animeUrl = EPISODE_SUFFIX.replace(href, "")
            if (!isAnimeUrl(animeUrl)) {
                continue
            }

            val title = cleanText(node.selectFirst("h5")?.text()) ?: continue
            val poster = cleanText(node.absUrl("data-setbg"))
                ?.takeIf { it.isNotBlank() }
                ?: cleanText(node.selectFirst("img")?.absUrl("src"))
            val meta = listOfNotNull(
                cleanText(node.selectFirst(".ep")?.text()),
                cleanText(node.selectFirst(".view")?.text())
            ).joinToString(" · ")

            cards.putIfAbsent(
                animeUrl,
                AnimeCard(title = title, animeUrl = animeUrl, posterUrl = poster, meta = meta)
            )
        }

        return cards.values.toList()
    }

    /**
     * Daftar "Sedang Tayang" dari halaman `/quick/ongoing?order_by=updated`.
     *
     * Kartu di halaman ini membungkus tautan episode, jadi URL dikembalikan ke
     * halaman anime sebelum disimpan. Halaman daftar memakai markup
     * `.filter__gallery` yang berbeda dari hasil pencarian.
     */
    fun parseOngoingPage(html: String, pageUrl: String, page: Int): AnimeSearchPage {
        val document = Jsoup.parse(html, pageUrl)
        val container = document.getElementById("animeList") ?: document
        val results = LinkedHashMap<String, AnimeSearchResult>()

        val nodes = container.select(
            ".filter__gallery, .product__item, .product__sidebar__view__item"
        )
        for (node in nodes) {
            val card = if (node.hasClass("filter__gallery")) {
                node.selectFirst(".product__sidebar__view__item") ?: node
            } else {
                node
            }
            val link = card.selectFirst("a[href]")
                ?: card.parents().firstOrNull { it.tagName() == "a" && it.hasAttr("href") }
                ?: node.selectFirst("a[href]")
                ?: continue
            val href = link.absUrl("href").substringBefore('#')
            if (href.isBlank()) {
                continue
            }

            val animeUrl = EPISODE_SUFFIX.replace(href, "")
            if (!isAnimeUrl(animeUrl) || results.containsKey(animeUrl)) {
                continue
            }

            val title = cleanText(card.selectFirst("h5")?.text())
                ?: cleanText(link.attr("title"))
                ?: cleanText(link.text())
                ?: continue
            val poster = cleanText(card.absUrl("data-setbg"))
                ?.takeIf { it.isNotBlank() }
                ?: cleanText(card.selectFirst("img")?.absUrl("src"))
            val type = cleanText(card.selectFirst(".view")?.text()).orEmpty()
            val status = cleanText(card.selectFirst(".status span")?.text())
                ?: cleanText(card.selectFirst(".d-none span")?.text())
                ?: ""
            val episode = cleanText(card.selectFirst(".ep")?.text()).orEmpty()
            val meta = listOf(episode, type)
                .filter { it.isNotBlank() }
                .joinToString(" · ")

            results[animeUrl] = AnimeSearchResult(
                title = title,
                url = animeUrl,
                meta = meta,
                type = type,
                status = status,
                posterUrl = poster
            )
        }

        return AnimeSearchPage(
            results = results.values.toList(),
            page = page,
            hasNextPage = hasNextPage(document, page)
        )
    }

    fun parseSearchPage(html: String, pageUrl: String, page: Int): AnimeSearchPage {
        val document = Jsoup.parse(html, pageUrl)
        val container = document.getElementById("animeList") ?: document

        var cards = container.select(".product__item")
        if (cards.isEmpty()) {
            cards = container.select(".product__sidebar__view__item")
        }
        if (cards.isEmpty()) {
            cards = container.select(".filter__gallery")
        }

        val results = LinkedHashMap<String, AnimeSearchResult>()

        fun add(
            title: String,
            url: String,
            meta: String,
            type: String,
            status: String,
            posterUrl: String?
        ) {
            val cleanUrl = url.substringBefore('#')
            if (cleanUrl.isBlank() || results.containsKey(cleanUrl)) {
                return
            }
            if (EPISODE_PATH.containsMatchIn(cleanUrl) || !isAnimeUrl(cleanUrl)) {
                return
            }
            results[cleanUrl] = AnimeSearchResult(
                title = cleanText(title) ?: cleanUrl,
                url = cleanUrl,
                meta = meta,
                type = type,
                status = status,
                posterUrl = posterUrl
            )
        }

        if (!cards.isEmpty()) {
            for (card in cards) {
                val link = card.selectFirst("a[href]")
                    ?: card.parents().firstOrNull { it.tagName() == "a" && it.hasAttr("href") }
                    ?: continue
                val url = link.absUrl("href")
                if (!isAnimeUrl(url)) {
                    continue
                }

                val titleNode = card.selectFirst("h5") ?: card.selectFirst(".sidebar-title-h5")
                val meta = mutableListOf<String>()

                fun addMeta(value: String?) {
                    val cleaned = cleanText(value) ?: return
                    if (cleaned !in meta) {
                        meta += cleaned
                    }
                }

                addMeta(card.selectFirst(".view")?.text())

                val kinds = card.select(".product__item__text ul li")
                    .mapNotNull { cleanText(it.text()) }
                kinds.forEach { addMeta(it) }

                val status = cleanText(card.selectFirst(".d-none span")?.text()).orEmpty()
                addMeta(status)

                val poster = cleanText(card.absUrl("data-setbg"))
                    ?.takeIf { it.isNotBlank() }
                    ?: cleanText(card.selectFirst("img")?.absUrl("src"))

                add(
                    title = cleanText(titleNode?.text()) ?: cleanText(link.text()).orEmpty(),
                    url = url,
                    meta = meta.joinToString(" · "),
                    type = kinds.firstOrNull().orEmpty(),
                    status = status,
                    posterUrl = poster
                )
            }
        } else {
            // Cadangan bila struktur kartu berubah: ambil tautan anime mana pun.
            for (link in container.select("a[href]")) {
                add(link.text(), link.absUrl("href"), "", "", "", null)
            }
        }

        return AnimeSearchPage(
            results = results.values.toList(),
            page = page,
            hasNextPage = hasNextPage(document, page)
        )
    }

    internal fun parseAnimePage(html: String, pageUrl: String): ParsedAnimePage {
        val document = Jsoup.parse(html, pageUrl)
        val rawLinks = mutableListOf<String>()

        // Daftar episode Kuramanime ada di atribut data-content (popover),
        // sehingga tag <a> di dalamnya tidak terbaca sebagai elemen DOM.
        for (tag in document.getAllElements()) {
            val content = tag.attr("data-content")
            if (content.isBlank()) {
                continue
            }
            EPISODE_HREF_IN_CONTENT.findAll(content).forEach { rawLinks += it.groupValues[1] }
        }

        for (link in document.select("a[href]")) {
            val href = link.attr("href")
            if (EPISODE_PATH.containsMatchIn(href)) {
                rawLinks += href
            }
        }

        ABSOLUTE_EPISODE_URL.findAll(html).forEach { rawLinks += it.value }

        val episodes = LinkedHashMap<Int, String>()
        for (raw in rawLinks) {
            val absolute = resolveUrl(raw.trim().trim('\'', '"'), pageUrl).substringBefore('#')
            val number = EPISODE_PATH.find(absolute)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            episodes.putIfAbsent(number, absolute)
        }

        val info = parseInfo(document)

        return ParsedAnimePage(
            title = extractTitle(document),
            posterUrl = extractPoster(document),
            synopsis = cleanText(document.selectFirst(".anime__details__text p")?.text()).orEmpty(),
            info = info,
            genres = extractGenres(document),
            episodes = episodes.entries
                .sortedBy { it.key }
                .map { AnimeEpisode(number = it.key, url = it.value) },
            nextPageUrl = nextEpisodePageUrl(document, pageUrl)
        )
    }

    private fun parseInfo(document: Document): List<AnimeInfoItem> {
        val items = LinkedHashMap<String, String>()
        for (row in document.select(".anime__details__widget li")) {
            val labelNode = row.selectFirst("span") ?: continue
            val label = cleanText(labelNode.text())?.trimEnd(':') ?: continue
            val valueNode = row.selectFirst(".col-9") ?: row
            val value = cleanText(valueNode.text())?.trimStart(':', ' ')?.trim().orEmpty()
            if (value.isBlank() || value == "?") {
                continue
            }
            items.putIfAbsent(label, value)
        }
        return items.map { AnimeInfoItem(label = it.key, value = it.value) }
    }

    private fun extractGenres(document: Document): List<String> =
        document.select(GENRE_LINK)
            .mapNotNull { cleanText(it.text())?.trimEnd(',') }
            .filter { it.isNotBlank() }
            .distinct()

    /**
     * URL sampul dari halaman anime atau episode. Halaman anime memakai
     * gambar milik situs; `og:image` menjadi cadangan untuk halaman episode
     * yang tidak menampilkan blok detail.
     */
    fun parsePosterPage(html: String, pageUrl: String): String? =
        extractPoster(Jsoup.parse(html, pageUrl))

    private fun extractPoster(document: Document): String? {
        val site = cleanText(
            document.selectFirst(".anime__details__pic, .anime__details__pic__mobile")
                ?.absUrl("data-setbg")
        )?.takeIf { it.isNotBlank() }
        if (site != null) {
            return site
        }
        return cleanText(document.selectFirst(OG_IMAGE)?.absUrl("content"))
            ?.takeIf { it.isNotBlank() }
    }

    private fun isAnimeUrl(url: String): Boolean {
        val path = runCatching { URI(url).path }.getOrNull() ?: return false
        return ANIME_PATH.find(path) != null
    }

    private fun hasNextPage(document: Document, page: Int): Boolean {
        val navigation = document.selectFirst(".product__pagination") ?: document
        return navigation.select("a[href]").any { link ->
            pageNumber(link.absUrl("href")) == page + 1
        }
    }

    private fun nextEpisodePageUrl(document: Document, pageUrl: String): String? {
        val content = document.getElementById("episodeLists")?.attr("data-content").orEmpty()
        if (content.isBlank()) {
            return null
        }

        val fragment = Jsoup.parse(content, pageUrl)
        val current = pageNumber(pageUrl)
        for (link in fragment.select("a.page__link__episode")) {
            val href = link.absUrl("href")
            if (href.isNotBlank() && pageNumber(href) > current) {
                return href
            }
        }
        return null
    }

    private fun pageNumber(url: String): Int =
        PAGE_QUERY.find(url)?.groupValues?.get(1)?.toIntOrNull() ?: 1

    private fun extractTitle(document: Document): String {
        val heading = cleanText(document.selectFirst(".anime__details__title h3")?.text())
        if (!heading.isNullOrBlank()) {
            return heading
        }

        val meta = cleanText(document.selectFirst(OG_TITLE)?.attr("content"))
        return meta?.replace(TITLE_SUFFIX, "")?.trim().orEmpty()
    }

    private fun resolveUrl(raw: String, pageUrl: String): String {
        if (raw.startsWith("http://") || raw.startsWith("https://")) {
            return raw
        }
        val base = pageUrl.toHttpUrlOrNull() ?: return raw
        return base.resolve(raw)?.toString() ?: raw
    }

    private fun cleanText(value: String?): String? = value
        ?.replace('\u00A0', ' ')
        ?.replace(WHITESPACE, " ")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

    private const val OG_IMAGE = "meta[property=\"og:image\"]"
    private const val OG_TITLE = "meta[property=\"og:title\"]"
    private const val GENRE_LINK = "a[href*=\"/properties/genre/\"]"

    private val EPISODE_SUFFIX = Regex("""/episode/\d+.*$""", RegexOption.IGNORE_CASE)
    private val EPISODE_PATH = Regex("/episode/(\\d+)", RegexOption.IGNORE_CASE)
    private val ANIME_PATH = Regex("^/anime/\\d+(?:/|$)", RegexOption.IGNORE_CASE)
    private val EPISODE_HREF_IN_CONTENT =
        Regex("""href=['"]([^'"]*?/episode/\d+[^'"]*)['"]""", RegexOption.IGNORE_CASE)
    private val ABSOLUTE_EPISODE_URL =
        Regex("""https?://[^"'\s<>]+/episode/\d+[^"'\s<>]*""", RegexOption.IGNORE_CASE)
    private val PAGE_QUERY = Regex("""[?&]page=(\d+)""")
    private val TITLE_SUFFIX = Regex("""\s*-\s*Kuramanime\s*$""", RegexOption.IGNORE_CASE)
    private val WHITESPACE = Regex("""\s+""")
}
