package app.seatcue.ui.settings

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import app.seatcue.data.AppIcon
import app.seatcue.data.Appearance
import app.seatcue.data.ThemeId
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppIconsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun enabled() = AppIcons.ALIASES.filter {
        app.packageManager.getComponentEnabledSetting(ComponentName(app, it)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }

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

    @Test fun manifestDeclaresEveryAlias() {
        val declared = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_ACTIVITIES or PackageManager.GET_DISABLED_COMPONENTS)
            .activities.orEmpty().map { it.name }
        assertEquals(AppIcons.ALIASES.toSet(), AppIcons.ALIASES.filter { it in declared }.toSet())
    }
}
