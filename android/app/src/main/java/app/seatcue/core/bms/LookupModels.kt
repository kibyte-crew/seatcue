package app.seatcue.core.bms

import java.time.LocalDate

data class City(val name: String, val slug: String, val regionCode: String)
data class Theatre(val code: String, val name: String, val address: String)
/** [fromSearchFallback] is true when the cinemas page was unreadable and the theatres come from search results. */
data class TheatreList(val theatres: List<Theatre>, val fromSearchFallback: Boolean)
data class Movie(val eventCode: String, val eventGroup: String?, val title: String, val posterUrl: String?)
data class Edition(val eventCode: String, val format: String, val language: String)
data class Listings(val nowShowing: List<Movie>, val comingSoon: List<Movie>)
enum class FormatHint { LISTS_FORMAT, NEVER_LISTED, UNKNOWN }
data class MovieDetails(val posterUrl: String?, val releaseDate: LocalDate?)
