package com.nuvio.tv.assistant

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.search.AddonSearchEngine
import com.nuvio.tv.data.local.AssistantSettingsDataStore
import com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache
import com.nuvio.tv.livetv.calendar.CalendarRepository
import com.nuvio.tv.livetv.data.EpgDatabase
import com.nuvio.tv.livetv.data.LiveTvChannelStore
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** For the assistant's search provider and its settings page (neither is given injection). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AssistantEntryPoint {
    fun assistantSettings(): AssistantSettingsDataStore
    fun addonSearchEngine(): AddonSearchEngine
    fun liveTvPreferences(): LiveTvPreferences
    fun liveTvRepository(): LiveTvRepository
    fun channelStore(): LiveTvChannelStore
    fun epgDatabase(): EpgDatabase
    fun liveCalendarRepository(): CalendarRepository
    fun continueWatchingCache(): ContinueWatchingEnrichmentCache
    fun profileManager(): ProfileManager
}
