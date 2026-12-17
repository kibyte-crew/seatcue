package app.seatcue.alert

import android.content.Intent
import app.seatcue.core.watch.WatchEvent
import app.seatcue.data.StoredAlert
import app.seatcue.ui.create.SeatSelection
import app.seatcue.ui.components.THEATRE_ZONE
import app.seatcue.ui.components.ticketFormat

/** Everything the alarm screen and the alarm notification show, carried between them as intent extras. */
data class AlarmContent(
    val alertId: Long, val title: String, val body: String, val movieLine: String,
    /** The show for the ticket: start (epoch ms), raw venue and screen names, and the format. */
    val startsAtMs: Long, val venueName: String, val screen: String, val format: String,
    val seatIds: List<String>, val bookingUrl: String,
    /** "any 2 of 14 marked" for an alert about a marked area, else empty. */
    val areaLine: String = "",
) {
    val count get() = seatIds.size

    fun putInto(intent: Intent): Intent = intent
        .putExtra(ALERT_ID, alertId).putExtra(TITLE, title).putExtra(BODY, body).putExtra(MOVIE, movieLine)
        .putExtra(STARTS, startsAtMs).putExtra(VENUE, venueName).putExtra(SCREEN, screen).putExtra(FORMAT, format).putExtra(AREA, areaLine).putStringArrayListExtra(SEATS, ArrayList(seatIds)).putExtra(URL, bookingUrl)

    companion object {
        private const val ALERT_ID = "alertId"; private const val TITLE = "title"; private const val BODY = "body"
        private const val MOVIE = "movie"; private const val STARTS = "startsAt"; private const val VENUE = "venue"; private const val SCREEN = "screen"; private const val FORMAT = "format"; private const val SEATS = "seats"; private const val URL = "url"; private const val AREA = "area"

        fun of(event: WatchEvent.SeatsFound, alert: StoredAlert, message: Message): AlarmContent {
            val show = event.show
            return AlarmContent(
                alert.id, message.title, message.body,
                show.title, show.startsAt.atZone(THEATRE_ZONE).toInstant().toEpochMilli(), show.venueName, show.screen, show.ticketFormat().orEmpty(),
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
                intent.getStringExtra(MOVIE) ?: "", intent.getLongExtra(STARTS, 0L), intent.getStringExtra(VENUE) ?: "",
                intent.getStringExtra(SCREEN) ?: "", intent.getStringExtra(FORMAT) ?: "",
                intent.getStringArrayListExtra(SEATS) ?: emptyList(), intent.getStringExtra(URL) ?: return null, intent.getStringExtra(AREA) ?: "",
            )
        }
    }
}
