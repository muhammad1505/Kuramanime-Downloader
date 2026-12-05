package com.kuramanime.downloader.data.remote

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MirrorSelectorTest {

    private val mirrors = listOf(
        EpisodeMirror("PIXELDRAIN", "MKV 720p", "https://pixeldrain.com/u/1"),
        EpisodeMirror("PIXELDRAIN", "MKV 1080p", "https://pixeldrain.com/u/2"),
        EpisodeMirror("KDrive", "MKV 720p", "https://kuramadrive.com/kdrive/3"),
        EpisodeMirror("Gofile", "MKV 720p", "https://gofile.io/d/4")
    )

    @Test
    fun `server dan kualitas yang sama dipilih lebih dulu`() = runTest {
        val chosen = choosePlayableMirror(
            mirrors = mirrors,
            preferredQuality = "MKV 720p",
            preferredMirror = "pixeldrain",
            canPlay = { true },
            latencyOf = { 1L }
        )
        assertEquals("https://pixeldrain.com/u/1", chosen?.url)
    }

    @Test
    fun `server yang sama dipakai walau kualitas berbeda`() = runTest {
        val chosen = choosePlayableMirror(
            mirrors = mirrors.filterNot { it.quality == "MKV 720p" },
            preferredQuality = "MKV 720p",
            preferredMirror = "PIXELDRAIN",
            canPlay = { true },
            latencyOf = { 1L }
        )
        assertEquals("https://pixeldrain.com/u/2", chosen?.url)
    }

    @Test
    fun `fallback memilih server tercepat`() = runTest {
        val latency = mapOf(
            "https://kuramadrive.com/kdrive/3" to 120L,
            "https://gofile.io/d/4" to 40L
        )
        val chosen = choosePlayableMirror(
            mirrors = mirrors,
            preferredQuality = "MKV 720p",
            preferredMirror = "MediaFire",
            canPlay = { true },
            latencyOf = { latency[it] }
        )
        assertEquals("https://gofile.io/d/4", chosen?.url)
    }

    @Test
    fun `tidak ada mirror playable menghasilkan null`() = runTest {
        val chosen = choosePlayableMirror(
            mirrors = mirrors,
            preferredQuality = "MKV 720p",
            preferredMirror = "PIXELDRAIN",
            canPlay = { false },
            latencyOf = { 1L }
        )
        assertNull(chosen)
    }
}
