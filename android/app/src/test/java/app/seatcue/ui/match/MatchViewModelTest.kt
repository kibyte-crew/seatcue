package app.seatcue.ui.match

import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import app.seatcue.core.model.Show
import app.seatcue.core.watch.AlertWatchState
import app.seatcue.core.watch.WatchedShowState
import app.seatcue.data.AlertView
import app.seatcue.quietSpec
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private const val NOW = 1_000_000_000_000L

private fun show(session: String) =
    Show("V1", "ALLU Kokapet", "20991231", session, "ET1", "Film", "2D", "Hindi", "", "Screen 1", LocalDateTime.of(2099, 12, 31, 18, 0))

/** Rows G and H, numbered right to left as BookMyShow does; [taken] are booked. */
private fun layout(vararg taken: String): SeatLayout {
    fun row(r: String) = SeatRow(r, r, "A", (12 downTo 1).mapIndexed { i, n ->
        Seat(r, i + 1, n, "A", if ("$r$n" in taken) '2' else '1')
    })
    return SeatLayout(mapOf("A" to "Gold"), listOf(row("G"), row("H")))
}

private fun alertOf(vararg shows: WatchedShowState) = AlertView(
    5, quietSpec().copy(movieTitle = "Film"), false, null,
    AlertWatchState(5, watchedShows = shows.toList(), status = AlertStatus.MATCH_FOUND),
)

@OptIn(ExperimentalCoroutinesApi::class)
class MatchViewModelTest {
    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private val matched = WatchedShowState(show("S1"), listOf("G10", "G11", "H12"), lastMatchAt = NOW - 30_000)

    private fun vm(alert: AlertView, layoutFor: suspend (Show) -> SeatLayout) =
        MatchViewModel(5, MutableStateFlow(listOf(alert)), layoutFor, posterFor = { null }, now = { NOW })

    @Test fun freshnessAllStillFree() {
        val s = vm(alertOf(matched)) { layout() }.state.value
        assertEquals("Re-checked just now: G10, G11, H12 still free", s.freshness)
        assertEquals(setOf("G10", "G11", "H12"), s.matched)
        assertNotNull(s.layout)
    }

    @Test fun freshnessReportsTakenSeat() {
        val s = vm(alertOf(matched)) { layout("H12") }.state.value
        assertEquals("Re-checked just now: G10, G11 still free · H12 was taken 30s ago", s.freshness)
        assertEquals(setOf("G10", "G11"), s.matched)
    }

    @Test fun freshnessReportsTakenSeatFromNotified() {
        // Later polls have already emptied the stored match; the notified seats are what the user was told about.
        val w = WatchedShowState(show("S1"), emptyList(), lastMatchAt = NOW - 5_000, notifiedSeatIds = listOf("G10", "G11", "H12"), notifiedAt = NOW - 30_000)
        val s = vm(alertOf(w)) { layout("H12") }.state.value
        assertEquals("Re-checked just now: G10, G11 still free · H12 was taken 30s ago", s.freshness)
        assertEquals(setOf("G10", "G11"), s.matched)
    }

    @Test fun recheckFollowsDisplayedShowChange() {
        val s2 = WatchedShowState(show("S2"), listOf("H1"), lastMatchAt = NOW - 120_000)
        val alerts = MutableStateFlow(listOf(alertOf(matched, s2)))
        val asked = mutableListOf<String>()
        val v = MatchViewModel(5, alerts, { asked += it.sessionId; layout() }, posterFor = { null }, now = { NOW })
        assertEquals(listOf("S1"), asked)
        alerts.value = listOf(alertOf(matched.copy(lastMatchAt = null), s2))   // S1 stops matching: S2 is now displayed
        assertEquals(listOf("S1", "S2"), asked)
        assertEquals("Re-checked just now: H1 still free", v.state.value.freshness)
    }

    @Test fun recheckFailureKeepsLastKnown() {
        val s = vm(alertOf(matched)) { throw java.io.IOException("offline") }.state.value
        assertTrue(s.freshness, s.freshness.startsWith("Couldn't re-check just now. Last seen free: G10, G11, H12 at "))
        assertFalse(s.freshness.contains("offline"))
        assertTrue(s.line.failed)
        assertEquals(setOf("G10", "G11", "H12"), s.matched)
        assertNull(s.layout)
    }

    @Test fun failureAfterSuccessKeepsTheLastLayout() {
        var fail = false
        val v = vm(alertOf(matched, matched.copy(show = show("S2"), lastMatchAt = NOW - 90_000))) { if (fail) throw java.io.IOException("offline") else layout("H12") }
        v.select("V1:S2")
        fail = true
        v.select("V1:S1")
        v.select("V1:S2")
        val s = v.state.value
        assertTrue(s.line.failed)
        assertNotNull(s.layout)
    }

    @Test fun retryChecksAgainAndRecovers() {
        var fail = true
        val v = vm(alertOf(matched)) { if (fail) throw java.io.IOException("offline") else layout() }
        assertTrue(v.state.value.line.failed)
        fail = false
        v.retry()
        assertEquals("Re-checked just now: G10, G11, H12 still free", v.state.value.freshness)
        assertNotNull(v.state.value.layout)
    }

    @Test fun retryShowsProgress() {
        var fail = true
        var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        var asked = 0
        val v = vm(alertOf(matched)) { asked++; gate?.await(); if (fail) throw java.io.IOException("offline") else layout() }
        assertTrue(v.state.value.line.failed); assertFalse(v.state.value.line.retrying)
        gate = kotlinx.coroutines.CompletableDeferred(); fail = false
        v.retry()
        assertTrue(v.state.value.line.retrying)
        v.retry(); v.retry()                       // taps while it runs do not start another check
        assertEquals(2, asked)
        gate.complete(Unit)
        assertFalse(v.state.value.line.retrying); assertFalse(v.state.value.line.failed)
    }

    @Test fun lastSeenTimeFollowsLatestSuccess() {
        var clock = NOW
        var fail = false
        val v = MatchViewModel(5, MutableStateFlow(listOf(alertOf(matched))), { if (fail) throw java.io.IOException("offline") else layout() }, posterFor = { null }, now = { clock })
        clock = NOW + 3_600_000; fail = false; v.retry()      // a re-check that works, an hour later
        clock = NOW + 7_200_000; fail = true; v.retry()       // then one that fails
        val fmt = java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH)
        fun at(ms: Long) = fmt.format(java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()))
        assertTrue(v.state.value.freshness, v.state.value.freshness.endsWith(" at " + at(NOW + 3_600_000)))
    }

    @Test fun serverTextGoesToTheLogOnly() {
        val logged = mutableListOf<String>()
        val v = MatchViewModel(5, MutableStateFlow(listOf(alertOf(matched))), { throw java.io.IOException("BookMyShow reported failure (#-1500)") }, posterFor = { null }, now = { NOW }, log = { logged += it })
        assertFalse(v.state.value.freshness.contains("#-1500"))
        assertTrue(logged.single().contains("#-1500"))
    }

    @Test fun seatsAscendWithinRowsInLayoutOrder() {
        val w = matched.copy(matchedSeatIds = listOf("H12", "G11", "G10"))
        val s = vm(alertOf(w)) { layout() }.state.value
        assertEquals(listOf("G10", "G11", "H12"), s.seatIds)
        assertEquals(listOf("G10", "G11", "H12"), orderSeatIds(listOf("G11", "G10", "H12"), null))
    }

    @Test fun mostRecentMatchFirstAndSwitcherPicksOthers() {
        val older = WatchedShowState(show("S2"), listOf("H1"), lastMatchAt = NOW - 120_000)
        val none = WatchedShowState(show("S3"))
        val v = vm(alertOf(older, matched, none)) { layout() }
        assertEquals(listOf("S1", "S2"), v.state.value.shows.map { it.sessionId })
        assertEquals("S1", v.state.value.show!!.sessionId)
        v.select("V1:S2")
        assertEquals("S2", v.state.value.show!!.sessionId)
        assertEquals(setOf("H1"), v.state.value.matched)
    }

    @Test fun noMatchedShowMeansNoShow() {
        val s = vm(alertOf(WatchedShowState(show("S3")))) { layout() }.state.value
        assertNull(s.show)
    }
}
