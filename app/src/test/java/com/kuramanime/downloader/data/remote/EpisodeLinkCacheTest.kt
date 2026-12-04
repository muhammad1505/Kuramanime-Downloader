package com.kuramanime.downloader.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeLinkCacheTest {

    private var time = 1_000L

    private fun cache(maxEntries: Int = 8, ttlMs: Long = 10 * 60 * 1000L) =
        EpisodeLinkCache(maxEntries = maxEntries, ttlMs = ttlMs, now = { time })

    private fun mirror(id: String, url: String? = "https://kuramadrive.com/kdrive/$id") =
        EpisodeMirror(label = "kDrive $id", quality = "720p", url = url)

    @Test
    fun `hasil sukses dipakai ulang`() {
        val cache = cache()
        cache.put("ep1", listOf(mirror("a")))

        assertEquals(1, cache.get("ep1")?.size)
    }

    @Test
    fun `entri tanpa tautan tidak disimpan`() {
        val cache = cache()
        cache.put("ep1", listOf(mirror("a", url = null)))

        assertNull(cache.get("ep1"))
    }

    @Test
    fun `entri kedaluwarsa setelah masa berlaku`() {
        val cache = cache(ttlMs = 1_000L)
        cache.put("ep1", listOf(mirror("a")))

        time += 1_000L
        assertNotNull(cache.get("ep1"))

        time += 1L
        assertNull(cache.get("ep1"))
    }

    @Test
    fun `entri terlama terbuang saat batas entri tercapai`() {
        val cache = cache(maxEntries = 2)
        cache.put("ep1", listOf(mirror("a")))
        cache.put("ep2", listOf(mirror("b")))
        cache.put("ep3", listOf(mirror("c")))

        assertNull(cache.get("ep1"))
        assertNotNull(cache.get("ep2"))
        assertNotNull(cache.get("ep3"))
    }

    @Test
    fun `entri yang baru diakses bertahan saat batas tercapai`() {
        val cache = cache(maxEntries = 2)
        cache.put("ep1", listOf(mirror("a")))
        cache.put("ep2", listOf(mirror("b")))
        cache.get("ep1")
        cache.put("ep3", listOf(mirror("c")))

        assertNotNull(cache.get("ep1"))
        assertNull(cache.get("ep2"))
    }
}
