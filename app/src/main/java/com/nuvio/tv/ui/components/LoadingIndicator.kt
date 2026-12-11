package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.components.FranklinSpinner

@Composable
fun LoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        FranklinSpinner(
            size = 40.dp,
            strokeWidth = 3.5.dp,
            color = color
        )
    }
}
