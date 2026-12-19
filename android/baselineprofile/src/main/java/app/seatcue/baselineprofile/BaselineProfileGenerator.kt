package app.seatcue.baselineprofile

import android.os.SystemClock
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.regex.Pattern

/**
 * Records the main journeys into the baseline profile. Runs on the connected phone against the suffixed `.baseline` build only.
 * Never saves an alert and never rings: no journey touches the Review step's "Start watching" control (its tag is not referenced here),
 * and nothing sends the debug alarm broadcast.
 */
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    private val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Test
    fun mainJourneys() {
        // The plugin passes the target's applicationId (targetAppId or androidx.benchmark.targetPackageName); refuse anything that is not the suffixed profile build.
        val args = InstrumentationRegistry.getArguments()
        val target = (args.getString("targetAppId") ?: args.getString("androidx.benchmark.targetPackageName")).orEmpty()
        assertTrue("Refusing to run against '$target': must end in .baseline (never app.seatcue)", target.endsWith(".baseline"))

        rule.collect(packageName = target, includeInStartupProfile = true) {
            // Cold start -> Home
            pressHome()
            startActivityAndWait()
            // A fresh install opens the one-time Setup checklist first; Done leaves it (changes no permission).
            device.wait(Until.findObject(By.res(Pattern.compile("^(.*/)?setup-done$"))), 3000)?.click()
            waitTagRe("create-pill|empty-create")  // the pill, or the first-run empty state's own button

            // City sheet open + close
            tag("city-chip")?.click(); settle()
            device.pressBack(); settle()

            // Create: movie -> theatres -> show -> seats -> review, then back out (never saving)
            tagRe("create-pill|empty-create")?.click(); settle()
            tagRe("poster-(?!title).*")?.click(); settle()
            tag("movie-search")?.click(); settle()          // search focus (keyboard)
            device.pressBack(); settle()                    // closes the keyboard / dropdown
            next()
            tag("theatre-search")?.click(); settle()
            device.executeShellCommand("input text a"); settle()
            tag("theatre-option")?.click(); settle()
            tagRe("date-\\d.*")?.click(); settle()
            next()                                          // Show
            tag("chip-any")?.click(); settle()
            next()                                          // Seats
            tag("chip-any")?.click(); settle()
            next()                                          // Review
            repeat(4) { device.pressBack(); settle() }      // Review -> Seats -> Show -> Theatres -> Movie

            // Back to Home, then Settings -> Appearance
            repeat(2) { if (tag("settings-gear") == null) { device.pressBack(); settle() } }
            tag("settings-gear")?.click(); settle()
            device.wait(Until.findObject(By.text("Appearance")), 3000)?.click(); settle()
            device.pressBack(); settle()
            device.pressBack(); settle()
        }
    }

    private fun settle() = SystemClock.sleep(900)

    private fun tag(id: String) = device.wait(Until.findObject(By.res(Pattern.compile("^(.*/)?$id$"))), 2500)
    private fun tagRe(re: String) = device.wait(Until.findObject(By.res(Pattern.compile("^(.*/)?($re)$"))), 2500)
    private fun waitTagRe(re: String) = checkNotNull(tagRe(re)) { "Home never showed ($re)" }

    /** The pinned Next button, if it is enabled; otherwise the journey just moves on. */
    private fun next() {
        val n = device.findObject(By.res(Pattern.compile("^(.*/)?next$"))) ?: return
        (n.children.firstOrNull { it.isClickable } ?: n.takeIf { it.isClickable })?.click()
        settle()
    }
}
