package com.kuramanime.downloader.data.remote

import java.net.URI
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * Parser tombol mirror pada halaman episode.
 *
 * Halaman awal biasanya hanya berisi pesan "Terjadi kesalahan saat mengambil
 * tautan unduh"; tautan asli dimuat lewat token (lihat [EpisodeLinkLoader]).
 * Selector mengikuti `kurama-dl.py`: `#downloadLinkSection`, tombol berlabel
 * host (Extra/kDrive/MEGA/...) dan judul kualitas di atasnya.
 */
object MirrorExtractor {
    const val UNKNOWN_QUALITY = "Tanpa kualitas"
    const val OTHER_QUALITY = "Lainnya"

    fun parseMirrors(html: String, pageUrl: String): List<EpisodeMirror> {
        val document = Jsoup.parse(html, pageUrl)
        val scope = document.getElementById("downloadLinkSection")
            ?: document.selectFirst(".anime_episode_links")
            ?: document

        val mirrors = mutableListOf<EpisodeMirror>()
        val seen = mutableSetOf<String>()
        val handled = mutableSetOf<Element>()
        var quality = UNKNOWN_QUALITY

        fun add(label: String, url: String?, qualityValue: String) {
            val key = if (url == null) "$qualityValue|$label|nourl" else "$qualityValue|$url"
            if (!seen.add(key)) {
                return
            }
            mirrors += EpisodeMirror(
                label = label.ifBlank { "Link Tanpa Label" },
                quality = qualityValue,
                url = url
            )
        }

        for (element in scope.getAllElements()) {
            for (textNode in element.textNodes()) {
                if (QUALITY_PATTERN.containsMatchIn(textNode.text())) {
                    quality = cleanText(textNode.text())
                }
            }

            if (element.tagName() in SKIPPED_TAGS || element in handled) {
                continue
            }
            if (element.parents().any { it in handled }) {
                continue
            }

            val label = labelOf(element)
            if (label.isEmpty() || label.length > MAX_LABEL_LENGTH) {
                continue
            }
            if (HOST_LABEL.find(label) == null) {
                continue
            }

            // Lewati pembungkus yang berisi beberapa tombol; tombolnya
            // diproses satu per satu.
            val childLabels = element.select("*")
                .mapNotNull { child ->
                    labelOf(child).takeIf { it.isNotEmpty() && HOST_LABEL.find(it) != null }
                }
                .toSet()
            if (childLabels.size >= 2) {
                continue
            }

            handled += element

            val urls = collectUrls(element, pageUrl).filter { isUsableUrl(it, pageUrl) }
            if (urls.isEmpty()) {
                add(label, null, quality)
            } else {
                urls.forEach { add(label, it, quality) }
            }
        }

        // Cadangan: tautan yang memakai kata kunci mirror atau ekstensi media.
        val knownUrls = mirrors.mapNotNull { it.url }.toMutableSet()
        for (element in scope.select("a, button")) {
            val raw = LINK_ATTRIBUTES
                .firstNotNullOfOrNull { attribute ->
                    element.attr(attribute).takeIf { it.isNotBlank() }
                }
                ?: continue

            if (raw.startsWith("#") || raw.startsWith("javascript:") || raw.startsWith("mailto:")) {
                continue
            }

            val fullUrl = resolveUrl(raw, pageUrl)
            if (!isUsableUrl(fullUrl, pageUrl) || fullUrl in knownUrls) {
                continue
            }

            val label = labelOf(element)
            val combined = "$label $fullUrl".lowercase()
            val isCandidate = MIRROR_KEYWORDS.any { combined.contains(it) }
            val hasMediaExtension = MEDIA_EXTENSION.containsMatchIn(fullUrl.lowercase())

            if (isCandidate || hasMediaExtension) {
                knownUrls += fullUrl
                add(label, fullUrl, OTHER_QUALITY)
            }
        }

        return mirrors
    }

    internal fun parseLinkContext(html: String, pageUrl: String): EpisodeLinkContext {
        val document = Jsoup.parse(html, pageUrl)
        val appUrl = cleanText(document.getElementById("appUrl")?.attr("value").orEmpty())
            .ifBlank { originOf(pageUrl) }
            .trimEnd('/')
        val pageKey = cleanText(document.selectFirst("[data-kk]")?.attr("data-kk").orEmpty())
        val checkUrl = cleanText(
            document.getElementById("checkEp")?.attr("value")
                ?: document.getElementById("checkBatch")?.attr("value")
                ?: ""
        ).takeIf { it.isNotEmpty() }
        val csrfToken = document.selectFirst("meta[name=csrf-token]")
            ?.attr("content")
            ?.takeIf { it.isNotBlank() }

        return EpisodeLinkContext(
            appUrl = appUrl,
            pageKey = pageKey,
            checkUrl = checkUrl,
            csrfToken = csrfToken
        )
    }

    fun parseEnv(js: String, defaults: Map<String, String>): Map<String, String> {
        val env = defaults.toMutableMap()
        for (key in defaults.keys) {
            val match = Regex("""${Regex.escape(key)}\s*:\s*['"]([^'"]+)['"]""").find(js)
            if (match != null) {
                env[key] = match.groupValues[1]
            }
        }
        return env
    }

    private fun labelOf(element: Element): String {
        val text = cleanText(element.text())
        if (text.isNotEmpty()) {
            return text
        }
        for (attribute in LABEL_ATTRIBUTES) {
            val value = cleanText(element.attr(attribute))
            if (value.isNotEmpty()) {
                return value
            }
        }
        return ""
    }

    private fun collectUrls(tag: Element, baseUrl: String): List<String> {
        val nodes = mutableListOf<Element>()
        nodes += tag
        tag.parents().firstOrNull { it.tagName() == "a" }?.let { nodes += it }
        nodes += tag.select("*")

        val urls = mutableListOf<String>()
        for (node in nodes) {
            for (attribute in node.attributes()) {
                for (url in urlsFromAttribute(attribute.key, attribute.value, baseUrl)) {
                    val cleaned = url.trimEnd(',', ';')
                    if (cleaned !in urls) {
                        urls += cleaned
                    }
                }
            }
        }
        return urls
    }

    private fun urlsFromAttribute(
        attribute: String,
        rawValue: String,
        baseUrl: String
    ): List<String> {
        val value = rawValue.trim()
        if (value.isEmpty() || attribute in IGNORED_ATTRIBUTES) {
            return emptyList()
        }

        if (value.startsWith("http://") || value.startsWith("https://") || value.startsWith("//")) {
            return listOf(resolveUrl(value, baseUrl))
        }

        val inline = URL_IN_TEXT.findAll(value).map { it.value }.toList()
        if (inline.isNotEmpty()) {
            return inline.map { resolveUrl(it, baseUrl) }
        }

        if (attribute in LINK_ATTRIBUTES &&
            !value.startsWith("#") &&
            !value.startsWith("javascript:") &&
            !value.startsWith("mailto:") &&
            !value.startsWith("tel:")
        ) {
            return listOf(resolveUrl(value, baseUrl))
        }

        return emptyList()
    }

    private fun isUsableUrl(url: String, pageUrl: String): Boolean {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return false
        }
        if (url.trimEnd('/') == pageUrl.trimEnd('/')) {
            return false
        }
        return !isSocialUrl(url)
    }

    private fun isSocialUrl(url: String): Boolean {
        val host = runCatching { URI(url).host }.getOrNull()?.lowercase() ?: return false
        return SOCIAL_DOMAINS.any { host == it || host.endsWith(".$it") }
    }

    private fun resolveUrl(value: String, baseUrl: String): String =
        runCatching { URI(baseUrl).resolve(value).toString() }.getOrDefault(value)

    private fun originOf(url: String): String = runCatching {
        val uri = URI(url)
        "${uri.scheme}://${uri.authority}"
    }.getOrDefault(url)

    private fun cleanText(value: String): String =
        value.replace('\u00A0', ' ').replace(WHITESPACE, " ").trim()

    private const val MAX_LABEL_LENGTH = 30

    private val SKIPPED_TAGS = setOf(
        "html", "head", "body", "script", "style", "meta", "link", "title"
    )
    private val LABEL_ATTRIBUTES = listOf("title", "aria-label", "data-label", "value")
    private val LINK_ATTRIBUTES = listOf(
        "href", "data-href", "data-url", "data-link", "data-src",
        "data-download", "data-file", "data-target-url", "formaction"
    )
    private val IGNORED_ATTRIBUTES = setOf("class", "style", "id")

    private val HOST_LABEL = Regex(
        """^(extra|kdrive|kturbo|mega|gdrive|google ?drive|mediafire|pixeldrain|""" +
            """gofile|zippy|mp4upload|sendvid|acefile|krakenfiles|terabox|""" +
            """buzzheavier|streamtape|doodstream|filemoon)\b""",
        RegexOption.IGNORE_CASE
    )
    private val QUALITY_PATTERN = Regex(
        """\b(MKV|MP4|WEBM)\s*\d{3,4}p\b""",
        RegexOption.IGNORE_CASE
    )
    private val URL_IN_TEXT = Regex("""https?://[^\s'"<>\)]+""")
    private val MEDIA_EXTENSION = Regex("""\.(mp4|mkv|webm|avi|m3u8|zip|rar)(\?|$)""")
    private val WHITESPACE = Regex("""\s+""")

    private val MIRROR_KEYWORDS = listOf(
        "extra", "kdrive", "kturbo", "mega", "gdrive", "drive.google",
        "mediafire", "pixeldrain", "gofile", "zippy", "mp4upload", "sendvid",
        "acefile", "krakenfiles", "file", "download", "unduh", "mirror", "server"
    )
    private val SOCIAL_DOMAINS = listOf(
        "discord.com", "discord.gg", "facebook.com", "instagram.com",
        "twitter.com", "x.com", "youtube.com", "youtu.be", "tiktok.com",
        "t.me", "telegram.me", "wa.me", "whatsapp.com"
    )
}
