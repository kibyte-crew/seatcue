package app.seatcue.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.Show
import app.seatcue.core.model.TimeWindow
import app.seatcue.core.watch.AlertWatchState
import app.seatcue.core.watch.SubWatchState
import app.seatcue.core.watch.WatchedShowState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.LocalTime

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class AlertRepositoryTest {
    private lateinit var db: Db
    private lateinit var repo: AlertRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), Db::class.java)
            .allowMainThreadQueries().build()
        repo = AlertRepository(db)
    }
    @After fun tearDown() = db.close()

    private val show = Show("ALUC", "Venue", "20261216", "77", "ET1", "Avengers", "2D", "Telugu", "DOLBY", "S1",
        LocalDateTime.of(2026, 12, 16, 20, 30))
    private fun spec(fixed: Show? = null) =
        AlertSpec("hyderabad", "HYD", "avengers", "Avengers", null, "dolby", setOf("Telugu"), listOf("ALUC"), listOf("20261216"),
            listOf(TimeWindow(null, LocalTime.of(12, 0))), fixed, SeatPreference(2, true, null, false, null, setOf("A1"), true), "ET1")

    @Test fun createThenObserve() = runBlocking {
        val id = repo.create(spec())
        val views = repo.observeAlerts().first()
        assertEquals(1, views.size)
        assertEquals(id, views[0].id)
        assertEquals(spec(), views[0].spec)
        assertEquals(false, views[0].paused)
        assertNull(views[0].endedAt)
        assertNull(views[0].state)
    }

    @Test fun pausedAlertNotActive() = runBlocking {
        val id = repo.create(spec())
        assertEquals(listOf(id), repo.activeAlerts().map { it.id })
        repo.setPaused(id, true)
        assertTrue(repo.activeAlerts().isEmpty())
        repo.setPaused(id, false)
        assertEquals(1, repo.activeAlerts().size)
    }

    @Test fun endedAlertNotActive() = runBlocking {
        val id = repo.create(spec())
        repo.markEnded(id, 5_000)
        assertTrue(repo.activeAlerts().isEmpty())
        assertEquals(5_000L, repo.observeAlerts().first()[0].endedAt)
    }

    @Test fun watchStateRoundTrips() = runBlocking {
        val id = repo.create(spec())
        val st = AlertWatchState(id, nextDueAtMs = 42, status = AlertStatus.WATCHING_SEATS)
        repo.saveWatchState(st)
        assertEquals(st, repo.loadWatchState(id))
        assertEquals(st, repo.observeAlerts().first()[0].state)
    }

    @Test fun stateJsonRoundTripsAllFields() = runBlocking {
        val id = repo.create(spec())
        val st = AlertWatchState(
            alertId = id,
            subWatches = mapOf("S1:ALUC:20261216" to SubWatchState("S1:ALUC:20261216", 3, 10L, "boom", true, "gone", 11L, true)),
            watchedShows = listOf(WatchedShowState(show, listOf("A1", "A2"), 99L, true)),
            listedSessionIds = setOf("77", "78"),
            dedupe = mapOf("ALUC:77" to setOf("A1", "A2")),
            nextDueAtMs = 1234, status = AlertStatus.MATCH_FOUND, lastCheckedAt = 55L)
        repo.saveWatchState(st)
        assertEquals(st, repo.loadWatchState(id))
    }

    @Test fun seatBaselineRoundTripsThroughTheDatabase() = runBlocking {
        val id = repo.create(spec())
        val key = "S1:ALUC:20261216"
        val st = AlertWatchState(
            alertId = id, subWatches = mapOf(key to SubWatchState(key, baselined = true)),
            watchedShows = listOf(WatchedShowState(show, everBooked = setOf("G10", "G2"))),
            knownShowKeys = setOf("ALUC:77", "ALUC:78"), ringsOnNewlyOpened = true,
            everBookedByShow = mapOf("ALUC:77" to setOf("G10", "G2"), "ALUC:78" to setOf("H1")),
        )
        repo.saveWatchState(st)
        val back = repo.loadWatchState(id)!!
        assertEquals(st, back)
        assertEquals(setOf("G10", "G2"), back.watchedShows.single().everBooked)
        assertEquals(setOf("ALUC:77", "ALUC:78"), back.knownShowKeys)
        assertEquals(mapOf("ALUC:77" to setOf("G10", "G2"), "ALUC:78" to setOf("H1")), back.everBookedByShow)
        assertTrue(back.subWatches.getValue(key).baselined)
    }

    @Test fun stateSavedBeforeTheSeatBaselineHasNone() = runBlocking {
        // No schema change: the watch state is one JSON column, so an old row decodes with the new fields at their defaults.
        val stateJson = """{"alertId":1,"subWatches":{"S1:ALUC:20261216":{"key":"S1:ALUC:20261216","lastOkAt":5}},
            "watchedShows":[{"show":{"venueCode":"ALUC","venueName":"Venue","date":"20261216","sessionId":"77","eventCode":"ET1","title":"A",
            "edition":"2D","language":"Telugu","attributes":"","screen":"S1","startsAt":"2026-12-16T20:30:00"},"alarmed":true}],
            "listedSessionIds":["ALUC:77"],"dedupe":{"ALUC:77":["G10"]},"nextDueAtMs":5,"status":"WATCHING_SEATS"}"""
        val id = repo.create(spec())
        db.alertDao().upsertState(WatchStateEntity(id, stateJson.replace("\"alertId\":1", "\"alertId\":$id"), 1))
        val s = repo.loadWatchState(id)!!
        assertEquals(false, s.ringsOnNewlyOpened)
        assertTrue(s.knownShowKeys.isEmpty())
        assertTrue(s.everBookedByShow.isEmpty())
        assertNull(s.watchedShows.single().everBooked)
        assertEquals(false, s.subWatches.getValue("S1:ALUC:20261216").baselined)
        assertEquals(setOf("G10"), s.dedupe.getValue("ALUC:77"))
    }

    @Test fun deleteCascadesState() = runBlocking {
        val id = repo.create(spec())
        repo.saveWatchState(AlertWatchState(id))
        repo.delete(id)
        assertNull(repo.loadWatchState(id))
        assertEquals(0, db.alertDao().stateCount())
        assertTrue(repo.observeAlerts().first().isEmpty())
    }

    @Test fun pauseAndResumeKeepTheWatchStateIncludingDedupe() = runBlocking {
        // Nothing can change an alert's seat preferences between pause and resume, so the seats it already reported must stay reported.
        val id = repo.create(spec())
        val st = AlertWatchState(id, dedupe = mapOf("k" to setOf("A1")), nextDueAtMs = 7, everBookedByShow = mapOf("k" to setOf("A1")))
        repo.saveWatchState(st)
        repo.setPaused(id, true)
        assertEquals(st, repo.loadWatchState(id))
        repo.setPaused(id, false)
        assertEquals(st, repo.loadWatchState(id))
    }

    @Test fun createCanStartPausedWithItsState() = runBlocking {
        val id = repo.create(spec(), paused = true) { AlertWatchState(it, nextDueAtMs = 9, status = AlertStatus.MATCH_FOUND) }
        assertTrue("never active, not even for a moment", repo.activeAlerts().isEmpty())
        val v = repo.observeAlerts().first().single()
        assertEquals(id, v.id); assertTrue(v.paused)
        assertEquals(AlertWatchState(id, nextDueAtMs = 9, status = AlertStatus.MATCH_FOUND), v.state)
    }

    @Test fun pauseWithoutStateIsFine() = runBlocking {
        val id = repo.create(spec())
        repo.setPaused(id, true)
        assertNull(repo.loadWatchState(id))
    }

    @Test fun corruptRowsAreSkippedNotFatal() = runBlocking {
        val good = repo.create(spec())
        val dao = db.alertDao()
        dao.insert(AlertEntity(specJson = "garbage{", paused = false, createdAt = 1, endedAt = null))
        val badState = repo.create(spec())
        dao.upsertState(WatchStateEntity(badState, "not json", 1))
        assertEquals(listOf(good, badState), repo.observeAlerts().first().map { it.id })
        assertNull(repo.observeAlerts().first().single { it.id == badState }.state)
        assertEquals(listOf(good, badState), repo.activeAlerts().map { it.id })
        assertNull(repo.loadWatchState(badState))
    }

    @Test fun observedAlertsAreDecodedOffTheCollectingThread() = runBlocking {
        // Home collects on the main thread, and every watch state is a lot of JSON: it is decoded on a background thread.
        var decodedOn: String? = null
        val observing = AlertRepository(db, log = { decodedOn = Thread.currentThread().name })
        val id = observing.create(spec())
        db.alertDao().upsertState(WatchStateEntity(id, "not json", 1))   // unreadable: decoding it logs, from the thread that decodes
        observing.observeAlerts().first()
        assertNotNull(decodedOn)
        assertNotEquals(Thread.currentThread().name, decodedOn)
        assertTrue(decodedOn!!, decodedOn!!.startsWith("DefaultDispatcher-worker"))
    }

    @Test fun decodesV1ShapedJson() = runBlocking {
        val specJson = """{"city":"hyderabad","regionCode":"HYD","movieQuery":"avengers","movieTitle":"Avengers","eventGroup":null,
            "format":null,"languages":["Telugu"],"venueCodes":["ALUC"],"dates":["20261216"],"windows":[{"from":null,"to":"12:00"}],
            "fixedShow":null,"seats":{"count":2,"together":true,"rows":null,"centre":false,"category":null,"pickedSeatIds":null,
            "watchSeats":true,"includeAccessible":false},"eventCode":null,"futureField":1}"""
        val stateJson = """{"alertId":1,"subWatches":{},"watchedShows":[],"listedSessionIds":["7"],"dedupe":{"k":["A1"]},
            "nextDueAtMs":5,"status":"SOME_FUTURE_STATUS","lastCheckedAt":null,"futureField":"x"}"""
        val id = db.alertDao().insert(AlertEntity(specJson = specJson, paused = false, createdAt = 1, endedAt = null))
        db.alertDao().upsertState(WatchStateEntity(id, stateJson.replace("\"alertId\":1", "\"alertId\":$id"), 1))
        val v = repo.observeAlerts().first().single()
        assertEquals("avengers", v.spec.movieQuery)
        assertEquals(setOf("Telugu"), v.spec.languages)
        assertEquals(AlertStatus.WAITING_FOR_SHOWS, v.state!!.status)
        assertEquals(mapOf("k" to setOf("A1")), v.state!!.dedupe)
    }

    @Test fun saveForDeletedAlertIsNoOp() = runBlocking {
        val id = repo.create(spec())
        repo.delete(id)
        assertEquals(false, repo.saveWatchState(AlertWatchState(id)))
        assertNull(repo.loadWatchState(id))
    }

    @Test fun saveForPausedAlertIsNoOp() = runBlocking {
        val id = repo.create(spec())
        repo.setPaused(id, true)
        assertEquals(false, repo.saveWatchState(AlertWatchState(id, dedupe = mapOf("k" to setOf("A1")))))
        assertTrue(repo.loadWatchState(id)?.dedupe.orEmpty().isEmpty())
    }

    @Test fun saveForEndedAlertIsNoOp() = runBlocking {
        val id = repo.create(spec())
        repo.markEnded(id, 9)
        assertEquals(false, repo.saveWatchState(AlertWatchState(id)))
        assertNull(repo.loadWatchState(id))
    }

    @Test fun saveForActiveAlertReturnsTrue() = runBlocking {
        val id = repo.create(spec())
        assertEquals(true, repo.saveWatchState(AlertWatchState(id)))
    }
}
