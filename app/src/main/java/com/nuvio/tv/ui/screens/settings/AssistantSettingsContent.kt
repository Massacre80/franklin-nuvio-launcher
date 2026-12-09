package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.assistant.AssistantEntryPoint
import com.nuvio.tv.data.local.AssistantSettings
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch

/** Settings → System → Assistant: what the voice assistant may search. */
@Composable
fun AssistantSettingsContent(initialFocusRequester: FocusRequester? = null) {
    val context = LocalContext.current
    val store = remember {
        EntryPointAccessors.fromApplication(context.applicationContext, AssistantEntryPoint::class.java).assistantSettings()
    }
    val s by store.settings.collectAsStateWithLifecycle(initialValue = AssistantSettings())
    val scope = rememberCoroutineScope()
    val first = initialFocusRequester ?: remember { FocusRequester() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(com.jio.franklin.ui.theme.FranklinLayout.SectionGap)) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = SettingsListBottomPadding),
            verticalArrangement = Arrangement.spacedBy(com.jio.franklin.ui.theme.FranklinLayout.SectionGap)
        ) {
            item(key = "sources") {
                SettingsGroupCard(title = "What the Assistant Can Search") {
                    SettingsToggleRow(
                        "Add-on Catalogs",
                        "Let the voice assistant find movies and shows from your add-ons.",
                        s.addons,
                        { scope.launch { store.setAddons(!s.addons) } },
                        modifier = Modifier.focusRequester(first)
                    )
                    SettingsToggleRow(
                        "Only Catalogs Shown on Home",
                        "Skip the catalogs you've hidden from Home.",
                        s.homeCatalogsOnly,
                        { scope.launch { store.setHomeCatalogsOnly(!s.homeCatalogsOnly) } },
                        enabled = s.addons
                    )
                    SettingsToggleRow(
                        "Live TV Channels",
                        "Find channels and what's on them right now. Hidden channels and groups are never included.",
                        s.liveTv,
                        { scope.launch { store.setLiveTv(!s.liveTv) } }
                    )
                    SettingsToggleRow(
                        "Calendar",
                        "Find upcoming episodes and games from your Calendar.",
                        s.calendar,
                        { scope.launch { store.setCalendar(!s.calendar) } }
                    )
                    SettingsToggleRow(
                        "Continue Watching",
                        "Pick up what you were watching, or start the next episode.",
                        s.continueWatching,
                        { scope.launch { store.setContinueWatching(!s.continueWatching) } }
                    )
                }
            }
        }
    }
}
