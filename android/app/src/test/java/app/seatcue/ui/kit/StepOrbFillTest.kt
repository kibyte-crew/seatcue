package app.seatcue.ui.kit

import app.seatcue.data.ThemeId
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.Palettes
import org.junit.Assert.assertTrue
import org.junit.Test

class StepOrbFillTest {
    @Test fun enabledOrbStandsOutFromDisabledInEveryThemeAndMode() {
        for (theme in ThemeId.values()) for (dark in listOf(true, false)) for (index in 0..4) {
            val t = Palettes.tokens(theme, dark, index, null, null)
            val on = orbEnabledFill(t)
            val off = orbDisabledFill(t)
            for (stop in on.stops) {
                val gap = Contrast.ratio(stop, off.stops[0])
                assertTrue("$theme dark=$dark #$index enabled vs disabled fill $gap", gap >= 3.0)
                val arrow = Contrast.ratio(on.icon, stop)
                assertTrue("$theme dark=$dark #$index arrow on enabled fill $arrow", arrow >= 4.5)
            }
        }
    }
}
