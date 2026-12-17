package app.seatcue

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test
    fun appNameIsSeatCue() {
        assertEquals("app.seatcue.debug", BuildConfig.APPLICATION_ID)
    }
}
