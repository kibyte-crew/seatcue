package app.seatcue.alert

import app.seatcue.core.match.RowZone
import app.seatcue.core.model.Seat
import app.seatcue.core.model.Show
import app.seatcue.core.watch.WatchEvent
import app.seatcue.data.StoredAlert
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

private fun RowZone.word() = name.lowercase()
private fun plural(n: Int, one: String, many: String = "${one}s") = if (n == 1) "$n $one" else "$n $many"
private fun Show.day() = DAY.format(startsAt)
private fun Show.time() = TIME.format(startsAt)

/**
 * Rows in the order the seats arrive (layout order), seat numbers ascending within a row: BookMyShow numbers right to left,
 * so layout order alone would read "H19, H18".
 */
fun List<Seat>.inReadingOrder(): List<Seat> =
    groupBy { it.row }.values.flatMap { row -> row.sortedBy { it.number } }

/** The text of the seat alarm (first match of a show). */
object AlarmText {
    fun title(count: Int): String = "Seats are open"

    fun body(show: Show, seats: List<Seat>, zone: RowZone): String =
        "${plural(seats.size, "seat")} · ${zone.word()} rows · ${show.day()} · ${show.time()} · ${show.venueName} · ${seats.inReadingOrder().joinToString(", ") { it.id }}"
}

fun bookingUrl(citySlug: String, show: Show): String =
    "https://in.bookmyshow.com/movies/$citySlug/seat-layout/${show.eventCode}/${show.venueCode}/${show.sessionId}/${show.date}"

enum class MessageKind { ALARM, FOLLOW_UP, LISTED, FAILING, STOPPED }

/** One notification worth of text, shared by the phone notification and the ntfy post. */
data class Message(val kind: MessageKind, val title: String, val body: String, val url: String?, val event: WatchEvent)

object Messages {
    private const val LISTED_CAP = 5

    /** Null for events that are status only ([WatchEvent.Ended]). */
    fun of(event: WatchEvent, alert: StoredAlert): Message? {
        val movie = alert.spec.movieTitle
        return when (event) {
            is WatchEvent.SeatsFound -> {
                val url = bookingUrl(alert.spec.city, event.show)
                if (event.firstForShow) {
                    Message(MessageKind.ALARM, AlarmText.title(event.seats.size), AlarmText.body(event.show, event.seats, event.zone), url, event)
                } else {
                    val rows = event.seats.map { it.row }.distinct().joinToString(", ")
                    Message(
                        MessageKind.FOLLOW_UP,
                        "${plural(event.seats.size, "more seat")} opened · ${event.zone.word()} rows $rows",
                        "${event.show.title} · ${event.show.day()} ${event.show.time()} · ${event.show.venueName}", url, event,
                    )
                }
            }
            is WatchEvent.ShowsListed -> {
                val entries = event.shows.take(LISTED_CAP).joinToString(", ") { "${it.venueName} ${it.day()} ${it.time()}" }
                val more = (event.shows.size - LISTED_CAP).takeIf { it > 0 }?.let { ", …and $it more" } ?: ""
                Message(
                    MessageKind.LISTED, "$movie is listed", "${plural(event.shows.size, "show")} · $entries$more",
                    event.shows.firstOrNull()?.let { bookingUrl(alert.spec.city, it) }, event,
                )
            }
            is WatchEvent.Failing -> Message(MessageKind.FAILING, "$movie: checks failing", event.error, null, event)
            is WatchEvent.Stopped -> Message(MessageKind.STOPPED, "$movie: stopped watching", event.reason, null, event)
            is WatchEvent.Ended -> null
        }
    }
}
