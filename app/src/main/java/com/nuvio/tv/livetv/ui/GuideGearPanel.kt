package com.nuvio.tv.livetv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.livetv.model.LiveTvSettings
import kotlinx.coroutines.delay

/**
 * The guide's ⚙ (Paper `04 · TV Settings`, System · 01 Side Sheet): a solid side sheet over the
 * whole screen (top bar and preview window included), the guide left visible so it changes as you
 * flip the switches. The options are the settings pages' own grouped rows and switches.
 */
/** The ⚙ sheet's pages. A submenu slides in inside the sheet (never a separate popup); Back goes up one. */
internal enum class GuideGearPage(val depth: Int) {
    MAIN(0), FILTERS(1), TABS(1), LANGUAGE(2), LISTINGS(2);
    val parent: GuideGearPage? get() = when (this) { MAIN -> null; FILTERS, TABS -> MAIN; LANGUAGE, LISTINGS -> FILTERS }
}

@Composable
internal fun GuideGearPanel(
    settings: LiveTvSettings,
    onChange: ((LiveTvSettings) -> LiveTvSettings) -> Unit,
    filterState: GuideFilterSession,
    favoritesTab: Boolean,
    onSettings: () -> Unit,
    onDismiss: () -> Unit,
    startPage: GuideGearPage = GuideGearPage.MAIN
) {
    val first = remember { FocusRequester() }
    val filtersRow = remember { FocusRequester() }
    val tabsRow = remember { FocusRequester() }
    var page by remember { androidx.compose.runtime.mutableStateOf(startPage) }
    // The page Back came from, so the row that opened it gets the focus again.
    var from by remember { androidx.compose.runtime.mutableStateOf<GuideGearPage?>(null) }
    fun open(p: GuideGearPage) { from = null; page = p }
    fun up() { val parent = page.parent ?: return; from = page; page = parent }
    val channelFilters by filterState.selection.collectAsState()
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { if (page == GuideGearPage.MAIN) onDismiss() else up() },
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // No dimming: the point of the sheet is watching the guide change behind it.
        val dialogWindow = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        androidx.compose.runtime.SideEffect { dialogWindow?.setDimAmount(0f) }
        val colors = com.jio.franklin.ui.theme.FranklinTheme.colors
        val sheetShape = RoundedCornerShape(28.dp)
        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.CenterEnd) {
            Column(
                Modifier
                    .width(400.dp)
                    .fillMaxHeight()
                    .clip(sheetShape)
                    .background(colors.surface)
                    .border(1.dp, colors.outline, sheetShape)
                    .focusGroup()
                    .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (page == GuideGearPage.MAIN) {
                    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        androidx.tv.material3.Text(
                            "Guide display",
                            style = com.jio.franklin.ui.theme.FranklinTheme.typography.headline,
                            color = colors.onSurface
                        )
                        androidx.tv.material3.Text(
                            "The guide changes as you go",
                            style = com.jio.franklin.ui.theme.FranklinTheme.typography.body,
                            color = colors.onSurfaceVariant
                        )
                    }
                } else {
                    // A submenu's title, with the back arrow (Back goes up one page).
                    Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.tv.material3.Icon(
                            androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = null,
                            tint = colors.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        androidx.tv.material3.Text(
                            guideGearPageTitle(page),
                            style = com.jio.franklin.ui.theme.FranklinTheme.typography.headline,
                            color = colors.onSurface
                        )
                    }
                }
                androidx.compose.animation.AnimatedContent(
                    targetState = page,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = {
                        val forward = targetState.depth > initialState.depth
                        val t = 220
                        (androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(t)) { w -> if (forward) w / 3 else -w / 3 } +
                            androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(t))) togetherWith
                            (androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(t)) { w -> if (forward) -w / 3 else w / 3 } +
                                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(t / 2)))
                    },
                    label = "guideGearPage"
                ) { shown ->
                    if (shown == GuideGearPage.TABS) {
                        val facets by filterState.facets.collectAsState()
                        GuideCategoryTabsPage(settings, onChange, facets.categories, favoritesTab)
                        return@AnimatedContent
                    }
                    if (shown != GuideGearPage.MAIN) {
                        GuideFilterPages(shown, filterState, from, onOpen = { open(it) }, onBack = { up() })
                        return@AnimatedContent
                    }
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LaunchedEffect(Unit) {
                            delay(60)
                            runCatching { (when (from) { GuideGearPage.FILTERS -> filtersRow; GuideGearPage.TABS -> tabsRow; else -> first }).requestFocus() }
                        }
                val hidden = BarPart.parse(settings.guideInfoHidden)
                fun flip(key: String) = onChange {
                    val cur = BarPart.parse(it.guideInfoHidden)
                    it.copy(guideInfoHidden = BarPart.join(if (key in cur) cur - key else cur + key))
                }
                @Composable
                fun part(key: String, title: String, note: String? = null) =
                    com.nuvio.tv.ui.screens.settings.SettingsToggleRow(
                        title = title, subtitle = note, checked = key !in hidden, onToggle = { flip(key) }
                    )
                val darkness = when (settings.guideInfoBackground) {
                    "darker" -> androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.iptv_settings_standard)
                    "solid" -> androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.iptv_settings_darkest)
                    else -> androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.iptv_settings_lightest)
                }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    com.nuvio.tv.ui.screens.settings.SettingsGroupCard(title = "Info panel") {
                        com.nuvio.tv.ui.screens.settings.SettingsToggleRow(
                            title = "Show info panel", subtitle = "Off hides all of it",
                            checked = settings.showProgramDetails,
                            onToggle = { onChange { it.copy(showProgramDetails = !it.showProgramDetails) } },
                            modifier = Modifier.focusRequester(first)
                        )
                        com.nuvio.tv.ui.screens.settings.SettingsToggleRow(
                            title = "Poster", subtitle = "Off: channel logo",
                            checked = settings.showPosters,
                            onToggle = { onChange { it.copy(showPosters = !it.showPosters) } }
                        )
                        part(GuideInfoPart.CHANNEL, "Channel name & logo")
                        part(GuideInfoPart.TAGS, "Tags", "Live, catch-up")
                        part(GuideInfoPart.TITLE, "Show title")
                        part(GuideInfoPart.TIME, "Start – end time")
                        part(GuideInfoPart.LEFT, "Time left")
                        com.nuvio.tv.ui.screens.settings.SettingsToggleRow(
                            title = "Episode number", subtitle = null,
                            checked = settings.showEpisodeNumbers,
                            onToggle = { onChange { it.copy(showEpisodeNumbers = !it.showEpisodeNumbers) } }
                        )
                        part(GuideInfoPart.CATEGORY, "Category")
                        com.nuvio.tv.ui.screens.settings.SettingsToggleRow(
                            title = "Playlist name", subtitle = null,
                            checked = settings.showPlaylistInInfo,
                            onToggle = { onChange { it.copy(showPlaylistInInfo = !it.showPlaylistInInfo) } }
                        )
                        part(GuideInfoPart.PROGRESS, "Progress bar")
                        part(GuideInfoPart.DESCRIPTION, "Description")
                    }
                    com.nuvio.tv.ui.screens.settings.SettingsGroupCard(title = "Layout") {
                        com.nuvio.tv.ui.screens.settings.SettingsToggleRow(
                            title = "Preview window", subtitle = "Small live video",
                            checked = settings.showPreview,
                            onToggle = { onChange { it.copy(showPreview = !it.showPreview) } }
                        )
                        com.nuvio.tv.ui.screens.settings.SettingsToggleRow(
                            title = "Smaller top", subtitle = "More channels fit",
                            checked = settings.smallHeader,
                            onToggle = { onChange { it.copy(smallHeader = !it.smallHeader) } }
                        )
                        com.nuvio.tv.ui.screens.settings.SettingsToggleRow(
                            title = "24-hour clock", subtitle = null,
                            checked = settings.use24HourClock,
                            onToggle = { onChange { it.copy(use24HourClock = !it.use24HourClock) } }
                        )
                        com.nuvio.tv.ui.screens.settings.SettingsActionRow(
                            title = "Guide darkness", value = darkness, trailingIcon = null,
                            onClick = {
                                onChange { it.copy(guideInfoBackground = when (it.guideInfoBackground) { "standard" -> "darker"; "darker" -> "solid"; else -> "standard" }) }
                            }
                        )
                        com.nuvio.tv.ui.screens.settings.SettingsActionRow(
                            title = "Background color", subtitle = "Behind the guide and Sports",
                            value = GuideBackdrops.label(settings.guideBackdrop), trailingIcon = null,
                            onClick = { onChange { it.copy(guideBackdrop = GuideBackdrops.next(it.guideBackdrop)) } }
                        )
                    }
                }
                com.nuvio.tv.ui.screens.settings.SettingsGroupCard {
                    com.nuvio.tv.ui.screens.settings.SettingsActionRow(
                        title = "Category tabs",
                        subtitle = "What's beside All",
                        onClick = { open(GuideGearPage.TABS) },
                        modifier = Modifier.focusRequester(tabsRow)
                    )
                    com.nuvio.tv.ui.screens.settings.SettingsActionRow(
                        title = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.livetv_guide_filters),
                        value = if (channelFilters.active) "On" else null,
                        onClick = { open(GuideGearPage.FILTERS) },
                        modifier = Modifier.focusRequester(filtersRow)
                    )
                    com.nuvio.tv.ui.screens.settings.SettingsActionRow(
                        title = "All Live TV settings",
                        onClick = onSettings
                    )
                }
                    }
                }
            }
        }
    }
}

/**
 * The guide's small icon actions (multiview, recordings, ⚙) at the end of the channel-category
 * chips: same height, pill shape and focus fill (white) as the core-ui chips beside them.
 * OK opens; Down goes back to the channels ([onDown]).
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun GuideChipIconButton(
    label: String,
    modifier: Modifier,
    onOpen: () -> Unit,
    onDown: () -> Unit,
    icon: @Composable (tint: Color) -> Unit,
) {
    var focused by remember { androidx.compose.runtime.mutableStateOf(false) }
    val colors = com.jio.franklin.ui.theme.FranklinTheme.colors
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .size(GuideChipHeight)
            .clip(shape)
            .background(if (focused) colors.primary else colors.surfaceContainerHigh)
            .semantics { contentDescription = label }
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.key == Key.DirectionDown) {
                    if (e.type == KeyEventType.KeyDown) onDown()
                    true
                } else false
            }
            .combinedClickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onOpen
            ),
        contentAlignment = Alignment.Center
    ) {
        icon(if (focused) colors.onPrimary else colors.onSurfaceVariant)
    }
}

/** Height of the guide's channel-category chips (Paper Live TV: 28dp). */
internal val GuideChipHeight = com.jio.franklin.ui.components.FranklinButtonSize.Compact.height

/** The ⚙: OK opens the Guide display panel, Down goes back to the channels. */
@Composable
internal fun GuideGearButton(modifier: Modifier = Modifier, onOpen: () -> Unit, onDown: () -> Unit) {
    GuideChipIconButton("Guide display", modifier, onOpen, onDown) { tint ->
        androidx.tv.material3.Icon(
            androidx.compose.material.icons.Icons.Default.Settings,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
    }
}

/** Multiview. */
@Composable
internal fun GuideMultiviewButton(modifier: Modifier = Modifier, onOpen: () -> Unit, onDown: () -> Unit) {
    GuideChipIconButton("Multiview", modifier, onOpen, onDown) { tint ->
        androidx.compose.foundation.Canvas(Modifier.size(13.dp)) {
            val gap = 2.dp.toPx()
            val tile = (size.width - gap) / 2f
            for (row in 0..1) for (column in 0..1) {
                drawRect(tint, androidx.compose.ui.geometry.Offset(column * (tile + gap), row * (tile + gap)),
                    androidx.compose.ui.geometry.Size(tile, tile))
            }
        }
    }
}

/**
 * Recordings: what's recorded and set to record, and Schedule a Recording. A red dot while
 * something is recording.
 */
@Composable
internal fun GuideRecordingsButton(modifier: Modifier = Modifier, onOpen: () -> Unit, onDown: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val recorder = remember {
        runCatching {
            dagger.hilt.android.EntryPointAccessors.fromApplication(
                context.applicationContext, com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint::class.java
            ).liveTvRecorder()
        }.getOrNull()
    }
    val recordingNow = recorder?.recordings?.collectAsState()?.value.orEmpty()
        .any { it.status == com.nuvio.tv.livetv.record.RecordingStatus.RECORDING }
    GuideChipIconButton("Recordings", modifier, onOpen, onDown) { tint ->
        androidx.tv.material3.Icon(
            androidx.compose.material.icons.Icons.Default.RadioButtonChecked,
            contentDescription = null,
            tint = if (recordingNow) LIVE_RED else tint,
            modifier = Modifier.size(15.dp)
        )
    }
}
