package com.kuramanime.downloader.data.remote

/** Satu kartu anime pada beranda (daftar "Anime Terbaru"). */
data class AnimeCard(
    val title: String,
    val animeUrl: String,
    val posterUrl: String?,
    val meta: String
)

/** Satu baris informasi pada halaman anime, mis. "Studio" -> "MAPPA". */
data class AnimeInfoItem(
    val label: String,
    val value: String
)

/** Satu kartu hasil pencarian anime. */
data class AnimeSearchResult(
    val title: String,
    val url: String,
    val meta: String,
    val type: String,
    val status: String,
    val posterUrl: String? = null
)

/** Hasil satu halaman pencarian beserta info pagination. */
data class AnimeSearchPage(
    val results: List<AnimeSearchResult>,
    val page: Int,
    val hasNextPage: Boolean
)

/** Satu episode pada halaman detail anime. */
data class AnimeEpisode(
    val number: Int,
    val url: String
)

/** Detail anime: metadata, seluruh episode, dan halaman info. */
data class AnimeDetail(
    val title: String,
    val url: String,
    val posterUrl: String?,
    val synopsis: String,
    val type: String,
    val status: String,
    val score: String?,
    val genres: List<String>,
    val info: List<AnimeInfoItem>,
    val episodes: List<AnimeEpisode>
)

/** Hasil parsing satu halaman detail anime sebelum digabung lintas halaman. */
internal data class ParsedAnimePage(
    val title: String,
    val posterUrl: String?,
    val synopsis: String,
    val info: List<AnimeInfoItem>,
    val genres: List<String>,
    val episodes: List<AnimeEpisode>,
    val nextPageUrl: String?
)
