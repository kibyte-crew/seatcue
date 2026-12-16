package app.seatcue.core.bms

import app.seatcue.core.model.TransientBmsException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class BmsHttpTest {
    private val server = MockWebServer().apply { start() }
    private val queue = RequestQueue(clock = { System.currentTimeMillis() }, sleeper = { delay(it) })
    private fun http(timeoutMs: Long = 15_000) = BmsHttp(OkHttpClient(), queue, timeoutMs)
    private fun url(path: String = "/x") = server.url(path).toString()
    private val html = "<!DOCTYPE html><html><body>Just a moment...</body></html>"

    @After fun stop() = server.close()

    private fun respond(code: Int, body: String = "") =
        server.enqueue(MockResponse.Builder().code(code).body(body).build())

    @Test fun getReturnsBodyAndSendsHeaders() = runBlocking {
        respond(200, "ok")
        val body = http().get(url(), Family.BYVENUE, Headers.headersOf("x-app-code", "WEB"))
        assertEquals("ok", body)
        assertEquals("WEB", server.takeRequest().headers["x-app-code"])
    }

    @Test fun postFormSendsBody() = runBlocking {
        respond(200, "ok")
        http().postForm(url(), "a=1&b=2", Family.SEAT_LAYOUT, Headers.headersOf("x-app-code", "WEB"))
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("a=1&b=2", req.body!!.utf8())
        assertTrue(req.headers["content-type"]!!.startsWith("application/x-www-form-urlencoded"))
    }

    @Test fun non200IsTransientWithStatus() {
        respond(503)
        val e = assertThrows(TransientBmsException::class.java) {
            runBlocking { http().get(url(), Family.BYVENUE, Headers.EMPTY) }
        }
        assertEquals(503, e.httpStatus)
    }

    @Test fun challengePageIsTransient() {
        respond(200, html)
        val http = http()
        val api = VenueShowsApi { http.get(url(), Family.BYVENUE, Headers.EMPTY) }
        assertThrows(TransientBmsException::class.java) { runBlocking { api.day("ALUC", "20261216") } }
    }

    @Test fun challengePageIsTransientForSeatLayout() {
        respond(200, html)
        val http = http()
        val api = SeatLayoutApi { http.postForm(url(), it, Family.SEAT_LAYOUT, Headers.EMPTY) }
        assertThrows(TransientBmsException::class.java) { runBlocking { api.layout("ALUC", "8083") } }
    }

    @Test fun timeoutIsTransient() {
        server.enqueue(MockResponse.Builder().code(200).body("late").headersDelay(2, TimeUnit.SECONDS).build())
        assertThrows(TransientBmsException::class.java) {
            runBlocking { http(timeoutMs = 200).get(url(), Family.BYVENUE, Headers.EMPTY) }
        }
    }

    @Test fun a403FeedsTheQueueBackoff() = runBlocking {
        respond(403)
        assertThrows(TransientBmsException::class.java) { runBlocking { http().get(url(), Family.LOOKUP, Headers.EMPTY) } }
        assertEquals(30_000L, queue.backoffMs(Family.LOOKUP))
    }

    @Test fun fetchBmsRetriesOnce403WithFullHeaders() = runBlocking {
        val q = RequestQueue(clock = { System.currentTimeMillis() }, sleeper = { })
        val http = BmsHttp(OkHttpClient(), q)
        respond(403); respond(200, "ok")
        val body = http.fetchBms(url(), Family.PAGE, { full -> Headers.headersOf("x-full", full.toString()) }) { it }
        assertEquals("ok", body)
        assertEquals("false", server.takeRequest().headers["x-full"])
        assertEquals("true", server.takeRequest().headers["x-full"])
    }

    @Test fun fetchBmsGivesUpAfterSecond403() {
        val q = RequestQueue(clock = { System.currentTimeMillis() }, sleeper = { })
        val http = BmsHttp(OkHttpClient(), q)
        respond(403); respond(403)
        val e = assertThrows(TransientBmsException::class.java) {
            runBlocking { http.fetchBms(url(), Family.PAGE, { Headers.EMPTY }) { it }.length }
        }
        assertEquals(403, e.httpStatus)
        assertEquals(2, server.requestCount)
    }

    @Test fun headersMatchNodeValues() {
        val api = BmsHeaders.api("HYD", full = false, regionSlug = "hyderabad")
        assertEquals("HYD", api["x-region-code"]); assertEquals("hyderabad", api["x-region-slug"])
        assertEquals(null, api["referer"])
        assertEquals("https://in.bookmyshow.com/", BmsHeaders.api("HYD", true, "hyderabad")["referer"])
        assertEquals("document", BmsHeaders.page(false)["sec-fetch-dest"])
        assertEquals("max-age=0", BmsHeaders.page(true)["cache-control"])
        assertEquals("WEB", BmsHeaders.seatLayout()["x-app-code"])
        assertEquals("https://in.bookmyshow.com", BmsHeaders.seatLayout()["origin"])
    }
}
