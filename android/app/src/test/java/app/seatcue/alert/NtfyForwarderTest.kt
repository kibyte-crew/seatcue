package app.seatcue.alert

import app.seatcue.data.NtfyConfig
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class NtfyForwarderTest {
    private val server = MockWebServer().apply { start() }
    private val forwarder = NtfyForwarder(OkHttpClient(), log = {})
    private fun config(path: String = "") = NtfyConfig(server.url(path).toString().trimEnd('/'), "seats")

    @After fun tearDown() = server.close()

    @Test fun ntfyPostsToTopicWithClick() {
        server.enqueue(MockResponse(code = 200))
        runBlocking { forwarder.forward(config(), "Seats are open", "2 seats", "https://example.com/book", urgent = false, tag = "clapper") }
        val r = server.takeRequest()
        assertEquals("POST", r.method)
        assertEquals("/seats", r.url.encodedPath)
        assertEquals("2 seats", r.body!!.utf8())
        assertEquals("https://example.com/book", r.headers["Click"])
        assertEquals("Seats are open", r.headers["Title"])
        assertEquals("default", r.headers["Priority"])
        assertEquals("clapper", r.headers["Tags"])
    }

    @Test fun ntfyOmitsClickWithoutUrlAndKeepsServerPathPrefix() {
        server.enqueue(MockResponse(code = 200))
        runBlocking { forwarder.forward(config("/base/"), "t", "b", null, urgent = false, tag = "clapper") }
        val r = server.takeRequest()
        assertEquals("/base/seats", r.url.encodedPath)
        assertNull(r.headers["Click"])
    }

    @Test fun ntfyUrgentForAlarm() {
        server.enqueue(MockResponse(code = 200))
        runBlocking { forwarder.forward(config(), "Seats are open", "b", null, urgent = true, tag = "seat") }
        val r = server.takeRequest()
        assertEquals("urgent", r.headers["Priority"])
        assertEquals("seat", r.headers["Tags"])
    }

    @Test fun nonAsciiTitleIsEncodedForTheHeader() {
        server.enqueue(MockResponse(code = 200))
        runBlocking { forwarder.forward(config(), "4 more · rows", "b", null, urgent = false, tag = "seat") }
        val title = server.takeRequest().headers["Title"]!!
        assertEquals("=?UTF-8?B?" + Base64.getEncoder().encodeToString("4 more · rows".toByteArray()) + "?=", title)
    }

    @Test fun serverErrorAndUnreachableServerDoNotThrow() {
        server.enqueue(MockResponse(code = 500))
        runBlocking { forwarder.forward(config(), "t", "b", null, urgent = false, tag = "seat") }
        server.close()
        runBlocking { forwarder.forward(config(), "t", "b", null, urgent = false, tag = "seat") }
        runBlocking { forwarder.forward(NtfyConfig("not a url", "x"), "t", "b", null, urgent = false, tag = "seat") }
    }
}
