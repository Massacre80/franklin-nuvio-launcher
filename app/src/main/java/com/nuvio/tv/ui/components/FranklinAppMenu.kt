package com.nuvio.tv.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.components.FranklinActionMenu
import com.jio.franklin.ui.components.FranklinMenuAction
import com.jio.franklin.ui.icons.FranklinIcons
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppIconChooser
import com.nuvio.tv.core.apps.InstalledApp

/**
 * An app's hold-OK / context menu, anchored beside its tile using the shared core-ui
 * [FranklinActionMenu] component. Place inside the same `Box` as the tile so the tile is its
 * anchor; actions that are null are omitted, and Back closes it.
 */
@Composable
fun FranklinAppMenu(
    app: InstalledApp,
    canMove: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onSetOnHome: (Boolean) -> Unit,
    onAppInfo: () -> Unit,
    onRename: (String?) -> Unit,
    onMove: (() -> Unit)? = null,
    onUninstall: (() -> Unit)? = null,
    onSetHiddenOnPage: ((Boolean) -> Unit)? = null,
    iconChooser: AppIconChooser? = null,
) {
    var renaming by remember { mutableStateOf(false) }
    var choosingIcon by remember { mutableStateOf(false) }
    var choosingBackground by remember { mutableStateOf(false) }
    val subDialog = renaming || choosingIcon || choosingBackground
    if (renaming) RenameDialog(app = app, onSave = onRename, onDismiss = { renaming = false; onDismiss() })
    if (choosingIcon && iconChooser != null) AppIconChoiceDialog(app = app, chooser = iconChooser, onDismiss = { choosingIcon = false; onDismiss() })
    if (choosingBackground) AppBackgroundDialog(app = app, onDismiss = { choosingBackground = false; onDismiss() })
    if (subDialog) return

    val primarySection = buildList {
        add(
            FranklinMenuAction(
                label = stringResource(R.string.app_action_open),
                icon = Icons.Rounded.PlayArrow,
                onClick = onOpen,
            ),
        )
        add(
            FranklinMenuAction(
                label = stringResource(if (app.onHome) R.string.app_action_unpin_home else R.string.app_action_pin_home),
                icon = Icons.Rounded.PushPin,
                onClick = { onSetOnHome(!app.onHome) },
            ),
        )
        if (onMove != null && canMove) {
            add(
                FranklinMenuAction(
                    label = stringResource(R.string.app_action_move),
                    icon = Icons.Rounded.OpenWith,
                    onClick = onMove,
                ),
            )
        }
    }

    val customizeSection = buildList {
        add(
            FranklinMenuAction(
                label = stringResource(R.string.app_action_rename),
                icon = Icons.Rounded.Edit,
                keepsMenuOpen = true,
                onClick = { renaming = true },
            ),
        )
        if (iconChooser != null) {
            add(
                FranklinMenuAction(
                    label = stringResource(R.string.app_action_change_icon),
                    icon = FranklinIcons.Photos,
                    keepsMenuOpen = true,
                    onClick = { choosingIcon = true },
                ),
            )
            add(
                FranklinMenuAction(
                    label = stringResource(R.string.app_action_change_background),
                    icon = Icons.Rounded.Wallpaper,
                    keepsMenuOpen = true,
                    onClick = { choosingBackground = true },
                ),
            )
        }
        if (onSetHiddenOnPage != null) {
            add(
                FranklinMenuAction(
                    label = stringResource(if (app.hiddenOnPage) R.string.app_action_show_on_page else R.string.app_action_hide_from_page),
                    icon = if (app.hiddenOnPage) FranklinIcons.Eye else FranklinIcons.EyeOff,
                    onClick = { onSetHiddenOnPage(!app.hiddenOnPage) },
                ),
            )
        }
    }

    val systemSection = buildList {
        add(
            FranklinMenuAction(
                label = stringResource(R.string.app_action_info),
                icon = FranklinIcons.Info,
                onClick = onAppInfo,
            ),
        )
        if (onUninstall != null && app.removable) {
            add(
                FranklinMenuAction(
                    label = stringResource(R.string.app_action_uninstall),
                    icon = FranklinIcons.Delete,
                    destructive = true,
                    onClick = onUninstall,
                ),
            )
        }
    }

    FranklinActionMenu(
        sections = listOf(primarySection, customizeSection, systemSection),
        onDismiss = onDismiss,
        width = 232.dp,
    )
}
