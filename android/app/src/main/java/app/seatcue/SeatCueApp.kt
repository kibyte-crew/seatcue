package app.seatcue

import android.app.Application
import app.seatcue.alert.Channels
import app.seatcue.ui.settings.AppIcons
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

open class SeatCueApp : Application() {
    val graph: AppGraph by lazy { createGraph() }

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
