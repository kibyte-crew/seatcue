package app.seatcue.ui.home

import app.seatcue.ui.setup.SetupItem

internal object SetupItemFixture {
    fun battery(ok: Boolean) = SetupItem("battery", "Battery unrestricted", ok, null)
}
