package app.seatcue.core.watch

import app.seatcue.core.bms.SeatLayoutApi
import app.seatcue.core.bms.VenueShowsApi
import app.seatcue.core.match.RowZone
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.FatalBmsException
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.Show
import app.seatcue.core.model.SoldOutBmsException
import app.seatcue.core.model.TransientBmsException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.cancellation.CancellationException

private val IST = ZoneId.of("Asia/Kolkata")
private const val MIN = 60_000L

/** A wall clock the test moves by hand. */
private class MutableClock(var at: Instant) : Clock() {
    override fun getZone(): ZoneId = IST
    override fun withZone(zone: ZoneId): Clock = error("the engine must not re-zone the clock")
    override fun instant(): Instant = at
}

/**
 * The real [VenueShowsApi] and [SeatLayoutApi] over fake fetch lambdas: day listings are rendered as byvenue JSON and
 * layouts are encrypted like BookMyShow does, so the engine is tested through the same parsers as in the app.
 * A supplier may throw to simulate a failing fetch.
 */
private class FakeBms {
    val days = HashMap<Pair<String, String>, () -> List<Show>>()
    val layouts = HashMap<Pair<String, String>, () -> String>()
    val dayCalls = ArrayList<Pair<String, String>>()
    val layoutCalls = ArrayList<Pair<String, String>>()

    fun day(venue: String, date: String, vararg shows: Show) { days[venue to date] = { shows.toList() } }
    fun layout(venue: String, session: String, text: String) { layouts[venue to session] = { text } }

    val venueApi = VenueShowsApi { url ->
        val date = url.substringAfter("dateCode=").substringBefore("&")
        val venue = url.substringAfter("venueCode=")
        dayCalls += venue to date
        byvenueJson(venue, date, days[venue to date]?.invoke().orEmpty())
    }

    val seatApi = SeatLayoutApi { body ->
        val venue = body.substringAfter("strVenueCode=").substringBefore("&")
        val session = body.substringAfter("strParam1=").substringBefore("&")
        layoutCalls += venue to session
        val text = layouts[venue to session]?.invoke() ?: layoutText("A" to "xxx")
        """{"BookMyShow":{"blnSuccess":"true","strData":"${encrypt(text)}"}}"""
    }

    fun layoutCallsFor(session: String) = layoutCalls.count { it.second == session }

    private fun byvenueJson(venue: String, date: String, shows: List<Show>): String {
        val fmt = DateTimeFormatter.ofPattern("yyyyMMddHHmm")
        val events = shows.joinToString(",") { s ->
            """{"EventTitle":"${s.title}","ChildEvents":[{"EventCode":"${s.eventCode}","EventDimension":"${s.edition}",""" +
                """"EventLanguage":"${s.language}","ShowTimes":[{"ShowDateTime":"${s.startsAt.format(fmt)}",""" +
                """"Attributes":"${s.attributes}","SessionId":"${s.sessionId}","ScreenName":"${s.screen}"}]}]}"""
        }
        return """{"ShowDetails":[{"Date":"$date","Event":[$events],"Venues":{"VenueName":"Venue $venue"}}]}"""
    }

    private companion object {
        val KEY = "kYp3s6v9y\$B&E)H+MbQeThWmZq4t7w!z".toByteArray()

        fun encrypt(plain: String): String {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(KEY, "AES"), IvParameterSpec(ByteArray(16)))
            return Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray()))
        }
    }
}

/** Rows in data order (the screen is beyond the last one); pattern chars: 'o' free, 'x' taken, '.' gap. */
private fun layoutText(vararg rows: Pair<String, String>) =
    "GOLD:A:0000000002:1:N:0||" + rows.joinToString("|") { (name, pattern) ->
        "1:$name:" + pattern.mapIndexed { i, c ->
            when (c) {
                'o' -> "A1%02d".format(i + 1)
                'x' -> "A2%02d".format(i + 1)
                '.' -> "A000"
                else -> error("bad pattern char $c")
            }
        }.joinToString(":")
    }

private fun at(h: Int, m: Int = 0, day: Int = 16) = LocalDateTime.of(2026, 12, day, h, m)

private fun show(session: String, startsAt: LocalDateTime, venue: String = "V1", title: String = "Movie") = Show(
    venueCode = venue, venueName = "Venue $venue", date = "%04d%02d%02d".format(startsAt.year, startsAt.monthValue, startsAt.dayOfMonth),
    sessionId = session, eventCode = "ET1", title = title, edition = "2D", language = "Telugu", attributes = "IMAX",
    screen = "SCREEN 1", startsAt = startsAt,
)

private fun pref(count: Int = 1, together: Boolean = false, watchSeats: Boolean = true) =
    SeatPreference(count, together, null, false, null, null, watchSeats)

/** A marked set (`pickedSeatIds`): the alert is about exactly these seats. */
private fun marked(vararg ids: String, count: Int = 2, together: Boolean = true) =
    SeatPreference(count, together, null, false, null, ids.toSet(), true)

/** One row G of 12 seats, all taken except G10 and G11, which are [g10] and [g11] ('o' free, 'x' taken). */
private fun rowG(g10: Char, g11: Char) = layoutText("G" to "xxxxxxxxx$g10${g11}x")

private fun spec(
    venues: List<String> = listOf("V1"), dates: List<String> = listOf("20261216"), fixedShow: Show? = null,
    seats: SeatPreference = pref(),
) = AlertSpec(
    city = "hyderabad", regionCode = "HYD", movieQuery = "Movie", movieTitle = "Movie", eventGroup = null, format = null,
    languages = emptySet(), venueCodes = venues, dates = dates, windows = emptyList(), fixedShow = fixedShow, seats = seats,
)

/** One alert's engine, fakes and clock; [tick] feeds each result's state into the next tick like the service does. */
private class Harness(start: LocalDateTime = at(10)) {
    val bms = FakeBms()
    val clock = MutableClock(start.atZone(IST).toInstant())
    var seatBaseMs = MIN
    var stage1Ms = 5 * MIN
    var totalShows = 0
    val engine = WatchEngine(bms.venueApi, bms.seatApi, clock, { seatBaseMs }, { stage1Ms }, { totalShows })
    var state: AlertWatchState? = null

    val now get() = clock.millis()
    fun advance(ms: Long) { clock.at = clock.at.plusMillis(ms) }
    fun moveTo(t: LocalDateTime) { clock.at = t.atZone(IST).toInstant() }

    suspend fun tick(spec: AlertSpec): TickResult = engine.tick(ALERT, spec, state).also { state = it.state }

    companion object { const val ALERT = 7L }
}

private inline fun <reified T : WatchEvent> TickResult.eventsOf() = events.filterIsInstance<T>()
private fun TickResult.watchedSessions() = state.watchedShows.map { it.show.sessionId }

class WatchEngineTest {
    private val s1Key = "S1:V1:20261216"

    // ---- Stage 1 / fixed show -------------------------------------------------------------------------------------

    @Test fun fixedShowSkipsStage1() = runTest {
        val h = Harness()
        val fixed = show("100", at(18))
        val s = spec(fixedShow = fixed)
        h.bms.layout("V1", "100", layoutText("A" to "xxx"))
        val r = h.tick(s)
        assertTrue(h.bms.dayCalls.isEmpty())
        assertEquals(listOf("V1" to "100"), h.bms.layoutCalls)
        assertEquals(setOf("S2:V1:100"), r.state.subWatches.keys)
        assertEquals(AlertStatus.WATCHING_SEATS, r.status)
        assertTrue(r.eventsOf<WatchEvent.ShowsListed>().isEmpty())

        h.bms.layout("V1", "100", layoutText("A" to "xox"))   // a seat is released
        h.advance(MIN)
        val opened = h.tick(s)
        assertTrue(h.bms.dayCalls.isEmpty())
        assertEquals(AlertStatus.MATCH_FOUND, opened.status)
        assertEquals(listOf("A2"), opened.eventsOf<WatchEvent.SeatsFound>().single().seats.map { it.id })
    }

    @Test fun fixedShowThatStartedEndsTheAlert() = runTest {
        val h = Harness()
        val fixed = show("100", at(10, 30))
        val s = spec(fixedShow = fixed)
        assertEquals(AlertStatus.WATCHING_SEATS, h.tick(s).status)
        h.moveTo(at(10, 31))
        val r = h.tick(s)
        assertEquals(AlertStatus.ENDED, r.status)
        assertEquals(listOf<WatchEvent>(WatchEvent.Ended(Harness.ALERT)), r.events)
        assertEquals(1, h.bms.layoutCalls.size)
    }

    @Test fun stage1PicksEarliestFive() = runTest {
        val h = Harness()
        val times = listOf(20, 11, 18, 13, 16, 12, 19, 14)   // listed out of order; sessions are the hour
        h.bms.day("V1", "20261216",
            *times.map { show("S$it", at(it)) }.toTypedArray(),
            show("other", at(10, 30), title = "Something Else"))   // earliest of all, but not the movie
        val r = h.tick(spec())
        assertEquals(listOf("S11", "S12", "S13", "S14", "S16"), r.watchedSessions())
        assertEquals(5, h.bms.layoutCalls.size)
        val listed = r.eventsOf<WatchEvent.ShowsListed>().single()
        assertEquals(8, listed.shows.size)
        assertFalse(listed.shows.any { it.sessionId == "other" })
        assertEquals(AlertStatus.WATCHING_SEATS, r.status)
    }

    @Test fun startedShowIsReplaced() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", *(1..6).map { show("$it", at(10 + it)) }.toTypedArray())   // 11:00 .. 16:00
        val s = spec()
        assertEquals(listOf("1", "2", "3", "4", "5"), h.tick(s).watchedSessions())
        h.moveTo(at(11, 5))   // show 1 started; Stage 1 is due again
        val r = h.tick(s)
        assertEquals(listOf("2", "3", "4", "5", "6"), r.watchedSessions())
        assertFalse("S2:V1:1" in r.state.subWatches)
        assertEquals(1, h.bms.layoutCallsFor("6"))
    }

    @Test fun newEarlierShowJoinsSet() = runTest {
        val h = Harness()
        val five = (1..5).map { show("$it", at(13 + it)) }   // 14:00 .. 18:00
        h.bms.day("V1", "20261216", *five.toTypedArray())
        val s = spec()
        assertEquals(listOf("1", "2", "3", "4", "5"), h.tick(s).watchedSessions())

        h.bms.day("V1", "20261216", show("0", at(12)), *five.toTypedArray())
        h.advance(5 * MIN)
        val r = h.tick(s)
        assertEquals(listOf("0", "1", "2", "3", "4"), r.watchedSessions())
        assertFalse("S2:V1:5" in r.state.subWatches)
        assertTrue("S2:V1:0" in r.state.subWatches)
        assertEquals(1, h.bms.layoutCallsFor("0"))   // polled in the same tick it joined
        assertEquals(listOf("0"), r.eventsOf<WatchEvent.ShowsListed>().single().shows.map { it.sessionId })
    }

    @Test fun formatOnlyAlertEndsAfterListing() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(12)), show("2", at(15)))
        val s = spec(seats = pref(watchSeats = false))
        val r = h.tick(s)
        assertEquals(AlertStatus.ENDED, r.status)
        assertEquals(2, r.eventsOf<WatchEvent.ShowsListed>().single().shows.size)
        assertEquals(WatchEvent.Ended(Harness.ALERT), r.events.last())
        assertEquals(2, r.events.size)
        assertTrue(h.bms.layoutCalls.isEmpty())

        h.advance(10 * MIN)
        val again = h.tick(s)
        assertEquals(AlertStatus.ENDED, again.status)
        assertTrue(again.events.isEmpty())
        assertEquals(1, h.bms.dayCalls.size)
    }

    @Test fun formatOnlyAlertKeepsWaitingUntilSomethingIsListed() = runTest {
        val h = Harness()
        val s = spec(seats = pref(watchSeats = false))
        val r = h.tick(s)
        assertEquals(AlertStatus.WAITING_FOR_SHOWS, r.status)
        assertTrue(r.events.isEmpty())
        h.bms.day("V1", "20261216", show("1", at(12)))
        h.advance(5 * MIN)
        assertEquals(AlertStatus.ENDED, h.tick(s).status)
    }

    @Test fun showsListedOncePerSession() = runTest {
        val h = Harness()
        val a = show("A", at(12)); val b = show("B", at(13))
        val s = spec()
        h.bms.day("V1", "20261216", a)
        assertEquals(listOf("A"), h.tick(s).eventsOf<WatchEvent.ShowsListed>().single().shows.map { it.sessionId })
        h.bms.day("V1", "20261216", a, b)
        h.advance(5 * MIN)
        assertEquals(listOf("B"), h.tick(s).eventsOf<WatchEvent.ShowsListed>().single().shows.map { it.sessionId })
        h.bms.day("V1", "20261216", b)   // A disappears ...
        h.advance(5 * MIN)
        assertTrue(h.tick(s).eventsOf<WatchEvent.ShowsListed>().isEmpty())
        h.bms.day("V1", "20261216", a, b)   // ... and comes back
        h.advance(5 * MIN)
        assertTrue(h.tick(s).eventsOf<WatchEvent.ShowsListed>().isEmpty())
    }

    @Test fun showsFromSeveralVenuesAreListedInOneEvent() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(15)))
        h.bms.day("V2", "20261216", show("1", at(12), venue = "V2"))   // same session id, other venue
        val r = h.tick(spec(venues = listOf("V1", "V2")))
        assertEquals(listOf("V2", "V1"), r.eventsOf<WatchEvent.ShowsListed>().single().shows.map { it.venueCode })
        assertEquals(listOf("V2", "V1"), r.state.watchedShows.map { it.show.venueCode })
    }

    // ---- dates ----------------------------------------------------------------------------------------------------

    @Test fun pastDatesAreNotPolled() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(12)))
        h.bms.day("V1", "20261217", show("2", at(12, day = 17)))
        val s = spec(dates = listOf("20261215", "20261216", "20261217"))
        val r = h.tick(s)
        assertEquals(listOf("V1" to "20261216", "V1" to "20261217"), h.bms.dayCalls)
        assertEquals(setOf("S1:V1:20261216", "S1:V1:20261217", "S2:V1:1", "S2:V1:2"), r.state.subWatches.keys)

        h.moveTo(at(0, 30, day = 17))   // the 16th is over: its sub-watch and shows go, the 17th carries on
        val next = h.tick(s)
        assertEquals(listOf("V1" to "20261216", "V1" to "20261217", "V1" to "20261217"), h.bms.dayCalls)
        assertEquals(setOf("S1:V1:20261217", "S2:V1:2"), next.state.subWatches.keys)
        assertEquals(listOf("2"), next.watchedSessions())
        assertEquals(AlertStatus.WATCHING_SEATS, next.status)
    }

    @Test fun alertEndsAfterLastDate() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(12)))
        val s = spec()
        assertEquals(AlertStatus.WATCHING_SEATS, h.tick(s).status)
        val dayCalls = h.bms.dayCalls.size
        val seatCalls = h.bms.layoutCalls.size

        h.moveTo(at(0, 1, day = 17))
        val r = h.tick(s)
        assertEquals(AlertStatus.ENDED, r.status)
        assertEquals(listOf<WatchEvent>(WatchEvent.Ended(Harness.ALERT)), r.events)
        assertEquals(Long.MAX_VALUE, r.nextDueAtMs)
        assertTrue(r.state.watchedShows.isEmpty())
        assertEquals(dayCalls, h.bms.dayCalls.size)
        assertEquals(seatCalls, h.bms.layoutCalls.size)

        h.advance(10 * MIN)
        val again = h.tick(s)   // Ended is sent once
        assertEquals(AlertStatus.ENDED, again.status)
        assertTrue(again.events.isEmpty())
    }

    // ---- timing ---------------------------------------------------------------------------------------------------

    @Test fun newAlertIsDueImmediately() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(12)))
        val t0 = h.now
        val r = h.tick(spec())   // no state yet: Stage 1 and the seats of what it finds run in this very tick
        assertEquals(1, h.bms.dayCalls.size)
        assertEquals(1, h.bms.layoutCalls.size)
        assertEquals(t0, r.state.lastCheckedAt)
        assertEquals(t0 + MIN, r.nextDueAtMs)   // seats come due first
        assertEquals(r.nextDueAtMs, r.state.nextDueAtMs)
    }

    @Test fun nothingRunsBeforeItIsDue() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(12)))
        val s = spec()
        h.tick(s)
        h.advance(MIN - 1)
        val r = h.tick(s)
        assertEquals(1, h.bms.dayCalls.size)
        assertEquals(1, h.bms.layoutCalls.size)
        assertEquals(h.now + 1, r.nextDueAtMs)
    }

    @Test fun seatIntervalRespected() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(12)))
        val s = spec()
        val t0 = h.now
        assertEquals(t0 + MIN, h.tick(s).nextDueAtMs)
        h.advance(MIN - 1)
        h.tick(s)
        assertEquals(1, h.bms.layoutCalls.size)   // no seat poll before 60 s
        h.advance(1)
        val r = h.tick(s)
        assertEquals(2, h.bms.layoutCalls.size)
        assertEquals(t0 + 2 * MIN, r.nextDueAtMs)
        assertEquals(1, h.bms.dayCalls.size)      // Stage 1 still waits for its 5 minutes
    }

    @Test fun stage1IntervalRespected() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(18)))
        val s = spec()
        h.tick(s)
        h.advance(5 * MIN - 1)
        h.tick(s)
        assertEquals(1, h.bms.dayCalls.size)
        h.advance(1)
        h.tick(s)
        assertEquals(2, h.bms.dayCalls.size)
    }

    @Test fun seatIntervalStretchesAbove10Shows() = runTest {
        val h = Harness()
        h.totalShows = 11   // across all alerts: 11 * 6 s = 66 s
        h.bms.day("V1", "20261216", show("1", at(12)))
        val s = spec()
        val t0 = h.now
        assertEquals(t0 + 66_000, h.tick(s).nextDueAtMs)
        h.advance(60_000)
        h.tick(s)
        assertEquals(1, h.bms.layoutCalls.size)
        h.advance(6_000)
        h.tick(s)
        assertEquals(2, h.bms.layoutCalls.size)
    }

    // ---- per-stage batches ----------------------------------------------------------------------------------------

    @Test fun stageBatchPollsAllSubWatchesTogether() = runTest {
        val h = Harness()
        val venues = listOf("V1", "V2", "V3")
        // Each poll completes a second after the last one (the request spacing), so the completion stamps are staggered.
        venues.forEach { v -> h.bms.days[v to "20261216"] = { h.advance(1_000); emptyList() } }
        val s = spec(venues = venues)
        val t0 = h.now
        val first = h.tick(s)
        assertEquals(3, h.bms.dayCalls.size)
        assertEquals(
            "completion stamps stay per poll",
            listOf(t0 + 1_000, t0 + 2_000, t0 + 3_000), venues.map { first.state.subWatches.getValue("S1:$it:20261216").lastCheckedAt },
        )
        assertEquals("one due time for the whole stage: when its batch began, plus the interval", t0 + 5 * MIN, first.nextDueAtMs)

        h.clock.at = Instant.ofEpochMilli(first.nextDueAtMs)
        val second = h.tick(s)
        assertEquals("all three sub-watches at the next due, in the one tick", 6, h.bms.dayCalls.size)
        assertEquals(t0 + 10 * MIN, second.nextDueAtMs)
    }

    @Test fun noPollEarlierThanInterval() = runTest {
        val h = Harness()
        // Stage 1 takes 20 s and each seat poll 1 s, so a seat batch begins only after Stage 1 has finished.
        h.bms.days["V1" to "20261216"] = { h.advance(20_000); listOf(show("1", at(18)), show("2", at(19)), show("3", at(20))) }
        val starts = HashMap<String, MutableList<Long>>()
        listOf("1", "2", "3").forEach { id ->
            h.bms.layouts["V1" to id] = { starts.getOrPut(id) { ArrayList() } += h.now; h.advance(1_000); layoutText("A" to "xxx") }
        }
        val s = spec()
        var r = h.tick(s)
        repeat(15) {
            h.clock.at = Instant.ofEpochMilli(maxOf(r.nextDueAtMs, h.now))   // the service wakes exactly when the engine says
            r = h.tick(s)
        }
        assertEquals(setOf("1", "2", "3"), starts.keys)
        starts.forEach { (id, times) ->
            assertTrue("show $id was polled ${times.size} times", times.size >= 10)
            times.zipWithNext().forEach { (a, b) -> assertTrue("show $id polled ${b - a} ms after its previous poll", b - a >= MIN) }
        }
    }

    // ---- seat matches ---------------------------------------------------------------------------------------------

    @Test fun seatsFoundOnlyOnce() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(12)))
        h.bms.layout("V1", "1", layoutText("A" to "xxx"))
        val s = spec()
        h.tick(s)
        h.bms.layout("V1", "1", layoutText("A" to "ooo"))   // the seats are released
        h.advance(MIN)
        val first = h.tick(s)
        val found = first.eventsOf<WatchEvent.SeatsFound>().single()
        assertEquals("1", found.show.sessionId)
        assertEquals(1, found.seats.size)
        assertEquals(AlertStatus.MATCH_FOUND, first.status)

        h.advance(MIN)
        val second = h.tick(s)
        assertEquals(3, h.bms.layoutCalls.size)
        assertTrue(second.eventsOf<WatchEvent.SeatsFound>().isEmpty())
        assertEquals(AlertStatus.MATCH_FOUND, second.status)   // the seats are still free
    }

    @Test fun onlyFirstMatchIsFirstForShow() = runTest {
        val h = Harness()
        val fixed = show("100", at(18))
        val s = spec(fixedShow = fixed)
        h.bms.layout("V1", "100", layoutText("A" to "xxx", "B" to "xxx", "C" to "xxx"))
        assertTrue(h.tick(s).events.isEmpty())
        h.bms.layout("V1", "100", layoutText("A" to "xxx", "B" to "xxx", "C" to "xox"))   // C2 is released
        h.advance(MIN)
        val first = h.tick(s).eventsOf<WatchEvent.SeatsFound>().single()
        assertTrue(first.firstForShow)
        assertEquals(listOf("C2"), first.seats.map { it.id })
        assertEquals(RowZone.FRONT, first.zone)   // the last row in data order is the one next to the screen

        h.bms.layout("V1", "100", layoutText("A" to "xxx", "B" to "xxx", "C" to "xxx"))   // snapped up
        h.advance(MIN)
        val gone = h.tick(s)
        assertTrue(gone.events.isEmpty())
        assertEquals(AlertStatus.WATCHING_SEATS, gone.status)
        assertTrue(gone.state.watchedShows.single().matchedSeatIds.isEmpty())

        h.bms.layout("V1", "100", layoutText("A" to "oxx", "B" to "xxx", "C" to "xxx"))   // something reopens
        h.advance(MIN)
        val later = h.tick(s).eventsOf<WatchEvent.SeatsFound>().single()
        assertFalse(later.firstForShow)
        assertEquals(RowZone.BACK, later.zone)
        assertEquals(listOf("A1"), later.seats.map { it.id })
    }

    @Test fun seatsFoundRecordsNotifiedSeats() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)))
        h.bms.layout("V1", "100", layoutText("A" to "xxx", "B" to "xxx", "C" to "xxx"))
        h.tick(s)
        h.bms.layout("V1", "100", layoutText("A" to "xxx", "B" to "xxx", "C" to "xox"))
        h.advance(MIN)
        val first = h.tick(s)
        val w1 = first.state.watchedShows.single()
        assertEquals(listOf("C2"), w1.notifiedSeatIds)
        assertNotNull(w1.notifiedAt)
        assertEquals(w1.lastMatchAt, w1.notifiedAt)

        h.bms.layout("V1", "100", layoutText("A" to "xxx", "B" to "xxx", "C" to "xxx"))
        h.advance(MIN); h.tick(s)
        h.bms.layout("V1", "100", layoutText("A" to "oxx", "B" to "xxx", "C" to "xxx"))   // follow-up
        h.advance(MIN)
        val follow = h.tick(s)
        assertFalse(follow.eventsOf<WatchEvent.SeatsFound>().single().firstForShow)
        val w2 = follow.state.watchedShows.single()
        assertEquals(listOf("A1"), w2.notifiedSeatIds)
        assertTrue(w2.notifiedAt!! > w1.notifiedAt!!)
    }

    @Test fun notifiedSeatsSurviveLaterPolls() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)))
        h.bms.layout("V1", "100", layoutText("A" to "xxx", "B" to "xxx", "C" to "xxx"))
        h.tick(s)
        h.bms.layout("V1", "100", layoutText("A" to "xxx", "B" to "xxx", "C" to "xox"))
        h.advance(MIN)
        val notified = h.tick(s).state.watchedShows.single()
        h.bms.layout("V1", "100", layoutText("A" to "xxx", "B" to "xxx", "C" to "xxx"))   // snapped up
        h.advance(MIN)
        val later = h.tick(s).state.watchedShows.single()
        assertTrue(later.matchedSeatIds.isEmpty())
        assertEquals(listOf("C2"), later.notifiedSeatIds)
        assertEquals(notified.notifiedAt, later.notifiedAt)
    }

    @Test fun subsetShiftDoesNotEmit() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = pref(count = 2, together = true))
        h.bms.layout("V1", "100", layoutText("A" to "xxx"))
        h.tick(s)
        h.bms.layout("V1", "100", layoutText("A" to "ooo"))   // all three are released
        h.advance(MIN)
        val first = h.tick(s).eventsOf<WatchEvent.SeatsFound>().single()
        assertEquals(listOf("A1", "A2"), first.seats.map { it.id })

        h.bms.layout("V1", "100", layoutText("A" to "xoo"))   // A1 booked: the chosen pair moves to A2, A3
        h.advance(MIN)
        val r = h.tick(s)
        assertTrue(r.events.isEmpty())   // nothing newly opened
        assertEquals(listOf("A2", "A3"), r.state.watchedShows.single().matchedSeatIds)
        assertEquals(AlertStatus.MATCH_FOUND, r.status)
    }

    @Test fun seatsThatOpenWhileTooFewAreFreeAlertOnceThereAreEnough() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = pref(count = 2))
        h.bms.layout("V1", "100", layoutText("A" to "oxx"))
        assertTrue(h.tick(s).events.isEmpty())   // one seat is not a match
        h.bms.layout("V1", "100", layoutText("A" to "oox"))
        h.advance(MIN)
        val found = h.tick(s).eventsOf<WatchEvent.SeatsFound>().single()   // only A2 is new, but the match is both seats
        assertEquals(listOf("A1", "A2"), found.seats.map { it.id })
        assertTrue(found.firstForShow)
    }

    @Test fun droppedShowPrunesDedupe() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(11)), show("2", at(15)))
        h.bms.layout("V1", "1", layoutText("A" to "o"))
        h.bms.layout("V1", "2", layoutText("A" to "o"))
        val s = spec()
        val first = h.tick(s)
        assertEquals(setOf("V1:1", "V1:2"), first.state.dedupe.keys)

        h.moveTo(at(11, 5))   // show 1 has started and is dropped; show 2 keeps its memory
        val r = h.tick(s)
        assertEquals(setOf("V1:2"), r.state.dedupe.keys)
        assertEquals(listOf("2"), r.watchedSessions())
        assertEquals(setOf("S1:V1:20261216", "S2:V1:2"), r.state.subWatches.keys)
        assertTrue(r.eventsOf<WatchEvent.SeatsFound>().isEmpty())
    }

    @Test fun failedFetchDoesNotTouchDedupe() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)))
        h.bms.layout("V1", "100", layoutText("A" to "xxx"))
        h.tick(s)
        h.bms.layout("V1", "100", layoutText("A" to "ooo"))
        h.advance(MIN)
        val first = h.tick(s)
        assertEquals(1, first.eventsOf<WatchEvent.SeatsFound>().size)
        val remembered = first.state.dedupe
        assertEquals(setOf("A1", "A2", "A3"), remembered.getValue("V1:100"))

        h.bms.layouts["V1" to "100"] = { throw TransientBmsException("boom") }
        h.advance(MIN)
        val failed = h.tick(s)
        assertEquals(remembered, failed.state.dedupe)   // an empty availability list must not make it forget the seats
        assertEquals(1, failed.state.subWatches.getValue("S2:V1:100").consecutiveFailures)

        h.bms.layout("V1", "100", layoutText("A" to "ooo"))
        h.advance(MIN)
        val recovered = h.tick(s)
        assertTrue(recovered.events.isEmpty())   // the same free seats do not alert again after the blip
        assertEquals(0, recovered.state.subWatches.getValue("S2:V1:100").consecutiveFailures)
    }

    @Test fun rejoiningShowDoesNotRingAgain() = runTest {
        val h = Harness()
        val one = show("1", at(15))
        h.bms.day("V1", "20261216", one)
        h.bms.layout("V1", "1", layoutText("A" to "xxx"))
        val s = spec()
        h.tick(s)
        h.bms.layout("V1", "1", layoutText("A" to "ooo"))
        h.advance(MIN)
        assertTrue(h.tick(s).eventsOf<WatchEvent.SeatsFound>().single().firstForShow)

        h.bms.day("V1", "20261216")   // the show drops out of the listing for good enough to be dropped (3 polls) ...
        repeat(3) { h.advance(5 * MIN); h.tick(s) }
        val out = h.state!!
        assertTrue(out.watchedShows.isEmpty())
        assertEquals(setOf("A1", "A2", "A3"), out.dedupe.getValue("V1:1"))   // its dedupe is kept while it is away
        assertEquals(setOf("V1:1"), out.droppedStarts.keys)

        h.bms.day("V1", "20261216", one)   // ... and comes back
        h.advance(5 * MIN)
        assertTrue("its open seats are not news again", h.tick(s).eventsOf<WatchEvent.SeatsFound>().isEmpty())

        h.bms.layout("V1", "1", layoutText("A" to "xxx"))   // but when they are taken and released ...
        h.advance(MIN); h.tick(s)
        h.bms.layout("V1", "1", layoutText("A" to "ooo"))
        h.advance(MIN)
        val back = h.tick(s).eventsOf<WatchEvent.SeatsFound>().single()
        assertFalse(back.firstForShow)   // ... it rings, but the alarm already rang once for this show
    }

    @Test fun releaseWhileShowAbsentFromListingsRings() = runTest {
        val h = Harness()
        val s = spec(seats = marked("G10", "G11"))
        val one = show("1", at(15))
        h.bms.day("V1", "20261216", one)
        h.bms.layout("V1", "1", rowG('x', 'o'))   // G10 is held
        h.tick(s)
        h.bms.day("V1", "20261216")   // the show is absent from 3 polls and dropped
        repeat(3) { h.advance(5 * MIN); h.tick(s) }
        assertTrue(h.state!!.watchedShows.isEmpty())
        h.bms.layout("V1", "1", rowG('o', 'o'))   // G10 is released meanwhile
        h.bms.day("V1", "20261216", one)          // and the show is relisted
        h.advance(5 * MIN)
        val r = h.tick(s)
        assertEquals(1, r.eventsOf<WatchEvent.SeatsFound>().size)
    }

    @Test fun droppedStartsPrunedWhenShowStarts() = runTest {
        val h = Harness()
        val s = spec()
        h.bms.day("V1", "20261216", show("1", at(15)))
        h.bms.layout("V1", "1", layoutText("A" to "xxx"))
        h.tick(s)
        h.bms.day("V1", "20261216")
        repeat(3) { h.advance(5 * MIN); h.tick(s) }
        assertEquals(setOf("V1:1"), h.state!!.droppedStarts.keys)
        h.moveTo(at(15, 1))
        val r = h.tick(s)
        assertTrue(r.state.droppedStarts.isEmpty())
        assertTrue(r.state.everBookedByShow.isEmpty())
        assertTrue(r.state.dedupe.isEmpty())
    }

    // ---- fix round 1 (R32 - R36) ----------------------------------------------------------------------------------

    @Test fun startedShowsAreNotListed() = runTest {
        val h = Harness()
        val s = spec(seats = pref(watchSeats = false))
        h.bms.day("V1", "20261216", show("early", at(9)), show("morning", at(9, 30)))   // both started before 10:00
        val r = h.tick(s)
        assertTrue(r.eventsOf<WatchEvent.ShowsListed>().isEmpty())
        assertTrue(r.state.listedSessionIds.isEmpty())
        assertEquals(AlertStatus.WAITING_FOR_SHOWS, r.status)   // a format-only alert does not end on shows that already started

        h.bms.day("V1", "20261216", show("early", at(9)), show("morning", at(9, 30)), show("evening", at(19)))
        h.advance(5 * MIN)
        val next = h.tick(s)
        assertEquals(listOf("evening"), next.eventsOf<WatchEvent.ShowsListed>().single().shows.map { it.sessionId })
        assertEquals(setOf("V1:evening"), next.state.listedSessionIds)
        assertEquals(AlertStatus.ENDED, next.status)
    }

    @Test fun stoppedShowFreesSlot() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", *(1..6).map { show("$it", at(10 + it)) }.toTypedArray())   // 11:00 .. 16:00
        h.bms.layouts["V1" to "1"] = { throw FatalBmsException("decrypt failed") }
        val s = spec()
        val r = h.tick(s)
        assertEquals(1, r.eventsOf<WatchEvent.Stopped>().size)
        assertEquals(listOf("2", "3", "4", "5", "6"), r.watchedSessions())   // the 6th took the slot in the same tick
        assertEquals(1, h.bms.layoutCallsFor("6"))
        assertTrue(r.state.subWatches.getValue("S2:V1:1").stopped)           // kept, so that show is never polled again

        repeat(3) {
            h.advance(MIN)
            val next = h.tick(s)
            assertEquals(listOf("2", "3", "4", "5", "6"), next.watchedSessions())
            assertTrue(next.eventsOf<WatchEvent.Stopped>().isEmpty())
        }
        assertEquals(1, h.bms.layoutCallsFor("1"))
        assertEquals(AlertStatus.WATCHING_SEATS, h.state!!.status)
    }

    @Test fun onlyStoppedCandidatesIsStopped() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)))
        h.bms.layouts["V1" to "100"] = { throw FatalBmsException("decrypt failed") }
        val r = h.tick(s)
        assertEquals(AlertStatus.STOPPED, r.status)
        assertTrue(r.state.watchedShows.isEmpty())
        h.advance(MIN)
        val next = h.tick(s)
        assertEquals(AlertStatus.STOPPED, next.status)
        assertTrue(next.events.isEmpty())
        assertEquals(1, h.bms.layoutCalls.size)
    }

    @Test fun briefAbsenceKeepsDedupe() = runTest {
        val h = Harness()
        val one = show("1", at(15))
        h.bms.day("V1", "20261216", one)
        h.bms.layout("V1", "1", layoutText("A" to "xxx"))
        val s = spec()
        h.tick(s)
        h.bms.layout("V1", "1", layoutText("A" to "ooo"))
        h.advance(MIN)
        val first = h.tick(s)
        assertEquals(1, first.eventsOf<WatchEvent.SeatsFound>().size)

        // Missing for two polls, back, missing for two more, back: never dropped, never alerted again.
        for (listing in listOf(false, false, true, false, false, true)) {
            h.bms.day("V1", "20261216", *(if (listing) arrayOf(one) else emptyArray()))
            h.advance(5 * MIN)
            val r = h.tick(s)
            assertTrue(r.events.isEmpty())
            assertEquals(listOf("1"), r.watchedSessions())
            assertEquals(first.state.dedupe, r.state.dedupe)
            assertEquals(AlertStatus.MATCH_FOUND, r.status)
        }
        assertEquals(8, h.bms.layoutCallsFor("1"))   // still seat-polled while the listing missed it
        assertTrue(h.state!!.absentPolls.isEmpty())
    }

    @Test fun threeAbsencesDropShow() = runTest {
        val h = Harness()
        val one = show("1", at(15))
        h.bms.day("V1", "20261216", one)
        h.bms.layout("V1", "1", layoutText("A" to "ooo"))
        val s = spec()
        h.tick(s)
        h.bms.day("V1", "20261216")

        h.advance(5 * MIN)
        assertEquals(listOf("1"), h.tick(s).watchedSessions())   // absent from 1 successful poll
        h.bms.days["V1" to "20261216"] = { throw TransientBmsException("blip") }
        h.advance(5 * MIN)
        assertEquals(listOf("1"), h.tick(s).watchedSessions())   // a failed poll is not an absence
        h.bms.day("V1", "20261216")
        h.advance(5 * MIN)
        val second = h.tick(s)
        assertEquals(listOf("1"), second.watchedSessions())      // 2 successful absences
        assertEquals(mapOf("V1:1" to 2), second.state.absentPolls)

        h.advance(5 * MIN)
        val third = h.tick(s)
        assertTrue(third.state.watchedShows.isEmpty())           // the 3rd one drops it, with everything attached
        assertFalse("S2:V1:1" in third.state.subWatches)
        assertEquals(setOf("V1:1"), third.state.droppedStarts.keys)   // its seat history is kept for when it is relisted
        assertTrue(third.state.absentPolls.isEmpty())
        assertTrue(third.state.knownShows.getValue(s1Key).isEmpty())
        assertEquals(AlertStatus.WAITING_FOR_SHOWS, third.status)
    }

    @Test fun absentShowThatStartsIsDropped() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(10, 30)))
        val s = spec()
        h.tick(s)
        h.bms.day("V1", "20261216")
        h.moveTo(at(10, 31))   // started, and absent from this one poll
        val r = h.tick(s)
        assertTrue(r.state.watchedShows.isEmpty())
        assertTrue(r.state.absentPolls.isEmpty())
        assertTrue(r.state.knownShows.getValue(s1Key).isEmpty())
    }

    @Test fun stoppedStage1KeepsItsKnownShows() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(12)))
        val s = spec()
        assertEquals(listOf("1"), h.tick(s).watchedSessions())

        h.bms.days["V1" to "20261216"] = { throw FatalBmsException("no ShowDetails") }
        h.advance(5 * MIN)
        val r = h.tick(s)
        assertEquals(listOf("S1:V1:20261216"), r.eventsOf<WatchEvent.Stopped>().map { it.part })
        assertEquals(listOf("1"), r.watchedSessions())   // it stops refreshing, the show stays seat-watched
        assertEquals(2, h.bms.layoutCallsFor("1"))
        assertEquals(AlertStatus.WATCHING_SEATS, r.status)

        h.advance(MIN)
        h.tick(s)
        assertEquals(3, h.bms.layoutCallsFor("1"))
        assertEquals(2, h.bms.dayCalls.size)   // the stopped Stage 1 sub-watch is not polled again

        h.moveTo(at(12, 1))   // the show starts: nothing left to watch, and the only Stage 1 sub-watch is stopped
        val over = h.tick(s)
        assertTrue(over.state.watchedShows.isEmpty())
        assertEquals(AlertStatus.STOPPED, over.status)
    }

    @Test fun failingStage1KeepsWatchedShows() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(15)))
        val s = spec()
        assertEquals(listOf("1"), h.tick(s).watchedSessions())
        h.bms.days["V1" to "20261216"] = { throw TransientBmsException("http 500") }
        var failing: TickResult? = null
        repeat(5) {
            h.advance(5 * MIN)
            val r = h.tick(s)
            assertEquals(listOf("1"), r.watchedSessions())
            if (r.eventsOf<WatchEvent.Failing>().isNotEmpty()) failing = r
        }
        assertEquals(WatchEvent.Failing(Harness.ALERT, s1Key, "http 500"), failing!!.events.single())
        assertEquals(AlertStatus.FAILING, h.state!!.status)
        assertEquals(6, h.bms.layoutCallsFor("1"))   // its seats were polled on every one of the 6 ticks
        assertEquals(5, h.state!!.subWatches.getValue(s1Key).consecutiveFailures)
    }

    @Test fun lastCheckedStampedPerPoll() = runTest {
        val h = Harness()
        val t0 = h.now
        h.bms.days["V1" to "20261216"] = { h.advance(20_000); listOf(show("1", at(15))) }   // a slow Stage 1 fetch
        h.bms.layouts["V1" to "1"] = { h.advance(5_000); layoutText("A" to "xxx") }         // and a slow seat fetch
        val r = h.tick(spec())
        assertEquals(t0 + 20_000, r.state.subWatches.getValue(s1Key).lastCheckedAt)
        assertEquals(t0 + 20_000, r.state.subWatches.getValue(s1Key).lastOkAt)
        assertEquals(t0 + 25_000, r.state.subWatches.getValue("S2:V1:1").lastCheckedAt)
        assertEquals(t0 + 25_000, r.state.subWatches.getValue("S2:V1:1").lastOkAt)
        assertEquals(t0 + 20_000 + MIN, r.nextDueAtMs)   // the seat batch began when Stage 1 was done (20 s in) + the interval

        h.bms.layouts["V1" to "1"] = { h.advance(5_000); throw TransientBmsException("slow and failing") }
        h.advance(MIN)
        val failed = h.tick(spec())
        assertEquals(h.now, failed.state.subWatches.getValue("S2:V1:1").lastCheckedAt)   // failures are stamped at completion too
    }

    // ---- failures -------------------------------------------------------------------------------------------------

    @Test fun fiveFailuresEmitFailingOnce() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)))
        h.bms.layouts["V1" to "100"] = { throw TransientBmsException("boom") }
        val key = "S2:V1:100"
        repeat(4) {
            val r = h.tick(s)
            assertTrue(r.events.isEmpty())
            assertEquals(AlertStatus.WATCHING_SEATS, r.status)
            h.advance(MIN)
        }
        val fifth = h.tick(s)
        assertEquals(listOf<WatchEvent>(WatchEvent.Failing(Harness.ALERT, key, "boom")), fifth.events)
        assertEquals(AlertStatus.FAILING, fifth.status)
        h.advance(MIN)
        val sixth = h.tick(s)
        assertTrue(sixth.events.isEmpty())   // one Failing per run of failures
        assertEquals(AlertStatus.FAILING, sixth.status)
        assertEquals(6, sixth.state.subWatches.getValue(key).consecutiveFailures)
        assertEquals("boom", sixth.state.subWatches.getValue(key).lastError)

        h.bms.layout("V1", "100", layoutText("A" to "xxx"))   // recovery resets the run ...
        h.advance(MIN)
        val ok = h.tick(s)
        assertEquals(AlertStatus.WATCHING_SEATS, ok.status)
        assertEquals(0, ok.state.subWatches.getValue(key).consecutiveFailures)
        assertFalse(ok.state.subWatches.getValue(key).failingNotified)
        assertEquals(h.now, ok.state.subWatches.getValue(key).lastOkAt)

        h.bms.layouts["V1" to "100"] = { throw TransientBmsException("again") }   // ... so the next run reports again
        repeat(4) { h.advance(MIN); h.tick(s) }
        h.advance(MIN)
        assertEquals(1, h.tick(s).eventsOf<WatchEvent.Failing>().size)
    }

    @Test fun stage1FiveFailuresEmitFailingOnce() = runTest {
        val h = Harness()
        h.bms.days["V1" to "20261216"] = { throw TransientBmsException("http 500") }
        val s = spec()
        repeat(4) { assertTrue(h.tick(s).events.isEmpty()); h.advance(5 * MIN) }
        val fifth = h.tick(s)
        assertEquals(listOf<WatchEvent>(WatchEvent.Failing(Harness.ALERT, s1Key, "http 500")), fifth.events)
        assertEquals(AlertStatus.FAILING, fifth.status)
        h.advance(5 * MIN)
        assertTrue(h.tick(s).events.isEmpty())
    }

    @Test fun fatalStopsOnlyThatShow() = runTest {
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(12)), show("2", at(13)))
        h.bms.layouts["V1" to "1"] = { throw FatalBmsException("decrypt failed") }
        val s = spec()
        val r = h.tick(s)
        assertEquals(listOf<WatchEvent>(WatchEvent.Stopped(Harness.ALERT, "S2:V1:1", "decrypt failed")),
            r.events.filterIsInstance<WatchEvent.Stopped>())
        assertEquals(AlertStatus.WATCHING_SEATS, r.status)
        assertTrue(r.state.subWatches.getValue("S2:V1:1").stopped)
        assertEquals("decrypt failed", r.state.subWatches.getValue("S2:V1:1").stoppedReason)
        assertFalse(r.state.subWatches.getValue("S2:V1:2").stopped)

        h.advance(MIN)
        val next = h.tick(s)
        assertTrue(next.events.isEmpty())   // Stopped once, and the stopped show is not polled again
        assertEquals(1, h.bms.layoutCallsFor("1"))
        assertEquals(2, h.bms.layoutCallsFor("2"))
    }

    @Test fun allStoppedIsStopped() = runTest {
        val h = Harness()
        h.bms.days["V1" to "20261216"] = { throw FatalBmsException("no ShowDetails") }
        h.bms.days["V2" to "20261216"] = { throw FatalBmsException("no Date") }
        val s = spec(venues = listOf("V1", "V2"))
        val r = h.tick(s)
        assertEquals(setOf("S1:V1:20261216", "S1:V2:20261216"), r.eventsOf<WatchEvent.Stopped>().map { it.part }.toSet())
        assertEquals(AlertStatus.STOPPED, r.status)

        h.advance(5 * MIN)
        val next = h.tick(s)
        assertEquals(2, h.bms.dayCalls.size)   // nothing is polled again
        assertTrue(next.events.isEmpty())
        assertEquals(AlertStatus.STOPPED, next.status)
    }

    @Test fun oneStoppedStage1KeepsTheAlertWatchingTheRest() = runTest {
        val h = Harness()
        h.bms.days["V1" to "20261216"] = { throw FatalBmsException("bad") }
        h.bms.day("V2", "20261216", show("1", at(12), venue = "V2"))
        val r = h.tick(spec(venues = listOf("V1", "V2")))
        assertEquals(1, r.eventsOf<WatchEvent.Stopped>().size)
        assertEquals(AlertStatus.WATCHING_SEATS, r.status)
        assertEquals(listOf("1"), r.watchedSessions())
    }

    @Test fun matchFoundOutranksFailing() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)))
        h.bms.layout("V1", "100", layoutText("A" to "xxx"))
        h.tick(s)
        h.bms.layout("V1", "100", layoutText("A" to "ooo"))
        h.advance(MIN)
        assertEquals(AlertStatus.MATCH_FOUND, h.tick(s).status)
        h.bms.layouts["V1" to "100"] = { throw TransientBmsException("boom") }
        repeat(4) { h.advance(MIN); h.tick(s) }
        h.advance(MIN)
        val r = h.tick(s)
        assertEquals(1, r.eventsOf<WatchEvent.Failing>().size)   // the failure is still reported ...
        assertEquals(AlertStatus.MATCH_FOUND, r.status)        // ... but the seats found earlier decide the status
    }

    @Test fun unexpectedExceptionIsTransient() = runTest {
        val h = Harness()
        h.bms.days["V1" to "20261216"] = { throw IllegalStateException("weird") }
        val s = spec()
        val r = h.tick(s)
        assertEquals(1, r.state.subWatches.getValue(s1Key).consecutiveFailures)
        assertEquals("weird", r.state.subWatches.getValue(s1Key).lastError)
        assertFalse(r.state.subWatches.getValue(s1Key).stopped)

        val h2 = Harness()
        val s2 = spec(fixedShow = show("100", at(18)))
        h2.bms.layouts["V1" to "100"] = { throw RuntimeException() }
        val r2 = h2.tick(s2)
        assertEquals(1, r2.state.subWatches.getValue("S2:V1:100").consecutiveFailures)
        assertEquals("RuntimeException", r2.state.subWatches.getValue("S2:V1:100").lastError)
    }

    @Test fun cancellationPropagates() = runTest {
        val h = Harness()
        h.bms.days["V1" to "20261216"] = { throw CancellationException("cancelled") }
        try {
            h.tick(spec())
            fail("a cancelled Stage 1 poll must not be swallowed")
        } catch (_: CancellationException) {
        }
        val h2 = Harness()
        h2.bms.layouts["V1" to "100"] = { throw CancellationException("cancelled") }
        try {
            h2.tick(spec(fixedShow = show("100", at(18))))
            fail("a cancelled Stage 2 poll must not be swallowed")
        } catch (_: CancellationException) {
        }
    }

    // ---- persistence ----------------------------------------------------------------------------------------------

    @Test fun stateSurvivesAJsonRoundTrip() = runTest {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        val h = Harness()
        h.bms.day("V1", "20261216", show("1", at(12)), show("2", at(14)))
        h.bms.layout("V1", "1", layoutText("A" to "xxx"))
        val s = spec()
        h.tick(s)
        h.bms.layout("V1", "1", layoutText("A" to "ooo"))
        h.advance(MIN)
        val first = h.tick(s)
        assertEquals(1, first.eventsOf<WatchEvent.SeatsFound>().size)

        h.state = json.decodeFromString(AlertWatchState.serializer(), json.encodeToString(AlertWatchState.serializer(), first.state))
        assertEquals(first.state, h.state)
        h.advance(5 * MIN)
        val next = h.tick(s)
        assertTrue(next.events.isEmpty())   // nothing listed or alerted twice after a restart
        assertEquals(listOf("1", "2"), next.watchedSessions())
    }

    @Test fun stateWrittenBeforeTheNewFieldsStillLoads() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        val old = json.decodeFromString(AlertWatchState.serializer(), """{"alertId":3}""")
        assertTrue(old.knownShows.isEmpty())
        assertTrue(old.alarmedShowKeys.isEmpty())
        assertEquals(null, old.stage1BatchAt)
        assertEquals(null, old.stage2BatchAt)
    }

    @Test fun stateSavedWithoutDroppedStartsStillDecodes() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        val old = json.decodeFromString(AlertWatchState.serializer(), """{"alertId":3}""")
        assertTrue(old.droppedStarts.isEmpty())
    }

    // ---- ring only on newly opened seats (design 5.4.1, rulings R21 - R23) ------------------------------------------

    private val persist = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    /** What a restart does: the state goes to the database as JSON and comes back. */
    private fun restarted(state: AlertWatchState?) =
        persist.decodeFromString(AlertWatchState.serializer(), persist.encodeToString(AlertWatchState.serializer(), state!!))

    @Test fun alreadyOpenSeatsDoNotRing() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = marked("G10", "G11"))
        h.bms.layout("V1", "100", rowG('o', 'o'))   // both marked seats are free when the alert is made
        val first = h.tick(s)
        assertTrue(first.events.isEmpty())
        assertEquals(AlertStatus.WATCHING_SEATS, first.status)
        assertTrue(first.state.watchedShows.single().matchedSeatIds.isEmpty())
        repeat(3) {
            h.advance(MIN)
            val r = h.tick(s)
            assertTrue("still open, still no alarm", r.events.isEmpty())
            assertEquals(AlertStatus.WATCHING_SEATS, r.status)
        }
        assertEquals(4, h.bms.layoutCalls.size)
    }

    @Test fun seatReleasedAfterBeingBookedRings() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = marked("G10", "G11"))
        h.bms.layout("V1", "100", rowG('x', 'o'))   // G10 is held, G11 is free
        val baseline = h.tick(s)
        assertTrue(baseline.events.isEmpty())
        assertEquals("only the seats the alert is about are remembered as booked", setOf("G10"), baseline.state.watchedShows.single().everBooked)
        h.bms.layout("V1", "100", rowG('o', 'o'))   // G10 is released
        h.advance(MIN)
        val r = h.tick(s)
        val found = r.eventsOf<WatchEvent.SeatsFound>().single()
        assertEquals(listOf("G10", "G11"), found.seats.map { it.id })
        assertTrue(found.firstForShow)
        assertEquals(AlertStatus.MATCH_FOUND, r.status)
        assertEquals(listOf("G10", "G11"), r.state.watchedShows.single().notifiedSeatIds)
    }

    @Test fun newlyListedShowRingsAtFirstSight() = runTest {
        val h = Harness()
        val s = spec(seats = marked("G10", "G11"))
        h.bms.day("V1", "20261216", show("1", at(15)))
        h.bms.layout("V1", "1", rowG('o', 'o'))
        assertTrue("show 1 was listed when the alert began: its open seats are the baseline", h.tick(s).eventsOf<WatchEvent.SeatsFound>().isEmpty())

        h.bms.day("V1", "20261216", show("1", at(15)), show("2", at(16)))   // a show that opens for booking later
        h.bms.layout("V1", "2", rowG('o', 'o'))
        h.advance(5 * MIN)
        val r = h.tick(s)
        val found = r.eventsOf<WatchEvent.SeatsFound>().single()
        assertEquals("2", found.show.sessionId)
        assertEquals(listOf("G10", "G11"), found.seats.map { it.id })
        assertTrue(found.firstForShow)

        h.advance(MIN)
        assertTrue("its seats are no longer news at the next check", h.tick(s).events.isEmpty())
    }

    @Test fun newlyListedShowWithoutAMatchStillCountsItsFreeSeatsAsOpened() = runTest {
        val h = Harness()
        val s = spec(seats = marked("G10", "G11"))
        h.bms.day("V1", "20261216", show("1", at(15)))
        h.bms.layout("V1", "1", rowG('o', 'o'))
        h.tick(s)
        h.bms.day("V1", "20261216", show("1", at(15)), show("2", at(16)))
        h.bms.layout("V1", "2", rowG('x', 'o'))   // G10 is held when show 2 first appears: no pair yet
        h.advance(5 * MIN)
        assertTrue(h.tick(s).eventsOf<WatchEvent.SeatsFound>().isEmpty())
        h.bms.layout("V1", "2", rowG('o', 'o'))   // the hold is released
        h.advance(MIN)
        assertEquals(listOf("G10", "G11"), h.tick(s).eventsOf<WatchEvent.SeatsFound>().single().seats.map { it.id })
    }

    @Test fun rebookedThenFreedRings() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = marked("G10", "G11"))
        h.bms.layout("V1", "100", rowG('o', 'o'))   // free when the alert is made
        assertTrue(h.tick(s).events.isEmpty())
        h.bms.layout("V1", "100", rowG('x', 'o'))   // somebody books G10
        h.advance(MIN)
        assertTrue(h.tick(s).events.isEmpty())
        h.bms.layout("V1", "100", rowG('o', 'o'))   // and lets it go
        h.advance(MIN)
        assertEquals(listOf("G10", "G11"), h.tick(s).eventsOf<WatchEvent.SeatsFound>().single().seats.map { it.id })

        // Every further cycle rings again, as a follow-up.
        h.bms.layout("V1", "100", rowG('x', 'o')); h.advance(MIN); assertTrue(h.tick(s).events.isEmpty())
        h.bms.layout("V1", "100", rowG('o', 'o')); h.advance(MIN)
        assertFalse(h.tick(s).eventsOf<WatchEvent.SeatsFound>().single().firstForShow)
    }

    @Test fun baselineSurvivesRestart() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = marked("G10", "G11"))
        h.bms.layout("V1", "100", rowG('o', 'o'))
        assertTrue(h.tick(s).events.isEmpty())

        // Process death after the baseline check: a fresh engine on the stored state reaches the same decision.
        val h2 = Harness(at(10, 1)).also { it.state = restarted(h.state) }
        h2.bms.layout("V1", "100", rowG('o', 'o'))
        assertTrue("still the baseline, still no ring", h2.tick(s).events.isEmpty())
        h2.bms.layout("V1", "100", rowG('x', 'o'))
        h2.advance(MIN)
        assertTrue(h2.tick(s).events.isEmpty())

        // Process death while G10 is held: what was seen booked is not forgotten.
        val h3 = Harness(at(10, 3)).also { it.state = restarted(h2.state) }
        h3.bms.layout("V1", "100", rowG('o', 'o'))
        assertEquals(listOf("G10", "G11"), h3.tick(s).eventsOf<WatchEvent.SeatsFound>().single().seats.map { it.id })
    }

    @Test fun baselineOfShowsKnownAtCreationSurvivesRestart() = runTest {
        val h = Harness()
        val s = spec(seats = marked("G10", "G11"))
        h.bms.day("V1", "20261216", show("1", at(15)))
        h.bms.layout("V1", "1", rowG('o', 'o'))
        h.tick(s)   // Stage 1 lists show 1: known at creation
        // Restart, then show 1 is seat-polled for the first time by the new process (its first check was lost to a failing fetch).
        val h2 = Harness(at(10, 1)).also { it.state = restarted(h.state) }
        h2.bms.day("V1", "20261216", show("1", at(15)))
        h2.bms.layout("V1", "1", rowG('o', 'o'))
        assertTrue(h2.tick(s).eventsOf<WatchEvent.SeatsFound>().isEmpty())
    }

    @Test fun anySeatAlertRingsOnlyForTheSeatThatOpened() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = pref(count = 1))   // no marks: any seat
        h.bms.layout("V1", "100", layoutText("A" to "xooxo"))   // A2, A3 and A5 are free; A1 and A4 are held
        assertTrue(h.tick(s).events.isEmpty())
        h.bms.layout("V1", "100", layoutText("A" to "xoooo"))   // A4 is released; the centre seat A3 was open all along
        h.advance(MIN)
        val found = h.tick(s).eventsOf<WatchEvent.SeatsFound>().single()
        assertEquals("the alarm is about the seat that opened, not the better-placed seat that was open before", listOf("A4"), found.seats.map { it.id })
    }

    @Test fun aSeatThatOpenedWithoutAPairRingsOnceItsNeighbourOpens() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = marked("G10", "G11"))
        h.bms.layout("V1", "100", rowG('x', 'x'))
        assertTrue(h.tick(s).events.isEmpty())
        h.bms.layout("V1", "100", rowG('o', 'x'))   // G10 opens, but a pair needs G11 too
        h.advance(MIN)
        assertTrue(h.tick(s).events.isEmpty())
        h.bms.layout("V1", "100", rowG('o', 'o'))   // G11 opens: that completes the pair, and G11 is the seat that just opened
        h.advance(MIN)
        assertEquals(listOf("G10", "G11"), h.tick(s).eventsOf<WatchEvent.SeatsFound>().single().seats.map { it.id })
    }

    @Test fun togetherPairWithAlwaysFreeNeighbourRings() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = marked("G8", "G9", "G10", "G11"))
        h.bms.layout("V1", "100", layoutText("G" to "xxxxxxxoooxx"))   // G8, G9, G10 free; G11 held
        assertTrue(h.tick(s).events.isEmpty())
        h.bms.layout("V1", "100", layoutText("G" to "xxxxxxxoooox"))   // G11 released
        h.advance(MIN)
        val found = h.tick(s).eventsOf<WatchEvent.SeatsFound>().single()
        assertEquals("G8-G9 is the better pair, but only G10-G11 contains the seat that opened", listOf("G10", "G11"), found.seats.map { it.id })
    }

    @Test fun firstPassFailureBaselineIsNextSuccess() = runTest {
        val h = Harness()
        val s = spec(seats = marked("G10", "G11"))
        h.bms.days["V1" to "20261216"] = { throw TransientBmsException("BookMyShow is down") }
        val failed = h.tick(s)
        assertTrue(failed.state.knownShowKeys.isEmpty())

        h.bms.day("V1", "20261216", show("1", at(15)))
        h.bms.layout("V1", "1", rowG('o', 'o'))
        h.advance(5 * MIN)
        val first = h.tick(s)
        assertEquals(setOf("V1:1"), first.state.knownShowKeys)
        assertTrue("the first successful pass is the baseline", first.eventsOf<WatchEvent.SeatsFound>().isEmpty())

        h.bms.day("V1", "20261216", show("1", at(15)), show("2", at(16)))
        h.bms.layout("V1", "2", rowG('o', 'o'))
        h.advance(5 * MIN)
        assertEquals("2", h.tick(s).eventsOf<WatchEvent.SeatsFound>().single().show.sessionId)
    }

    @Test fun eachStage1SubWatchTakesItsOwnBaseline() = runTest {
        val h = Harness()
        val s = spec(venues = listOf("V1", "V2"), seats = marked("G10", "G11"))
        h.bms.day("V1", "20261216", show("1", at(15)))
        h.bms.days["V2" to "20261216"] = { throw TransientBmsException("V2 failed") }   // one theatre fails in the creation pass
        h.bms.layout("V1", "1", rowG('o', 'o'))
        assertTrue(h.tick(s).events.none { it is WatchEvent.SeatsFound })

        h.bms.day("V2", "20261216", show("1", at(16), venue = "V2"))   // V2 answers later with a show that was listed all along
        h.bms.layout("V2", "1", rowG('o', 'o'))
        h.advance(5 * MIN)
        assertTrue("V2's first successful poll is its baseline", h.tick(s).eventsOf<WatchEvent.SeatsFound>().isEmpty())

        h.bms.day("V2", "20261216", show("1", at(16), venue = "V2"), show("2", at(17), venue = "V2"))
        h.bms.layout("V2", "2", rowG('o', 'o'))
        h.advance(5 * MIN)
        val found = h.tick(s).eventsOf<WatchEvent.SeatsFound>().single()
        assertEquals("V2:2", "${found.show.venueCode}:${found.show.sessionId}")
    }

    /** The state as the version before this rule saved it: none of the new fields in the JSON. */
    private fun savedByThePreviousVersion(state: AlertWatchState): AlertWatchState {
        val obj = persist.encodeToJsonElement(AlertWatchState.serializer(), state).jsonObject
        fun JsonObject.without(vararg keys: String) = JsonObject(filterKeys { it !in keys })
        fun JsonElement.eachObject(f: (JsonObject) -> JsonObject) = JsonObject(jsonObject.mapValues { f(it.value.jsonObject) })
        val old = obj.without("knownShowKeys", "ringsOnNewlyOpened", "everBookedByShow").let { o ->
            JsonObject(o + mapOf(
                "subWatches" to o.getValue("subWatches").eachObject { it.without("baselined") },
                "watchedShows" to JsonArray((o.getValue("watchedShows") as JsonArray).map { it.jsonObject.without("everBooked") }),
            ))
        }
        return persist.decodeFromJsonElement(AlertWatchState.serializer(), old)
    }

    @Test fun upgradedAlertDoesNotRingForAlreadyOpenSeats() = runTest {
        val h = Harness()
        val s = spec(seats = marked("G10", "G11"))
        h.bms.day("V1", "20261216", show("1", at(15)))
        h.bms.layout("V1", "1", rowG('o', 'o'))
        h.tick(s)
        h.state = savedByThePreviousVersion(h.state!!).also {
            assertFalse(it.ringsOnNewlyOpened); assertTrue(it.knownShowKeys.isEmpty()); assertEquals(null, it.watchedShows.single().everBooked)
        }

        h.advance(MIN)   // the first check after the upgrade is the baseline: the seats are open, the old version rang for them long ago
        val after = h.tick(s)
        assertTrue(after.events.isEmpty())
        assertEquals(AlertStatus.WATCHING_SEATS, after.status)
        h.advance(MIN)
        assertTrue(h.tick(s).events.isEmpty())

        h.bms.layout("V1", "1", rowG('x', 'o')); h.advance(MIN); h.tick(s)
        h.bms.layout("V1", "1", rowG('o', 'o')); h.advance(MIN)
        assertEquals(listOf("G10", "G11"), h.tick(s).eventsOf<WatchEvent.SeatsFound>().single().seats.map { it.id })
    }

    @Test fun upgradedAlertStillRingsForShowsListedAfterTheUpgrade() = runTest {
        val h = Harness()
        val s = spec(seats = marked("G10", "G11"))
        h.bms.day("V1", "20261216", show("1", at(15)))
        h.bms.layout("V1", "1", rowG('o', 'o'))
        h.tick(s)
        h.state = savedByThePreviousVersion(h.state!!)

        h.bms.day("V1", "20261216", show("1", at(15)), show("2", at(16)))   // the first pass after the upgrade finds a new show
        h.bms.layout("V1", "2", rowG('o', 'o'))
        h.advance(5 * MIN)
        val r = h.tick(s)
        assertEquals(listOf("2"), r.eventsOf<WatchEvent.SeatsFound>().map { it.show.sessionId })
        assertTrue(r.state.ringsOnNewlyOpened)
    }

    /**
     * Random layouts check after check, against a plain statement of the rule: from the second check on, an alarm is due exactly when
     * some valid match (N free seats of the alert, adjacent when Together) holds a seat that was booked at the previous check and is free now.
     * The state goes through the database (JSON) at random points, which must change nothing.
     */
    @Test fun ringsExactlyWhenAMatchHoldsAJustOpenedSeat() = runTest {
        val rnd = java.util.Random(20261217)
        var rings = 0; var silent = 0
        repeat(150) { run ->
            val n = 1 + rnd.nextInt(2)
            val together = n == 2 && rnd.nextBoolean()
            val picked = if (rnd.nextInt(3) == 0) null else (1..6).filter { rnd.nextBoolean() }.map { "A$it" }.toSet().takeIf { it.size >= n }
            val s = spec(fixedShow = show("100", at(18)), seats = SeatPreference(n, together, null, false, null, picked, true))
            val about = picked ?: (1..6).map { "A$it" }.toSet()
            val h = Harness()
            var previousFree: Set<String>? = null
            repeat(12) { check ->
                val free = (1..6).filter { rnd.nextInt(5) < 2 }.map { "A$it" }.toSet()
                h.bms.layout("V1", "100", layoutText("A" to (1..6).joinToString("") { if ("A$it" in free) "o" else "x" }))
                if (rnd.nextInt(3) == 0 && h.state != null) h.state = restarted(h.state)
                val found = h.tick(s).eventsOf<WatchEvent.SeatsFound>().singleOrNull()
                val now = free.filter { it in about }.toSet()
                val justOpened = previousFree?.let { prev -> now.filter { it !in prev }.toSet() }.orEmpty()
                val groups: List<Set<String>> = when {
                    now.size < n -> emptyList()
                    together && n == 2 -> (1..5).map { setOf("A$it", "A${it + 1}") }.filter { now.containsAll(it) }
                    else -> listOf(now)
                }
                val due = groups.any { g -> g.any { it in justOpened } }
                assertEquals("run $run check $check: free=$free about=$about n=$n together=$together", due, found != null)
                if (due) rings++ else silent++
                if (found != null) {
                    val ids = found.seats.map { it.id }
                    assertEquals(n, ids.size); assertTrue(now.containsAll(ids)); assertTrue(ids.any { it in justOpened })
                    if (together) assertEquals(ids.map { it.drop(1).toInt() }.let { it.max() - it.min() }, n - 1)
                }
                previousFree = now
                h.advance(MIN)
            }
        }
        assertTrue("the random runs cover both outcomes: $rings alarms, $silent quiet checks", rings > 100 && silent > 100)
    }

    @Test fun pauseResumeDoesNotAlarmAgain() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = marked("G10", "G11"))
        h.bms.layout("V1", "100", rowG('x', 'o'))
        h.tick(s)
        h.bms.layout("V1", "100", rowG('o', 'o'))
        h.advance(MIN)
        assertTrue(h.tick(s).eventsOf<WatchEvent.SeatsFound>().single().firstForShow)   // the alarm rings once, G10 was released

        // Pausing leaves the state alone (AlertRepository.setPaused keeps the dedupe): the same seats, still free after the resume, are not news.
        h.state = restarted(h.state)
        assertEquals(setOf("G10", "G11"), h.state!!.dedupe.getValue("V1:100"))
        h.advance(10 * MIN)
        assertTrue("unchanged seats: no follow-up", h.tick(s).eventsOf<WatchEvent.SeatsFound>().isEmpty())

        h.bms.layout("V1", "100", rowG('x', 'o')); h.advance(MIN); h.tick(s)   // taken and released after the resume: a follow-up, never the alarm again
        h.bms.layout("V1", "100", rowG('o', 'o')); h.advance(MIN)
        val again = h.tick(s).eventsOf<WatchEvent.SeatsFound>().single()
        assertFalse(again.firstForShow)
        assertEquals(listOf("G10", "G11"), again.seats.map { it.id })
    }

    @Test fun lateEntering6thShowBaselinesAtEntry() = runTest {
        val h = Harness()
        val s = spec(seats = marked("G10", "G11"))
        h.bms.day("V1", "20261216", *(1..6).map { show("$it", at(10 + it)) }.toTypedArray())   // 11:00 .. 16:00, listed at creation
        (1..6).forEach { h.bms.layout("V1", "$it", rowG('o', 'o')) }
        val first = h.tick(s)
        assertEquals(listOf("1", "2", "3", "4", "5"), first.watchedSessions())   // the 6th is known but not watched yet
        assertTrue(first.eventsOf<WatchEvent.SeatsFound>().isEmpty())

        h.moveTo(at(11, 5))   // show 1 started: show 6 takes its slot, its seats were open all along
        val entered = h.tick(s)
        assertEquals(listOf("2", "3", "4", "5", "6"), entered.watchedSessions())
        assertEquals(1, h.bms.layoutCallsFor("6"))
        assertTrue("its first seat check is the baseline", entered.eventsOf<WatchEvent.SeatsFound>().isEmpty())

        h.bms.layout("V1", "6", rowG('x', 'o'))
        h.advance(MIN); h.tick(s)
        h.bms.layout("V1", "6", rowG('o', 'o'))
        h.advance(MIN)
        assertEquals(listOf("6"), h.tick(s).eventsOf<WatchEvent.SeatsFound>().map { it.show.sessionId })
    }

    @Test fun lateEnteringShowListedAfterCreationRingsAtEntry() = runTest {
        val h = Harness()
        val s = spec(seats = marked("G10", "G11"))
        h.bms.day("V1", "20261216", *(1..5).map { show("$it", at(10 + it)) }.toTypedArray())
        (1..6).forEach { h.bms.layout("V1", "$it", rowG('o', 'o')) }
        h.tick(s)

        h.bms.day("V1", "20261216", *(1..6).map { show("$it", at(10 + it)) }.toTypedArray())   // the 6th is listed later, beyond the earliest 5
        h.advance(5 * MIN)
        assertEquals(0, h.bms.layoutCallsFor("6"))
        assertTrue(h.tick(s).eventsOf<WatchEvent.SeatsFound>().isEmpty())

        h.moveTo(at(11, 10))   // show 1 started: show 6 is seat-watched for the first time, and it is new
        val entered = h.tick(s)
        assertEquals(listOf("6"), entered.eventsOf<WatchEvent.SeatsFound>().map { it.show.sessionId })
    }

    // ---- final review C1: a show outside the watched set keeps its seat history -----------------------------------

    /** Shows 1-5 (11:00 .. 15:00) are watched at 10:00; at 10:05 a 10:30 show (6) is listed and pushes show 5 out of the earliest five. */
    private suspend fun Harness.pushShowFiveOut(s: AlertSpec) {
        val five = (1..5).map { show("$it", at(10 + it)) }
        bms.day("V1", "20261216", *five.toTypedArray())
        (1..4).forEach { bms.layout("V1", "$it", rowG('o', 'o')) }
        bms.layout("V1", "6", layoutText("G" to "xxxxxxxxxxxx"))   // the 10:30 show has nothing free: it is not what these tests are about
        val first = tick(s)
        assertEquals(listOf("1", "2", "3", "4", "5"), first.watchedSessions())
        assertTrue(first.eventsOf<WatchEvent.SeatsFound>().isEmpty())
        bms.day("V1", "20261216", show("6", at(10, 30)), *five.toTypedArray())
        advance(5 * MIN)
        assertEquals(listOf("6", "1", "2", "3", "4"), tick(s).watchedSessions())   // show 5 is out of the watched set
    }

    @Test fun heldSeatReleasedWhileShowWasOutsideTheWatchedSetRings() = runTest {
        val h = Harness()
        val s = spec(seats = marked("G10", "G11"))
        h.bms.layout("V1", "5", rowG('x', 'o'))   // G10 is held when the alert is made
        h.pushShowFiveOut(s)

        h.bms.layout("V1", "5", rowG('o', 'o'))   // G10 is released while show 5 is not being watched
        h.moveTo(at(10, 35))                      // the 10:30 show has started: show 5 is watched again
        val back = h.tick(s)
        assertEquals(listOf("1", "2", "3", "4", "5"), back.watchedSessions())
        val found = back.eventsOf<WatchEvent.SeatsFound>().single()
        assertEquals("5", found.show.sessionId)
        assertEquals(listOf("G10", "G11"), found.seats.map { it.id })
        assertTrue(found.firstForShow)
    }

    @Test fun showPushedOutAndBackStaysQuietForSeatsThatStayedOpen() = runTest {
        val h = Harness()
        val s = spec(seats = marked("G10", "G11"))
        h.bms.layout("V1", "5", rowG('x', 'o'))
        val five = (1..5).map { show("$it", at(10 + it)) }
        h.bms.day("V1", "20261216", *five.toTypedArray())
        (1..4).forEach { h.bms.layout("V1", "$it", rowG('o', 'o')) }
        h.bms.layout("V1", "6", layoutText("G" to "xxxxxxxxxxxx"))
        h.tick(s)
        h.bms.layout("V1", "5", rowG('o', 'o'))   // G10 is released while show 5 is watched: it rings once
        h.advance(MIN)
        assertTrue(h.tick(s).eventsOf<WatchEvent.SeatsFound>().single { it.show.sessionId == "5" }.firstForShow)

        h.bms.day("V1", "20261216", show("6", at(10, 30)), *five.toTypedArray())   // show 5 is pushed out, its seats still open
        h.advance(5 * MIN)
        assertEquals(listOf("6", "1", "2", "3", "4"), h.tick(s).watchedSessions())
        h.moveTo(at(10, 35))
        val back = h.tick(s)
        assertEquals(listOf("1", "2", "3", "4", "5"), back.watchedSessions())
        assertTrue("seats that stayed open throughout are not news when the show returns", back.eventsOf<WatchEvent.SeatsFound>().isEmpty())

        h.bms.layout("V1", "5", rowG('x', 'o')); h.advance(MIN); h.tick(s)   // taken and released again: that rings
        h.bms.layout("V1", "5", rowG('o', 'o')); h.advance(MIN)
        val again = h.tick(s).eventsOf<WatchEvent.SeatsFound>().single()
        assertEquals("5", again.show.sessionId)
        assertFalse(again.firstForShow)
    }

    @Test fun seatHistoryOfAShowThatStartedOrWhoseDatePassedIsForgotten() = runTest {
        val h = Harness()
        val s = spec(dates = listOf("20261216", "20261217"), seats = marked("G10", "G11"))
        h.bms.day("V1", "20261216", show("1", at(15)))
        h.bms.day("V1", "20261217", show("2", at(15, day = 17)))
        h.bms.layout("V1", "1", rowG('x', 'o'))
        h.bms.layout("V1", "2", rowG('x', 'o'))
        val first = h.tick(s)
        assertEquals(setOf("V1:1", "V1:2"), first.state.everBookedByShow.keys)
        assertEquals(setOf("G10"), first.state.everBookedByShow.getValue("V1:2"))

        h.moveTo(at(15, 5))   // show 1 has started
        assertEquals(setOf("V1:2"), h.tick(s).state.everBookedByShow.keys)

        h.bms.day("V1", "20261217", show("2", at(15, day = 17)), show("3", at(16, day = 17)))
        h.bms.layout("V1", "3", rowG('x', 'o'))
        h.moveTo(at(9, day = 17))   // the 16th is over
        assertEquals(setOf("V1:2", "V1:3"), h.tick(s).state.everBookedByShow.keys)

        h.moveTo(at(15, 5, day = 17))   // show 2 has started, show 3 has not
        assertEquals(setOf("V1:3"), h.tick(s).state.everBookedByShow.keys)
    }

    // ---- final review minor 5: the baseline keys do not grow for ever either ----

    @Test fun baselineKeysOfAShowThatStartedAreForgotten() = runTest {
        val h = Harness()
        val s = spec(dates = listOf("20261216", "20261217"), seats = marked("G10", "G11"))
        h.bms.day("V1", "20261216", show("1", at(15)))
        h.bms.day("V1", "20261217", show("2", at(15, day = 17)))
        h.bms.layout("V1", "1", rowG('x', 'o'))
        h.bms.layout("V1", "2", rowG('x', 'o'))
        assertEquals(setOf("V1:1", "V1:2"), h.tick(s).state.knownShowKeys)

        h.moveTo(at(15, 5))   // show 1 has started
        assertEquals(setOf("V1:2"), h.tick(s).state.knownShowKeys)
    }

    @Test fun baselineKeysOfADatePassedWithoutATickSeeingTheShowStartAreForgotten() = runTest {
        val h = Harness()
        val s = spec(dates = listOf("20261216", "20261217"), seats = marked("G10", "G11"))
        h.bms.day("V1", "20261216", show("1", at(15)))
        h.bms.day("V1", "20261217", show("2", at(15, day = 17)))
        h.bms.layout("V1", "1", rowG('x', 'o'))
        h.bms.layout("V1", "2", rowG('x', 'o'))
        h.tick(s)
        h.moveTo(at(9, day = 17))   // overnight: the next tick finds the 16th already over, never having seen show 1 start
        assertEquals(setOf("V1:2"), h.tick(s).state.knownShowKeys)
    }

    @Test fun forgettingAStartedShowsKeyChangesNothingElse() = runTest {
        // a started show is never watched, listed or rung for again, so its key has no use
        val h = Harness()
        val s = spec(seats = marked("G10", "G11"))
        h.bms.day("V1", "20261216", show("1", at(11)), show("2", at(15)))
        h.bms.layout("V1", "1", rowG('o', 'o')); h.bms.layout("V1", "2", rowG('o', 'o'))
        h.tick(s)
        h.moveTo(at(11, 5))
        val r = h.tick(s)
        assertEquals(setOf("V1:2"), r.state.knownShowKeys)
        assertEquals(listOf("2"), r.watchedSessions())
        assertTrue(r.eventsOf<WatchEvent.SeatsFound>().isEmpty() && r.eventsOf<WatchEvent.ShowsListed>().isEmpty())
    }

    // ---- final review 2 C1: a show that is sold out is a successful check in which every seat is booked (ruling R32) ----

    /** BookMyShow answers the layout of a fully sold-out show with an error (intExceptionEx 159); the real API turns it into this exception. */
    private fun soldOut(h: Harness, session: String, venue: String = "V1") { h.bms.layouts[venue to session] = { throw SoldOutBmsException("sold out") } }

    @Test fun soldOutAtCreationRingsOnRelease() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = marked("G10", "G11"))
        soldOut(h, "100")
        repeat(6) { h.tick(s); h.advance(MIN) }   // sold out for six polls: nothing to ring for, nothing wrong either

        h.bms.layout("V1", "100", rowG('o', 'o'))   // a seat is released
        val released = h.tick(s)
        val found = released.eventsOf<WatchEvent.SeatsFound>().single()
        assertTrue(found.firstForShow)   // the first alarm of the alert
        assertEquals(listOf("G10", "G11"), found.seats.map { it.id })
        assertEquals(AlertStatus.MATCH_FOUND, released.status)

        h.advance(MIN)
        assertTrue(h.tick(s).events.isEmpty())   // the seats stay free: no second ring
        assertFalse(h.state!!.watchedShows.single().soldOut)
    }

    @Test fun anyShowAlertSoldOutAtFirstCheckRings() = runTest {
        val h = Harness()
        val s = spec()   // any matching show, any seat
        h.bms.day("V1", "20261216", show("1", at(15)))
        soldOut(h, "1")
        val first = h.tick(s)   // the show is known at creation and its first seat check is "sold out"
        assertTrue(first.events.none { it is WatchEvent.SeatsFound })
        h.advance(MIN)
        assertTrue(h.tick(s).events.isEmpty())

        h.bms.layout("V1", "1", layoutText("A" to "xox"))
        h.advance(MIN)
        val released = h.tick(s)
        val found = released.eventsOf<WatchEvent.SeatsFound>().single()
        assertTrue(found.firstForShow)
        assertEquals(listOf("A2"), found.seats.map { it.id })
    }

    @Test fun seatFreedBookedDuringSoldOutFreedAgainRings() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = marked("G10", "G11", count = 1, together = false))
        h.bms.layout("V1", "100", rowG('o', 'x'))   // G10 is free when the alert is made: the baseline, no ring
        assertTrue(h.tick(s).events.isEmpty())
        soldOut(h, "100")   // every seat gets booked
        h.advance(MIN)
        assertTrue(h.tick(s).events.isEmpty())
        h.bms.layout("V1", "100", rowG('o', 'x'))   // G10 is released again
        h.advance(MIN)
        val found = h.tick(s).eventsOf<WatchEvent.SeatsFound>().single()
        assertEquals(listOf("G10"), found.seats.map { it.id })
    }

    @Test fun soldOutKeepsWatchingStatusAndNoFailingEvent() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = marked("G10", "G11"))
        soldOut(h, "100")
        repeat(8) {
            val r = h.tick(s)
            assertEquals(AlertStatus.WATCHING_SEATS, r.status)
            assertTrue(r.events.none { it is WatchEvent.Failing })
            val sub = r.state.subWatches.getValue("S2:V1:100")
            assertEquals(0, sub.consecutiveFailures)
            assertEquals(null, sub.lastError)
            assertNotNull(sub.lastOkAt)   // a sold-out answer is a good check
            h.advance(MIN)
        }
        assertTrue(h.state!!.watchedShows.single().soldOut)
    }

    @Test fun soldOutShowOfAnAnyShowAlertKeepsWatchingStatus() = runTest {
        val h = Harness()
        val s = spec()
        h.bms.day("V1", "20261216", show("1", at(14)), show("2", at(16)))
        soldOut(h, "1")
        repeat(6) {
            val r = h.tick(s)
            assertEquals(AlertStatus.WATCHING_SEATS, r.status)
            assertTrue(r.events.none { it is WatchEvent.Failing })
            h.advance(MIN)
        }
    }

    @Test fun soldOutFlagDecodesFromOldJson() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        val full = json.encodeToJsonElement(WatchedShowState.serializer(), WatchedShowState(show("1", at(15)), soldOut = true)).jsonObject
        assertEquals(true, json.decodeFromJsonElement(WatchedShowState.serializer(), full).soldOut)
        val old = JsonObject(full - "soldOut")
        assertFalse(json.decodeFromJsonElement(WatchedShowState.serializer(), old).soldOut)
    }

    @Test fun soldOutSurvivesARestart() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = marked("G10", "G11"))
        soldOut(h, "100")
        h.tick(s)
        h.state = restarted(h.state)
        h.bms.layout("V1", "100", rowG('o', 'o'))
        h.advance(MIN)
        assertEquals(1, h.tick(s).eventsOf<WatchEvent.SeatsFound>().size)
    }

    @Test fun seatsReportedBeforeSoldOutRingAgainWhenReleased() = runTest {
        val h = Harness()
        val s = spec(fixedShow = show("100", at(18)), seats = marked("G10", "G11"))
        h.bms.layout("V1", "100", rowG('x', 'x'))
        h.tick(s)
        h.bms.layout("V1", "100", rowG('o', 'o'))
        h.advance(MIN)
        assertTrue(h.tick(s).eventsOf<WatchEvent.SeatsFound>().single().firstForShow)   // rang once

        soldOut(h, "100")   // sold out: what was reported is gone
        h.advance(MIN)
        val gone = h.tick(s)
        assertTrue(gone.state.dedupe.isEmpty())
        assertTrue(gone.state.watchedShows.single().matchedSeatIds.isEmpty())
        assertEquals(AlertStatus.WATCHING_SEATS, gone.status)

        h.bms.layout("V1", "100", rowG('o', 'o'))   // released again
        h.advance(MIN)
        val again = h.tick(s).eventsOf<WatchEvent.SeatsFound>().single()
        assertFalse(again.firstForShow)   // a follow-up: the show already rang once
    }

    @Test fun soldOutShowKeepsItsFlagWhileOutsideTheWatchedSet() = runTest {
        val h = Harness()
        val s = spec()
        val five = (1..5).map { show("$it", at(13 + it)) }   // 14:00 .. 18:00
        h.bms.day("V1", "20261216", *five.toTypedArray())
        soldOut(h, "5")
        assertEquals(listOf("1", "2", "3", "4", "5"), h.tick(s).watchedSessions())

        h.bms.day("V1", "20261216", show("0", at(12)), *five.toTypedArray())   // an earlier show pushes show 5 out of the watched set
        h.advance(5 * MIN)
        assertEquals(listOf("0", "1", "2", "3", "4"), h.tick(s).watchedSessions())
        h.bms.layout("V1", "5", layoutText("A" to "ooo"))   // its seats are released while it is not watched

        h.moveTo(at(12, 1))   // show 0 has started: show 5 is watched again
        val back = h.tick(s)
        assertEquals(listOf("1", "2", "3", "4", "5"), back.watchedSessions())
        assertEquals("5", back.eventsOf<WatchEvent.SeatsFound>().single().show.sessionId)
    }
}
