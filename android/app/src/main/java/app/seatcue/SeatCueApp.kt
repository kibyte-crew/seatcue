package app.seatcue

import android.app.Application
import app.seatcue.alert.Channels
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import app.seatcue.ui.settings.AppIcons
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

open class SeatCueApp : Application(), SingletonImageLoader.Factory {
    val graph: AppGraph by lazy { createGraph() }

    /** Coil's default loader (its own disk and memory caches; posters are cached by URL until evicted, since its default strategy ignores Cache-Control) with a network client that lets a screen of posters load at once. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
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
