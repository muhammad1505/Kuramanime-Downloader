package com.kuramanime.downloader.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleTextTest {

    @Test
    fun `srt cue is parsed and shifted by the sync offset`() {
        val content = """
            1
            00:00:01,500 --> 00:00:03,000
            Halo, dunia!

            2
            00:00:04,000 --> 00:00:05,000
            Baris kedua
        """.trimIndent()

        val cues = parseSubtitleContent("contoh.srt", content)

        assertEquals(2, cues.size)
        assertEquals("Halo, dunia!", cues[0].text)
        assertEquals(1_500L, cues[0].startMs)
        assertEquals("Baris kedua", activeSubtitleCue(cues, 4_200L, 0L)?.text)
        // Offset positif memajukan subtitle: pada detik 1 cue 1,5 dtk tampil.
        assertEquals("Halo, dunia!", activeSubtitleCue(cues, 1_000L, 1_000L)?.text)
        assertNull(activeSubtitleCue(cues, 10_000L, 0L))
    }

    @Test
    fun `webvtt short timestamps and cue settings are accepted`() {
        val content = """
            WEBVTT

            00:01.000 --> 00:02.500 align:start position:10%
            Teks VTT
        """.trimIndent()

        val cues = parseSubtitleContent("contoh.vtt", content)

        assertEquals(1, cues.size)
        assertEquals(1_000L, cues[0].startMs)
        assertEquals(2_500L, cues[0].endMs)
        assertEquals("Teks VTT", cues[0].text)
    }

    @Test
    fun `ass dialogue is parsed without style tags`() {
        val content = """
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:02.50,Default,,0,0,0,,{\i1}Halo{\i0}\NDunia
        """.trimIndent()

        val cues = parseSubtitleContent("contoh.ass", content)

        assertEquals(1, cues.size)
        assertEquals("Halo\nDunia", cues[0].text)
        assertEquals(1_000L, cues[0].startMs)
        assertEquals(2_500L, cues[0].endMs)
    }

    @Test
    fun `unknown extension falls back to content sniffing`() {
        val content = """
            1
            00:00:01,000 --> 00:00:02,000
            Tanpa ekstensi
        """.trimIndent()

        val cues = parseSubtitleContent("subtitle", content)

        assertEquals(1, cues.size)
        assertEquals("Tanpa ekstensi", cues[0].text)
    }
}
