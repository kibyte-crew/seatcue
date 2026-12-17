package app.seatcue.core.bms

import app.seatcue.core.model.TransientBmsException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What one fetch of a movie page `movies/<city>/x/<ET>` yields. [posters] holds every movie poster on the page, by upper-case ET code. */
data class MoviePage(val details: MovieDetails, val posters: Map<String, String>)

object MoviePageParser {
    private val POSTER = Regex("""https://[^"'\s\\<>]*/iedb/movies/images/(?:[^"'\s\\<>]*?[-/])?(et\d+)(?:-\d+)?\.jpg""", RegexOption.IGNORE_CASE)
    private val OG_IMAGE = Regex("""og:image"\s*content="([^"]+)"""")
    private val META_EVENT = Regex(""""meta":\{"event":(\{[^{}]*\})""")
    private val LD_JSON = Regex("""<script[^>]*application/ld\+json[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
    private val DATE_FIELD = Regex(""""(?:releaseDate|eventReleaseDate|startDate)":"([^"]+)"""")
    private val DATE_FORMATS = listOf("yyyy-MM-dd", "MMM d, yyyy", "d MMM, yyyy", "d MMM yyyy", "MMMM d, yyyy")
        .map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) }

    /** Images the page lists for a movie, best first: portrait thumbnail, then website poster, then anything else. */
    private fun rank(url: String) = when {
        "/thumbnail/xlarge/" in url -> 0
        "/website/poster/" in url -> 1
        else -> 2
    }

    fun parseDate(text: String): LocalDate? {
        val s = text.trim()
        val head = if (s.length > 10 && s[10] == 'T') s.substring(0, 10) else s
        for (f in DATE_FORMATS) try { return LocalDate.parse(head, f) } catch (_: Exception) {}
        return null
    }

    /** The 2:1 banner of this movie only: the page's og:image when it is the movie's own landscape, else its listing/xxlarge image. */
    private fun landscape(text: String, et: String): String? {
        val code = et.lowercase()
        OG_IMAGE.findAll(text).map { it.groupValues[1] }
            .firstOrNull { it.contains("/discovery-catalog/events/$code-", ignoreCase = true) && it.endsWith("-landscape.jpg", ignoreCase = true) }?.let { return it }
        return POSTER.findAll(text).firstOrNull { "/mobile/listing/xxlarge/" in it.value && it.groupValues[1].equals(et, ignoreCase = true) }?.value
    }

    fun parse(html: String, eventCode: String): MoviePage {
        val et = eventCode.uppercase()
        if (!html.contains(et, ignoreCase = true)) throw TransientBmsException("movie page does not mention $et")
        val text = html.replace("\\/", "/")
        val posters = HashMap<String, String>()
        for (m in POSTER.findAll(text)) {
            val code = m.groupValues[1].uppercase()
            val url = m.value
            val best = posters[code]
            if (best == null || rank(url) < rank(best)) posters[code] = url
        }
        val meta = META_EVENT.find(text)?.let {
            try { Json.parseToJsonElement(it.groupValues[1]) as? JsonObject } catch (_: Exception) { null }
        }
        // The event's own metadata first, then JSON-LD blocks that name this ET code. Dates elsewhere on the page
        // (related movies, showtimes) belong to other movies, so an unscoped date is not used.
        val date = listOf("releaseDate", "eventReleaseDate")
            .firstNotNullOfOrNull { k -> ((meta?.get(k)) as? JsonPrimitive)?.content?.let(::parseDate) }
            ?: LD_JSON.findAll(text).map { it.groupValues[1] }.filter { it.contains(et, ignoreCase = true) }
                .flatMap { DATE_FIELD.findAll(it) }.firstNotNullOfOrNull { parseDate(it.groupValues[1]) }
        return MoviePage(MovieDetails(posters[et], date, landscape(text, et)), posters)
    }
}
