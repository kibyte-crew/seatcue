package app.seatcue.core.bms

import app.seatcue.core.model.TransientBmsException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Request headers, values copied from bmsapi.js (api/page) and seatlayout.js (seatHeaders, no client ip). */
object BmsHeaders {
    private const val BASE_URL = "https://in.bookmyshow.com"
    private const val CHROME_UA =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36"

    fun api(regionCode: String, full: Boolean, regionSlug: String): Headers = Headers.Builder().apply {
        add("user-agent", CHROME_UA)
        add("accept", "application/json")
        add("x-app-code", "WEB")
        add("x-platform", "WEB")
        add("x-platform-code", "WEB")
        add("x-region-code", regionCode)
        add("x-region-slug", regionSlug)
        if (full) {
            add("accept-language", "en-IN,en;q=0.9")
            add("referer", "$BASE_URL/")
            add("sec-fetch-site", "same-origin")
            add("sec-fetch-mode", "cors")
            add("sec-fetch-dest", "empty")
        }
    }.build()

    fun page(full: Boolean): Headers = Headers.Builder().apply {
        add("user-agent", CHROME_UA)
        add("accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        add("accept-language", "en-IN,en;q=0.9")
        add("sec-fetch-dest", "document")
        add("sec-fetch-mode", "navigate")
        add("sec-fetch-site", "none")
        add("upgrade-insecure-requests", "1")
        if (full) {
            add("cache-control", "max-age=0")
            add("sec-fetch-user", "?1")
            add("sec-ch-ua-mobile", "?0")
            add("sec-ch-ua-platform", "\"macOS\"")
        }
    }.build()

    fun seatLayout(): Headers = Headers.Builder().apply {
        add("authority", "services-in.bookmyshow.com")
        add("accept", "*/*")
        add("accept-language", "en-IN,en-GB;q=0.9,en-US;q=0.8,en;q=0.7,es;q=0.6")
        add("cache-control", "no-store")
        add("content-type", "application/x-www-form-urlencoded")
        add("origin", BASE_URL)
        add("referer", "$BASE_URL/")
        add("sec-ch-ua", "\"Google Chrome\";v=\"117\", \"Not;A=Brand\";v=\"8\", \"Chromium\";v=\"117\"")
        add("sec-ch-ua-mobile", "?0")
        add("sec-ch-ua-platform", "\"macOS\"")
        add("sec-fetch-dest", "empty")
        add("sec-fetch-mode", "cors")
        add("sec-fetch-site", "same-site")
        add("user-agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/117.0.0.0 Safari/537.36")
        add("x-app-code", "WEB")
    }.build()
}

/** Every BookMyShow request goes through [queue]. Non-200 and network failures are [TransientBmsException]. */
class BmsHttp(
    client: OkHttpClient,
    private val queue: RequestQueue,
    callTimeoutMs: Long = 15_000,
) {
    private val client = client.newBuilder().callTimeout(callTimeoutMs, TimeUnit.MILLISECONDS).build()

    suspend fun get(url: String, family: Family, headers: Headers): String =
        execute(family, getRequest(url, headers), skipBackoff = false, record = true)

    suspend fun postForm(url: String, body: String, family: Family, headers: Headers): String =
        execute(family, postRequest(url, body, headers), skipBackoff = false, record = true)

    /**
     * Port of fetchBms in bmsapi.js: GET and return parse(body). A 403, or a [TransientBmsException] from parse
     * (a challenge page where data was expected), is retried once with makeHeaders(true). The retry is immediate:
     * it skips the family backoff wait but still respects the 1 s spacing. Only the final outcome is recorded for
     * backoff: success resets it, a 403 or a rejected body counts as one 403.
     */
    suspend fun <T> fetchBms(
        url: String, family: Family, makeHeaders: (full: Boolean) -> Headers, waitForBackoff: Boolean = true, parse: (String) -> T,
    ): T = fetchBmsWith(family, makeHeaders, parse) { headers, skip -> execute(family, getRequest(url, headers), skip, record = false, waitForBackoff) }

    /** [fetchBms] for a form POST. */
    suspend fun <T> fetchBmsForm(
        url: String, body: String, family: Family, makeHeaders: (full: Boolean) -> Headers, waitForBackoff: Boolean = true, parse: (String) -> T,
    ): T = fetchBmsWith(family, makeHeaders, parse) { headers, skip ->
        execute(family, postRequest(url, body, headers), skip, record = false, waitForBackoff)
    }

    private suspend fun <T> fetchBmsWith(
        family: Family,
        makeHeaders: (full: Boolean) -> Headers,
        parse: (String) -> T,
        send: suspend (Headers, skipBackoff: Boolean) -> String,
    ): T {
        var last: TransientBmsException? = null
        var blocked = false
        for (attempt in 0..1) {
            val body = try {
                send(makeHeaders(attempt == 1), attempt == 1)
            } catch (e: BackingOffException) {
                throw e   // nothing was sent: no retry, and not another 403 for the backoff
            } catch (e: TransientBmsException) {
                if (e.httpStatus != 403) {
                    queue.onResult(family, e.httpStatus)
                    throw e
                }
                last = e; blocked = true
                continue
            }
            try {
                val result = parse(body)
                queue.onResult(family, 200)
                return result
            } catch (e: TransientBmsException) {
                last = e; blocked = false
            }
        }
        queue.onResult(family, 403)
        throw TransientBmsException(
            "BookMyShow refused the request (${last!!.message}); it may be blocking automated requests, try again later",
            if (blocked) 403 else last.httpStatus,
        )
    }

    private fun getRequest(url: String, headers: Headers) = Request.Builder().url(url).headers(headers).get().build()

    private fun postRequest(url: String, body: String, headers: Headers) =
        Request.Builder().url(url).headers(headers)
            .post(body.toRequestBody("application/x-www-form-urlencoded".toMediaType())).build()

    private suspend fun execute(family: Family, request: Request, skipBackoff: Boolean, record: Boolean, waitForBackoff: Boolean = true): String =
        queue.run(family, skipBackoff, waitForBackoff) {
            val response = try {
                call(client.newCall(request))
            } catch (e: IOException) {
                throw TransientBmsException("network error: ${e.message ?: e.javaClass.simpleName}")
            }
            response.use {
                val status = it.code
                val text = try { it.body.string() } catch (e: IOException) {
                    throw TransientBmsException("network error: ${e.message ?: e.javaClass.simpleName}")
                }
                if (record) queue.onResult(family, status)
                if (status != 200) throw TransientBmsException("HTTP $status", status)
                text
            }
        }

    private suspend fun call(call: Call): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) = cont.resume(response)
            override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
        })
    }
}
