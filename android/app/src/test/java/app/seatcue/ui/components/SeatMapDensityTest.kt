package app.seatcue.ui.components

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A phone-like screen (2.625 px per dp, widths that do not divide evenly): a touch must land on the seat that is drawn under it, in the corners too. */
@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h900dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SeatMapDensityTest {
    @get:Rule val rule = createComposeRule()

    private val big = SeatLayout(emptyMap(), List(9) { r ->
        var n = 0
        SeatRow("R$r", "R$r", "A", List(40) { i -> if (i in 10..12) Seat("R$r", 0, 0, "A", '0') else Seat("R$r", i + 1, ++n, "A", '1') })
    })

    @Test fun aTapOnEverySeatInTheCornersAndMiddleReportsThatSeat() {
        var got: Seat? = null
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { SeatMap(big, emptySet(), emptySet(), { got = it }) } }
        assertEquals(2.625f, rule.density.density, 0.001f)
        for (r in listOf(0, 4, 8)) for (n in listOf(1, 10, 11, 20, 37)) {
            val id = "R$r$n"
            rule.onNodeWithContentDescription("$id free").performClick()
            assertEquals(id, got?.id)
            got = null
        }
    }
}
