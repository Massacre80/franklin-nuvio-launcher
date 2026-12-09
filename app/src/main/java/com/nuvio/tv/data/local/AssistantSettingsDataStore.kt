package com.nuvio.tv.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

internal val Context.assistantSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "assistant_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

/** What the voice assistant may search (Settings → System → Assistant). The same for every profile. */
data class AssistantSettings(
    val addons: Boolean = true,
    val homeCatalogsOnly: Boolean = true,
    val liveTv: Boolean = true,
    val calendar: Boolean = true,
    val continueWatching: Boolean = true
)

@Singleton
class AssistantSettingsDataStore @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val dataStore = context.assistantSettingsDataStore
    private val addonsKey = booleanPreferencesKey("addons")
    private val homeOnlyKey = booleanPreferencesKey("home_catalogs_only")
    private val liveTvKey = booleanPreferencesKey("live_tv")
    private val calendarKey = booleanPreferencesKey("calendar")
    private val continueKey = booleanPreferencesKey("continue_watching")

    val settings: Flow<AssistantSettings> = dataStore.data.map { prefs ->
        AssistantSettings(
            addons = prefs[addonsKey] ?: true,
            homeCatalogsOnly = prefs[homeOnlyKey] ?: true,
            liveTv = prefs[liveTvKey] ?: true,
            calendar = prefs[calendarKey] ?: true,
            continueWatching = prefs[continueKey] ?: true
        )
    }.distinctUntilChanged()

    suspend fun current(): AssistantSettings = settings.first()

    suspend fun setAddons(value: Boolean) = set(addonsKey, value)
    suspend fun setHomeCatalogsOnly(value: Boolean) = set(homeOnlyKey, value)
    suspend fun setLiveTv(value: Boolean) = set(liveTvKey, value)
    suspend fun setCalendar(value: Boolean) = set(calendarKey, value)
    suspend fun setContinueWatching(value: Boolean) = set(continueKey, value)

    private suspend fun set(key: Preferences.Key<Boolean>, value: Boolean) {
        dataStore.edit { prefs -> prefs[key] = value }
    }
}
