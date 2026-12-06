package com.todol.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

/** A vertical scroll wheel that snaps to a number, like the phone's timer picker. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NumberWheel(
    range: IntRange,
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 52.dp,
    visibleCount: Int = 5,
) {
    val values = remember(range) { range.toList() }
    val state = rememberLazyListState(
        initialFirstVisibleItemIndex = (value - range.first).coerceIn(values.indices)
    )
    val fling = rememberSnapFlingBehavior(lazyListState = state, snapPosition = SnapPosition.Center)
    val itemPx = with(LocalDensity.current) { itemHeight.toPx() }
    val centerIndex by remember(state, itemPx) {
        derivedStateOf {
            (state.firstVisibleItemIndex + (state.firstVisibleItemScrollOffset / itemPx).roundToInt())
                .coerceIn(values.indices)
        }
    }
    val haptic = LocalHapticFeedback.current
    val currentOnChange by rememberUpdatedState(onValueChange)

    LaunchedEffect(state) {
        var last = centerIndex
        snapshotFlow { centerIndex }.collect { i ->
            if (i != last) {
                last = i
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                currentOnChange(values[i])
            }
        }
    }

    Box(modifier.height(itemHeight * visibleCount), contentAlignment = Alignment.Center) {
        // Highlight band behind the selected number
        Box(
            Modifier.fillMaxWidth().height(itemHeight)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
        )
        LazyColumn(
            state = state,
            flingBehavior = fling,
            contentPadding = PaddingValues(vertical = itemHeight * (visibleCount / 2)),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
        ) {
            items(values.size) { i ->
                val dist = abs(i - centerIndex)
                Box(Modifier.height(itemHeight).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        "${values[i]}",
                        fontSize = if (dist == 0) 34.sp else 24.sp,
                        fontWeight = if (dist == 0) FontWeight.Bold else FontWeight.Normal,
                        color = (if (dist == 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
                            .copy(alpha = when (dist) { 0 -> 1f; 1 -> 0.5f; else -> 0.22f }),
                    )
                }
            }
        }
    }
}
