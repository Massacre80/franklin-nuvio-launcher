@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.player

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.keepLtr

import androidx.compose.foundation.background
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.input.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import com.nuvio.tv.ui.input.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.data.local.SubtitleStyleSettings
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R

private val StyleCardWidth = 220.dp
private val StyleCardHeight = 102.dp
private val StyleCardGap = NuvioTheme.spacing.md
private val StyleGridWidth = (StyleCardWidth * 3) + (StyleCardGap * 2)

@Composable
internal fun SubtitleStyleSidePanel(
    subtitleStyle: SubtitleStyleSettings,
    onEvent: (PlayerEvent) -> Unit,
    modifier: Modifier = Modifier,
    isStyleDisabledByLibass: Boolean = false,
    supportsAssStyleCustomization: Boolean = false,
    isEditingHdrStyle: Boolean = false
) {
    val firstItemFocusRequester = remember { FocusRequester() }
    val dispatchStyleEvent: (PlayerEvent) -> Unit = { event ->
        if (!isStyleDisabledByLibass) {
            onEvent(event)
        }
    }
    val disabledCardModifier = if (isStyleDisabledByLibass) {
        Modifier
            .alpha(0.35f)
            .focusGroup()
            .focusProperties {
                canFocus = false
                onEnter = { cancelFocusChange() }
            }
    } else {
        Modifier
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        try {
            firstItemFocusRequester.requestFocus()
        } catch (_: Exception) {
        }
    }

    Column(
        modifier = modifier
            .width(760.dp)
            .height(330.dp)
            .clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
            .background(FranklinTheme.colors.surfaceContainer)
            .padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.lg, top = 22.dp, bottom = 10.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            Row(
                modifier = Modifier.width(StyleGridWidth),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.subtitle_style_title),
                    style = PlayerType.body(16.sp, FontWeight.SemiBold, 20.sp),
                    color = FranklinTheme.colors.onSurface
                )
                if (supportsAssStyleCustomization) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.subtitle_style_customize_ass),
                            style = PlayerType.body(11.sp, FontWeight.Medium, 14.sp),
                            color = FranklinTheme.colors.onSurfaceVariant
                        )
                        SubtitleStyleToggleButton(
                            isEnabled = subtitleStyle.customizeAss,
                            onClick = { onEvent(PlayerEvent.OnSetSubtitleCustomizeAss(!subtitleStyle.customizeAss)) }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(StyleCardGap, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.Top
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                SubtitleStyleSection(
                    title = stringResource(R.string.subtitle_style_font_size),
                    modifier = Modifier
                        .width(StyleCardWidth)
                        .height(StyleCardHeight)
                ) {
                    SubtitleStyleSettingRow {
                        SubtitleStyleStepperButton(
                            icon = Icons.Default.Remove,
                            contentDescription = stringResource(R.string.cd_decrease),
                            onClick = { onEvent(PlayerEvent.OnSetSubtitleSize(subtitleStyle.size - 10)) },
                            modifier = Modifier.focusRequester(firstItemFocusRequester)
                        )
                        SubtitleStyleValueDisplay(text = "${subtitleStyle.size}%")
                        SubtitleStyleStepperButton(
                            icon = Icons.Default.Add,
                            contentDescription = stringResource(R.string.cd_increase),
                            onClick = { onEvent(PlayerEvent.OnSetSubtitleSize(subtitleStyle.size + 10)) }
                        )
                    }
                }
                SubtitleStyleSection(
                    title = stringResource(R.string.subtitle_style_bold),
                    modifier = Modifier
                        .width(StyleCardWidth)
                        .height(StyleCardHeight)
                        .then(disabledCardModifier)
                ) {
                    SubtitleStyleSettingRow(label = stringResource(R.string.subtitle_style_weight)) {
                        SubtitleStyleToggleButton(
                            isEnabled = subtitleStyle.bold,
                            onClick = { dispatchStyleEvent(PlayerEvent.OnSetSubtitleBold(!subtitleStyle.bold)) }
                        )
                    }
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                modifier = disabledCardModifier
            ) {
                SubtitleStyleSection(
                    title = if (isEditingHdrStyle) {
                        stringResource(R.string.subtitle_style_text_color_hdr)
                    } else {
                        stringResource(R.string.subtitle_style_text_color)
                    },
                    centerContent = false,
                    modifier = Modifier
                        .width(StyleCardWidth)
                        .height(140.dp)
                ) {
                    val currentAlphaPercent = (Color(subtitleStyle.textColor).alpha * 100f).roundToInt().coerceIn(0, 100)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                            SubtitleTextColorPresets.forEach { color ->
                                SubtitleStyleColorChip(
                                    color = color,
                                    isSelected = Color(subtitleStyle.textColor).copy(alpha = 1f).toArgb() == color.copy(alpha = 1f).toArgb(),
                                    onClick = {
                                        val currentAlpha = Color(subtitleStyle.textColor).alpha
                                        dispatchStyleEvent(PlayerEvent.OnSetSubtitleTextColor(color.copy(alpha = currentAlpha).toArgb()))
                                    }
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SubtitleStyleStepperButton(
                                icon = Icons.Default.Remove,
                                contentDescription = stringResource(R.string.cd_decrease),
                                onClick = {
                                    val newAlpha = (currentAlphaPercent - 10).coerceAtLeast(0) / 100f
                                    dispatchStyleEvent(PlayerEvent.OnSetSubtitleTextColor(Color(subtitleStyle.textColor).copy(alpha = newAlpha).toArgb()))
                                }
                            )
                            SubtitleStyleValueDisplay(text = "$currentAlphaPercent%")
                            SubtitleStyleStepperButton(
                                icon = Icons.Default.Add,
                                contentDescription = stringResource(R.string.cd_increase),
                                onClick = {
                                    val newAlpha = (currentAlphaPercent + 10).coerceAtMost(100) / 100f
                                    dispatchStyleEvent(PlayerEvent.OnSetSubtitleTextColor(Color(subtitleStyle.textColor).copy(alpha = newAlpha).toArgb()))
                                }
                            )
                        }
                    }
                }
                if (isEditingHdrStyle) {
                    SubtitleStyleSection(
                        title = stringResource(R.string.subtitle_style_brightness_hdr),
                        modifier = Modifier
                            .width(StyleCardWidth)
                            .height(StyleCardHeight)
                    ) {
                        SubtitleStyleSettingRow {
                            SubtitleStyleStepperButton(
                                icon = Icons.Default.Remove,
                                onClick = {
                                    dispatchStyleEvent(PlayerEvent.OnSetSubtitleHdrBrightness(subtitleStyle.hdrBrightness - 10))
                                }
                            )
                            SubtitleStyleValueDisplay(text = "${subtitleStyle.hdrBrightness}%")
                            SubtitleStyleStepperButton(
                                icon = Icons.Default.Add,
                                onClick = {
                                    dispatchStyleEvent(PlayerEvent.OnSetSubtitleHdrBrightness(subtitleStyle.hdrBrightness + 10))
                                }
                            )
                        }
                    }
                }
                SubtitleStyleSection(
                    title = stringResource(R.string.subtitle_style_outline),
                    centerContent = false,
                    modifier = Modifier
                        .width(StyleCardWidth)
                        .height(StyleCardHeight)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SubtitleStyleToggleButton(
                                isEnabled = subtitleStyle.outlineEnabled,
                                onClick = { dispatchStyleEvent(PlayerEvent.OnSetSubtitleOutlineEnabled(!subtitleStyle.outlineEnabled)) }
                            )
                            Text(
                                text = stringResource(R.string.subtitle_style_color),
                                style = PlayerType.body(11.sp, lineHeight = 14.sp),
                                color = FranklinTheme.colors.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                            SubtitleOutlineColorPresets.forEach { color ->
                                SubtitleStyleColorChip(
                                    color = color.copy(alpha = if (subtitleStyle.outlineEnabled) 1f else 0.35f),
                                    isSelected = subtitleStyle.outlineColor == color.toArgb(),
                                    onClick = {
                                        if (!subtitleStyle.outlineEnabled) {
                                            dispatchStyleEvent(PlayerEvent.OnSetSubtitleOutlineEnabled(true))
                                        }
                                        dispatchStyleEvent(PlayerEvent.OnSetSubtitleOutlineColor(color.toArgb()))
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                modifier = disabledCardModifier
            ) {
                SubtitleStyleSection(
                    title = stringResource(R.string.subtitle_style_bottom_offset),
                    modifier = Modifier
                        .width(StyleCardWidth)
                        .height(StyleCardHeight)
                ) {
                    SubtitleStyleSettingRow {
                        SubtitleStyleStepperButton(
                            icon = Icons.Default.Remove,
                            contentDescription = stringResource(R.string.cd_decrease),
                            onClick = { dispatchStyleEvent(PlayerEvent.OnSetSubtitleVerticalOffset(subtitleStyle.verticalOffset - 5)) }
                        )
                        SubtitleStyleValueDisplay(text = subtitleStyle.verticalOffset.toString())
                        SubtitleStyleStepperButton(
                            icon = Icons.Default.Add,
                            contentDescription = stringResource(R.string.cd_increase),
                            onClick = { dispatchStyleEvent(PlayerEvent.OnSetSubtitleVerticalOffset(subtitleStyle.verticalOffset + 5)) }
                        )
                    }
                }
                SubtitleStyleSection(
                    title = stringResource(R.string.subtitle_style_defaults),
                    modifier = Modifier
                        .width(StyleCardWidth)
                        .height(StyleCardHeight)
                ) {
                    Card(
                        onClick = { dispatchStyleEvent(PlayerEvent.OnResetSubtitleDefaults) },
                        colors = CardDefaults.colors(
                            containerColor = FranklinTheme.colors.surfaceContainerHigh,
                            contentColor = FranklinTheme.colors.onSurface,
                            focusedContainerColor = FranklinTheme.colors.onSurface,
                            focusedContentColor = FranklinTheme.colors.onPrimary
                        ),
                        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
                        scale = CardDefaults.scale(focusedScale = 1f)
                    ) {
                        Text(
                            text = stringResource(R.string.subtitle_style_reset),
                            style = PlayerType.body(12.5.sp, FontWeight.Medium, 16.sp),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleStyleSection(
    title: String,
    centerContent: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(FranklinTheme.colors.surfaceContainerLow)
            .border(1.dp, Color.White.copy(alpha = 0x0A / 255f), RoundedCornerShape(12.dp))
            .padding(NuvioTheme.spacing.md)
    ) {
        Column(
            modifier = Modifier.align(Alignment.TopStart)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                Text(
                    text = title,
                    style = PlayerType.body(11.sp, FontWeight.Medium, 14.sp),
                    color = FranklinTheme.colors.onSurfaceVariant
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(if (centerContent) Alignment.CenterStart else Alignment.TopStart)
                .padding(top = 14.dp),
            contentAlignment = if (centerContent) Alignment.CenterStart else Alignment.TopStart
        ) {
            content()
        }
    }
}

@Composable
private fun SubtitleStyleSettingRow(
    label: String? = null,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = PlayerType.body(12.sp, lineHeight = 16.sp),
                color = FranklinTheme.colors.onSurface,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            content()
        }
    }
}

@Composable
private fun SubtitleStyleStepperButton(
    icon: ImageVector,
    contentDescription: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val end = icon == Icons.Default.Add
    val shape = if (end) {
        RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 17.dp, bottomEnd = 17.dp)
    } else {
        RoundedCornerShape(topStart = 17.dp, bottomStart = 17.dp, topEnd = 6.dp, bottomEnd = 6.dp)
    }
    val colors = FranklinTheme.colors
    IconButton(
        onClick = onClick,
        modifier = modifier.size(34.dp),
        colors = IconButtonDefaults.colors(
            containerColor = colors.surfaceContainerHigh,
            focusedContainerColor = colors.onSurface,
            contentColor = colors.onSurface,
            focusedContentColor = colors.onPrimary
        ),
        scale = IconButtonDefaults.scale(focusedScale = 1f),
        shape = IconButtonDefaults.shape(shape = shape)
    ) {
        Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun SubtitleStyleValueDisplay(text: String) {
    Box(
        modifier = Modifier
            .widthIn(min = 64.dp)
            .height(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(FranklinTheme.colors.surfaceContainerHigh)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text.keepLtr(),
            style = PlayerType.mono(11.sp, lineHeight = 14.sp),
            color = FranklinTheme.colors.onSurface,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun SubtitleStyleColorChip(
    color: Color,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val isLight = (color.red + color.green + color.blue) / 3f > 0.5f
    var isFocused by remember { mutableStateOf(false) }
    val swatchLabel = stringResource(R.string.cd_color_swatch, panelSwatchColorLabel(color))

    val borderModifier = when {
        isFocused -> Modifier.border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), CircleShape)
        isSelected -> Modifier.border(NuvioTheme.spacing.xxs, Color.White, CircleShape)
        else -> Modifier
    }

    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(30.dp)
            .then(borderModifier)
            .clearAndSetSemantics {
                contentDescription = swatchLabel
                role = Role.RadioButton
                this.selected = isSelected
            }
            .onFocusChanged { isFocused = it.isFocused },
        colors = IconButtonDefaults.colors(
            containerColor = color,
            focusedContainerColor = color,
            contentColor = if (isLight) Color.Black else Color.White,
            focusedContentColor = if (isLight) Color.Black else Color.White
        ),
        shape = IconButtonDefaults.shape(shape = CircleShape)
    ) {
        if (isSelected) {
            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun SubtitleStyleToggleButton(
    isEnabled: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.semantics {
            role = Role.Switch
            toggleableState = if (isEnabled) ToggleableState.On else ToggleableState.Off
        },
        colors = CardDefaults.colors(
            containerColor = if (isEnabled) FranklinTheme.colors.surfaceContainerHighest else FranklinTheme.colors.surfaceContainerHigh,
            contentColor = if (isEnabled) FranklinTheme.colors.onSurface else FranklinTheme.colors.onSurfaceVariant,
            focusedContainerColor = FranklinTheme.colors.onSurface,
            focusedContentColor = FranklinTheme.colors.onPrimary
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        shape = CardDefaults.shape(RoundedCornerShape(8.dp))
    ) {
        Text(
            text = if (isEnabled) stringResource(R.string.subtitle_style_on) else stringResource(R.string.subtitle_style_off),
            style = PlayerType.body(12.sp, FontWeight.Medium, 16.sp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}

/** Accessible name for a colour swatch: its own RGB value, as that is the only colour
 *  description available on this panel (there are no per-colour name resources). */
private fun panelSwatchColorLabel(color: Color): String {
    val rgb = color.toArgb() and 0xFFFFFF
    return "#" + rgb.toString(16).padStart(6, '0').uppercase()
}
