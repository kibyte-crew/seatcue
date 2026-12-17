package app.seatcue.ui.match

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.seatcue.alert.bookingUrl
import app.seatcue.appGraph
import app.seatcue.core.bms.City
import app.seatcue.core.bms.PosterArt
import app.seatcue.core.match.SeatMatcher
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.Show
import app.seatcue.core.watch.WatchedShowState
import app.seatcue.data.AlertView
import app.seatcue.ui.home.relativeAgo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The one line under the seat map. [head] is the whole line unless seats of the last match were taken since ([takenSeats], taken
 * [takenAt] ms ago: the match time, as that is when they were last known free). The screen rolls the seconds of that age.
 */
data class Freshness(val head: String, val takenSeats: List<String> = emptyList(), val takenAt: Long? = null, val failed: Boolean = false, val retrying: Boolean = false) {
    fun text(now: Long): String = if (takenSeats.isEmpty() || takenAt == null) head else "$head · ${takenPart()} ${relativeAgo(takenAt, now)}"
    fun takenPart(): String = takenSeats.joinToString(", ") + if (takenSeats.size == 1) " was taken" else " were taken"
}

/**
 * What the match screen shows. [shows] are the matched shows, most recent match first; [show] is the one on screen. [matched] is
 * what was free at the last successful re-check (the stored match until one succeeds), [seatIds] the same in reading order.
 */
data class MatchState(
    val show: Show?, val layout: SeatLayout?, val matched: Set<String>, val freshness: String,
    val title: String = "", val shows: List<Show> = emptyList(), val seatIds: List<String> = emptyList(),
    val wanted: Set<String> = emptySet(), val bookingUrl: String? = null, val line: Freshness = Freshness(freshness),
    val loading: Boolean = false,
) {
    companion object { val Loading = MatchState(null, null, emptySet(), "", loading = true) }
}

fun showKey(show: Show) = "${show.venueCode}:${show.sessionId}"

private val TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

private fun rowOf(id: String) = id.trimEnd { it.isDigit() }
private fun numberOf(id: String) = id.substring(rowOf(id).length).toIntOrNull() ?: 0

/** Seat ids with rows in layout order (first appearance when there is no layout) and numbers ascending within a row. */
fun orderSeatIds(ids: Collection<String>, layout: SeatLayout?): List<String> {
    val byRow = ids.distinct().groupBy(::rowOf)
    val layoutRows = layout?.rows?.map { it.name }.orEmpty()
    val rows = layoutRows.filter { it in byRow } + byRow.keys.filter { it !in layoutRows }
    return rows.flatMap { r -> byRow.getValue(r).sortedBy(::numberOf) }
}

private class Good(val layout: SeatLayout, val matched: Set<String>, val taken: List<String>, val at: Long)
private class Check(val good: Good? = null, val error: String? = null)

/** Debug builds set this (src/debug) to give their own stored alert a seat layout without the network; null in every other build, so Match always fetches the live layout. */
object MatchLayoutOverride { @Volatile var layoutFor: (suspend (Show) -> SeatLayout?)? = null }

class MatchViewModel(
    private val alertId: Long,
    alerts: Flow<List<AlertView>>,
    /** The live seat layout of a show. May throw (network). */
    private val layoutFor: suspend (Show) -> SeatLayout,
    /** The art (banner and portrait URLs) of the alert's movie, or null. May throw: that means no poster. */
    private val posterFor: suspend (AlertSpec) -> PosterArt?,
    private val now: () -> Long,
    /** Where the server's own error text goes: never onto the screen. */
    private val log: (String) -> Unit = {},
) : ViewModel() {
    private var alert: AlertView? = null
    private val selected = MutableStateFlow<String?>(null)
    private val checks = MutableStateFlow<Map<String, Check>>(emptyMap())
    /** The show whose re-check is running now (with a token, so a cancelled check cannot clear its successor), so a failed card can show progress and a second Retry cannot restart it. */
    private val inFlight = MutableStateFlow<Pair<String, Any>?>(null)
    private var job: Job? = null

    val poster = MutableStateFlow<PosterArt?>(null)

    val state: StateFlow<MatchState> =
        combine(alerts.onEach { list -> alert = list.firstOrNull { it.id == alertId } }, selected, checks, inFlight) { list, key, done, running ->
            build(list.firstOrNull { it.id == alertId }, key, done, running)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, MatchState.Loading)

    init {
        viewModelScope.launch {
            val a = alerts.first { l -> l.any { it.id == alertId } }.first { it.id == alertId }
            try { poster.value = posterFor(a.spec) } catch (e: CancellationException) { throw e } catch (e: Exception) { /* no poster: the title card */ }
        }
        // Whatever show the screen resolves to (the selected one, else the first matched) is re-checked when it changes.
        viewModelScope.launch {
            combine(alerts, selected) { list, key -> list.firstOrNull { it.id == alertId }?.let { displayed(it, key) } }
                .filterNotNull().distinctUntilChangedBy { showKey(it.show) }.collect { recheck(it) }
        }
    }

    /** Show another matched show (by [showKey]); the change of displayed show triggers its re-check. */
    fun select(key: String) {
        val a = alert ?: return
        if (matchedShows(a).any { showKey(it.show) == key }) selected.value = key
    }

    private fun matchedShows(a: AlertView): List<WatchedShowState> =
        a.state?.watchedShows.orEmpty().filter { it.notifiedAt != null || it.lastMatchAt != null }.sortedByDescending { it.notifiedAt ?: it.lastMatchAt }

    private fun displayed(a: AlertView, key: String?): WatchedShowState? =
        matchedShows(a).let { ws -> ws.firstOrNull { showKey(it.show) == key } ?: ws.firstOrNull() }

    /** The seats the user was told about (those of the last notification; older stored alerts fall back to the last poll's match). */
    private fun WatchedShowState.told(): List<String> = notifiedSeatIds.ifEmpty { matchedSeatIds }
    private fun WatchedShowState.toldAt(): Long? = notifiedAt ?: lastMatchAt

    /** Re-check the displayed show again (the "Retry" in the amber card after a failed re-check). */
    fun retry() {
        val a = alert ?: return
        displayed(a, selected.value)?.takeIf { showKey(it.show) != inFlight.value?.first }?.let(::recheck)
    }

    private fun recheck(w: WatchedShowState) {
        val key = showKey(w.show)
        job?.cancel()
        val token = Any()
        inFlight.value = key to token
        job = viewModelScope.launch {
            val before = checks.value[key]?.good
            val result = try {
                val layout = layoutFor(w.show)
                val free = w.told().filter { id -> layout.rows.any { r -> r.seats.any { it.id == id && it.available } } }
                Check(Good(layout, free.toSet(), w.told() - free.toSet(), now()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("match re-check of ${showKey(w.show)} failed: ${e.message ?: e::class.java.simpleName}")
                Check(before, e.message ?: e::class.java.simpleName)
            }
            checks.value = checks.value + (key to result)
        }.also { j -> j.invokeOnCompletion { if (inFlight.value?.second === token) inFlight.value = null } }
    }

    private fun build(a: AlertView?, key: String?, done: Map<String, Check>, running: Pair<String, Any>?): MatchState {
        if (a == null) return MatchState(null, null, emptySet(), "")
        val ws = matchedShows(a)
        val w = displayed(a, key)
        val title = a.spec.movieTitle
        if (w == null) return MatchState(null, null, emptySet(), "", title)
        val check = done[showKey(w.show)]
        val good = check?.good
        val matched = good?.matched ?: w.told().toSet()
        val line = when {
            check == null -> Freshness("Re-checking…")
            check.error != null -> {
                val seen = orderSeatIds(matched, good?.layout)
                // The time is of the last re-check that worked in this session, else of the notification.
                val at = (good?.at ?: w.toldAt())?.let { " at " + TIME.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) }.orEmpty()
                Freshness("Couldn't re-check just now" + if (seen.isEmpty()) "" else ". Last seen free: ${seen.joinToString(", ")}$at", failed = true, retrying = showKey(w.show) == running?.first)
            }
            else -> {
                val free = orderSeatIds(matched, good?.layout)
                Freshness(
                    "Re-checked just now: " + if (free.isEmpty()) "none of the matched seats are free" else "${free.joinToString(", ")} still free",
                    orderSeatIds(good!!.taken, good.layout), w.toldAt(),
                )
            }
        }
        val wanted = good?.layout?.let { l -> runCatching { SeatMatcher.candidates(l, a.spec.seats).map { it.id }.toSet() - matched }.getOrNull() }.orEmpty()
        return MatchState(
            w.show, good?.layout, matched, line.text(now()), title, ws.map { it.show }, orderSeatIds(matched, good?.layout), wanted,
            bookingUrl(a.spec.city, w.show), line,
        )
    }

    companion object {
        fun factory(context: Context, alertId: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val graph = context.applicationContext.appGraph
                MatchViewModel(
                    alertId, graph.repository.observeAlerts(),
                    layoutFor = { show -> MatchLayoutOverride.layoutFor?.invoke(show) ?: withContext(Dispatchers.Default) { graph.uiSeatLayoutApi.layout(show.venueCode, show.sessionId) } },
                    posterFor = { spec ->
                        spec.eventCode?.let { graph.lookupApi.movieDetails(City(spec.city, spec.city, spec.regionCode), it).art() }
                    },
                    now = System::currentTimeMillis,
                    log = { android.util.Log.w(app.seatcue.TAG, it) },
                )
            }
        }
    }
}
