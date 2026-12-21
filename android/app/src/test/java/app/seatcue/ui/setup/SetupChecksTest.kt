package app.seatcue.ui.setup

import android.app.Application
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class SetupChecksTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun checks(manufacturer: String = "Google", city: Boolean = true) = SetupChecks(app, manufacturer) { city }
    private fun SetupChecks.item(id: String) = items().firstOrNull { it.id == id }

    @Test fun batteryRestrictedIsNotOk() {
        val battery = checks().item("battery")!!
        assertFalse(battery.ok)                                       // a fresh app is optimised (restricted)
        assertNotNull(battery.fixIntent)
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        assertTrue(checks().item("battery")!!.ok)
    }

    @Test fun brandStepOnlyForKnownBrands() {
        for (b in listOf("samsung", "OnePlus", "Xiaomi", "vivo", "OPPO")) {
            val item = checks(b).item("brand")
            assertNotNull(b, item)
            assertTrue(b, item!!.ok)                                    // informational: never counts as at risk
        }
        // Samsung opens Device Care's Battery page (one tap from "Background usage limits"); the others open Android's battery-optimisation list.
        assertEquals("com.samsung.android.lool", checks("samsung").item("brand")!!.fixIntent!!.component!!.packageName)
        assertEquals(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, checks("Xiaomi").item("brand")!!.fixIntent!!.action)
        assertNull(checks("Google").item("brand"))
        assertNull(checks("motorola").item("brand"))
    }

    @Test fun cityItemFollowsPrefs() {
        assertTrue(checks(city = true).item("city")!!.ok)
        assertFalse(checks(city = false).item("city")!!.ok)
    }

    @Test fun exactAlarmsOnlyChecked31to32() {
        assertNull(checks().item("exactAlarms"))                      // sdk 34: granted at install (USE_EXACT_ALARM)
    }

    @Test @Config(sdk = [31]) fun exactAlarmsReflectTheGrantOn31() {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(false)
        assertFalse(checks().item("exactAlarms")!!.ok)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        assertTrue(checks().item("exactAlarms")!!.ok)
    }

    @Test fun criticalIdsAreTheOnesThatCauseMissedAlarms() {
        assertEquals(setOf("notifications", "battery", "fullScreen"), SetupChecks.CRITICAL)
    }
}
