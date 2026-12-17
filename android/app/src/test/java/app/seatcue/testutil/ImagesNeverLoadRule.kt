package app.seatcue.testutil

import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import kotlinx.coroutines.awaitCancellation
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Every image request stays "loading" forever (those whose URL is in [failUrls] fail at once), so a test sees the art branch the
 * composable chose, not a race with a failing fetch. [install] again inside a test to change [failUrls].
 */
class ImagesNeverLoadRule(private val failUrls: Set<String> = emptySet()) : TestWatcher() {
    override fun starting(description: Description) = install(failUrls)
    override fun finished(description: Description) = SingletonImageLoader.reset()

    companion object {
        fun install(failUrls: Set<String>) {
            val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
            SingletonImageLoader.setUnsafe(
                ImageLoader.Builder(ctx).components {
                    add(object : Interceptor {
                        override suspend fun intercept(chain: Interceptor.Chain): ImageResult =
                            if (chain.request.data in failUrls) ErrorResult(null, chain.request, java.io.IOException("test: $failUrls"))
                            else awaitCancellation()
                    })
                }.build(),
            )
        }
    }
}
