package app.seatcue.core.watch

import app.seatcue.core.bms.BmsHttp
import app.seatcue.core.bms.Family
import app.seatcue.core.bms.RequestQueue
import app.seatcue.core.bms.seatLayoutApi
import app.seatcue.core.bms.venueShowsApi
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.Show
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The engine over the real HTTP stack (queue, BmsHttp, the BmsApis factories as the app builds them) and a mock server:
 * one family sitting out a 403 backoff must not hold up, or be waited for by, the other family's polls in the same tick.
 */
class EngineBackoffTest {
    private val ist = ZoneId.of("Asia/Kolkata")
    private val now = LocalDateTime.of(2026, 12, 16, 10, 0).atZone(ist).toInstant()
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ist
        override fun withZone(zone: ZoneId): Clock = error("not used")
        override fun instant(): Instant = now
    }
    private val server = MockWebServer().apply { start() }
    private var slept = 0L
    private val queue = RequestQueue(clock = { slept }, sleeper = { slept += it })
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val target = server.url("/")
        chain.proceed(chain.request().newBuilder()
            .url(chain.request().url.newBuilder().scheme("http").host(target.host).port(target.port).build()).build())
    }.build()
    private val http = BmsHttp(client, queue)
    private val engine = WatchEngine(
        venueShowsApi(http, waitForBackoff = false), seatLayoutApi(http, waitForBackoff = false), clock,
        seatBaseMs = { 60_000 }, stage1Ms = { 300_000 }, totalWatchedShows = { 1 },
    )

    @After fun stop() = server.close()

    private val show = Show("V1", "Venue", "20261216", "77", "ET1", "Avengers", "2D", "Telugu", "DOLBY", "S1", LocalDateTime.of(2026, 12, 16, 20, 30))
    private val spec = AlertSpec("hyderabad", "HYD", "avengers", "Avengers", null, null, emptySet(), listOf("V1"), listOf("20261216"),
        emptyList(), null, SeatPreference(1, false, null, false, null, null, true), "ET1")
    /** An alert that has listed one show before, as the previous tick would have left it. */
    private val before = AlertWatchState(
        1, knownShows = mapOf("S1:V1:20261216" to listOf(show)), listedSessionIds = setOf("V1:77"),
    )

    @Test fun engineFamiliesIndependentDuringBackoff() = runTest {
        queue.onResult(Family.BYVENUE, 403)   // the listing endpoint is blocked for the next 30 s
        server.enqueue(MockResponse.Builder().code(200).body("{}").build())   // whatever the seat endpoint says

        val result = engine.tick(1, spec, before)

        assertEquals("no waiting in the pass", 0L, slept)
        assertEquals("only the seat request went out", 1, server.requestCount)
        assertEquals("/doTrans.aspx", server.takeRequest().url.encodedPath)
        val s1 = result.state.subWatches.getValue("S1:V1:20261216")
        assertEquals("the blocked listing counts as a failed poll", 1, s1.consecutiveFailures)
        assertEquals("and the shows it knew stay watched", listOf("77"), result.state.watchedShows.map { it.show.sessionId })
        assertNotNull("the seat poll still ran in the same tick", result.state.subWatches.getValue("S2:V1:77").lastCheckedAt)
    }
}
