package com.nuvio.tv.livetv.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinM3eSwitch
import com.jio.franklin.ui.components.FranklinTextField
import com.jio.franklin.ui.components.tvPointerClick
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.livetv.model.GuideChannelFilters
import com.nuvio.tv.livetv.model.GuideChannelLanguages

/*
 * The guide header's menus (Paper "03 · Home Launcher", Filters 01–03): a pill that opens a panel
 * under it. A submenu slides in inside the same panel (never a second popup); Back goes up one
 * page, then closes. Rows: 40dp, white when focused, a check box for "any of these" lists, a
 * chevron for a submenu, a switch for on/off.
 */

/** A header pill with a panel under it. [onBack] goes up a submenu page (false: none, so it closes). */
@Composable
internal fun GuideMenuPill(
    text: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    badge: Int = 0,
    selected: Boolean = false,
    onBack: () -> Boolean = { false },
    /** Set when the pill is the end of a connected group (More after the tabs): that group's shape. */
    position: com.jio.franklin.ui.theme.FranklinShapes.GroupPosition? = null,
    panel: @Composable () -> Unit,
) {
    val pillShape = remember(position) {
        position?.let { com.jio.franklin.ui.theme.FranklinShapes.connectedButton(it, GuideChipHeight) } ?: CircleShape
    }
    val colors = FranklinTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val anchorFocus = remember { FocusRequester() }
    var anchorWidth by remember { mutableIntStateOf(0) }
    // Set straight, like the text on it: fading it meant drawing the whole pill again (and the
    // header row around it) on every frame of the fade, each time the highlight moved along.
    val container = when {
        focused -> colors.primary
        selected || badge > 0 -> colors.surfaceContainerHighest
        else -> colors.surfaceContainerHigh
    }
    val content = if (focused) colors.onPrimary else colors.onSurface
    val chevronTurn by animateFloatAsState(if (expanded) 180f else 0f, label = "guideMenuChevron")
    var wasExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        // Closing hands focus back to the pill (the popup's window had it).
        if (wasExpanded && !expanded) runCatching { anchorFocus.requestFocus() }
        wasExpanded = expanded
    }
    Surface(
        onClick = { onExpandedChange(!expanded) },
        interactionSource = interactionSource,
        modifier = modifier
            .focusRequester(anchorFocus)
            .height(GuideChipHeight)
            .onSizeChanged { anchorWidth = it.width }
            .tvPointerClick(shape = pillShape) { onExpandedChange(!expanded) },
        shape = ClickableSurfaceDefaults.shape(shape = pillShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = container, focusedContainerColor = container, pressedContainerColor = container,
            contentColor = content, focusedContentColor = content, pressedContentColor = content
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (selected || badge > 0) Border(BorderStroke(1.dp, colors.outlineStrong)) else Border.None,
            focusedBorder = Border.None
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(
            Modifier.fillMaxHeight().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text,
                style = FranklinTheme.typography.buttonCompact,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp)
            )
            if (badge > 0) {
                Box(
                    Modifier
                        .size(18.dp)
                        .background(if (focused) colors.onPrimary else colors.primary, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        badge.toString(),
                        style = FranklinTheme.typography.monoTag,
                        color = if (focused) colors.primary else colors.onPrimary
                    )
                }
            }
            Icon(
                FranklinHugeIcons.ChevronDown,
                contentDescription = null,
                tint = if (focused) colors.onPrimary else colors.onSurfaceVariant,
                modifier = Modifier.size(13.dp).graphicsLayer { rotationZ = chevronTurn }
            )
        }
        if (expanded) {
            val density = LocalDensity.current
            val gap = with(density) { 6.dp.roundToPx() }
            val margin = with(density) { FranklinLayout.ScreenMarginHorizontal.roundToPx() }
            val position = remember(gap, margin) {
                object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize
                    ): IntOffset {
                        val maxX = windowSize.width - margin - popupContentSize.width
                        return IntOffset(anchorBounds.left.coerceAtMost(maxX).coerceAtLeast(margin.coerceAtMost(anchorBounds.left)), anchorBounds.bottom + gap)
                    }
                }
            }
            Popup(
                popupPositionProvider = position,
                onDismissRequest = { onExpandedChange(false) },
                // Back is ours: up a page first, then closed.
                properties = PopupProperties(focusable = true, dismissOnBackPress = false)
            ) {
                val shape = RoundedCornerShape(20.dp)
                Box(
                    Modifier
                        .width(maxOf(with(density) { anchorWidth.toDp() }, 340.dp))
                        .heightIn(max = 440.dp)
                        .background(colors.surfaceContainer, shape)
                        .border(BorderStroke(1.dp, colors.outline), shape)
                        .padding(8.dp)
                        .onPreviewKeyEvent { e ->
                            if (e.key == Key.Back || e.key == Key.Escape) {
                                if (e.type == KeyEventType.KeyUp && !onBack()) onExpandedChange(false)
                                true
                            } else false
                        }
                ) { panel() }
            }
        }
    }
}

/** Pages inside a header menu: slide forward into a submenu, back out of it. */
@Composable
internal fun <T> GuideMenuPages(page: T, depth: (T) -> Int, content: @Composable (T) -> Unit) {
    AnimatedContent(
        targetState = page,
        transitionSpec = {
            val forward = depth(targetState) > depth(initialState)
            (slideInHorizontally(tween(200)) { w -> if (forward) w / 3 else -w / 3 } + fadeIn(tween(200))) togetherWith
                (slideOutHorizontally(tween(200)) { w -> if (forward) -w / 3 else w / 3 } + fadeOut(tween(100)))
        },
        label = "guideMenuPage"
    ) { content(it) }
}

/** Puts the highlight on [requester] once the popup's window is there (a frame or two after it opens). */
@Composable
internal fun GuideMenuFocus(requester: FocusRequester, key: Any? = Unit) {
    LaunchedEffect(key) {
        repeat(8) {
            withFrameNanos { }
            if (runCatching { requester.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }
}

/**
 * One menu row. [checked] non-null: a check box ("any of these"). [chevron]: opens a submenu.
 * [switchOn] non-null: an on/off switch. [back]: a submenu's title row (OK goes back).
 */
@Composable
internal fun GuideMenuRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    checked: Boolean? = null,
    chevron: Boolean = false,
    switchOn: Boolean? = null,
    back: Boolean = false,
    destructive: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = FranklinTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    // Set straight, like the text on it (see GuideMenuPill).
    val container = if (focused) colors.primary else Color.Transparent
    val content = when {
        focused -> colors.onPrimary
        destructive -> colors.error
        else -> colors.onSurface
    }
    val muted = if (focused) colors.onPrimary.copy(alpha = 0.62f) else colors.onSurfaceVariant
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .tvPointerClick(shape = shape, onLongClick = onLongClick, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = container, focusedContainerColor = container, pressedContainerColor = container,
            contentColor = content, focusedContentColor = content, pressedContentColor = content
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Row(
            Modifier.fillMaxHeight().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (back) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, tint = content, modifier = Modifier.size(20.dp))
            }
            if (checked != null) GuideCheckBox(checked, focused)
            Text(
                title,
                style = if (back) FranklinTheme.typography.buttonCompact.copy(fontWeight = FontWeight.SemiBold)
                    else FranklinTheme.typography.buttonCompact,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (trailing != null) {
                Text(trailing, style = FranklinTheme.typography.monoTag, color = muted, maxLines = 1)
            }
            if (switchOn != null) FranklinM3eSwitch(checked = switchOn, inverted = focused)
            if (chevron) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = muted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun GuideCheckBox(checked: Boolean, focused: Boolean) {
    val colors = FranklinTheme.colors
    val fill = when {
        !checked -> Color.Transparent
        focused -> colors.onPrimary
        else -> colors.primary
    }
    val edge = if (focused) colors.onPrimary else colors.onSurfaceVariant
    Box(
        Modifier
            .size(18.dp)
            .background(fill, RoundedCornerShape(5.dp))
            .border(BorderStroke(1.5.dp, if (checked) fill else edge), RoundedCornerShape(5.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (checked) Icon(Icons.Default.Check, null, tint = if (focused) colors.primary else colors.onPrimary, modifier = Modifier.size(14.dp))
    }
}

/** A line across the panel between groups of rows. */
@Composable
internal fun GuideMenuDivider() {
    Box(
        Modifier
            .padding(vertical = 4.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(FranklinTheme.colors.outline)
    )
}

/** A search field at the top of a long list. */
@Composable
internal fun GuideMenuSearch(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    FranklinTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().padding(bottom = 4.dp),
        placeholder = "Search",
        leadingIcon = FranklinHugeIcons.Search,
        compact = true,
    )
}

/** A short note row (not focusable). */
@Composable
internal fun GuideMenuNote(text: String) {
    Text(
        text,
        style = FranklinTheme.typography.body,
        color = FranklinTheme.colors.onSurfaceMuted,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

// ------------------------------------------------------------------------------------- Filters

private enum class FilterMenuPage(val depth: Int) { MAIN(0), LANGUAGE(1), LOCATION(1), QUALITY(1), GROUPS(1), FAMILY(2) }

/** Filters 01/02: Clear filters, Language, Location, Quality, Groups (nested), Catch-up only. */
@Composable
internal fun GuideFiltersMenu(
    filters: GuideChannelFilters,
    facets: GuideFacetCounts,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onChange: (GuideChannelFilters) -> Unit,
    onGroupMenu: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var page by remember { mutableStateOf(FilterMenuPage.MAIN) }
    var from by remember { mutableStateOf<FilterMenuPage?>(null) }
    var family by remember { mutableStateOf("") }
    LaunchedEffect(expanded) { if (!expanded) { page = FilterMenuPage.MAIN; from = null } }
    fun up(): Boolean {
        val parent = when (page) {
            FilterMenuPage.MAIN -> return false
            FilterMenuPage.FAMILY -> FilterMenuPage.GROUPS
            else -> FilterMenuPage.MAIN
        }
        from = page; page = parent
        return true
    }
    fun open(p: FilterMenuPage) { from = null; page = p }
    GuideMenuPill(
        text = "Filters",
        badge = filters.count,
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        modifier = modifier,
        onBack = ::up
    ) {
        GuideMenuPages(page, { it.depth }) { shown ->
            when (shown) {
                FilterMenuPage.MAIN -> FiltersMainPage(filters, facets, from, onChange, ::open)
                FilterMenuPage.LANGUAGE -> FacetPage(
                    title = "Language", all = "All languages",
                    items = facets.languages.map { it.copy(label = languageName(it.key)) },
                    picked = filters.languages, onBack = { up() },
                    onPick = { onChange(filters.copy(languages = it)) }
                )
                FilterMenuPage.LOCATION -> FacetPage(
                    title = "Location", all = "Everywhere", items = facets.countries,
                    picked = filters.countries, onBack = { up() },
                    onPick = { onChange(filters.copy(countries = it)) }
                )
                FilterMenuPage.QUALITY -> FacetPage(
                    title = "Quality", all = "Any quality", items = facets.qualities,
                    picked = filters.qualities, onBack = { up() },
                    onPick = { onChange(filters.copy(qualities = it)) }
                )
                FilterMenuPage.GROUPS -> GroupFamiliesPage(facets, filters, from, family, onBack = { up() },
                    onOpenFamily = { family = it; open(FilterMenuPage.FAMILY) },
                    onChange = onChange, onGroupMenu = onGroupMenu)
                FilterMenuPage.FAMILY -> {
                    val f = facets.families.firstOrNull { it.key == family }
                    if (f == null) {
                        GuideMenuRow("Groups", onClick = { up() }, back = true)
                    } else FacetPage(
                        title = f.label.ifEmpty { "Other groups" },
                        all = "All of " + f.label.ifEmpty { "these" },
                        items = f.groups,
                        picked = filters.groups.intersect(f.groups.mapTo(HashSet()) { it.key }),
                        onBack = { up() },
                        allMeansEvery = true,
                        onPick = { inFamily ->
                            val mine = f.groups.mapTo(HashSet()) { it.key }
                            onChange(filters.copy(groups = filters.groups - mine + inFamily))
                        },
                        onLongClick = onGroupMenu
                    )
                }
            }
        }
    }
}

@Composable
private fun FiltersMainPage(
    filters: GuideChannelFilters,
    facets: GuideFacetCounts,
    from: FilterMenuPage?,
    onChange: (GuideChannelFilters) -> Unit,
    open: (FilterMenuPage) -> Unit,
) {
    val first = remember { FocusRequester() }
    val back = remember { FocusRequester() }
    GuideMenuFocus(if (from != null) back else first)
    fun summary(picked: Set<String>, label: (String) -> String): String = when (picked.size) {
        0 -> "All"
        1 -> label(picked.first())
        else -> "${picked.size} picked"
    }
    fun rowMod(p: FilterMenuPage, isFirst: Boolean): Modifier = when {
        from == p -> Modifier.focusRequester(back)
        isFirst && from == null -> Modifier.focusRequester(first)
        else -> Modifier
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (filters.active) {
            item {
                GuideMenuRow(
                    "Clear filters", trailing = "${filters.count} on",
                    onClick = { onChange(filters.cleared()) },
                    modifier = Modifier.focusRequester(first)
                )
            }
            item { GuideMenuDivider() }
        }
        val firstRow = !filters.active
        item {
            GuideMenuRow("Language", trailing = summary(filters.languages, ::languageName), chevron = true,
                onClick = { open(FilterMenuPage.LANGUAGE) }, modifier = rowMod(FilterMenuPage.LANGUAGE, firstRow))
        }
        if (facets.countries.isNotEmpty()) item {
            GuideMenuRow("Location", trailing = summary(filters.countries) { GuideFacets.countryLabel(it) }, chevron = true,
                onClick = { open(FilterMenuPage.LOCATION) }, modifier = rowMod(FilterMenuPage.LOCATION, false))
        }
        if (facets.qualities.isNotEmpty()) item {
            GuideMenuRow("Quality", trailing = summary(filters.qualities) { it }, chevron = true,
                onClick = { open(FilterMenuPage.QUALITY) }, modifier = rowMod(FilterMenuPage.QUALITY, false))
        }
        item {
            GuideMenuRow("Groups",
                trailing = if (filters.groups.isEmpty()) facets.groupCount.toString() else "${filters.groups.size} picked",
                chevron = true, onClick = { open(FilterMenuPage.GROUPS) }, modifier = rowMod(FilterMenuPage.GROUPS, false))
        }
        if (facets.catchup > 0 || filters.catchupOnly) {
            item { GuideMenuDivider() }
            item {
                GuideMenuRow("Catch-up only", trailing = facets.catchup.toString(), switchOn = filters.catchupOnly,
                    onClick = { onChange(filters.copy(catchupOnly = !filters.catchupOnly)) })
            }
        }
    }
}

/** A multi-select list: "All" first (nothing picked), then each choice with its channel count. */
@Composable
private fun FacetPage(
    title: String,
    all: String,
    items: List<GuideFacet>,
    picked: Set<String>,
    onBack: () -> Unit,
    onPick: (Set<String>) -> Unit,
    allMeansEvery: Boolean = false,
    onLongClick: ((String) -> Unit)? = null,
) {
    val first = remember { FocusRequester() }
    GuideMenuFocus(first)
    var query by remember { mutableStateOf("") }
    val shown = if (query.isBlank()) items else items.filter { it.label.contains(query.trim(), ignoreCase = true) }
    val everyKey = items.mapTo(HashSet()) { it.key }
    val allChecked = if (allMeansEvery) picked.isNotEmpty() && picked.containsAll(everyKey) else picked.isEmpty()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item { GuideMenuRow(title, onClick = onBack, back = true) }
        if (items.size > 10) item { GuideMenuSearch(query, { query = it }) }
        item {
            GuideMenuRow(
                all, checked = allChecked, trailing = items.sumOf { it.count }.toString(),
                onClick = { onPick(if (allMeansEvery && !allChecked) everyKey else emptySet()) },
                modifier = Modifier.focusRequester(first)
            )
        }
        item { GuideMenuDivider() }
        guideFacetRows(shown, picked, onPick, onLongClick)
        if (shown.isEmpty()) item { GuideMenuNote(if (items.isEmpty()) "Nothing to pick in these channels" else "No match") }
    }
}

private fun LazyListScope.guideFacetRows(
    shown: List<GuideFacet>,
    picked: Set<String>,
    onPick: (Set<String>) -> Unit,
    onLongClick: ((String) -> Unit)?,
) {
    items(shown.size, key = { "f:" + shown[it].key }, contentType = { "facet_row" }) { i ->
        val f = shown[i]
        val on = f.key in picked
        GuideMenuRow(
            f.label, checked = on, trailing = f.count.toString(),
            onClick = { onPick(if (on) picked - f.key else picked + f.key) },
            onLongClick = onLongClick?.let { l -> { l(f.key) } }
        )
    }
}

@Composable
private fun GroupFamiliesPage(
    facets: GuideFacetCounts,
    filters: GuideChannelFilters,
    from: FilterMenuPage?,
    lastFamily: String,
    onBack: () -> Unit,
    onOpenFamily: (String) -> Unit,
    onChange: (GuideChannelFilters) -> Unit,
    onGroupMenu: (String) -> Unit,
) {
    // Only one kind of group (no shared starts): its groups straight away.
    val single = facets.families.singleOrNull()
    if (single != null) {
        FacetPage(
            title = "Groups", all = "All groups", items = single.groups, picked = filters.groups, onBack = onBack,
            onPick = { onChange(filters.copy(groups = it)) }, onLongClick = onGroupMenu
        )
        return
    }
    val first = remember { FocusRequester() }
    val back = remember { FocusRequester() }
    GuideMenuFocus(if (from == FilterMenuPage.FAMILY) back else first)
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item { GuideMenuRow("Groups", onClick = onBack, back = true) }
        item { GuideMenuSearch(query, { query = it }) }
        if (q.isNotEmpty()) {
            // Searching: the groups themselves, from every family.
            val hits = facets.families.flatMap { it.groups }.filter { it.label.contains(q, ignoreCase = true) }
            guideFacetRows(hits, filters.groups, { onChange(filters.copy(groups = it)) }, onGroupMenu)
            if (hits.isEmpty()) item { GuideMenuNote("No match") }
        } else {
            item {
                GuideMenuRow(
                    "All groups", checked = filters.groups.isEmpty(), trailing = facets.groupCount.toString(),
                    onClick = { onChange(filters.copy(groups = emptySet())) },
                    modifier = Modifier.focusRequester(first)
                )
            }
            item { GuideMenuDivider() }
            items(facets.families.size, key = { "fam:" + facets.families[it].key }, contentType = { "family_row" }) { i ->
                val f = facets.families[i]
                val mine = f.groups.count { it.key in filters.groups }
                GuideMenuRow(
                    f.label.ifEmpty { "Other groups" },
                    trailing = if (mine > 0) "$mine of ${f.groups.size}" else f.groups.size.toString(),
                    chevron = true,
                    onClick = { onOpenFamily(f.key) },
                    modifier = if (f.key == lastFamily) Modifier.focusRequester(back) else Modifier
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------- More

/** One entry in the More menu: a category, or a group that isn't a tab (Recently watched, your own). */
internal data class GuideMoreEntry(val key: String, val label: String, val count: Int?, val selected: Boolean, val groupId: String? = null)

/** Filters 03: the categories that aren't tabs (with search), and Edit tabs at the bottom. */
@Composable
internal fun GuideMoreMenu(
    label: String,
    entries: List<GuideMoreEntry>,
    selected: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onPick: (GuideMoreEntry) -> Unit,
    onEditTabs: () -> Unit,
    onGroupMenu: (String) -> Unit,
    modifier: Modifier = Modifier,
    position: com.jio.franklin.ui.theme.FranklinShapes.GroupPosition? = null,
) {
    GuideMenuPill(
        text = label, selected = selected, expanded = expanded,
        onExpandedChange = onExpandedChange, modifier = modifier, position = position
    ) {
        val first = remember { FocusRequester() }
        GuideMenuFocus(first)
        var query by remember { mutableStateOf("") }
        val shown = if (query.isBlank()) entries else entries.filter { it.label.contains(query.trim(), ignoreCase = true) }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (entries.size > 8) item { GuideMenuSearch(query, { query = it }) }
            items(shown.size, key = { "m:" + shown[it].key }, contentType = { "more_row" }) { i ->
                val e = shown[i]
                GuideMenuRow(
                    e.label,
                    trailing = if (e.selected) null else e.count?.toString(),
                    checked = null,
                    switchOn = null,
                    chevron = false,
                    onClick = { onPick(e); onExpandedChange(false) },
                    onLongClick = e.groupId?.let { id -> { onExpandedChange(false); onGroupMenu(id) } },
                    modifier = if (i == 0) Modifier.focusRequester(first) else Modifier
                )
            }
            if (shown.isEmpty()) item { GuideMenuNote(if (entries.isEmpty()) "Every category is a tab" else "No match") }
            item { GuideMenuDivider() }
            item {
                GuideMenuRow(
                    "Edit tabs", chevron = true,
                    onClick = { onExpandedChange(false); onEditTabs() },
                    modifier = if (shown.isEmpty()) Modifier.focusRequester(first) else Modifier
                )
            }
        }
    }
}

private fun languageName(code: String): String = when (code) {
    "" -> "All"
    GuideChannelLanguages.UNKNOWN -> "No language tag"
    else -> java.util.Locale.forLanguageTag(code).displayLanguage
        .replaceFirstChar { it.titlecase(java.util.Locale.getDefault()) }.ifEmpty { code }
}

// ---------------------------------------------------------------------------------------- Tabs

/** A category tab in the guide header: All, Favorites, or a category ("cat:<key>"). */
internal data class GuideTab(val key: String, val label: String, val selected: Boolean, val count: Int? = null)

/**
 * Dynamic space-aware header row: measures [trailing] (count, search, guide actions) and
 * [afterTabs] (Filters) first, reserves at least [minGap] of clean breathing room before
 * [trailing], fits only as many full unclipped [tabs] as comfortably fit inside the remaining
 * budget, and automatically folds any tabs that don't fit into [groupEnd] (More ▾).
 *
 * [selectedModifier] goes on the chosen visible tab (Up from the channels lands there); when a
 * selected tab overflows into [groupEnd], [groupEnd] receives it in `overflowTabs` so it takes
 * focus/selection cleanly.
 */
@Composable
internal fun GuideTabsBar(
    tabs: List<GuideTab>,
    onSelect: (GuideTab) -> Unit,
    modifier: Modifier = Modifier,
    chipModifier: Modifier = Modifier,
    selectedModifier: Modifier = Modifier,
    minGap: Dp = 24.dp,
    /** Label shown on the More pill for a given overflow list (used for exact width measurement without mounting popups). */
    moreLabel: (List<GuideTab>) -> String = { overflow -> overflow.firstOrNull { it.selected }?.label ?: "More" },
    /** The last piece of the tabs' connected group (More), given its group position and any overflowed tabs. */
    groupEnd: (@Composable (com.jio.franklin.ui.theme.FranklinShapes.GroupPosition, List<GuideTab>) -> Unit)? = null,
    afterTabs: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    trailing: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
) {
    val groupGap = com.jio.franklin.ui.theme.FranklinShapes.GroupGap
    val afterTabsGap = 8.dp
    SubcomposeLayout(modifier = modifier.fillMaxWidth()) { constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val minGapPx = minGap.roundToPx()
        val afterTabsGapPx = afterTabsGap.roundToPx()
        val groupGapPx = groupGap.roundToPx()

        // 1. Measure right-side trailing controls (count, search, guide actions).
        val trailingPlaceables = subcompose("trailing") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = trailing
            )
        }.map { it.measure(loose) }
        val trailingW = trailingPlaceables.sumOf { it.width }
        val trailingH = trailingPlaceables.maxOfOrNull { it.height } ?: 0

        // 2. Measure afterTabs (Filters ▾).
        val afterPlaceables = subcompose("afterTabs") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = afterTabs
            )
        }.map { it.measure(loose) }
        val afterW = afterPlaceables.sumOf { it.width }
        val afterH = afterPlaceables.maxOfOrNull { it.height } ?: 0
        val afterSep = if (afterW > 0) afterTabsGapPx else 0

        val totalW = constraints.maxWidth
        val tabsBudget = (totalW - trailingW - minGapPx - afterW - afterSep).coerceAtLeast(0)

        // 3. Probe natural widths of every candidate tab and the baseline More pill (lightweight, no Popup/FocusRequester).
        val probeTabWidths = if (tabs.isEmpty()) IntArray(0) else {
            subcompose("probeTabs") {
                tabs.forEach { tab ->
                    Row(
                        Modifier.height(GuideChipHeight).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tab.label, style = FranklinTheme.typography.buttonCompact, maxLines = 1)
                    }
                }
            }.map { it.measure(loose).width }.toIntArray()
        }
        fun measureMorePillWidth(slotKey: String, label: String): Int =
            subcompose(slotKey) {
                Row(
                    Modifier.height(GuideChipHeight).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(label, style = FranklinTheme.typography.buttonCompact, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
                    Spacer(Modifier.size(13.dp))
                }
            }.sumOf { it.measure(loose).width }

        val baseMoreWidth = if (groupEnd == null) 0 else measureMorePillWidth("probeMore", moreLabel(emptyList()))

        // 4. Fit as many tabs as fit cleanly within tabsBudget (always keeping tab 0 = "All" when present).
        var visibleCount = if (tabs.isEmpty()) 0 else 1
        var usedW = if (visibleCount > 0) probeTabWidths[0] else 0
        val reservedMore = if (groupEnd != null) baseMoreWidth + groupGapPx else 0
        for (i in 1 until tabs.size) {
            val candidateW = usedW + groupGapPx + probeTabWidths[i]
            if (candidateW + reservedMore <= tabsBudget) {
                usedW = candidateW
                visibleCount = i + 1
            } else {
                break
            }
        }

        // 5. Re-check if an overflowed selected tab widens the More pill beyond tabsBudget; pop tabs until it fits.
        var overflow = if (visibleCount < tabs.size) tabs.subList(visibleCount, tabs.size) else emptyList()
        if (groupEnd != null && overflow.any { it.selected } && visibleCount > 1) {
            var pass = 0
            while (visibleCount > 1) {
                val actualMoreW = measureMorePillWidth("probeMoreSel_${pass++}", moreLabel(overflow))
                val groupW = usedW + groupGapPx + actualMoreW
                if (groupW <= tabsBudget) break
                visibleCount--
                usedW -= (probeTabWidths[visibleCount] + groupGapPx)
                overflow = tabs.subList(visibleCount, tabs.size)
            }
        }

        val visibleTabs = if (visibleCount > 0) tabs.subList(0, visibleCount) else emptyList()
        val pieces = visibleTabs.size + (if (groupEnd != null) 1 else 0)

        // 6. Compose final left tabs group (connected pills + More ▾) with exact GroupPositions.
        val groupPlaceables = if (pieces == 0) emptyList() else {
            subcompose("tabsGroup") {
                com.jio.franklin.ui.components.FranklinButtonGroup {
                    visibleTabs.forEachIndexed { index, tab ->
                        com.jio.franklin.ui.components.FranklinConnectedButton(
                            text = tab.label,
                            position = com.jio.franklin.ui.theme.FranklinShapes.groupPosition(index, pieces),
                            selected = tab.selected,
                            size = com.jio.franklin.ui.components.FranklinButtonSize.Compact,
                            height = GuideChipHeight,
                            onClick = { onSelect(tab) },
                            modifier = chipModifier.then(if (tab.selected) selectedModifier else Modifier)
                        )
                    }
                    groupEnd?.invoke(
                        com.jio.franklin.ui.theme.FranklinShapes.groupPosition(pieces - 1, pieces),
                        overflow
                    )
                }
            }.map { it.measure(loose) }
        }
        val groupW = groupPlaceables.sumOf { it.width }
        val groupH = groupPlaceables.maxOfOrNull { it.height } ?: 0

        val rowH = maxOf(groupH, afterH, trailingH)
        layout(totalW, rowH) {
            var x = 0
            groupPlaceables.forEach { p ->
                p.placeRelative(x, (rowH - p.height) / 2)
                x += p.width
            }
            if (afterPlaceables.isNotEmpty()) {
                if (x > 0) x += afterTabsGapPx
                afterPlaceables.forEach { p ->
                    p.placeRelative(x, (rowH - p.height) / 2)
                    x += p.width
                }
            }
            var rx = (totalW - trailingW).coerceAtLeast(x)
            trailingPlaceables.forEach { p ->
                p.placeRelative(rx, (rowH - p.height) / 2)
                rx += p.width
            }
        }
    }
}
