package app.seatcue.ui.settings

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import app.seatcue.data.AppIcon
import app.seatcue.data.Appearance
import app.seatcue.data.Corners
import app.seatcue.data.ThemeId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppIconsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val ANDROID = "http://schemas.android.com/apk/res/android"

    private fun enabled() = AppIcons.ALIASES.filter {
        app.packageManager.getComponentEnabledSetting(ComponentName(app, it)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }

    private val manifest by lazy {
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(File("src/main/AndroidManifest.xml")).documentElement
    }
    private fun Element.kids(tag: String) = (0 until getElementsByTagName(tag).length).map { getElementsByTagName(tag).item(it) as Element }
    private fun Element.attr(n: String) = getAttributeNS(ANDROID, n)
    private fun Element.isLauncher() = kids("category").any { it.attr("name") == "android.intent.category.LAUNCHER" } &&
        kids("action").any { it.attr("name") == "android.intent.action.MAIN" }
    private fun aliasName(e: Element) = "app.seatcue" + e.attr("name")

    @Test fun matchThemeFollowsTheTheme() {
        AppIcons.apply(app, Appearance(theme = ThemeId.FROST, appIcon = AppIcon.MATCH_THEME))
        assertEquals(listOf(AppIcons.FROST), enabled())
        AppIcons.apply(app, Appearance(theme = ThemeId.MATERIAL_YOU, appIcon = AppIcon.MATCH_THEME))
        assertEquals(listOf(AppIcons.MATERIAL_YOU), enabled())
    }

    @Test fun anExplicitIconWinsOverTheTheme() {
        AppIcons.apply(app, Appearance(theme = ThemeId.FROST, appIcon = AppIcon.MONO))
        assertEquals(listOf(AppIcons.MONO), enabled())
    }

    @Test fun applyForEachIconLeavesExactlyOneEnabled() {
        for (icon in AppIcon.entries) for (theme in ThemeId.entries) {
            val a = Appearance(theme = theme, appIcon = icon)
            AppIcons.apply(app, a)
            assertEquals("$icon/$theme", listOf(AppIcons.aliasFor(a)), enabled())
        }
    }

    @Test fun manifestAliasesAreLaunchersForMainActivityAndBorealisIsTheDefault() {
        val aliases = manifest.kids("activity-alias")
        assertEquals(AppIcons.ALIASES.toSet(), aliases.map(::aliasName).toSet())
        for (a in aliases) {
            assertTrue(aliasName(a), a.isLauncher())
            assertEquals(aliasName(a), ".MainActivity", a.attr("targetActivity"))
        }
        assertEquals(listOf(AppIcons.BOREALIS), aliases.filter { it.attr("enabled") != "false" }.map(::aliasName))
        val main = manifest.kids("activity").first { it.attr("name") == ".MainActivity" }
        assertFalse("MainActivity must not be a launcher itself", main.isLauncher())
    }

    @Test fun unrelatedChangeDoesNotTouchAliases() = runBlocking {
        val before = Appearance(theme = ThemeId.FROST)
        AppIcons.apply(app, before)
        // tamper: if applyIfChanged touched the aliases, Mono would be switched off again
        app.packageManager.setComponentEnabledSetting(ComponentName(app, AppIcons.MONO), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        assertFalse(AppIcons.applyIfChanged(app, before, before.copy(grain = false, corners = Corners.SQUARE)))
        assertEquals(setOf(AppIcons.FROST, AppIcons.MONO), enabled().toSet())
        assertTrue(AppIcons.applyIfChanged(app, before, before.copy(theme = ThemeId.BOREALIS)))
        assertEquals(listOf(AppIcons.BOREALIS), enabled())
    }
}
