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
data class MovieDetails(val posterUrl: String?, val releaseDate: LocalDate?, val landscapeUrl: String? = null) {
    fun art() = PosterArt(landscapeUrl, posterUrl)
}

/** What a banner card can show for a movie: the 2:1 [landscapeUrl] first, else the portrait [posterUrl]. */
data class PosterArt(val landscapeUrl: String?, val posterUrl: String?)


/** What is shown in a theatre's logo slot: BookMyShow's chain logo, or the chain's first letters when there is none. */
sealed interface TheatreMark {
    data class Logo(val url: String) : TheatreMark
    data class Monogram(val letters: String) : TheatreMark
}

/** Logos learned from showtimes cards: by venue code, and by chain so that venues not in the movie's showtimes get their chain's logo too. */
data class VenueLogos(val byVenue: Map<String, String> = emptyMap(), val byChain: Map<String, String> = emptyMap())

/** BookMyShow's placeholder tile (a faint grey building on white): never worth showing. */
fun isDefaultLogo(url: String): Boolean = url.lowercase().let { it.endsWith("default.png") || it.endsWith("default_1.png") }

/** The chain of a venue: the part of its name before the first ":", trimmed, lower-cased; a name without ":" is used whole. */
fun chainKey(venueName: String): String = venueName.substringBefore(':').trim().lowercase()

private const val ICONS = "https://assets-in.bmscdn.com/moviesmaster/movies-showtimes/v4/cinema-icon/"

/** Chain logos BookMyShow is known to serve (from its showtimes cards), so a first run already has them. Keys match the start of a venue name. */
private val SEED_CHAIN_LOGOS: Map<String, String> = mapOf(
    "pvr" to "pvr.png", "inox" to "inox.png", "cinepolis" to "cinepolis_1.png", "asian" to "asian.png", "amb" to "amb.png",
    "prasads" to "prasads.png", "miraj" to "miraj_mirc.png", "aparna" to "aparna-cinemas.png",
    "gpr" to "gpr.png", "jp cinemas" to "jp-cinemas.png", "movietime" to "movietime.png", "roongta" to "roongta.png",
    "cineverse" to "cineverse.png", "connplex" to "connplex_cnml.png", "moviemax" to "movie-max.png",
    "mahalaxmi" to "mahalaxmi_thea.png", "art cinemas" to "art_cinev1.png",
).mapValues { ICONS + it.value }

/** The built-in logo of the chain whose seed key starts the venue name (followed by a space, ":" or the end). */
fun seedLogoFor(venueName: String): String? {
    val n = venueName.trim().lowercase()
    return SEED_CHAIN_LOGOS.entries.firstOrNull { (k, _) -> n.startsWith(k) && (n.length == k.length || n[k.length] == ' ' || n[k.length] == ':') }?.value
}

/** The first two letters of the name's first word, upper-cased. */
fun monogramFor(venueName: String): String =
    venueName.trim().substringBefore(' ').filter { it.isLetterOrDigit() }.take(2).uppercase().ifEmpty { "?" }
