package app.seatcue.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.seatcue.core.bms.City
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PrefsTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun prefs(file: File = File(tmp.root, "p.preferences_pb")) =
        Prefs(PreferenceDataStoreFactory.create(produceFile = { file }))

    @Test fun intervalsClampToMinimums() = runBlocking {
        val p = prefs()
        assertEquals(Intervals(), p.intervals.first())
        p.setSeatMs(1_000); p.setStage1Ms(10_000)
        assertEquals(Intervals(30_000, 300_000), p.intervals.first())
        p.setSeatMs(90_000); p.setStage1Ms(600_000)
        assertEquals(Intervals(90_000, 600_000), p.intervals.first())
    }

    @Test fun appearanceDefaultsRoundTrip() = runBlocking {
        val p = prefs()
        assertEquals(Appearance(), p.appearance.first())
        p.setAppearance(Appearance())
        assertEquals(Appearance(), p.appearance.first())
        val custom = Appearance(theme = ThemeId.FROST, mode = Mode.DARK, customSeed = 0x123456, glassIntensity = 0.3f, appIcon = AppIcon.MONO)
        p.setAppearance(custom)
        assertEquals(custom, p.appearance.first())
    }

    @Test fun freshInstallDefaultsToFrostWithTheFirstPalette() = runBlocking {
        val a = prefs().appearance.first()
        assertEquals(ThemeId.FROST, a.theme)
        assertEquals(0, a.paletteIndex)
        assertEquals(Mode.SYSTEM, a.mode)
    }

    private suspend fun savedAppearance(json: String): Appearance {
        val store = PreferenceDataStoreFactory.create(produceFile = { File(tmp.root, "saved.preferences_pb") })
        store.edit { it[stringPreferencesKey("appearance")] = json }
        return Prefs(store).appearance.first()
    }

    @Test fun aSavedBorealisThemeLoadsAsFrostAndKeepsTheOtherSettings() = runBlocking {
        val a = savedAppearance("""{"theme":"BOREALIS","mode":"DARK","paletteIndex":2,"trueBlack":true,"appIcon":"MONO"}""")
        assertEquals(Appearance(theme = ThemeId.FROST, mode = Mode.DARK, paletteIndex = 2, trueBlack = true, appIcon = AppIcon.MONO), a)
    }

    @Test fun aSavedBorealisWithMatchThemeIconKeepsTheTealIcon() = runBlocking {
        val a = savedAppearance("""{"theme":"BOREALIS","appIcon":"MATCH_THEME"}""")
        assertEquals(ThemeId.FROST, a.theme)
        assertEquals(AppIcon.BOREALIS, a.appIcon)
    }

    @Test fun aSavedBorealisWithAnExplicitIconKeepsThatIcon() = runBlocking {
        assertEquals(AppIcon.FROST, savedAppearance("""{"theme":"BOREALIS","appIcon":"FROST"}""").appIcon)
    }

    @Test fun aSavedFrostWithMatchThemeIconIsUnchanged() = runBlocking {
        assertEquals(AppIcon.MATCH_THEME, savedAppearance("""{"theme":"FROST","appIcon":"MATCH_THEME"}""").appIcon)
    }

    @Test fun anUnknownSavedThemeLoadsAsTheDefault() = runBlocking {
        val a = savedAppearance("""{"theme":"NEON","mode":"LIGHT"}""")
        assertEquals(Appearance(theme = ThemeId.FROST, mode = Mode.LIGHT), a)
    }

    @Test fun aSavedMaterialYouThemeIsUntouched() = runBlocking {
        assertEquals(ThemeId.MATERIAL_YOU, savedAppearance("""{"theme":"MATERIAL_YOU"}""").theme)
    }

    @Test fun ntfyNullWhenDisabledAndPersists() = runBlocking {
        val p = prefs()
        assertNull(p.ntfy.first())
        p.setNtfy(NtfyConfig(topic = "seats"))
        assertEquals(NtfyConfig("https://ntfy.sh", "seats"), p.ntfy.first())
        p.setNtfy(null)
        assertNull(p.ntfy.first())
    }

    @Test fun defaultCityIsHyderabadUntilChanged() = runBlocking {
        val p = prefs()
        assertEquals(City("Hyderabad", "hyderabad", "HYD"), p.defaultCity.first())
        val mumbai = City("Mumbai", "mumbai", "MUMBAI")
        p.setDefaultCity(mumbai)
        assertEquals(mumbai, p.defaultCity.first())
        p.setDefaultCity(null)
        assertEquals(City("Hyderabad", "hyderabad", "HYD"), p.defaultCity.first())
    }
}
