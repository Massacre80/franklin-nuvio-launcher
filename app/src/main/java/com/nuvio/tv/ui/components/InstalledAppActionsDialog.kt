@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinDialog
import com.jio.franklin.ui.components.FranklinInitialFocusEffect
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinTextField
import com.jio.franklin.ui.theme.FranklinShapes
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.InstalledApp
import com.nuvio.tv.ui.theme.NuvioTheme

private data class AppActionRow(
    val title: String,
    val icon: ImageVector,
    val showChevron: Boolean = false,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Long-press on an app: open it, move it (the Apps page and the Home row share one order; "Move" picks
 * the app up and the D-pad carries it, like Projectivy), or see its system page (Uninstall, Force stop).
 */
@Composable
fun InstalledAppActionsDialog(
    app: InstalledApp,
    canMove: Boolean,
    onOpen: () -> Unit,
    /** Picks the app up: the D-pad then carries it, OK drops it (see AppMoveMode). Null: no Move button (side menu). */
    onMove: (() -> Unit)?,
    onAppInfo: () -> Unit,
    onRename: (String?) -> Unit,
    /** When given, a "Change icon" button opens the icon picker for this app. */
    iconChooser: com.nuvio.tv.core.apps.AppIconChooser? = null,
    /** When given, a button hides this app from the Home row (or shows it there again, when it is hidden). */
    onSetHidden: ((Boolean) -> Unit)? = null,
    /** When given, a button hides this app from the Apps page (or shows it there again). It stays in the gear panel's Apps. */
    onSetHiddenOnPage: ((Boolean) -> Unit)? = null,
    /** When given, a button pins this app to the side menu (or unpins it). */
    onSetPinned: ((Boolean) -> Unit)? = null,
    /** When given, a button pins this app to Home's "Pinned Apps" row (or unpins it). */
    onSetOnHome: ((Boolean) -> Unit)? = null,
    /** When given (and the app can be removed), an Uninstall button asks Android to uninstall it. */
    onUninstall: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    /** Home was pressed: close this and whatever opened it. */
    onHome: () -> Unit = onDismiss
) {
    val first = remember { FocusRequester() }
    var renaming by remember { mutableStateOf(false) }
    var choosingIcon by remember { mutableStateOf(false) }
    var choosingBackground by remember { mutableStateOf(false) }

    if (renaming) RenameDialog(app = app, onSave = onRename, onDismiss = { renaming = false })
    if (choosingIcon && iconChooser != null) {
        AppIconChoiceDialog(app = app, chooser = iconChooser, onDismiss = { choosingIcon = false })
    }
    if (choosingBackground) AppBackgroundDialog(app = app, onDismiss = { choosingBackground = false })

    val openLabel = stringResource(R.string.app_action_open)
    val pinHomeLabel = stringResource(if (app.onHome) R.string.app_action_unpin_home else R.string.app_action_pin_home)
    val moveLabel = stringResource(R.string.app_action_move)
    val renameLabel = stringResource(R.string.app_action_rename)
    val iconLabel = stringResource(R.string.app_action_change_icon)
    val bgLabel = stringResource(R.string.app_action_change_background)
    val hiddenHomeLabel = stringResource(if (app.hidden) R.string.app_action_show_on_home else R.string.app_action_hide_from_home)
    val hiddenPageLabel = stringResource(if (app.hiddenOnPage) R.string.app_action_show_on_page else R.string.app_action_hide_from_page)
    val pinMenuLabel = stringResource(if (app.pinned) R.string.app_action_unpin_from_menu else R.string.app_action_pin_to_menu)
    val uninstallLabel = stringResource(R.string.app_action_uninstall)
    val infoLabel = stringResource(R.string.app_action_info)

    val rows = buildList {
        add(AppActionRow(openLabel, Icons.Default.PlayArrow, onClick = { onDismiss(); onOpen() }))
        if (onSetOnHome != null) {
            add(AppActionRow(pinHomeLabel, Icons.Default.PushPin, onClick = { onDismiss(); onSetOnHome(!app.onHome) }))
        }
        if (onMove != null) {
            add(AppActionRow(moveLabel, Icons.Default.OpenWith, enabled = canMove, onClick = { onDismiss(); onMove() }))
        }
        add(AppActionRow(renameLabel, Icons.Default.Edit, onClick = { renaming = true }))
        if (iconChooser != null) {
            add(AppActionRow(iconLabel, Icons.Default.Image, showChevron = true, onClick = { choosingIcon = true }))
            add(AppActionRow(bgLabel, Icons.Default.Wallpaper, showChevron = true, onClick = { choosingBackground = true }))
        }
        if (onSetHidden != null) {
            add(
                AppActionRow(
                    hiddenHomeLabel,
                    if (app.hidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    onClick = { onDismiss(); onSetHidden(!app.hidden) },
                ),
            )
        }
        if (onSetHiddenOnPage != null) {
            add(AppActionRow(hiddenPageLabel, Icons.Default.Apps, onClick = { onDismiss(); onSetHiddenOnPage(!app.hiddenOnPage) }))
        }
        if (onSetPinned != null) {
            add(AppActionRow(pinMenuLabel, Icons.Default.PushPin, onClick = { onDismiss(); onSetPinned(!app.pinned) }))
        }
        if (onUninstall != null && app.removable) {
            add(AppActionRow(uninstallLabel, Icons.Default.Delete, destructive = true, onClick = { onDismiss(); onUninstall() }))
        }
        add(AppActionRow(infoLabel, Icons.Default.Info, onClick = { onDismiss(); onAppInfo() }))
    }

    FranklinDialog(
        onDismiss = onDismiss,
        title = app.label,
        subtitle = stringResource(R.string.app_menu_overline),
        width = 420.dp,
        contentInset = 0.dp,
    ) {
        FranklinInitialFocusEffect(requester = first, enabled = rows.isNotEmpty())
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .onPreviewKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    if (native.keyCode == AndroidKeyEvent.KEYCODE_HOME) {
                        if (native.action == AndroidKeyEvent.ACTION_UP) onHome()
                        return@onPreviewKeyEvent true
                    }
                    false
                },
            verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
        ) {
            rows.forEachIndexed { index, row ->
                FranklinSettingRow(
                    title = row.title,
                    leadingIcon = row.icon,
                    showChevron = row.showChevron,
                    enabled = row.enabled,
                    destructive = row.destructive,
                    position = FranklinShapes.groupPosition(index, rows.size),
                    onClick = row.onClick,
                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                )
            }
        }
    }
}

/** The colours of those buttons, for the other dialogs of the Apps menus. */
@Composable
internal fun appMenuButtonColors() = ButtonDefaults.colors(
    containerColor = NuvioTheme.colors.BackgroundCard,
    contentColor = NuvioTheme.colors.TextPrimary
)

/** Rename: a text box prefilled with the current name; Save keeps it, Reset goes back to the app's own name. */
@Composable
internal fun RenameDialog(app: InstalledApp, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(app.label) }
    val field = remember { FocusRequester() }
    FranklinDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.app_rename_title),
        width = 460.dp,
    ) {
        FranklinInitialFocusEffect(requester = field)
        FranklinTextField(
            value = text,
            onValueChange = { text = it.take(40) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSave(text); onDismiss() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(field),
        )
        FranklinButtonGroup(modifier = Modifier.fillMaxWidth()) {
            FranklinConnectedButton(
                text = stringResource(R.string.app_rename_reset),
                leadingIcon = Icons.Default.Restore,
                position = FranklinShapes.GroupPosition.First,
                onClick = { onSave(null); onDismiss() },
                modifier = Modifier.weight(1f),
            )
            FranklinConnectedButton(
                text = stringResource(R.string.app_rename_save),
                leadingIcon = Icons.Default.Check,
                position = FranklinShapes.GroupPosition.Last,
                selected = true,
                onClick = { onSave(text); onDismiss() },
                modifier = Modifier.weight(1f),
            )
        }
    }
}
