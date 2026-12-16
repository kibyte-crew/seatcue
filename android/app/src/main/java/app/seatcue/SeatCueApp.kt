package app.seatcue

import android.app.Application
import app.seatcue.alert.Channels

open class SeatCueApp : Application() {
    val graph: AppGraph by lazy { createGraph() }

    protected open fun createGraph(): AppGraph = AppGraph(this)

    override fun onCreate() {
        super.onCreate()
        Channels.create(this)
    }
}
