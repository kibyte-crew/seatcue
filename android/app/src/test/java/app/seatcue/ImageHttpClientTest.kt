package app.seatcue

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ImageHttpClientTest {
    @Test fun sixteenPostersToOneHostAreInFlightTogether() {
        val inFlight = AtomicInteger(); val peak = AtomicInteger()
        val allArrived = CountDownLatch(IMAGE_MAX_PER_HOST)
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    peak.accumulateAndGet(inFlight.incrementAndGet(), ::maxOf)
                    allArrived.countDown()
                    allArrived.await(5, TimeUnit.SECONDS)   // hold every request until 16 are open at once
                    inFlight.decrementAndGet()
                    return MockResponse.Builder().body("x").build()
                }
            }
            start()
        }
        try {
            val client = imageHttpClient()
            assertEquals(IMAGE_MAX_PER_HOST, client.dispatcher.maxRequestsPerHost)
            val done = CountDownLatch(IMAGE_MAX_PER_HOST)
            repeat(IMAGE_MAX_PER_HOST) {
                client.newCall(Request.Builder().url(server.url("/p$it.jpg")).build()).enqueue(object : okhttp3.Callback {
                    override fun onFailure(call: okhttp3.Call, e: java.io.IOException) = done.countDown()
                    override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) { response.close(); done.countDown() }
                })
            }
            assertTrue(done.await(10, TimeUnit.SECONDS))
            assertEquals(IMAGE_MAX_PER_HOST, peak.get())
        } finally { server.close() }
    }
}
