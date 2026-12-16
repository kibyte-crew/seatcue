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
                    shows += Show(
                        venueCode = venueCode, venueName = venueName, date = requestedDate,
                        sessionId = sessionId, eventCode = eventCode, title = title,
                        edition = c["EventDimension"].str().orEmpty(),
                        language = c["EventLanguage"].str().orEmpty(),
                        attributes = attributes, screen = s["ScreenName"].str().orEmpty(),
                        startsAt = startsAt,
                    )
                }
            }
        }
        return VenueDay(venueCode, venueName, requestedDate, shows, skipped, openDates)
    }
}

class VenueShowsApi(private val byvenueUrl: String = "https://in.bookmyshow.com$BYVENUE_PATH", private val fetch: suspend (url: String) -> String) {
    suspend fun day(venueCode: String, date: String): VenueDay =
        VenueShowsParser.parse(
            fetch("$byvenueUrl?dateCode=$date&venueCode=${URLEncoder.encode(venueCode, "UTF-8")}"),
            venueCode, date,
        )
}
