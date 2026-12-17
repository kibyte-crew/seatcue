package app.seatcue.core.model

import kotlinx.serialization.Serializable

data class Seat(val row: String, val slot: Int, val number: Int, val category: String, val status: Char) {
    val isGap get() = number == 0
    val available get() = !isGap && status in "1478"
    val accessible get() = !isGap && status in "78"
    val id get() = "$row$number"
}
/** [name] identifies the row (unique in a layout, it is in the seat ids); [label] is the short letter drawn beside it. */
data class SeatRow(val code: String, val name: String, val category: String, val seats: List<Seat>,
                   val spacerBefore: Boolean = false, val label: String = name)
data class SeatLayout(val categoryNames: Map<String, String>, val rows: List<SeatRow>)

/** Persisted as JSON: every new field must have a default. */
@Serializable data class Show(val venueCode: String, val venueName: String, val date: String /*YYYYMMDD*/,
                val sessionId: String, val eventCode: String, val title: String, val edition: String,
                val language: String, val attributes: String, val screen: String,
                @Serializable(with = LocalDateTimeSerializer::class) val startsAt: java.time.LocalDateTime)
data class VenueDay(val venueCode: String, val venueName: String, val date: String, val shows: List<Show>, val skippedMalformed: Int,
                   /** Dates (YYYYMMDD) the venue is open for booking, from ShowDatesArray. */
                   val openDates: List<String> = emptyList())

/** Persisted as JSON: every new field must have a default. */
@Serializable data class RowRange(val from: String, val to: String)   // row names, resolved by layout order (ruling R2), or row letters (see SeatMatcher)
/** Persisted as JSON: every new field must have a default. */
@Serializable data class TimeWindow(@Serializable(with = LocalTimeSerializer::class) val from: java.time.LocalTime?,
                      @Serializable(with = LocalTimeSerializer::class) val to: java.time.LocalTime?)
object TimeChips {
    val MORNING = TimeWindow(null, java.time.LocalTime.of(12, 0))
    val AFTERNOON = TimeWindow(java.time.LocalTime.of(12, 0), java.time.LocalTime.of(16, 0))
    val EVENING = TimeWindow(java.time.LocalTime.of(16, 0), java.time.LocalTime.of(20, 0))
    val NIGHT = TimeWindow(java.time.LocalTime.of(20, 0), null)
}
/** Persisted as JSON: every new field must have a default. */
@Serializable data class SeatPreference(val count: Int /*1..6*/, val together: Boolean, val rows: RowRange?,
                          val centre: Boolean, val category: String?, val pickedSeatIds: Set<String>?, val watchSeats: Boolean,
                          val includeAccessible: Boolean = false)
/** Persisted as JSON: every new field must have a default. */
@Serializable data class AlertSpec(val city: String /*City slug, ruling R3*/, val regionCode: String, val movieQuery: String, val movieTitle: String, val eventGroup: String?,
                     val format: String?, val languages: Set<String>, val venueCodes: List<String>,
                     val dates: List<String>, val windows: List<TimeWindow> /*empty = any time*/, val fixedShow: Show?, val seats: SeatPreference,
                     val eventCode: String? = null)

class FatalBmsException(message: String) : Exception(message)   // retrying won't help
open class TransientBmsException(message: String, val httpStatus: Int? = null) : Exception(message)
/** BookMyShow refuses the seat layout of a fully sold-out show (intExceptionEx 159). Still a [TransientBmsException] for callers that only want the layout; the watch treats it as a good check in which every seat is booked. */
class SoldOutBmsException(message: String) : TransientBmsException(message)

@Serializable enum class AlertStatus { WAITING_FOR_SHOWS, WATCHING_SEATS, MATCH_FOUND, PAUSED, FAILING, STOPPED, ENDED }
