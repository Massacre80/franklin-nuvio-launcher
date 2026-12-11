@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.addon

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinIconButton
import com.jio.franklin.ui.components.FranklinM3eSwitch
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.TvReorderList
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsDetailHeader
import com.nuvio.tv.ui.screens.settings.SettingsGroupCard
import com.nuvio.tv.ui.screens.settings.SettingsSectionLabel
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import com.nuvio.tv.ui.screens.settings.SettingsVerticalScrollIndicators
import kotlinx.coroutines.delay

/**
 * Settings › Sources › Home screen rows (Paper `04 · TV Settings`, Launcher Settings v3): the page
 * header pill, the options as one settings group, then every row Home can show as grouped
 * settings rows. OK on a row turns it on or off for Home; the handle at its end moves it.
 */
@Composable
fun CatalogOrderScreen(
    viewModel: CatalogOrderViewModel = hiltViewModel(),
    onBackPress: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    // Live TV fork: adding and changing Live TV / Sports rows.
    val rowsSetup: com.nuvio.tv.livetv.home.HomeRowsSetupViewModel = hiltViewModel()
    var addingRow by remember { mutableStateOf(false) }
    var editingRowId by remember { mutableStateOf<String?>(null) }
    val liveRows by rowsSetup.rows.collectAsState()
    val emptyRowIds by rowsSetup.emptyRowIds.collectAsState()
    val playlistNames by rowsSetup.playlistNames.collectAsState()
    if (addingRow) {
        com.nuvio.tv.livetv.home.AddHomeRowDialog(viewModel = rowsSetup, onDismiss = { addingRow = false })
    }
    editingRowId?.let { id ->
        val row = liveRows.firstOrNull { it.id == id }
        if (row == null) editingRowId = null
        else com.nuvio.tv.livetv.home.HomeRowOptionsDialog(row = row, viewModel = rowsSetup, onDismiss = { editingRowId = null })
    }
    val pinToMoveNotice = stringResource(R.string.catalog_order_pin_to_move_toast)
    var pinnedNoticeMessage by remember { mutableStateOf<String?>(null) }
    var pinnedNoticeNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(pinnedNoticeNonce) {
        if (pinnedNoticeMessage != null) {
            delay(3_000)
            pinnedNoticeMessage = null
        }
    }

    BackHandler(enabled = uiState.movingKey == null) {
        onBackPress()
    }

    val header: @Composable () -> Unit = {
        CatalogOrderHeader(
            followAddonsOrder = uiState.followAddonsOrder,
            movingKey = uiState.movingKey,
            onToggleFollowAddons = viewModel::toggleFollowAddonsOrder,
            playlistNames = playlistNames,
            onTogglePlaylistNames = { rowsSetup.setPlaylistNames(!playlistNames) },
            onAddRow = { addingRow = true },
            onBack = onBackPress,
            showRowsLabel = uiState.items.isNotEmpty() && !uiState.isLoading,
        )
    }
    val pagePadding = FranklinLayout.screenPadding(topBar = false)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FranklinTheme.colors.surface),
    ) {
        when {
            uiState.isLoading || uiState.items.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(pagePadding),
                ) {
                    header()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (uiState.isLoading) {
                            LoadingIndicator()
                        } else {
                            Text(
                                text = stringResource(R.string.catalog_order_empty),
                                style = FranklinTheme.typography.body,
                                color = FranklinTheme.colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            else -> {
                val reorderScrollState = rememberScrollState()
                val movingItem = uiState.movingKey?.let { movingKey ->
                    uiState.items.firstOrNull { it.key == movingKey }
                }
                val indexByKey = remember(uiState.items) {
                    uiState.items.withIndex().associate { (i, item) -> item.key to i }
                }
                val count = uiState.items.size
                Box(modifier = Modifier.fillMaxSize()) {
                TvReorderList(
                    items = uiState.items,
                    key = { it.key },
                    canMove = { it.canMove && uiState.movingKey == null },
                    movingKey = uiState.movingKey,
                    onStartMove = viewModel::enterMoveMode,
                    onMoveBy = viewModel::moveDuringDrag,
                    onConfirmMove = { viewModel.confirmMove() },
                    onCancelMove = { viewModel.cancelMove() },
                    modifier = Modifier.fillMaxSize(),
                    scrollState = reorderScrollState,
                    // Grouped settings rows: 2dp apart, the group's ends rounded.
                    rowSpacing = 2.dp,
                    contentPadding = pagePadding,
                    header = header,
                    useHeaderAwareBringIntoView = true,
                    scrollToTopOnEdgeItem = true,
                ) { item, isMoving, onStartMove, onConfirmMove ->
                    CatalogOrderRow(
                        item = item,
                        position = FranklinShapes.groupPosition(indexByKey[item.key] ?: 0, count),
                        isMoving = isMoving,
                        onStartMove = onStartMove,
                        onConfirmMove = onConfirmMove,
                        onPinnedMoveAttempt = {
                            pinnedNoticeMessage = pinToMoveNotice
                            pinnedNoticeNonce++
                        },
                        onToggleEnabled = { viewModel.toggleCatalogEnabled(item.disableKey) },
                        actionsEnabled = uiState.movingKey == null || isMoving,
                        onEdit = item.liveRow?.let { r -> { editingRowId = r.id } },
                        hiddenEmpty = item.liveRow?.id?.let { it in emptyRowIds } == true,
                    )
                }
                SettingsVerticalScrollIndicators(
                    state = reorderScrollState,
                    suppressBackward = movingItem != null && !movingItem.canMoveUp,
                    suppressForward = movingItem != null && !movingItem.canMoveDown,
                    forceBackward = movingItem?.canMoveUp == true,
                    forceForward = movingItem?.canMoveDown == true
                )
                }
            }
        }

        AnimatedVisibility(
            visible = pinnedNoticeMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(pagePadding),
        ) {
            val visibleMessage = pinnedNoticeMessage ?: return@AnimatedVisibility
            Row(
                modifier = Modifier
                    .background(FranklinTheme.colors.surfaceContainerHigh, RoundedCornerShape(FranklinShapes.CardRadius))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = FranklinIcons.Lock,
                    contentDescription = null,
                    tint = FranklinTheme.colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = visibleMessage,
                    style = FranklinTheme.typography.body,
                    color = FranklinTheme.colors.onSurface,
                )
            }
        }
    }
}

/** The page header pill and the page's options (one settings group), above the rows. */
@Composable
private fun CatalogOrderHeader(
    followAddonsOrder: Boolean,
    movingKey: String?,
    onToggleFollowAddons: (Boolean) -> Unit,
    playlistNames: Boolean,
    onTogglePlaylistNames: () -> Unit,
    onAddRow: () -> Unit,
    onBack: () -> Unit,
    showRowsLabel: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(FranklinLayout.SectionGap)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.catalog_order_title),
            subtitle = stringResource(R.string.catalog_order_subtitle),
            onBack = onBack
        )
        SettingsGroupCard {
            SettingsToggleRow(
                title = stringResource(R.string.catalog_order_follow_addons),
                subtitle = stringResource(R.string.catalog_order_follow_addons_desc),
                checked = followAddonsOrder,
                enabled = movingKey == null,
                onToggle = { onToggleFollowAddons(!followAddonsOrder) }
            )
            // Live TV fork: naming rows with their playlist, and adding a Live TV / Sports row.
            SettingsToggleRow(
                title = stringResource(R.string.home_rows_playlist_names),
                subtitle = stringResource(R.string.home_rows_playlist_names_hint),
                checked = playlistNames,
                onToggle = onTogglePlaylistNames
            )
            SettingsActionRow(
                title = stringResource(R.string.home_rows_add_button),
                subtitle = stringResource(R.string.home_rows_add_button_hint),
                leadingIcon = FranklinIcons.Plus,
                enabled = movingKey == null,
                onClick = onAddRow
            )
        }
    }
    if (showRowsLabel) {
        SettingsSectionLabel(text = stringResource(R.string.catalog_order_rows_label))
    }
}

/**
 * One row Home can show: OK turns it on or off for Home (the switch), the handle moves it (or,
 * pinned to the top, says why it can't move). A Live TV / Sports row also has its options button.
 */
@Composable
private fun CatalogOrderRow(
    item: CatalogOrderItem,
    position: FranklinShapes.GroupPosition,
    isMoving: Boolean,
    onStartMove: () -> Unit,
    onConfirmMove: () -> Unit,
    onPinnedMoveAttempt: () -> Unit,
    onToggleEnabled: () -> Unit,
    actionsEnabled: Boolean,
    onEdit: (() -> Unit)? = null,
    /** Live TV fork: a row left off Home for now, having nothing to show. */
    hiddenEmpty: Boolean = false,
) {
    val live = item.liveRow
    val typeText = when (live?.kind) {
        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_SPORTS -> stringResource(R.string.home_rows_type_sports)
        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_CHANNELS -> stringResource(R.string.home_rows_type_live)
        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_VOD -> stringResource(R.string.home_rows_type_vod)
        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_DOWNLOADS,
        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_RECORDINGS -> stringResource(R.string.home_rows_section_saved)
        else -> item.typeLabel.toDisplayTypeLabel()
    }
    val source = if (item.isPinnedToTop) {
        "${item.addonName} · ${stringResource(R.string.catalog_order_pinned_to_top)}"
    } else when (live?.kind) {
        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_SPORTS -> stringResource(
            R.string.home_rows_desc_sports,
            stringResource(if (live.startingSoon) R.string.home_rows_pick_sports_all_hint else R.string.home_rows_type_sports),
            live.limit
        )
        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_CHANNELS -> stringResource(
            R.string.home_rows_desc_channels, stringResource(R.string.home_rows_type_live), live.limit
        )
        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_VOD -> stringResource(
            R.string.home_rows_desc_vod, stringResource(R.string.home_rows_type_vod), live.limit
        )
        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_DOWNLOADS -> stringResource(R.string.home_rows_pick_downloads_hint)
        com.nuvio.tv.livetv.home.HomeLiveRow.KIND_RECORDINGS -> stringResource(R.string.home_rows_pick_recordings_hint)
        else -> item.addonName
    }
    val status = when {
        item.isDisabled -> stringResource(R.string.catalog_order_disabled_on_home)
        hiddenEmpty -> stringResource(R.string.home_rows_hidden_empty)
        else -> null
    }
    val subtitle = listOfNotNull(source.takeIf { it.isNotBlank() }, status).joinToString(" · ")
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FranklinSettingRow(
            title = "${item.catalogName} - $typeText",
            subtitle = subtitle.ifBlank { null },
            position = position,
            onClick = { if (actionsEnabled && !isMoving) onToggleEnabled() },
            showChevron = false,
            trailingContent = { focused ->
                FranklinM3eSwitch(checked = !item.isDisabled, inverted = focused)
            },
            modifier = Modifier
                .weight(1f)
                .semantics {
                    role = Role.Switch
                    toggleableState = if (item.isDisabled) ToggleableState.Off else ToggleableState.On
                }
        )
        if (onEdit != null) {
            FranklinIconButton(
                icon = Icons.Default.Edit,
                contentDescription = stringResource(R.string.home_rows_edit),
                onClick = onEdit,
                enabled = actionsEnabled && !isMoving
            )
        }
        if (item.isPinnedToTop) {
            FranklinIconButton(
                icon = FranklinIcons.Lock,
                contentDescription = stringResource(R.string.catalog_order_pinned),
                onClick = onPinnedMoveAttempt,
                enabled = actionsEnabled
            )
        } else {
            FranklinIconButton(
                icon = if (isMoving) FranklinIcons.Check else Icons.Default.Reorder,
                contentDescription = stringResource(R.string.cd_reorder),
                onClick = if (isMoving) onConfirmMove else onStartMove,
                enabled = isMoving || (item.canMove && actionsEnabled)
            )
        }
    }
}

private fun String.toDisplayTypeLabel(): String {
    return replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase() else ch.toString()
    }
}
