package app.seatcue.core.bms

import okhttp3.Headers

private const val DEFAULT_REGION_CODE = "HYD"
private const val DEFAULT_REGION_SLUG = "hyderabad"

fun seatLayoutApi(http: BmsHttp): SeatLayoutApi =
    SeatLayoutApi { body -> http.postForm(BMS_URL, body, Family.SEAT_LAYOUT, BmsHeaders.seatLayout()) }

/** byvenue sends no headers at first, and the full api headers on the 403 retry (venueHeaders in bmsapi.js). */
fun venueShowsApi(http: BmsHttp): VenueShowsApi =
    VenueShowsApi { url ->
        http.fetchBms(url, Family.BYVENUE, { full ->
            if (full) BmsHeaders.api(DEFAULT_REGION_CODE, true, DEFAULT_REGION_SLUG) else Headers.EMPTY
        }) { it }
    }
