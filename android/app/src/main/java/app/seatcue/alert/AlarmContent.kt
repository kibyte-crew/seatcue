package app.seatcue.alert

import android.content.Intent
import app.seatcue.core.watch.WatchEvent
import app.seatcue.data.StoredAlert
import app.seatcue.ui.create.SeatSelection
import app.seatcue.ui.create.venueLabel
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Everything the alarm screen and the alarm notification show, carried between them as intent extras. */
data class AlarmContent(
    val alertId: Long, val title: String, val body: String, val movieLine: String, val whenLine: String,
    val seatIds: List<String>, val bookingUrl: String,
    /** "any 2 of 14 marked" for an alert about a marked area, else empty. */
    val areaLine: String = "",
) {
    val count get() = seatIds.size

    fun putInto(intent: Intent): Intent = intent
        .putExtra(ALERT_ID, alertId).putExtra(TITLE, title).putExtra(BODY, body).putExtra(MOVIE, movieLine)
        .putExtra(WHEN, whenLine).putExtra(AREA, areaLine).putStringArrayListExtra(SEATS, ArrayList(seatIds)).putExtra(URL, bookingUrl)

    companion object {
        private const val ALERT_ID = "alertId"; private const val TITLE = "title"; private const val BODY = "body"
        private const val MOVIE = "movie"; private const val WHEN = "when"; private const val SEATS = "seats"; private const val URL = "url"; private const val AREA = "area"
        private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
        private val TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

        fun of(event: WatchEvent.SeatsFound, alert: StoredAlert, message: Message): AlarmContent {
            val show = event.show
            return AlarmContent(
                alert.id, message.title, message.body,
                listOf(show.title, show.edition).filter { it.isNotBlank() }.joinToString(" · "),
                "${DAY.format(show.startsAt)} · ${TIME.format(show.startsAt)} · ${venueLabel(show.venueName)}",
                event.seats.inReadingOrder().map { it.id }, message.url ?: bookingUrl(alert.spec.city, show), areaLine(alert),
            )
        }

        /** Home and Review word an alert about a marked area (more marked seats than needed) as "any N of M marked". */
        private fun areaLine(alert: StoredAlert): String {
            val picked = alert.spec.seats.pickedSeatIds.orEmpty()
            return if (picked.isEmpty() || SeatSelection.isExact(picked, alert.spec.seats.count)) "" else SeatSelection.areaPhrase(alert.spec.seats.count, picked.size)
        }

        fun from(intent: Intent?): AlarmContent? {
            intent ?: return null
            return AlarmContent(
                intent.getLongExtra(ALERT_ID, -1).takeIf { it >= 0 } ?: return null,
                intent.getStringExtra(TITLE) ?: return null, intent.getStringExtra(BODY) ?: return null,
                intent.getStringExtra(MOVIE) ?: "", intent.getStringExtra(WHEN) ?: "",
                intent.getStringArrayListExtra(SEATS) ?: emptyList(), intent.getStringExtra(URL) ?: return null, intent.getStringExtra(AREA) ?: "",
            )
        }
    }
}
