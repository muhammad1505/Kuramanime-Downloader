package com.kuramanime.downloader.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class AnimeScraperPosterTest {

    @Test
    fun `anime page prefers the site poster over the og image`() {
        val html = """
            <html>
            <head>
                <meta property="og:image" content="https://cdn.myanimelist.net/images/anime/1.jpg">
            </head>
            <body>
                <div class="anime__details__pic set-bg"
                     data-setbg="https://r2.nyomo.my.id/images/poster.jpg"></div>
            </body>
            </html>
        """.trimIndent()

        val poster = AnimeScraper.parsePosterPage(
            html = html,
            pageUrl = "https://v20.kuramanime.ing/anime/1890/tempal-item-no-chikara"
        )

        assertEquals("https://r2.nyomo.my.id/images/poster.jpg", poster)
    }

    @Test
    fun `episode page falls back to the og image`() {
        val html = """
            <html>
            <head>
                <meta property="og:image" content="https://cdn.myanimelist.net/images/anime/2.jpg">
            </head>
            <body>
                <h1>Episode 10</h1>
            </body>
            </html>
        """.trimIndent()

        val poster = AnimeScraper.parsePosterPage(
            html = html,
            pageUrl = "https://v20.kuramanime.ing/anime/1890/tempal-item-no-chikara/episode/10"
        )

        assertEquals("https://cdn.myanimelist.net/images/anime/2.jpg", poster)
    }
}
