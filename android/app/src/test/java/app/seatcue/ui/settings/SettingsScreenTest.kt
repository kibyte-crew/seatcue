package app.seatcue.ui.settings

import app.seatcue.ui.kit.assertTouchTargetAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.seatcue.core.bms.City
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.city.CityListState
import app.seatcue.ui.kit.icons.SymbolIcons
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsScreenTest {
    @get:Rule val rule = createComposeRule()

    private val hyd = City("Hyderabad", "hyderabad", "HYD")
    private val blr = City("Bengaluru", "bengaluru", "BANG")
    private val opened = mutableListOf<String>()
    private var loads = 0
    private val picked = mutableListOf<City>()
    private val sections = listOf(
        SettingsSection("Appearance", "Theme", 1, SymbolIcons.Palette) { opened += "Appearance" },
        SettingsSection("Check intervals", "How often", 1, SymbolIcons.Timer) { opened += "Check intervals" },
        SettingsSection("Setup checklist", "Battery", 2, SymbolIcons.VerifiedUser) { opened += "Setup checklist" },
        SettingsSection("Plain", "No icon", 2) { opened += "Plain" },
    )

    private fun show(city: City) = rule.setContent {
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
            SettingsScreen(sections, city, CityListState.Ready(listOf(hyd, blr)), { loads++ }, { picked += it }, {})
        }
    }

    @Test fun settingsCityRowOpensSheet() {
        show(hyd)
        rule.onNodeWithTag("city-sheet").assertDoesNotExist()
        rule.onNodeWithTag("settings-City").performClick()
        rule.onNodeWithTag("city-sheet").assertExists()
        assertEquals(1, loads)
    }

    @Test fun settingsCityChangeIsReported() {
        show(hyd)
        rule.onNodeWithTag("settings-City").performClick()
        rule.onNodeWithText("Bengaluru").performClick()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(600)
        assertEquals(listOf(blr), picked)
    }

    @Test fun sectionRowsOpenTheirScreens() {
        show(hyd)
        rule.onNodeWithTag("settings-Appearance").performClick()
        rule.onNodeWithTag("settings-Setup checklist").performClick()
        assertEquals(listOf("Appearance", "Setup checklist"), opened)
    }

    @Test fun rowsShowTheirIconsAndCityAChevron() {
        show(hyd)
        listOf("Appearance", "Check intervals", "Setup checklist").forEach { rule.onNodeWithTag("settings-icon-$it", useUnmergedTree = true).assertExists() }
        rule.onNodeWithTag("settings-icon-Plain", useUnmergedTree = true).assertDoesNotExist()
        rule.onNode(hasTestTag("row-icon") and hasAnyAncestor(hasTestTag("settings-City")), useUnmergedTree = true).assertExists()
        rule.onNode(hasTestTag("row-chevron") and hasAnyAncestor(hasTestTag("settings-City")), useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Plain").performClick()
        assertEquals(listOf("Plain"), opened)
    }

    @Test fun aboutKeepsFormatCredits() {
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { AboutScreen {} } }
        rule.onNode(hasText("DTS:X: by CinemaLover24680", substring = true)).assertExists()
        rule.onNode(hasText("CC BY-SA 4.0", substring = true)).assertExists()
        rule.onNode(hasText("IMAX: https://commons.wikimedia.org", substring = true)).assertExists()
    }

    @Test fun aboutLinkRowsHaveIconsAndOpenTheirUrl() {
        val urls = mutableListOf<String>()
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { AboutScreen(onBack = {}, openLink = { urls += it }) } }
        listOf(
            "Website" to "https://kibyte-crew.github.io/seatcue/",
            "Source code (GitHub)" to "https://github.com/kibyte-crew/seatcue",
            "Privacy" to "https://kibyte-crew.github.io/seatcue/privacy",
            "Report a problem" to "https://github.com/kibyte-crew/seatcue/issues/new",
        ).forEach { (label, url) ->
            rule.onNodeWithTag("about-link-icon-$label", useUnmergedTree = true).assertExists()
            rule.onNodeWithTag("about-link-$label").performScrollTo().performClick()
            assertEquals(url, urls.last())
        }
        assertEquals(4, urls.size)
    }

    @Test fun aboutVersionRowCopiesTheVersionText() {
        val copied = mutableListOf<String>()
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { AboutScreen(onBack = {}, copyVersion = { copied += it }) } }
        rule.onNodeWithTag("about-version-copy", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("about-version").performClick()
        assertEquals(1, copied.size)
        assert(copied.single().startsWith("SeatCue "))
    }

    @Test fun aboutShowsAppHeaderCardAndSeparateVersionRow() {
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { AboutScreen(onBack = {}) } }
        rule.onNodeWithTag("about-app-name").assertExists()
        rule.onNode(hasText("Version ", substring = true) and hasTestTag("about-header-version")).assertExists()
        rule.onNodeWithTag("about-description").assertExists()
        rule.onNode(hasText("Watches BookMyShow for seats that open up and rings an alarm. Not affiliated with BookMyShow.")).assertExists()
        rule.onNodeWithTag("about-version-value", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("about-version", useUnmergedTree = true).assertExists()
    }

    @Test fun aboutLicenceTextIsReflowed() {
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { AboutScreen {} } }
        rule.onNode(hasText("MERCHANTABILITY AND FITNESS. IN NO EVENT", substring = true)).assertExists()
    }

    @Test fun aboutShowsFullLucideLicence() {
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { AboutScreen {} } }
        rule.onNode(hasText("armchair-filled", substring = true)).assertExists()
        rule.onNode(hasText("applifted/lucide-extended", substring = true)).assertExists()
        rule.onNode(hasText("ISC License", substring = true)).assertExists()
        rule.onNode(hasText("Copyright (c) 2026 Applifted", substring = true)).assertExists()
        rule.onNode(hasText("Permission to use, copy, modify, and/or distribute this software", substring = true)).assertExists()
        rule.onNode(hasText("THE SOFTWARE IS PROVIDED \"AS IS\" AND THE AUTHOR DISCLAIMS ALL WARRANTIES", substring = true)).assertExists()
        rule.onNode(hasText("Copyright (c) 2013-present Cole Bemis", substring = true)).assertExists()
        rule.onNode(hasText("The MIT License (MIT)", substring = true)).assertExists()
        rule.onNode(hasText("Permission is hereby granted, free of charge", substring = true)).assertExists()
    }

    @Test fun theAboutVersionRowHasA48dpTouchTarget() {
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { AboutScreen(onBack = {}, copyVersion = {}) } }
        rule.onNodeWithTag("about-version").assertTouchTargetAtLeast(label = "Version row")
    }
}
