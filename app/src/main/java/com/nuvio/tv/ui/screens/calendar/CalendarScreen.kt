package com.nuvio.tv.ui.screens.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarViewMonth
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.theme.FranklinShapes
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.CalendarViewMode
import com.nuvio.tv.ui.screens.home.NextUpInfo
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme

@Composable
fun CalendarScreen(
    viewModel: CalendarViewModel = hiltViewModel(),
    showBuiltInHeader: Boolean = true,
    onEpisodeClick: (NextUpInfo) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val topBarHasFocus = com.nuvio.tv.LocalTopBarHasFocus.current
    var autoFocusPending by remember { mutableStateOf(!topBarHasFocus) }
    val switcherRequester = remember { FocusRequester() }
    var contentHasFocus by remember { mutableStateOf(false) }

    BackHandler(enabled = contentHasFocus) { runCatching { switcherRequester.requestFocus() } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .padding(top = com.nuvio.tv.LocalLauncherScreenPadding.current.calculateTopPadding())
    ) {
        CalendarHeader(
            showBuiltInHeader = showBuiltInHeader,
            showUpdating = uiState.isRefreshing && uiState.isLoaded,
            viewMode = viewMode,
            switcherRequester = switcherRequester,
            onViewModeSelected = { mode ->
                autoFocusPending = false
                viewModel.setViewMode(mode)
            }
        )
        Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))
        val mode = viewMode ?: return@Column
        Crossfade(
            targetState = mode,
            animationSpec = NuvioMotion.focusTween(),
            label = "calendarViewMode",
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { contentHasFocus = it.hasFocus }
        ) { target ->
            when (target) {
                CalendarViewMode.MONTH -> CalendarMonthView(
                    state = uiState,
                    autoFocus = autoFocusPending,
                    onAutoFocused = { autoFocusPending = false },
                    onEpisodeClick = onEpisodeClick
                )
                CalendarViewMode.AGENDA -> CalendarAgendaView(
                    state = uiState,
                    autoFocus = autoFocusPending,
                    onAutoFocused = { autoFocusPending = false },
                    onEpisodeClick = onEpisodeClick
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CalendarHeader(
    showBuiltInHeader: Boolean,
    showUpdating: Boolean,
    viewMode: CalendarViewMode?,
    switcherRequester: FocusRequester,
    onViewModeSelected: (CalendarViewMode) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = com.jio.franklin.ui.theme.FranklinLayout.ScreenMarginHorizontal),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.calendar_title),
            style = MaterialTheme.typography.headlineMedium,
            color = if (showBuiltInHeader) NuvioTheme.colors.TextPrimary else Color.Transparent,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.5.sp
        )
        if (showUpdating) {
            Text(
                text = stringResource(R.string.calendar_updating),
                style = MaterialTheme.typography.labelMedium,
                color = NuvioTheme.colors.TextTertiary,
                modifier = Modifier.padding(start = NuvioTheme.spacing.md)
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        if (viewMode != null) {
            ViewModeSwitcher(
                selected = viewMode,
                selectedRequester = switcherRequester,
                onSelected = onViewModeSelected
            )
        }
    }
}

@Composable
private fun ViewModeSwitcher(
    selected: CalendarViewMode,
    selectedRequester: FocusRequester,
    onSelected: (CalendarViewMode) -> Unit
) {
    val contentFocus = com.nuvio.tv.LocalContentFocusRequester.current
    val modes = CalendarViewMode.entries
    FranklinButtonGroup {
        modes.forEachIndexed { index, mode ->
            val isSelected = mode == selected
            FranklinConnectedButton(
                text = stringResource(
                    when (mode) {
                        CalendarViewMode.MONTH -> R.string.calendar_view_month
                        CalendarViewMode.AGENDA -> R.string.calendar_view_agenda
                    }
                ),
                leadingIcon = when (mode) {
                    CalendarViewMode.MONTH -> FranklinHugeIcons.Calendar
                    CalendarViewMode.AGENDA -> Icons.Default.ViewAgenda
                },
                position = FranklinShapes.groupPosition(index, modes.size),
                selected = isSelected,
                size = FranklinButtonSize.Compact,
                onClick = { if (!isSelected) onSelected(mode) },
                modifier = Modifier
                    .then(
                        if (isSelected) Modifier
                            .focusRequester(selectedRequester)
                            .focusRequester(contentFocus)
                        else Modifier
                    )
                    .semantics {
                        role = Role.Tab
                        this.selected = isSelected
                    }
            )
        }
    }
}
