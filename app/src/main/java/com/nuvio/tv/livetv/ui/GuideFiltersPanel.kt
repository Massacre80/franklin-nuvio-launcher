package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.GuideChannelFilters
import com.nuvio.tv.livetv.model.GuideChannelLanguages
import com.nuvio.tv.livetv.model.GuideListings
import java.util.Locale
import androidx.compose.material.icons.filled.Check

@Composable
internal fun guideGearPageTitle(page: GuideGearPage): String = when (page) {
    GuideGearPage.MAIN -> "Guide display"
    GuideGearPage.TABS -> "Category tabs"
    GuideGearPage.FILTERS -> stringResource(R.string.livetv_guide_filters)
    GuideGearPage.LANGUAGE -> stringResource(R.string.livetv_guide_filter_language)
    GuideGearPage.LISTINGS -> stringResource(R.string.livetv_guide_filter_listings)
}

/**
 * Channel filters, inside the guide's ⚙ sheet (a page that slides in, not a separate popup):
 * Language and Listings open their own page the same way; a pick goes back to the filters with
 * the row that opened it focused. Same grouped rows as the rest of the sheet.
 */
@Composable
internal fun GuideFilterPages(
    page: GuideGearPage,
    state: GuideFilterSession,
    from: GuideGearPage?,
    onOpen: (GuideGearPage) -> Unit,
    onBack: () -> Unit
) {
    val filters by state.selection.collectAsStateWithLifecycle()
    val languages by state.languages.collectAsStateWithLifecycle()
    val coverage by state.coverage.collectAsStateWithLifecycle()
    val colors = com.jio.franklin.ui.theme.FranklinTheme.colors
    val focus = remember { FocusRequester() }
    val languageRow = remember { FocusRequester() }
    val listingsRow = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(60)
        runCatching {
            when {
                page != GuideGearPage.FILTERS -> focus
                from == GuideGearPage.LISTINGS -> listingsRow
                else -> languageRow
            }.requestFocus()
        }
    }
    @Composable
    fun note(text: String) = androidx.tv.material3.Text(
        text,
        style = com.jio.franklin.ui.theme.FranklinTheme.typography.body,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
    @Composable
    fun choice(label: String, selected: Boolean, onClick: () -> Unit) =
        com.nuvio.tv.ui.screens.settings.SettingsActionRow(
            title = label,
            trailingIcon = if (selected) androidx.compose.material.icons.Icons.Default.Check else null,
            onClick = onClick,
            modifier = if (selected) Modifier.focusRequester(focus) else Modifier
        )
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (page) {
            GuideGearPage.LANGUAGE -> {
                note(stringResource(R.string.livetv_guide_filter_language_help))
                val names = (languages + filters.language).filter { it.isNotEmpty() && it != GuideChannelLanguages.UNKNOWN }
                    .distinct().map { it to guideLanguageLabel(it) }.sortedBy { it.second }
                val choices = listOf("" to guideLanguageLabel(""), GuideChannelLanguages.UNKNOWN to guideLanguageLabel(GuideChannelLanguages.UNKNOWN)) + names
                com.nuvio.tv.ui.screens.settings.SettingsGroupCard {
                    choices.forEach { (code, name) ->
                        key(code) {
                            choice(name, code == filters.language) {
                                state.update(filters.copy(languages = if (code.isEmpty()) emptySet() else setOf(code)))
                                onBack()
                            }
                        }
                    }
                }
            }
            GuideGearPage.LISTINGS -> {
                note(stringResource(R.string.livetv_guide_filter_listings_help))
                com.nuvio.tv.ui.screens.settings.SettingsGroupCard {
                    GuideListings.entries.forEach { option ->
                        choice(guideListingsLabel(option), option == filters.listings) {
                            state.update(filters.copy(listings = option))
                            onBack()
                        }
                    }
                }
            }
            else -> {
                com.nuvio.tv.ui.screens.settings.SettingsGroupCard {
                    com.nuvio.tv.ui.screens.settings.SettingsActionRow(
                        title = stringResource(R.string.livetv_guide_filter_language),
                        value = if (filters.languages.size > 1) "${filters.languages.size} picked" else guideLanguageLabel(filters.language),
                        onClick = { onOpen(GuideGearPage.LANGUAGE) },
                        modifier = Modifier.focusRequester(languageRow)
                    )
                    if (filters.languages.isNotEmpty() && filters.languages != setOf(GuideChannelLanguages.UNKNOWN)) {
                        com.nuvio.tv.ui.screens.settings.SettingsToggleRow(
                            title = stringResource(R.string.livetv_guide_filter_include_unknown),
                            subtitle = null,
                            checked = filters.includeUnknown,
                            onToggle = { state.update(filters.copy(includeUnknown = !filters.includeUnknown)) }
                        )
                    }
                    com.nuvio.tv.ui.screens.settings.SettingsActionRow(
                        title = stringResource(R.string.livetv_guide_filter_listings),
                        value = guideListingsLabel(filters.listings),
                        onClick = { onOpen(GuideGearPage.LISTINGS) },
                        modifier = Modifier.focusRequester(listingsRow)
                    )
                }
                if (filters.listings != GuideListings.ALL && coverage.listingByKey == null) {
                    note(guideFilterMessage(filters, coverage))
                }
                if (filters.active) com.nuvio.tv.ui.screens.settings.SettingsGroupCard {
                    com.nuvio.tv.ui.screens.settings.SettingsActionRow(
                        title = stringResource(R.string.livetv_guide_filter_clear),
                        trailingIcon = null,
                        onClick = {
                            state.update(filters.cleared())
                            // The row goes away with the filters: keep the focus in the sheet.
                            runCatching { languageRow.requestFocus() }
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun guideFilterMessage(filters: GuideChannelFilters, coverage: GuideFilterCoverage): String = stringResource(
    when {
        filters.listings != GuideListings.ALL && coverage.checking -> R.string.livetv_guide_filter_checking
        filters.listings != GuideListings.ALL && coverage.listingByKey == null -> R.string.livetv_guide_filter_unavailable
        else -> R.string.livetv_guide_filter_empty
    }
)

@Composable
internal fun guideLanguageLabel(code: String): String = when (code) {
    "" -> stringResource(R.string.livetv_guide_filter_all)
    GuideChannelLanguages.UNKNOWN -> stringResource(R.string.livetv_guide_filter_unknown)
    else -> Locale.forLanguageTag(code).displayLanguage.replaceFirstChar { it.titlecase(Locale.getDefault()) }
}

@Composable
private fun guideListingsLabel(value: GuideListings): String = stringResource(when (value) {
    GuideListings.ALL -> R.string.livetv_guide_filter_all
    GuideListings.AVAILABLE -> R.string.livetv_guide_filter_has_listings
    GuideListings.MISSING -> R.string.livetv_guide_filter_no_listings
    GuideListings.PLACEHOLDER -> R.string.livetv_guide_filter_placeholder
})

/**
 * The small tag after the day above the channel list while Channel filters are on, so channels a
 * filter leaves out aren't mistaken for missing ones. Names the language when that's the only
 * filter, else just "Filtered". In the theme's highlight colors.
 */
@Composable
internal fun GuideFilteredTag(filters: GuideChannelFilters, scale: Float, modifier: Modifier = Modifier) {
    if (!filters.active) return
    val text = if (filters.listings == GuideListings.ALL) guideLanguageLabel(filters.language)
        else stringResource(R.string.livetv_guide_filtered)
    val color = com.nuvio.tv.ui.theme.NuvioTheme.colors.FocusRing
    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
            .background(com.nuvio.tv.ui.theme.NuvioTheme.colors.FocusBackground)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        androidx.compose.material3.Icon(
            androidx.compose.material.icons.Icons.Outlined.FilterAlt, contentDescription = null,
            tint = color, modifier = Modifier.size((12f * scale).dp)
        )
        androidx.compose.foundation.layout.Spacer(Modifier.width(3.dp))
        LiveText(text, color = color, size = (11f * scale).sp, weight = FontWeight.Bold, maxLines = 1)
    }
}
