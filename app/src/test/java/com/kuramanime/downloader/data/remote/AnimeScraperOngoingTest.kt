package com.kuramanime.downloader.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimeScraperOngoingTest {

    @Test
    fun `ongoing page strips episode suffix and reads status`() {
        val html = """
            <html>
            <body>
            <div id="animeList">
                <div class="filter__gallery">
                    <a href="https://v20.kuramanime.ing/anime/5283/shixiong-a-shixiong/episode/26">
                        <div class="product__sidebar__view__item set-bg"
                             data-setbg="https://r2.nyomo.my.id/images/poster.jpg">
                            <div class="ep"><span class="actual-anime-5283-ongoing">Ep 26 / 26</span></div>
                            <div class="view">WEB-DL</div>
                            <div class="status"><span>SELESAI</span></div>
                            <h5 class="sidebar-title-h5 px-2 py-2">Shixiong A Shixiong: Zuizhong Ji</h5>
                        </div>
                    </a>
                </div>
                <div class="filter__gallery">
                    <a href="https://v20.kuramanime.ing/anime/5123/dongda-gao/episode/21">
                        <div class="product__sidebar__view__item set-bg"
                             data-setbg="https://r2.nyomo.my.id/images/poster-2.jpg">
                            <div class="ep"><span class="actual-anime-5123-ongoing">Ep 21 / 26</span></div>
                            <div class="view">WEB-DL</div>
                            <div class="status"><span>SEDANG TAYANG</span></div>
                            <h5 class="sidebar-title-h5 px-2 py-2">Dongda Gao Wu Xueyuan</h5>
                        </div>
                    </a>
                </div>
            </div>
            <div class="product__pagination">
                <a href="/quick/ongoing?order_by=updated&amp;page=2">2</a>
            </div>
            </body>
            </html>
        """.trimIndent()

        val result = AnimeScraper.parseOngoingPage(
            html = html,
            pageUrl = "https://v20.kuramanime.ing/quick/ongoing?order_by=updated",
            page = 1
        )

        assertEquals(2, result.results.size)
        assertEquals(1, result.page)
        assertTrue(result.hasNextPage)

        val first = result.results.first()
        assertEquals("Shixiong A Shixiong: Zuizhong Ji", first.title)
        assertEquals("https://v20.kuramanime.ing/anime/5283/shixiong-a-shixiong", first.url)
        assertEquals("https://r2.nyomo.my.id/images/poster.jpg", first.posterUrl)
        assertEquals("SELESAI", first.status)
        assertEquals("WEB-DL", first.type)
        assertEquals("Ep 26 / 26 · WEB-DL", first.meta)
    }
}
