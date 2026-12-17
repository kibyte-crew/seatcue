package app.seatcue.core.bms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoviePageParserTest {
    private fun fx(name: String) = javaClass.getResource("/fixtures/$name")!!.readText()
    private val base = "https://assets-in.bmscdn.com"

    private fun page(vararg metas: String) = "<html><head>${metas.joinToString("")}</head><body>ET00000001 ET00000002</body></html>"
    private fun og(url: String) = """<meta property="og:image" content="$url"/>"""

    @Test fun landscapeFromOgImageForOwnEt() {
        val d = MoviePageParser.parse(fx("movie-page-hyderabad-ET00526528.html"), "ET00526528").details
        assertEquals("$base/discovery-catalog/events/et00526528-dbmnwbwjfc-landscape.jpg", d.landscapeUrl)
    }

    @Test fun landscapeIgnoresOtherEt() {
        val html = page(og("$base/discovery-catalog/events/et00000002-abcdefghij-landscape.jpg"))
        assertNull(MoviePageParser.parse(html, "ET00000001").details.landscapeUrl)
    }

    @Test fun landscapeFallsBackToListingXxlarge() {
        val own = "$base/iedb/movies/images/mobile/listing/xxlarge/film-et00000001-123.jpg"
        val other = "$base/iedb/movies/images/mobile/listing/xxlarge/other-et00000002-456.jpg"
        val html = page(og("$base/discovery-catalog/events/et00000002-abcdefghij-landscape.jpg"), """<img src="$other"/><img src="$own"/>""")
        assertEquals(own, MoviePageParser.parse(html, "ET00000001").details.landscapeUrl)
    }

    @Test fun noLandscapeIsNull() {
        val html = page("""<img src="$base/iedb/movies/images/mobile/thumbnail/xlarge/film-et00000001-123.jpg"/>""")
        val d = MoviePageParser.parse(html, "ET00000001").details
        assertNull(d.landscapeUrl)
        assertEquals("$base/iedb/movies/images/mobile/thumbnail/xlarge/film-et00000001-123.jpg", d.posterUrl)
    }

    @Test fun portraitWithoutSlugOrTimestampForOldTitles() {
        val thumb = "$base/iedb/movies/images/mobile/thumbnail/xlarge/et00022909.jpg"
        val html = "<html>ET00022909 <img src=\"$thumb\"/><img src=\"$base/iedb/movies/images/mobile/listing/xxlarge/et00022909.jpg\"/></html>"
        val d = MoviePageParser.parse(html, "ET00022909").details
        assertEquals(thumb, d.posterUrl)
        assertEquals("$base/iedb/movies/images/mobile/listing/xxlarge/et00022909.jpg", d.landscapeUrl)
    }

    @Test fun ogImageEtMatchIgnoresCase() {
        val url = "$base/discovery-catalog/events/ET00000001-abcdefghij-landscape.jpg"
        assertEquals(url, MoviePageParser.parse(page(og(url)), "et00000001").details.landscapeUrl)
    }
}
