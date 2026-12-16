package app.seatcue.core.bms

import app.seatcue.core.model.TransientBmsException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.Headers

internal const val DEFAULT_REGION_CODE = "HYD"
internal const val DEFAULT_REGION_SLUG = "hyderabad"
private const val PROD_BASE_URL = "https://in.bookmyshow.com"

/** Both JSON endpoints answer with an object; anything else (an HTML challenge page) counts as blocked. */
private fun requireJsonObject(body: String): String {
    val ok = try { Json.parseToJsonElement(body) is JsonObject } catch (e: Exception) { false }
    if (!ok) throw TransientBmsException("response is not a JSON object")
    return body
}

fun seatLayoutApi(http: BmsHttp, waitForBackoff: Boolean = true): SeatLayoutApi =
    SeatLayoutApi { body ->
        http.fetchBmsForm(BMS_URL, body, Family.SEAT_LAYOUT, { BmsHeaders.seatLayout() }, waitForBackoff, ::requireJsonObject)
    }

/** byvenue sends no headers at first, and the full api headers on the retry (venueHeaders in bmsapi.js). */
internal fun venueHeaders(full: Boolean): Headers =
    if (full) BmsHeaders.api(DEFAULT_REGION_CODE, true, DEFAULT_REGION_SLUG) else Headers.EMPTY

/** [baseUrl] is the site root; tests and LookupApi point it at their own server. */
fun venueShowsApi(http: BmsHttp, baseUrl: String = PROD_BASE_URL, waitForBackoff: Boolean = true): VenueShowsApi =
    VenueShowsApi(baseUrl.trimEnd('/') + BYVENUE_PATH) { url ->
        http.fetchBms(url, Family.BYVENUE, ::venueHeaders, waitForBackoff, ::requireJsonObject)
    }
