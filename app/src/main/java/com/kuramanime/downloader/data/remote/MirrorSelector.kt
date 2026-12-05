package com.kuramanime.downloader.data.remote

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Memilih mirror untuk pemutaran otomatis.
 *
 * Urutan: server dan kualitas yang sama, server yang sama dengan kualitas
 * lain, kualitas yang sama, lalu server playable mana pun. Pada dua pilihan
 * terakhir, host dengan respons tercepat dipakai supaya perpindahan server
 * tidak terasa lambat. [latencyOf] boleh gagal semua; urutan daftar situs tetap
 * menjadi cadangan.
 */
suspend fun choosePlayableMirror(
    mirrors: List<EpisodeMirror>,
    preferredQuality: String,
    preferredMirror: String,
    canPlay: (String?) -> Boolean,
    latencyOf: suspend (String) -> Long?
): EpisodeMirror? {
    val playable = mirrors.filter { mirror ->
        val url = mirror.url
        url != null && canPlay(url)
    }
    if (playable.isEmpty()) return null

    val quality = preferredQuality.trim()
    val label = preferredMirror.trim()
    fun sameQuality(mirror: EpisodeMirror) =
        quality.isNotEmpty() && mirror.quality.equals(quality, ignoreCase = true)
    fun sameLabel(mirror: EpisodeMirror) =
        label.isNotEmpty() && mirror.label.equals(label, ignoreCase = true)

    playable.firstOrNull { sameLabel(it) && sameQuality(it) }?.let { return it }
    playable.firstOrNull(::sameLabel)?.let { return it }

    val sameQualityMirrors = playable.filter(::sameQuality)
    val candidates = if (sameQualityMirrors.isNotEmpty()) sameQualityMirrors else playable
    if (candidates.size == 1) return candidates.first()

    return fastest(candidates, latencyOf) ?: candidates.first()
}

private suspend fun fastest(
    candidates: List<EpisodeMirror>,
    latencyOf: suspend (String) -> Long?
): EpisodeMirror? = coroutineScope {
    candidates
        .map { mirror ->
            async {
                val url = mirror.url ?: return@async null
                latencyOf(url)?.let { mirror to it }
            }
        }
        .awaitAll()
        .filterNotNull()
        .minByOrNull { it.second }
        ?.first
}
