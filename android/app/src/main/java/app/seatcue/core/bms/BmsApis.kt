package app.seatcue.core.bms

import app.seatcue.core.model.TransientBmsException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.Headers

private const val DEFAULT_REGION_CODE = "HYD"
private const val DEFAULT_REGION_SLUG = "hyderabad"

/** Both JSON endpoints answer with an object; anything else (an HTML challenge page) counts as blocked. */
private fun requireJsonObject(body: String): String {
    val ok = try { Json.parseToJsonElement(body) is JsonObject } catch (e: Exception) { false }
    if (!ok) throw TransientBmsException("response is not a JSON object")
    return body
}

fun seatLayoutApi(http: BmsHttp): SeatLayoutApi =
    SeatLayoutApi { body ->
        http.fetchBmsForm(BMS_URL, body, Family.SEAT_LAYOUT, { BmsHeaders.seatLayout() }, ::requireJsonObject)
    }

/** byvenue sends no headers at first, and the full api headers on the retry (venueHeaders in bmsapi.js). */
fun venueShowsApi(http: BmsHttp): VenueShowsApi =
    VenueShowsApi { url ->
        http.fetchBms(url, Family.BYVENUE, { full ->
            if (full) BmsHeaders.api(DEFAULT_REGION_CODE, true, DEFAULT_REGION_SLUG) else Headers.EMPTY
        }, ::requireJsonObject)
    }
