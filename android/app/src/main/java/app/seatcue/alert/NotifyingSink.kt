package app.seatcue.alert

import android.util.Log
import app.seatcue.TAG
import app.seatcue.core.watch.WatchEvent
import app.seatcue.data.NtfyConfig
import app.seatcue.data.StoredAlert
import app.seatcue.service.EventSink

/**
 * The watch loop's sink: every event of a tick becomes a phone notification (in order), then goes to ntfy when it is enabled.
 * Delivery problems are logged by [Notifier] and [NtfyForwarder]; nothing here throws for them.
 */
class NotifyingSink(
    private val notifier: Notifier,
    private val ntfy: NtfyForwarder,
    /** The current ntfy setting; null while forwarding is off. */
    private val ntfyConfig: suspend () -> NtfyConfig?,
    private val log: (String) -> Unit = { Log.i(TAG, it) },
) : EventSink {
    override suspend fun dispatch(alert: StoredAlert, events: List<WatchEvent>) {
        log("alert ${alert.id}: ${events.joinToString { it::class.java.simpleName }}")
        // Phone first: a slow or dead ntfy server must never delay the alarm.
        events.forEach { notifier.dispatch(it, alert) }
        val config = ntfyConfig() ?: return
        for (event in events) {
            val m = Messages.of(event, alert) ?: continue
            ntfy.forward(config, m.title, m.body, m.url, urgent = m.kind == MessageKind.ALARM, tag = if (m.kind == MessageKind.ALARM) "seat" else "clapper")
        }
    }
}
