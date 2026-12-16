package app.seatcue.alert

import android.util.Log
import app.seatcue.TAG
import app.seatcue.data.NtfyConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/** Posts the same text as the phone notification to an ntfy topic. Plain OkHttp, not the BookMyShow request queue. */
class NtfyForwarder(client: OkHttpClient, private val log: (String) -> Unit = { Log.w(TAG, it) }) {
    private val client = client.newBuilder().callTimeout(10, TimeUnit.SECONDS).build()

    /** Never throws (other than cancellation): a failed forward is only logged. */
    suspend fun forward(config: NtfyConfig, title: String, body: String, url: String?, urgent: Boolean, tag: String) {
        try {
            val request = Request.Builder()
                .url(config.server.trimEnd('/') + "/" + config.topic)
                .header("Title", headerValue(title))
                .header("Priority", if (urgent) "urgent" else "default")
                .header("Tags", tag)
                .apply { if (url != null) header("Click", url) }
                .post(body.toRequestBody("text/plain; charset=utf-8".toMediaType()))
                .build()
            withContext(Dispatchers.IO) {
                client.newCall(request).execute().use { if (!it.isSuccessful) log("ntfy: ${it.code} from ${config.server}") }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("ntfy: could not forward (${e.javaClass.simpleName}: ${e.message})")
        }
    }

    /** HTTP headers are ASCII; ntfy reads RFC 2047 encoded words, which carries the "·" in our titles. */
    private fun headerValue(s: String) =
        if (s.all { it.code in 32..126 }) s else "=?UTF-8?B?" + Base64.getEncoder().encodeToString(s.toByteArray()) + "?="
}
