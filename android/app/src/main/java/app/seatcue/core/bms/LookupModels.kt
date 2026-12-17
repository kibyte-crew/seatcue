package app.seatcue.core.bms

import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Persisted as JSON: every new field must have a default. */
@Serializable data class City(val name: String, val slug: String, val regionCode: String)
/**
 * [openDates] (YYYYMMDD) and [editionFormats] (raw `availableEventFormats` entries such as "DOLBY CINEMA 2D")
 * come from the cinemas page; both are empty for theatres found through the search fallback.
 */
data class Theatre(
    val code: String, val name: String, val address: String,
    val openDates: List<String> = emptyList(), val editionFormats: Set<String> = emptySet(),
)
/** [fromSearchFallback] is true when the cinemas page was unreadable and the theatres come from search results. */
data class TheatreList(val theatres: List<Theatre>, val fromSearchFallback: Boolean)
data class Movie(val eventCode: String, val eventGroup: String?, val title: String, val posterUrl: String?)
data class Edition(val eventCode: String, val format: String, val language: String)
data class Listings(val nowShowing: List<Movie>, val comingSoon: List<Movie>)
enum class FormatHint { LISTS_FORMAT, NEVER_LISTED, UNKNOWN }
data class MovieDetails(val posterUrl: String?, val releaseDate: LocalDate?)

/** Shown for a theatre whose chain logo BookMyShow did not give. */
const val DEFAULT_VENUE_LOGO = "https://assets-in.bmscdn.com/moviesmaster/movies-showtimes/v4/cinema-icon/default.png"
