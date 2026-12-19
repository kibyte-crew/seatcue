package app.seatcue.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.seatcue.core.bms.City
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable data class NtfyConfig(val server: String = "https://ntfy.sh", val topic: String)

data class Intervals(val seatMs: Long = 60_000, val stage1Ms: Long = 300_000) {
    companion object {
        const val MIN_SEAT_MS = 30_000L
        const val MIN_STAGE1_MS = 300_000L
    }
}

class Prefs(private val dataStore: DataStore<Preferences>) {
    val appearance: Flow<Appearance> = dataStore.data.map { decodeAppearance(it[APPEARANCE]) }
    val intervals: Flow<Intervals> = dataStore.data.map {
        Intervals(
            (it[SEAT_MS] ?: Intervals().seatMs).coerceAtLeast(Intervals.MIN_SEAT_MS),
            (it[STAGE1_MS] ?: Intervals().stage1Ms).coerceAtLeast(Intervals.MIN_STAGE1_MS),
        )
    }
    /** Null when ntfy is disabled. */
    val ntfy: Flow<NtfyConfig?> = dataStore.data.map { decode(it[NTFY], NtfyConfig.serializer()) }
    /** The chosen city; Hyderabad until the user picks another. */
    val defaultCity: Flow<City> = dataStore.data.map { decode(it[CITY], City.serializer()) ?: FALLBACK_CITY }

    suspend fun setAppearance(a: Appearance) = put(APPEARANCE, json.encodeToString(Appearance.serializer(), a))
    suspend fun setSeatMs(ms: Long) = dataStore.edit { it[SEAT_MS] = ms.coerceAtLeast(Intervals.MIN_SEAT_MS) }.let {}
    suspend fun setStage1Ms(ms: Long) = dataStore.edit { it[STAGE1_MS] = ms.coerceAtLeast(Intervals.MIN_STAGE1_MS) }.let {}
    suspend fun setNtfy(c: NtfyConfig?) = putOrRemove(NTFY, c?.let { json.encodeToString(NtfyConfig.serializer(), it) })
    suspend fun setDefaultCity(c: City?) = putOrRemove(CITY, c?.let { json.encodeToString(City.serializer(), it) })

    private suspend fun put(key: Preferences.Key<String>, value: String) = dataStore.edit { it[key] = value }.let {}
    private suspend fun putOrRemove(key: Preferences.Key<String>, value: String?) =
        dataStore.edit { if (value == null) it.remove(key) else it[key] = value }.let {}

    /** A saved Borealis theme with the icon following the theme had the Teal icon: keep it, so the launcher icon is not switched on upgrade. */
    private fun decodeAppearance(raw: String?): Appearance {
        val a = decode(raw, Appearance.serializer()) ?: return Appearance()
        val stored = runCatching { Json.parseToJsonElement(raw!!).jsonObject["theme"]?.jsonPrimitive?.content }.getOrNull()
        return if (stored == "BOREALIS" && a.appIcon == AppIcon.MATCH_THEME) a.copy(appIcon = AppIcon.BOREALIS) else a
    }

    private fun <T> decode(raw: String?, s: KSerializer<T>): T? =
        raw?.let { runCatching { json.decodeFromString(s, it) }.getOrNull() }

    companion object {
        val FALLBACK_CITY = City("Hyderabad", "hyderabad", "HYD")
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        private val APPEARANCE = stringPreferencesKey("appearance")
        private val NTFY = stringPreferencesKey("ntfy")
        private val CITY = stringPreferencesKey("default_city")
        private val SEAT_MS = longPreferencesKey("seat_ms")
        private val STAGE1_MS = longPreferencesKey("stage1_ms")
    }
}
