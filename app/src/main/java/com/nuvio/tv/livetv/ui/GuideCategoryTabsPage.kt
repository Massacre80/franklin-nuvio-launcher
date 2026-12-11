package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.screens.settings.SettingsGroupCard
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import kotlinx.coroutines.delay

/**
 * Paper "Filters 04 · Guide ⚙ › Category tabs": which categories are tabs beside All (at most
 * three, Favorites and word tabs included), which wait in More and which are hidden. OK on a row goes
 * Tab → In More → Hidden; the arrows beside a tab move it. Categories come from the playlists.
 */
@Composable
internal fun GuideCategoryTabsPage(
    settings: LiveTvSettings,
    onChange: ((LiveTvSettings) -> LiveTvSettings) -> Unit,
    categories: List<GuideFacet>,
    favoritesTab: Boolean,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
    val raw = settings.guideCategoryTabs
    val autoFill = settings.guideCategoryAutoFill
    val words = GuideFacets.topicWords(settings.guideTopicTabs).take(GuideCategoryTabs.MAX - (if (favoritesTab) 1 else 0))
    val (tabs, _) = remember(raw, autoFill, categories, favoritesTab, words.size) {
        GuideCategoryTabs.split(raw, autoFill, categories, favoritesTab, words.size)
    }
    val tabKeys = tabs.mapTo(HashSet()) { it.key }
    val others = categories.filter { it.key !in tabKeys }
    val used = tabs.size + words.size + (if (favoritesTab) 1 else 0)
    var newWord by remember { mutableStateOf("") }
    fun saveWords(list: List<String>) = onChange { it.copy(guideTopicTabs = list.joinToString("\n")) }
    val room = used < GuideCategoryTabs.MAX
    var showAll by remember { mutableStateOf(false) }
    fun save(f: (String) -> String) = onChange { it.copy(guideCategoryTabs = f(it.guideCategoryTabs)) }
    fun set(key: String, state: String) =
        save { GuideCategoryTabs.with(it, key, state, autoFill, categories, favoritesTab, words.size) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsGroupCard {
            SettingsToggleRow(
                title = "Fill empty spots for me",
                subtitle = "The biggest categories take empty tabs",
                checked = autoFill,
                onToggle = { onChange { it.copy(guideCategoryAutoFill = !it.guideCategoryAutoFill) } },
                modifier = Modifier.focusRequester(first)
            )
        }
        SettingsGroupCard(title = "Tabs", trailing = "$used of ${GuideCategoryTabs.MAX}") {
            SettingsActionRow(title = "All", value = "Always first", trailingIcon = null, onClick = {})
            if (favoritesTab) SettingsActionRow(title = "Favorites", value = "Tab", trailingIcon = null, onClick = {})
            words.forEach { w ->
                key("word:" + w) {
                    SettingsActionRow(
                        title = w,
                        subtitle = "Named \u201c$w\u201d, or showing it now",
                        value = "Remove",
                        trailingIcon = null,
                        onClick = { saveWords(GuideFacets.topicWords(settings.guideTopicTabs).filterNot { it.equals(w, ignoreCase = true) }) }
                    )
                }
            }
            tabs.forEachIndexed { i, tab ->
                key(tab.key) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.weight(1f)) {
                            SettingsActionRow(
                                title = tab.label,
                                subtitle = "${tab.count} channels",
                                value = "Tab",
                                trailingIcon = null,
                                onClick = { set(tab.key, GuideCategoryTabs.MORE) }
                            )
                        }
                        TabMoveButton(Icons.Default.KeyboardArrowUp, "Earlier", enabled = i > 0) {
                            save { GuideCategoryTabs.move(it, tab.key, -1, autoFill, categories, favoritesTab, words.size) }
                        }
                        TabMoveButton(Icons.Default.KeyboardArrowDown, "Later", enabled = i < tabs.lastIndex) {
                            save { GuideCategoryTabs.move(it, tab.key, 1, autoFill, categories, favoritesTab, words.size) }
                        }
                    }
                }
            }
        }
        SettingsGroupCard(title = "Tab for a word", subtitle = "e.g. Cricket: channels named with it, or showing it now") {
            Row(
                Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                com.jio.franklin.ui.components.FranklinTextField(
                    value = newWord,
                    onValueChange = { newWord = it.take(20) },
                    modifier = Modifier.weight(1f),
                    placeholder = "Word",
                    compact = true
                )
                SettingsDialogActionButton(
                    text = "Add",
                    primary = true,
                    enabled = newWord.isNotBlank() && room,
                    onClick = {
                        saveWords(GuideFacets.topicWords(settings.guideTopicTabs) + newWord.trim().replaceFirstChar { it.titlecase() })
                        newWord = ""
                    }
                )
            }
        }
        if (others.isNotEmpty()) {
            val shown = if (showAll) others else others.take(40)
            SettingsGroupCard(title = "Others", trailing = others.size.toString()) {
                shown.forEach { c ->
                    key(c.key) {
                        val hidden = GuideCategoryTabs.stateOf(raw, c.key) == GuideCategoryTabs.HIDDEN
                        SettingsActionRow(
                            title = c.label,
                            subtitle = "${c.count} channels",
                            value = if (hidden) "Hidden" else "In More",
                            valueColor = if (hidden) FranklinTheme.colors.onSurfaceMuted else androidx.compose.ui.graphics.Color.Unspecified,
                            trailingIcon = null,
                            onClick = {
                                when {
                                    !hidden -> set(c.key, GuideCategoryTabs.HIDDEN)
                                    room -> set(c.key, GuideCategoryTabs.TAB)
                                    else -> set(c.key, GuideCategoryTabs.MORE)
                                }
                            }
                        )
                    }
                }
                if (!showAll && others.size > shown.size) {
                    SettingsActionRow(title = "Show all", value = others.size.toString(), onClick = { showAll = true })
                }
            }
        }
        Text(
            "OK on a row: Tab, In More, Hidden. A hidden category's channels are left out of the guide.",
            style = FranklinTheme.typography.body,
            color = FranklinTheme.colors.onSurfaceMuted,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun TabMoveButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = FranklinTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = source,
        modifier = Modifier.size(40.dp).tvPointerClick(enabled = enabled, shape = CircleShape, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainerHigh,
            focusedContainerColor = colors.primary,
            pressedContainerColor = colors.primary,
            disabledContainerColor = colors.surfaceContainerLow,
            contentColor = colors.onSurface,
            focusedContentColor = colors.onPrimary,
            pressedContentColor = colors.onPrimary,
            disabledContentColor = colors.onSurfaceMuted
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = if (focused) colors.onPrimary else if (enabled) colors.onSurface else colors.onSurfaceMuted, modifier = Modifier.size(20.dp))
        }
    }
}
