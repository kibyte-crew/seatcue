package app.seatcue

import android.app.Application
import app.seatcue.alert.Channels
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import app.seatcue.ui.settings.AppIcons
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

open class SeatCueApp : Application(), SingletonImageLoader.Factory {
    val graph: AppGraph by lazy { createGraph() }

    /** The one image loader: a 100 MB disk cache so posters seen before come back without the network (the CDN's own headers allow a year), and a memory cache of a fifth of the app's heap. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.20).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("image_cache").toOkioPath()).maxSizeBytes(100L * 1024 * 1024).build() }
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { imageHttpClient() })) }
        .build()

    protected open fun createGraph(): AppGraph = AppGraph(this)

    override fun onCreate() {
        super.onCreate()
        Channels.create(this)
        reconcileIconOnStartup()
    }

    /** The once-per-process reconcile; tests switch it off (it runs on another thread) and call [reconcileAppIcon] themselves. */
    protected open fun reconcileIconOnStartup() { reconcileAppIcon() }

    /** Puts the launcher icon in line with the saved appearance (a reinstall or restore can leave it stale); once per process start. */
    open fun reconcileAppIcon(): Job = graph.appScope.launch { AppIcons.sync(this@SeatCueApp, graph.prefs.appearance.first()) }
}

internal const val IMAGE_MAX_PER_HOST = 16

/** OkHttp lets 5 requests per host run at once; a screen of posters all come from one CDN host, so allow 16 (HTTP/2 multiplexes them on one connection). */
internal fun imageHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .dispatcher(Dispatcher().apply { maxRequests = 32; maxRequestsPerHost = IMAGE_MAX_PER_HOST })
    .build()
