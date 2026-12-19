package app.seatcue.data

import kotlinx.serialization.Serializable

/** Borealis was removed after 0.2.0: a saved "BOREALIS" is not a ThemeId, so `Prefs` (`coerceInputValues`) reads it as the default, [FROST]; the other saved settings are kept. */
@Serializable enum class ThemeId { FROST, MATERIAL_YOU }
@Serializable enum class Mode { SYSTEM, DARK, LIGHT }
@Serializable enum class Ambience { OFF, SUBTLE, VIVID }
@Serializable enum class Motion { SYSTEM, FULL, REDUCED }
@Serializable enum class TitleFont { SANS, SERIF }
@Serializable enum class Corners { ROUND, SOFT, SQUARE }
@Serializable enum class SeatColours { THEME, HIGH_CONTRAST }
@Serializable enum class AlarmStyle { THEME, HIGH_CONTRAST }
@Serializable enum class AppIcon { MATCH_THEME, BOREALIS, FROST, MATERIAL_YOU, MONO }

/** Persisted as JSON: every new field must have a default. */
@Serializable data class Appearance(
    val theme: ThemeId = ThemeId.FROST, val mode: Mode = Mode.SYSTEM, val paletteIndex: Int = 0, val customSeed: Int? = null,
    val trueBlack: Boolean = false, val posterAmbience: Ambience = Ambience.SUBTLE, val grain: Boolean = true,
    val glassIntensity: Float = 0.6f, val animations: Motion = Motion.SYSTEM, val movingBackground: Boolean = true,
    val titleFont: TitleFont = TitleFont.SANS, val corners: Corners = Corners.ROUND, val seatColours: SeatColours = SeatColours.THEME,
    val colourBlindSafe: Boolean = false, val alarmStyle: AlarmStyle = AlarmStyle.THEME, val appIcon: AppIcon = AppIcon.BOREALIS,
)
