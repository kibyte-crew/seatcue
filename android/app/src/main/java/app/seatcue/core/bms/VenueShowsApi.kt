package app.seatcue.core.bms

import app.seatcue.core.model.FatalBmsException
import app.seatcue.core.model.Show
import app.seatcue.core.model.TransientBmsException
import app.seatcue.core.model.VenueDay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

const val BYVENUE_PATH = "/api/v3/mobile/showtimes/byvenue"

object VenueShowsParser {
    private val SHOW_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmm")

    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

    fun parse(json: String, venueCode: String, requestedDate: String): VenueDay {
        val root = try {
            Json.parseToJsonElement(json)
        } catch (e: Exception) {
            throw TransientBmsException("response is not JSON")
        }
        // The lenient parser accepts bare words such as an HTML error page's "<html>" as a primitive.
        if (root is JsonPrimitive && !root.isString && root.content.let { it != "null" && it.toDoubleOrNull() == null && it != "true" && it != "false" }) {
            throw TransientBmsException("response is not JSON")
        }
        val openDates = ((root as? JsonObject)?.get("ShowDatesArray") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            .filter { (it["isDisabled"] as? JsonPrimitive)?.content != "true" }
            .mapNotNull { it["DateCode"].str() }
        val details = (root as? JsonObject)?.get("ShowDetails") as? JsonArray
            ?: throw FatalBmsException("response for $venueCode $requestedDate has no ShowDetails array")
        var venueName = venueCode
        if (details.isEmpty()) return VenueDay(venueCode, venueName, requestedDate, emptyList(), 0, openDates)

        val day = details[0] as? JsonObject
        val date = day?.get("Date").str()
        val events = day?.get("Event") as? JsonArray
        if (day == null || date == null || events == null) {
            throw FatalBmsException("response for $venueCode $requestedDate has no ShowDetails[0].Date / Event")
        }
        val name = ((day["Venues"] as? JsonObject)?.get("VenueName")).str()
        if (!name.isNullOrEmpty()) venueName = name
        // A date that is not open for booking returns the nearest open date instead.
        if (date != requestedDate) return VenueDay(venueCode, venueName, requestedDate, emptyList(), 0, openDates)

        var skipped = 0
        val shows = ArrayList<Show>()
        for (event in events) {
            val e = event as? JsonObject
            val title = e?.get("EventTitle").str()
            val children = e?.get("ChildEvents") as? JsonArray
            if (title == null || children == null) { skipped++; continue }
            for (child in children) {
                val c = child as? JsonObject
                val times = c?.get("ShowTimes") as? JsonArray
                val eventCode = c?.get("EventCode").str()
                if (c == null || times == null || eventCode == null) { skipped++; continue }
                for (st in times) {
                    val s = st as? JsonObject
                    val attributes = s?.get("Attributes").str()
                    val startsAt = s?.get("ShowDateTime").str()?.let {
                        try { LocalDateTime.parse(it, SHOW_TIME) } catch (_: Exception) { null }
                    }
                    val sessionId = s?.get("SessionId").str()
                    if (s == null || attributes == null || startsAt == null || sessionId == null) { skipped++; continue }
                    val screen = s["ScreenName"].str().orEmpty()
                    shows += Show(
                        venueCode = venueCode, venueName = venueName, date = requestedDate,
                        sessionId = sessionId, eventCode = eventCode, title = title,
                        edition = c["EventDimension"].str().orEmpty(),
                        language = c["EventLanguage"].str().orEmpty(),
                        attributes = stripScreenName(attributes, screen), screen = screen,
                        startsAt = startsAt,
                    )
                }
            }
        }
        return VenueDay(venueCode, venueName, requestedDate, shows, skipped, openDates)
    }
}

/**
 * [attributes] without the show's own screen name when they start with it (some theatres put "CHANDRAKALA AIR COOLED" in BookMyShow's
 * Attributes). Only the "<digits>:NAME" form of [screen] is known to carry a name (that is the pattern of the theatres that do this); the name
 * is what follows the number. Whole words, case-insensitive. A name that is itself a format ("2:IMAX" with attributes "IMAX 2D") is the
 * show's format, not a name to remove, so nothing is stripped. Nothing else is filtered.
 */
fun stripScreenName(attributes: String, screen: String): String {
    if (!LEADING_SCREEN_NUMBER.containsMatchIn(screen)) return attributes
    val name = screen.replace(LEADING_SCREEN_NUMBER, "").trim()
    if (name.isEmpty() || isFormatKeyword(name) || !attributes.startsWith(name, ignoreCase = true)) return attributes
    val rest = attributes.substring(name.length)
    return if (rest.isEmpty() || rest[0].isWhitespace()) rest.trim() else attributes
}

/**
 * The words and phrases that name a screen format. The UI picks a logo by them (`FormatLogos`, kept equal by a test), and a screen named like one of
 * them is never stripped from a show's format.
 */
val FORMAT_KEYWORDS = listOf("DOLBY CINEMA", "DOLBY VISION", "ATMOS", "IMAX", "4DX", "SCREENX", "SCREEN X", "DTS:X", "DTS-X", "DTSX", "DTS X", "BARCO")

private fun isFormatKeyword(name: String): Boolean {
    val n = name.uppercase().replace(Regex("[\\s\\u00A0]+"), " ")
    return FORMAT_KEYWORDS.any { containsFormatKeyword(n, it) }
}

/** Whether upper-case, single-spaced [text] contains [keyword]; "SCREEN X" only as whole words (never "SCREEN XL"; "SCREEN 7" does not contain it anyway). */
fun containsFormatKeyword(text: String, keyword: String): Boolean =
    if (keyword == "SCREEN X") Regex("(^|\\s)SCREEN X($|\\s)").containsMatchIn(text) else text.contains(keyword)

private val LEADING_SCREEN_NUMBER = Regex("^\\s*\\d+\\s*:")

class VenueShowsApi(private val byvenueUrl: String = "https://in.bookmyshow.com$BYVENUE_PATH", private val fetch: suspend (url: String) -> String) {
    suspend fun day(venueCode: String, date: String): VenueDay =
        VenueShowsParser.parse(
            fetch("$byvenueUrl?dateCode=$date&venueCode=${URLEncoder.encode(venueCode, "UTF-8")}"),
            venueCode, date,
        )
}
