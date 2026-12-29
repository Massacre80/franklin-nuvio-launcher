@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinDialog
import com.jio.franklin.ui.components.FranklinInitialFocusEffect
import com.jio.franklin.ui.components.FranklinSection
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppIconChooser
import com.nuvio.tv.core.apps.IconChoice
import com.nuvio.tv.core.apps.IconPackEntry
import com.nuvio.tv.core.apps.IconPackInfo
import com.nuvio.tv.core.apps.InstalledApp
import com.nuvio.tv.ui.input.Surface
import com.nuvio.tv.ui.screens.settings.PictureBrowserDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.launch

/**
 * "Change icon" for one app: follow the icon pack, use the app's own icon, pick an image from the in-app picture browser, or pick any
 * icon from an installed icon pack. From a pack's icons, the whole pack can also be made the pack for every app.
 */
@Composable
fun AppIconChoiceDialog(app: InstalledApp, chooser: AppIconChooser, onDismiss: () -> Unit) {
    var packs by remember { mutableStateOf<List<IconPackInfo>?>(null) }
    var openPack by remember { mutableStateOf<IconPackInfo?>(null) }
    LaunchedEffect(Unit) { packs = runCatching { chooser.loadPacks() }.getOrDefault(emptyList()) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showPictures by remember { mutableStateOf(false) }
    val chooseImage = { showPictures = true }

    FranklinDialog(
        onDismiss = { if (openPack != null) openPack = null else onDismiss() },
        title = openPack?.name ?: app.label,
        subtitle = stringResource(
            if (openPack != null) R.string.appearance_icon_pack_row_title else R.string.app_action_change_icon,
        ),
        width = 560.dp,
        contentInset = 0.dp,
    ) {
        Column(
            modifier = Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val pack = openPack
            if (pack == null) {
                PackList(
                    packs = packs,
                    onFollowPack = { chooser.choose(null); onDismiss() },
                    onSystemIcon = { chooser.choose(IconChoice.SYSTEM); onDismiss() },
                    onChooseImage = chooseImage,
                    onOpenPack = { openPack = it },
                )
            } else {
                PackIcons(
                    pack = pack,
                    chooser = chooser,
                    onPick = { drawable -> chooser.choose(IconChoice.fromPack(pack.packageName, drawable)); onDismiss() },
                    onUseForAll = { chooser.setGlobalPack(pack.packageName); onDismiss() },
                )
            }
        }
    }

    if (showPictures) {
        PictureBrowserDialog(
            title = stringResource(R.string.app_menu_icon_custom),
            onDismiss = { showPictures = false },
            onPicked = { uri ->
                showPictures = false
                scope.launch {
                    if (chooser.chooseImage(uri)) onDismiss()
                    else Toast.makeText(context, R.string.app_menu_icon_custom_failed, Toast.LENGTH_LONG).show()
                }
            },
        )
    }
}

@Composable
private fun ColumnScope.PackList(
    packs: List<IconPackInfo>?,
    onFollowPack: () -> Unit,
    onSystemIcon: () -> Unit,
    onChooseImage: () -> Unit,
    onOpenPack: (IconPackInfo) -> Unit,
) {
    val first = remember { FocusRequester() }
    FranklinInitialFocusEffect(requester = first)
    FranklinSection(title = "") {
        FranklinSettingRow(
            title = stringResource(R.string.app_menu_icon_default),
            leadingIcon = Icons.Default.Palette,
            showChevron = false,
            position = FranklinShapes.GroupPosition.First,
            onClick = onFollowPack,
            modifier = Modifier.focusRequester(first),
        )
        FranklinSettingRow(
            title = stringResource(R.string.app_menu_icon_system),
            leadingIcon = Icons.Default.Android,
            showChevron = false,
            position = FranklinShapes.GroupPosition.Middle,
            onClick = onSystemIcon,
        )
        FranklinSettingRow(
            title = stringResource(R.string.app_menu_icon_custom),
            leadingIcon = Icons.Default.Image,
            showChevron = true,
            position = FranklinShapes.GroupPosition.Last,
            onClick = onChooseImage,
        )
    }

    Text(
        text = stringResource(R.string.app_menu_icon_packs).uppercase(),
        style = FranklinTheme.typography.sectionTitle,
        color = FranklinTheme.colors.focusSurface,
        modifier = Modifier.padding(horizontal = 4.dp),
    )

    when {
        packs == null -> LoadingIndicator()
        packs.isEmpty() -> Text(
            text = stringResource(R.string.app_menu_no_icon_packs),
            style = MaterialTheme.typography.bodyMedium,
            color = NuvioTheme.colors.TextSecondary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        else -> LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
        ) {
            itemsIndexed(
                items = packs,
                key = { _, pack -> pack.packageName },
                contentType = { _, _ -> "icon_pack_row" },
            ) { index, pack ->
                FranklinSettingRow(
                    title = pack.name,
                    showChevron = true,
                    position = FranklinShapes.groupPosition(index, packs.size),
                    onClick = { onOpenPack(pack) },
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.PackIcons(
    pack: IconPackInfo,
    chooser: AppIconChooser,
    onPick: (String) -> Unit,
    onUseForAll: () -> Unit,
) {
    var icons by remember(pack.packageName) { mutableStateOf<List<IconPackEntry>?>(null) }
    LaunchedEffect(pack.packageName) { icons = runCatching { chooser.loadIcons(pack.packageName) }.getOrDefault(emptyList()) }

    FranklinSettingRow(
        title = stringResource(R.string.app_menu_apply_pack_to_all_short),
        leadingIcon = Icons.Default.DoneAll,
        showChevron = false,
        position = FranklinShapes.GroupPosition.Single,
        onClick = onUseForAll,
    )

    val loaded = icons
    val firstIcon = remember(pack.packageName) { FocusRequester() }
    when {
        loaded == null -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
        loaded.isEmpty() -> Text(
            text = stringResource(R.string.app_menu_no_icon_packs),
            style = MaterialTheme.typography.bodyMedium,
            color = NuvioTheme.colors.TextSecondary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        else -> {
            FranklinInitialFocusEffect(requester = firstIcon, key = pack.packageName)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(112.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(4.dp),
            ) {
                items(
                    count = loaded.size,
                    key = { loaded[it].drawableName },
                    contentType = { "icon_pack_tile" },
                ) { index ->
                    val entry = loaded[index]
                    Surface(
                        onClick = { onPick(entry.drawableName) },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.06f),
                            focusedContainerColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.25f),
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                        border = ClickableSurfaceDefaults.border(
                            focusedBorder = Border(BorderStroke(3.dp, NuvioTheme.colors.FocusRing), shape = RoundedCornerShape(10.dp)),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .then(if (index == 0) Modifier.focusRequester(firstIcon) else Modifier),
                    ) {
                        Box(Modifier.fillMaxWidth().height(72.dp).padding(6.dp), contentAlignment = Alignment.Center) {
                            Image(
                                bitmap = entry.icon,
                                contentDescription = entry.drawableName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(width = 100.dp, height = 60.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
