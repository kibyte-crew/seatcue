package app.seatcue.ui.settings

import android.app.Application
import android.graphics.drawable.AdaptiveIconDrawable
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import app.seatcue.data.AppIcon
import app.seatcue.data.Appearance
import app.seatcue.data.Mode
import app.seatcue.data.ThemeId
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(SeatCueTestRunner::class)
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

    @Test fun freshInstallDoesNotMatchThemeAutomatically() {
        assertEquals(AppIcon.BOREALIS, Appearance().appIcon)
        listOf(false, true).forEach { assertEquals(AppIcons.BOREALIS, AppIcons.aliasFor(Appearance(), it)) }
        // a fresh install has only the manifest's default alias enabled, so the startup sync has nothing to switch
        assertEquals(false, kotlinx.coroutines.runBlocking { AppIcons.sync(app, Appearance()) { _, _ -> } })
    }

    @Test fun anExplicitIconWinsOverTheTheme() {
        AppIcons.apply(app, Appearance(theme = ThemeId.FROST, appIcon = AppIcon.MONO))
        assertEquals(listOf(AppIcons.MONO), enabled())
    }

    @Test fun applyForEachIconLeavesExactlyOneEnabled() {
        for (icon in AppIcon.entries) for (theme in ThemeId.entries) {
            val a = Appearance(theme = theme, appIcon = icon)
            AppIcons.apply(app, a)
            assertEquals("$icon/$theme", listOf(AppIcons.aliasFor(a, false)), enabled())
        }
    }

    @Test fun theApplicationCarriesTheDefaultIconToo() {
        // lint MissingApplicationIcon: the launcher entries are the aliases, but the application itself (settings, notifications' app info) needs one
        val application = manifest.kids("application").single()
        val default = manifest.kids("activity-alias").single { it.attr("enabled") != "false" }
        assertEquals("@mipmap/ic_launcher_borealis", application.attr("icon"))
        assertEquals("the same icon as the alias that starts enabled", default.attr("icon"), application.attr("icon"))
        assertEquals(default.attr("roundIcon"), application.attr("roundIcon"))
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

    private fun enable(alias: String, on: Boolean) = app.packageManager.setComponentEnabledSetting(
        ComponentName(app, alias), if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
    )

    @Test fun syncConvergesFromAnyEnabledState() = runBlocking {
        AppIcons.apply(app, Appearance(appIcon = AppIcon.FROST))
        enable(AppIcons.MONO, true)                                   // two enabled, neither the wanted one
        assertTrue(AppIcons.sync(app, Appearance(theme = ThemeId.BOREALIS)))
        assertEquals(listOf(AppIcons.BOREALIS), enabled())
    }

    @Test fun syncTreatsADefaultStateAsTheManifestDefault() = runBlocking {
        // nothing set yet: Borealis is the enabled default, so wanting Borealis is already correct
        var writes = 0
        assertFalse(AppIcons.sync(app, Appearance(theme = ThemeId.BOREALIS)) { _, _ -> writes++ })
        assertEquals(0, writes)
    }

    @Test fun syncIsNoOpWhenAlreadyCorrect() = runBlocking {
        AppIcons.apply(app, Appearance(theme = ThemeId.FROST))
        var writes = 0
        assertFalse(AppIcons.sync(app, Appearance(theme = ThemeId.FROST)) { _, _ -> writes++ })
        assertEquals(0, writes)
    }

    @Test fun concurrentSyncsSerialize() = runBlocking {
        val jobs = listOf(Appearance(appIcon = AppIcon.FROST), Appearance(appIcon = AppIcon.MONO)).map {
            launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) { AppIcons.sync(app, it) }
        }
        jobs.joinAll()
        assertEquals(listOf(AppIcons.MONO), enabled())                // the last call won, and exactly one is enabled
    }

    @Test fun iconLabelsAreTealLightDarkMono() {
        assertEquals(listOf("Teal", "Light", "Dark", "Mono"), AppIcons.ALIASES.map(AppIcons::labelFor))
    }

    @Test fun matchThemeMapsToVariant() {
        fun alias(theme: ThemeId, mode: Mode, systemDark: Boolean) = AppIcons.aliasFor(Appearance(theme = theme, mode = mode, appIcon = AppIcon.MATCH_THEME), systemDark)
        assertEquals("Teal", AppIcons.labelFor(alias(ThemeId.BOREALIS, Mode.SYSTEM, false)))
        assertEquals("Teal", AppIcons.labelFor(alias(ThemeId.BOREALIS, Mode.DARK, true)))
        assertEquals("Light", AppIcons.labelFor(alias(ThemeId.FROST, Mode.LIGHT, true)))
        assertEquals("Light", AppIcons.labelFor(alias(ThemeId.FROST, Mode.SYSTEM, false)))
        assertEquals("Dark", AppIcons.labelFor(alias(ThemeId.FROST, Mode.DARK, false)))
        assertEquals("Dark", AppIcons.labelFor(alias(ThemeId.FROST, Mode.SYSTEM, true)))
        assertEquals("Dark", AppIcons.labelFor(alias(ThemeId.MATERIAL_YOU, Mode.LIGHT, false)))
    }

    private val res get() = app.resources
    private fun id(type: String, name: String) = res.getIdentifier(name, type, app.packageName).also { assertTrue("$type/$name exists", it != 0) }
    private fun xml(name: String) = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
        .parse(File("src/main/res/drawable/$name.xml")).documentElement
    private fun colours(name: String, attr: String) = xml(name).kids("path").map { it.attr(attr).uppercase() }.filter { it.isNotEmpty() }.toSet()

    @Test fun everyIconDrawableInflates() {
        val drawables = listOf("ic_fg_borealis", "ic_fg_frost", "ic_fg_material_you", "ic_fg_mono", "ic_bg_borealis", "ic_bg_frost",
            "ic_bg_material_you", "ic_bg_mono", "ic_monochrome", "ic_stat_watch")
        for (d in drawables) assertNotNull(d, app.getDrawable(id("drawable", d)))
        for (m in listOf("borealis", "frost", "material_you", "mono")) {
            val icon = app.getDrawable(id("mipmap", "ic_launcher_$m"))
            assertTrue("$m adaptive", icon is AdaptiveIconDrawable)
            icon as AdaptiveIconDrawable
            assertNotNull(m, icon.background); assertNotNull(m, icon.foreground); assertNotNull(m, icon.monochrome)
        }
        // brand colours: white mark on teal, teal on white, mint on #121417; mono and status-bar icons are one colour
        assertEquals(setOf("#FFFFFF"), colours("ic_fg_borealis", "strokeColor") + colours("ic_fg_borealis", "fillColor"))
        assertEquals(setOf("#0E9F87"), colours("ic_fg_frost", "strokeColor") + colours("ic_fg_frost", "fillColor"))
        assertEquals(setOf("#5FE0C4"), colours("ic_fg_material_you", "strokeColor") + colours("ic_fg_material_you", "fillColor"))
        assertEquals("#0E9F87", xml("ic_bg_borealis").attr("color").uppercase().ifEmpty { xml("ic_bg_borealis").kids("solid").single().attr("color").uppercase() })
        assertEquals("#121417", xml("ic_bg_material_you").kids("solid").single().attr("color").uppercase())
        for (single in listOf("ic_monochrome", "ic_stat_watch")) {
            assertEquals(single, 1, (colours(single, "strokeColor") + colours(single, "fillColor")).size)
            assertTrue("$single has no glint (alpha)", xml(single).kids("path").none { it.attr("strokeAlpha").isNotEmpty() })
        }
        assertTrue("brand mark has the glint", xml("ic_fg_borealis").kids("path").any { it.attr("strokeAlpha") == "0.55" })
    }
}
