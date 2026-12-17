package app.seatcue.testutil

import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import kotlinx.coroutines.awaitCancellation
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** Every image request stays "loading" forever, so a test sees the art branch the composable chose, not a race with a failing fetch. */
class ImagesNeverLoadRule : TestWatcher() {
    override fun starting(description: Description) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(ctx).components { add(object : Interceptor { override suspend fun intercept(chain: Interceptor.Chain): ImageResult = awaitCancellation() }) }.build(),
        )
    }
    override fun finished(description: Description) = SingletonImageLoader.reset()
}
