package com.kuramanime.downloader.data.remote

/**
 * Cache tautan mirror episode di memori.
 *
 * Memuat tautan episode butuh beberapa permintaan HTTP (halaman, JS situs,
 * token, lalu POST). Tanpa cache, setiap kali layar tautan dibuka alur itu
 * diulang. Cache kecil ini menyimpan hasil sukses terakhir supaya pembukaan
 * ulang episode yang sama langsung menampilkan tautan.
 *
 * Batas entri ([maxEntries]) dan masa berlaku ([ttlMs]) menjaga pemakaian RAM
 * tetap kecil dan mencegah tautan lama dipakai terlalu lama.
 */
class EpisodeLinkCache(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val now: () -> Long = System::currentTimeMillis
) {
    // Akses urut (accessOrder = true) membuat entri yang jarang dipakai
    // terbuang lebih dulu saat batas tercapai.
    private val entries = object : LinkedHashMap<String, Entry>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean =
            size > maxEntries
    }

    /** Tautan tersimpan untuk [episodeUrl], atau null bila belum ada/kedaluwarsa. */
    @Synchronized
    fun get(episodeUrl: String): List<EpisodeMirror>? {
        val entry = entries[episodeUrl] ?: return null
        if (now() - entry.storedAt <= ttlMs) {
            return entry.mirrors
        }
        entries.remove(episodeUrl)
        return null
    }

    /** Hanya hasil yang berisi tautan yang disimpan. */
    @Synchronized
    fun put(episodeUrl: String, mirrors: List<EpisodeMirror>) {
        val usable = mirrors.filter { it.url != null }
        if (usable.isEmpty()) {
            return
        }
        entries[episodeUrl] = Entry(usable.toList(), now())
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    private class Entry(val mirrors: List<EpisodeMirror>, val storedAt: Long)

    private companion object {
        const val DEFAULT_MAX_ENTRIES = 8
        const val DEFAULT_TTL_MS = 10 * 60 * 1000L
    }
}
