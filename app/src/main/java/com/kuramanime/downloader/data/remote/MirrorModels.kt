package com.kuramanime.downloader.data.remote

/** Satu tombol mirror pada halaman episode. */
data class EpisodeMirror(
    val label: String,
    val quality: String,
    val url: String?
)

/** Konteks halaman episode untuk memuat tautan yang dirender JavaScript. */
internal data class EpisodeLinkContext(
    val appUrl: String,
    val pageKey: String,
    val checkUrl: String?,
    val csrfToken: String?
)
