/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.avium.systemui.shade.qs

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.pageLeft
import androidx.compose.ui.semantics.pageRight
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.avium.systemui.plugin.shade.ShadeBrightnessState
import org.avium.systemui.plugin.shade.ShadeGridState
import org.avium.systemui.plugin.shade.ShadeTileSnapshot
import org.avium.systemui.plugin.shade.ShadeVolumeState
import org.avium.systemui.shade.R as ShadeR
import org.avium.systemui.shade.ui.AviumDrawableIcon
import org.avium.systemui.shade.ui.AviumTileDefaults
import org.avium.systemui.shade.ui.AviumTooltip
import org.avium.systemui.shade.ui.LocalAviumHostContext
import org.avium.systemui.shade.ui.LocalAviumShadeHost
import org.avium.systemui.shade.ui.LocalAviumSurfaceColors

internal val LocalIsCurrentQsPage = compositionLocalOf<() -> Boolean> { { true } }

private const val QS_TILE_BASE_ROW_INDEX = 1

@Composable
internal fun AviumModular2DQsGrid(
    state: ShadeGridState,
    modifier: Modifier = Modifier,
) {
    val host = LocalAviumShadeHost.current
    val hostContext = LocalAviumHostContext.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    val isPhoneLandscape = isAviumCompactPhoneLandscape(config.screenWidthDp, config.screenHeightDp)
    val effectiveColumns = if (isPhoneLandscape) 8 else state.columns.coerceAtLeast(1)
    val maxRowsPerPage = state.maxRowsPerPage.coerceAtLeast(2)
    val columnSpacing = if (isPhoneLandscape) 10.dp else AviumTileDefaults.TileMarginHorizontal
    val rowSpacing = if (isPhoneLandscape) 10.dp else AviumTileDefaults.TileMarginVertical
    val baseTileHeight = AviumTileDefaults.TileHeight
    val tileHeight =
        if (isPhoneLandscape) {
            val topReserve =
                maxOf(
                    with(density) { WindowInsets.statusBars.getTop(density).toDp() },
                    with(density) { WindowInsets.displayCutout.getTop(density).toDp() },
                    24.dp,
                )
            val bottomReserve =
                maxOf(with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }, 12.dp)
            val availableGridH =
                config.screenHeightDp.dp - topReserve - 38.dp - 8.dp - 22.dp - bottomReserve
            val safeRows = maxRowsPerPage.coerceAtLeast(1)
            ((availableGridH - rowSpacing * (safeRows - 1)) / safeRows)
                .coerceIn(56.dp, baseTileHeight)
        } else {
            baseTileHeight
        }

    // Keep stable function identities for 120Hz frame-loop providers across ShadeGridState pushes
    // so rememberAviumWaterfallRowState LaunchedEffects never restart mid-gesture.
    val latestBrightness by rememberUpdatedState(state.brightness)
    val latestVolume by rememberUpdatedState(state.volume)
    val latestSquishiness by rememberUpdatedState(state.squishinessProvider)
    val latestIsQsClosedIdle by rememberUpdatedState(state.isQsClosedIdleProvider)
    val latestWaterfall by rememberUpdatedState(state.waterfallProgressProvider)
    val hasWaterfall = state.waterfallProgressProvider != null

    val stableSquishiness = remember { { latestSquishiness?.get() ?: 1f } }
    val stableIsQsClosedIdle = remember { { latestIsQsClosedIdle?.get() ?: false } }
    val stableWaterfall: (() -> Float)? =
        remember(hasWaterfall) {
            if (hasWaterfall) {
                { latestWaterfall?.get() ?: 1f }
            } else {
                null
            }
        }

    val openMusicApp =
        remember(host, hostContext) {
            {
                try {
                    val musicIntent =
                        Intent.makeMainSelectorActivity(
                                Intent.ACTION_MAIN,
                                Intent.CATEGORY_APP_MUSIC,
                            )
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    hostContext.startActivity(musicIntent)
                    host.collapseQuickSettings()
                } catch (_: Throwable) {
                    // No default music app installed.
                }
            }
        }

    val modularState = rememberAviumQsModularState(hostContext)
    val modularPages =
        remember(modularState, state.tiles, state.largeTilesSpan, effectiveColumns, maxRowsPerPage) {
            val slots =
                reconcileModularQsSlots(
                    state = modularState,
                    tiles = state.tiles,
                    largeTilesSpan = state.largeTilesSpan,
                    columns = effectiveColumns,
                )
            packModularQsPages(slots, effectiveColumns, maxRowsPerPage)
        }

    if (modularPages.size > 1) {
        val pageCount = modularPages.size
        val isRtl = layoutDirection == LayoutDirection.Rtl
        val baseEdgePadding = AviumTileDefaults.HorizontalPadding
        val edgeStartPadding =
            if (isPhoneLandscape) {
                val cutoutStart =
                    with(density) {
                        if (isRtl) WindowInsets.displayCutout.getRight(density, layoutDirection).toDp()
                        else WindowInsets.displayCutout.getLeft(density, layoutDirection).toDp()
                    }
                val navStart =
                    with(density) {
                        if (isRtl) WindowInsets.navigationBars.getRight(density, layoutDirection).toDp()
                        else WindowInsets.navigationBars.getLeft(density, layoutDirection).toDp()
                    }
                maxOf(
                    if (cutoutStart > 0.dp) cutoutStart + 6.dp else 0.dp,
                    if (navStart > 0.dp) navStart + 4.dp else 0.dp,
                    baseEdgePadding,
                )
            } else {
                baseEdgePadding
            }
        val edgeEndPadding =
            if (isPhoneLandscape) {
                val cutoutEnd =
                    with(density) {
                        if (isRtl) WindowInsets.displayCutout.getLeft(density, layoutDirection).toDp()
                        else WindowInsets.displayCutout.getRight(density, layoutDirection).toDp()
                    }
                val navEnd =
                    with(density) {
                        if (isRtl) WindowInsets.navigationBars.getLeft(density, layoutDirection).toDp()
                        else WindowInsets.navigationBars.getRight(density, layoutDirection).toDp()
                    }
                maxOf(
                    if (cutoutEnd > 0.dp) cutoutEnd + 6.dp else 0.dp,
                    if (navEnd > 0.dp) navEnd + 4.dp else 0.dp,
                    baseEdgePadding,
                )
            } else {
                baseEdgePadding
            }
        val effectivePageSpacing = maxOf(16.dp, maxOf(edgeStartPadding, edgeEndPadding))
        val pageGridHeight = tileHeight * maxRowsPerPage + rowSpacing * (maxRowsPerPage - 1)
        val minPageHeightPx = with(density) { pageGridHeight.roundToPx() }
        val flingVelocityThresholdPx = with(density) { 400.dp.toPx() }

        val scrollOffsetPx = remember { mutableFloatStateOf(0f) }
        val settledPageState = remember { mutableIntStateOf(0) }
        val rawOffsetRef = remember { floatArrayOf(0f) }
        val stridePxRef = remember { floatArrayOf(0f) }
        val pageWidthPxRef = remember { floatArrayOf(0f) }
        val viewportWidthPxRef = remember { floatArrayOf(0f) }
        val edgePxRef = remember { floatArrayOf(0f) }
        val lastStridePxRef = remember { floatArrayOf(0f) }
        val inFlingRef = remember { booleanArrayOf(false) }
        val hasDragStartRef = remember { booleanArrayOf(false) }
        val dragStartPageRef = remember { intArrayOf(0) }
        val currentPageCount by rememberUpdatedState(pageCount)

        val snapSpec =
            remember {
                spring<Float>(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = 420f,
                    visibilityThreshold = 0.5f,
                )
            }

        val scrollableState =
            rememberScrollableState { delta ->
                val stride = stridePxRef[0]
                val count = currentPageCount
                if (stride <= 0f || count <= 1) return@rememberScrollableState 0f
                val maxOffset = (count - 1) * stride
                val old = rawOffsetRef[0]
                if (!inFlingRef[0] && !hasDragStartRef[0]) {
                    hasDragStartRef[0] = true
                    dragStartPageRef[0] = (old / stride).roundToInt().coerceIn(0, count - 1)
                }
                val next = (old + delta).coerceIn(0f, maxOffset)
                val consumed = next - old
                if (consumed != 0f) {
                    rawOffsetRef[0] = next
                    scrollOffsetPx.floatValue = next
                }
                consumed
            }

        val flingBehavior =
            remember(flingVelocityThresholdPx, snapSpec) {
                object : FlingBehavior {
                    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                        val stride = stridePxRef[0]
                        val count = currentPageCount
                        if (stride <= 0f || count <= 1) return 0f
                        val lastPage = count - 1
                        val currentOffset = rawOffsetRef[0]
                        val currentFrac = (currentOffset / stride).coerceIn(0f, lastPage.toFloat())
                        val startPage =
                            (if (hasDragStartRef[0]) dragStartPageRef[0] else settledPageState.intValue)
                                .coerceIn(0, lastPage)
                        hasDragStartRef[0] = false

                        val targetPage =
                            when {
                                initialVelocity > flingVelocityThresholdPx ->
                                    if (currentFrac < startPage - 0.02f) startPage
                                    else (startPage + 1).coerceAtMost(lastPage)
                                initialVelocity < -flingVelocityThresholdPx ->
                                    if (currentFrac > startPage + 0.02f) startPage
                                    else (startPage - 1).coerceAtLeast(0)
                                else -> currentFrac.roundToInt().coerceIn(0, lastPage)
                            }
                        val targetOffset = targetPage * stride
                        val maxVel = stride * 5.5f
                        val clampedVel = initialVelocity.coerceIn(-maxVel, maxVel)

                        val maxOffset = lastPage * stride
                        inFlingRef[0] = true
                        try {
                            animate(
                                initialValue = currentOffset,
                                targetValue = targetOffset,
                                initialVelocity = clampedVel,
                                animationSpec = snapSpec,
                            ) { value, _ ->
                                val clampedValue = value.coerceIn(0f, maxOffset)
                                val delta = clampedValue - rawOffsetRef[0]
                                if (delta != 0f) {
                                    scrollBy(delta)
                                }
                            }
                            rawOffsetRef[0] = targetOffset
                            scrollOffsetPx.floatValue = targetOffset
                            settledPageState.intValue = targetPage
                        } finally {
                            inFlingRef[0] = false
                        }
                        return 0f
                    }
                }
            }

        val animateToPage: (Int) -> Unit =
            remember(scrollableState, scope, snapSpec) {
                { targetRaw ->
                    val stride = stridePxRef[0]
                    val count = currentPageCount
                    if (stride > 0f && count > 1) {
                        val targetPage = targetRaw.coerceIn(0, count - 1)
                        val targetOffset = targetPage * stride
                        scope.launch {
                            val maxOffset = (count - 1) * stride
                            scrollableState.scroll {
                                inFlingRef[0] = true
                                hasDragStartRef[0] = false
                                try {
                                    animate(
                                        initialValue = rawOffsetRef[0],
                                        targetValue = targetOffset,
                                        animationSpec = snapSpec,
                                    ) { value, _ ->
                                        val clampedValue = value.coerceIn(0f, maxOffset)
                                        val delta = clampedValue - rawOffsetRef[0]
                                        if (delta != 0f) {
                                            scrollBy(delta)
                                        }
                                    }
                                    rawOffsetRef[0] = targetOffset
                                    scrollOffsetPx.floatValue = targetOffset
                                    settledPageState.intValue = targetPage
                                } finally {
                                    inFlingRef[0] = false
                                }
                            }
                        }
                    }
                }
            }

        LaunchedEffect(pageCount) {
            val clamped = settledPageState.intValue.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            if (clamped != settledPageState.intValue) {
                settledPageState.intValue = clamped
            }
            val stride = stridePxRef[0]
            if (stride > 0f) {
                val maxOffset = (pageCount - 1) * stride
                if (rawOffsetRef[0] > maxOffset) {
                    val snapped = clamped * stride
                    rawOffsetRef[0] = snapped
                    scrollOffsetPx.floatValue = snapped
                }
            }
        }

        LaunchedEffect(scrollableState) {
            snapshotFlow { scrollableState.isScrollInProgress }
                .collect { scrolling ->
                    if (!scrolling && !inFlingRef[0]) {
                        hasDragStartRef[0] = false
                        val stride = stridePxRef[0]
                        if (stride > 0f) {
                            val nearest =
                                (rawOffsetRef[0] / stride)
                                    .roundToInt()
                                    .coerceIn(0, (currentPageCount - 1).coerceAtLeast(0))
                            val expected = nearest * stride
                            if (abs(rawOffsetRef[0] - expected) > 1f) {
                                animateToPage(nearest)
                            } else if (settledPageState.intValue != nearest) {
                                settledPageState.intValue = nearest
                            }
                        }
                    }
                }
        }

        LaunchedEffect(stableIsQsClosedIdle, scrollableState) {
            snapshotFlow { stableIsQsClosedIdle() }
                .collect { closedIdle ->
                    if (
                        closedIdle &&
                            (settledPageState.intValue != 0 ||
                                rawOffsetRef[0] != 0f ||
                                inFlingRef[0])
                    ) {
                        scrollableState.scroll(MutatePriority.PreventUserInput) {}
                        hasDragStartRef[0] = false
                        inFlingRef[0] = false
                        rawOffsetRef[0] = 0f
                        scrollOffsetPx.floatValue = 0f
                        settledPageState.intValue = 0
                    }
                }
        }

        val userScrollEnabled = state.listening
        val reverseDirection =
            ScrollableDefaults.reverseDirection(
                layoutDirection = layoutDirection,
                orientation = Orientation.Horizontal,
                reverseScrolling = false,
            )

        Column(modifier = modifier) {
            Layout(
                content = {
                    for (pageIndex in 0 until pageCount) {
                        key(pageIndex) {
                            val pagePlaced = modularPages[pageIndex]
                            val isCurrentPageProvider =
                                remember(pageIndex, scrollableState) {
                                    {
                                        settledPageState.intValue == pageIndex ||
                                            scrollableState.isScrollInProgress
                                    }
                                }
                            Box(
                                modifier =
                                    Modifier.graphicsLayer {
                                        val stride = stridePxRef[0]
                                        val pageW = pageWidthPxRef[0]
                                        val vpW = viewportWidthPxRef[0]
                                        val edgePx = edgePxRef[0]
                                        if (stride > 0f && pageW > 0f) {
                                            val rawShift =
                                                pageIndex * stride - scrollOffsetPx.floatValue
                                            val tx = if (isRtl) -rawShift else rawShift
                                            translationX = tx
                                            val visualLeft = edgePx + tx
                                            val visible =
                                                visualLeft < vpW - 0.5f &&
                                                    visualLeft + pageW > 0.5f
                                            alpha = if (visible) 1f else 0f
                                        }
                                    }
                            ) {
                                CompositionLocalProvider(
                                    LocalIsCurrentQsPage provides isCurrentPageProvider
                                ) {
                                    RenderAviumModular2DPage(
                                        placedItems = pagePlaced,
                                        columns = effectiveColumns,
                                        rowHeight = tileHeight,
                                        columnSpacing = columnSpacing,
                                        rowSpacing = rowSpacing,
                                        squishiness = stableSquishiness,
                                        waterfallProgress = stableWaterfall,
                                        brightnessProvider = { latestBrightness },
                                        volumeProvider = { latestVolume },
                                        onOpenMusicApp = openMusicApp,
                                        pageModifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                },
                modifier =
                    Modifier.fillMaxWidth()
                        .negativeHorizontalPadding(edgeStartPadding, edgeEndPadding)
                        .scrollable(
                            state = scrollableState,
                            orientation = Orientation.Horizontal,
                            enabled = userScrollEnabled,
                            reverseDirection = reverseDirection,
                            flingBehavior = flingBehavior,
                        ),
            ) { measurables, constraints ->
                val viewportW = constraints.maxWidth
                val startEdgePx = edgeStartPadding.roundToPx()
                val endEdgePx = edgeEndPadding.roundToPx()
                val leftEdgePx = if (isRtl) endEdgePx else startEdgePx
                val spacingPx = effectivePageSpacing.roundToPx()
                val pageW = (viewportW - startEdgePx - endEdgePx).coerceAtLeast(1)
                val stride = (pageW + spacingPx).toFloat()
                viewportWidthPxRef[0] = viewportW.toFloat()
                pageWidthPxRef[0] = pageW.toFloat()
                edgePxRef[0] = leftEdgePx.toFloat()
                stridePxRef[0] = stride
                if (stride > 0f && abs(stride - lastStridePxRef[0]) > 0.5f) {
                    lastStridePxRef[0] = stride
                    val curSettled = Snapshot.withoutReadObservation { settledPageState.intValue }
                    val snapped = curSettled.coerceIn(0, (pageCount - 1).coerceAtLeast(0)) * stride
                    rawOffsetRef[0] = snapped
                    scrollOffsetPx.floatValue = snapped
                }
                val childConstraints =
                    constraints.copy(minWidth = pageW, maxWidth = pageW, minHeight = 0)
                val placeables = measurables.map { it.measure(childConstraints) }
                val height =
                    maxOf(
                        minPageHeightPx,
                        placeables.maxOfOrNull { it.height } ?: 0,
                    )
                layout(viewportW, height) {
                    placeables.forEach { placeable ->
                        placeable.place(leftEdgePx, 0)
                    }
                }
            }

            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(top = if (isPhoneLandscape) 8.dp else 12.dp)
                        .aviumQsWaterfallRow(
                            rowIndex = (QS_TILE_BASE_ROW_INDEX + maxRowsPerPage).coerceAtMost(8),
                            progressProvider = stableWaterfall,
                            minScale = 0.90f,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                AviumFastPagerDots(
                    pageCount = pageCount,
                    scrollFractionProvider = {
                        val stride = stridePxRef[0]
                        if (stride > 0f) (scrollOffsetPx.floatValue / stride) else 0f
                    },
                    settledPageProvider = { settledPageState.intValue },
                    onSelectPage = animateToPage,
                    activeColor = MaterialTheme.colorScheme.onSurface,
                    nonActiveColor =
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.wrapContentWidth(),
                    dotSize = 7.dp,
                    spaceSize = 6.dp,
                )
            }
        }
    } else {
        RenderAviumModular2DPage(
            placedItems = modularPages.firstOrNull().orEmpty(),
            columns = effectiveColumns,
            rowHeight = tileHeight,
            columnSpacing = columnSpacing,
            rowSpacing = rowSpacing,
            squishiness = stableSquishiness,
            waterfallProgress = stableWaterfall,
            brightnessProvider = { latestBrightness },
            volumeProvider = { latestVolume },
            onOpenMusicApp = openMusicApp,
            pageModifier = modifier,
        )
    }
}

private fun Modifier.negativeHorizontalPadding(start: Dp, end: Dp): Modifier =
    this.layout { measurable, constraints ->
        val startPx = start.roundToPx()
        val endPx = end.roundToPx()
        val expandedMaxW =
            if (constraints.hasBoundedWidth) constraints.maxWidth + startPx + endPx
            else constraints.maxWidth
        val expandedMinW =
            if (constraints.minWidth > 0) (constraints.minWidth + startPx + endPx).coerceAtMost(expandedMaxW)
            else 0
        val placeable =
            measurable.measure(
                constraints.copy(minWidth = expandedMinW, maxWidth = expandedMaxW)
            )
        val reportedW = (placeable.width - startPx - endPx).coerceAtLeast(0)
        layout(reportedW, placeable.height) {
            placeable.placeRelative(-startPx, 0)
        }
    }

@Composable
internal fun AviumFastPagerDots(
    pageCount: Int,
    scrollFractionProvider: () -> Float,
    settledPageProvider: () -> Int,
    onSelectPage: (Int) -> Unit,
    activeColor: Color,
    nonActiveColor: Color,
    modifier: Modifier = Modifier,
    dotSize: Dp = 7.dp,
    spaceSize: Dp = 6.dp,
) {
    if (pageCount < 2) return
    val host = LocalAviumShadeHost.current
    val config = LocalConfiguration.current
    val activeDotWidth = dotSize * 2
    val totalWidth =
        activeDotWidth + (dotSize * (pageCount - 1)) + (spaceSize * (pageCount - 1))
    val pageDescFormat =
        remember(host, config) {
            host.getHostString("accessibility_quick_settings_page", "Page %1\$d of %2\$d")
        }
    val cycleActionLabel = stringResource(ShadeR.string.avium_qs_pager_cycle_action)

    AviumTooltip(text = cycleActionLabel) { tooltipMod ->
        Canvas(
            modifier =
                modifier
                    .then(tooltipMod)
                    .width(totalWidth)
                    .height(dotSize)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .semantics {
                        val cur = settledPageProvider()
                        stateDescription =
                            runCatching { String.format(pageDescFormat, cur + 1, pageCount) }
                                .getOrDefault("${cur + 1}/$pageCount")
                        pageLeft {
                            if (cur > 0) {
                                onSelectPage(cur - 1)
                                true
                            } else {
                                false
                            }
                        }
                        pageRight {
                            if (cur < pageCount - 1) {
                                onSelectPage(cur + 1)
                                true
                            } else {
                                false
                            }
                        }
                    }
                    .clickable(
                        role = Role.Button,
                        onClickLabel = cycleActionLabel,
                        onClick = {
                            val next = (settledPageProvider() + 1) % pageCount
                            onSelectPage(next)
                        },
                    )
        ) {
            val dotPx = dotSize.toPx()
            val spacePx = spaceSize.toPx()
            val corner = CornerRadius(dotPx / 2f, dotPx / 2f)
            val frac = scrollFractionProvider().coerceIn(0f, (pageCount - 1).toFloat())
            val isRtl = layoutDirection == LayoutDirection.Rtl
            var cursorX = 0f
            for (i in 0 until pageCount) {
                val logicalIndex = if (isRtl) (pageCount - 1 - i) else i
                val activeWeight = (1f - abs(frac - logicalIndex)).coerceIn(0f, 1f)
                val widthPx = dotPx * (1f + activeWeight)
                val color = lerp(nonActiveColor, activeColor, activeWeight)
                drawRoundRect(
                    color = color,
                    topLeft = Offset(cursorX, 0f),
                    size = Size(widthPx, dotPx),
                    cornerRadius = corner,
                )
                cursorX += widthPx + spacePx
            }
        }
    }
}

@Composable
private fun RenderAviumModular2DPage(
    placedItems: List<PlacedQsSlot>,
    columns: Int,
    rowHeight: Dp,
    columnSpacing: Dp,
    rowSpacing: Dp,
    squishiness: () -> Float,
    waterfallProgress: (() -> Float)?,
    brightnessProvider: () -> ShadeBrightnessState?,
    volumeProvider: () -> ShadeVolumeState?,
    onOpenMusicApp: () -> Unit,
    pageModifier: Modifier,
) {
    val isCurrentPage = LocalIsCurrentQsPage.current

    val denseVisualRowByGridRow =
        remember(placedItems) {
            val sortedRows = placedItems.map { it.row }.distinct().sorted()
            HashMap<Int, Int>(sortedRows.size).apply {
                for (i in sortedRows.indices) {
                    put(sortedRows[i], i)
                }
            }
        }

    val distinctRowKeys =
        remember(placedItems, denseVisualRowByGridRow) {
            val keys = LinkedHashSet<Int>()
            for (i in placedItems.indices) {
                val p = placedItems[i]
                val visualRow = denseVisualRowByGridRow[p.row] ?: p.row
                val r = (QS_TILE_BASE_ROW_INDEX + visualRow).coerceAtMost(8)
                val largeBit = if (p.colSpan >= 2 || p.rowSpan >= 2) 1 else 0
                keys.add((r shl 1) or largeBit)
            }
            keys.toList()
        }
    val sharedRowStates: Map<Int, AviumWaterfallRowState> =
        if (waterfallProgress != null) {
            buildMap(distinctRowKeys.size) {
                for (packedKey in distinctRowKeys) {
                    val r = packedKey ushr 1
                    val isLarge = (packedKey and 1) == 1
                    val st =
                        key(packedKey) {
                            rememberAviumWaterfallRowState(
                                rowIndex = r,
                                progressProvider = waterfallProgress,
                                minScale = if (isLarge) 0.94f else 0.80f,
                                isActiveProvider = isCurrentPage,
                            )
                        }
                    put(packedKey, st)
                }
            }
        } else {
            emptyMap()
        }

    Modular2DGrid(
        columns = columns,
        rowHeight = rowHeight,
        columnSpacing = columnSpacing,
        rowSpacing = rowSpacing,
        placedItems = placedItems,
        modifier = pageModifier,
    ) { placed ->
        val visualRow = denseVisualRowByGridRow[placed.row] ?: placed.row
        val rowIdx = (QS_TILE_BASE_ROW_INDEX + visualRow).coerceAtMost(8)
        val largeBit = if (placed.colSpan >= 2 || placed.rowSpan >= 2) 1 else 0
        val rowState = sharedRowStates[(rowIdx shl 1) or largeBit]
        val waterfallModifier =
            if (rowState != null) {
                Modifier.applyAviumWaterfallState(rowState)
            } else {
                Modifier
            }

        when (val slot = placed.slot) {
            is QsModularGridSlot.Widget -> {
                when (slot.id) {
                    AviumQsWidgetIds.MEDIA ->
                        AviumQsMediaTile(
                            colSpan = placed.colSpan,
                            rowSpan = placed.rowSpan,
                            onDismissed = {},
                            onOpenMusicApp = onOpenMusicApp,
                            modifier = waterfallModifier,
                        )
                    AviumQsWidgetIds.BRIGHTNESS ->
                        AviumQsBrightnessTile(
                            colSpan = placed.colSpan,
                            rowSpan = placed.rowSpan,
                            stateProvider = brightnessProvider,
                            modifier = waterfallModifier,
                        )
                    AviumQsWidgetIds.VOLUME ->
                        AviumQsVolumeTile(
                            colSpan = placed.colSpan,
                            rowSpan = placed.rowSpan,
                            stateProvider = volumeProvider,
                            modifier = waterfallModifier,
                        )
                }
            }
            is QsModularGridSlot.RegularTile -> {
                AviumQsRegularTile(
                    tile = slot.tile,
                    iconOnly = placed.colSpan <= 1,
                    squishiness = squishiness,
                    modifier = waterfallModifier,
                )
            }
        }
    }
}

/**
 * Self-contained Material 3 Expressive Quick Settings tile rendered from [ShadeTileSnapshot],
 * preserving AOSP Dual Shade colors (`surfaceEffect1`/`surfaceEffect2`/`primary`), morphing
 * active/inactive corner radii (`24dp` <-> `50dp`), dual-target toggle pill (`56dp`), marquee
 * labels, and host-bridged click/secondaryClick/longClick + haptics.
 */
@Composable
private fun AviumQsRegularTile(
    tile: ShadeTileSnapshot,
    iconOnly: Boolean,
    squishiness: () -> Float,
    modifier: Modifier = Modifier,
) {
    val host = LocalAviumShadeHost.current
    val surfaceColors = LocalAviumSurfaceColors.current
    val anchorView = LocalView.current

    val isActive = tile.state == ShadeTileSnapshot.STATE_ACTIVE
    val isUnavailable = tile.state == ShadeTileSnapshot.STATE_UNAVAILABLE
    val isDualTarget = tile.isDualTarget

    val targetBg: Color
    val targetIconBg: Color
    val targetIconTint: Color
    val targetLabelColor: Color
    val targetSecondaryLabelColor: Color

    when {
        isUnavailable -> {
            targetBg = MaterialTheme.colorScheme.surface.copy(alpha = 0.18f)
            targetIconBg = Color.Transparent
            val disabledText = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            targetIconTint = disabledText
            targetLabelColor = disabledText
            targetSecondaryLabelColor = disabledText
        }
        isActive && isDualTarget && !iconOnly -> {
            targetBg = surfaceColors.surfaceEffect1
            targetIconBg = MaterialTheme.colorScheme.primary
            targetIconTint = MaterialTheme.colorScheme.onPrimary
            targetLabelColor = MaterialTheme.colorScheme.onSurface
            targetSecondaryLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
        isActive -> {
            targetBg = MaterialTheme.colorScheme.primary
            targetIconBg = MaterialTheme.colorScheme.primary
            targetIconTint = MaterialTheme.colorScheme.onPrimary
            targetLabelColor = MaterialTheme.colorScheme.onPrimary
            targetSecondaryLabelColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
        }
        isDualTarget && !iconOnly -> {
            targetBg = surfaceColors.surfaceEffect1
            targetIconBg = surfaceColors.surfaceEffect2
            targetIconTint = MaterialTheme.colorScheme.onSurface
            targetLabelColor = MaterialTheme.colorScheme.onSurface
            targetSecondaryLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
        else -> {
            targetBg = surfaceColors.surfaceEffect1
            targetIconBg = Color.Transparent
            targetIconTint = MaterialTheme.colorScheme.onSurface
            targetLabelColor = MaterialTheme.colorScheme.onSurface
            targetSecondaryLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

    val colorSpec = MaterialTheme.motionScheme.fastEffectsSpec<Color>()
    val shapeSpec = MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
    val bgColor by animateColorAsState(targetBg, colorSpec, label = "qsTileBg")
    val iconBgColor by animateColorAsState(targetIconBg, colorSpec, label = "qsTileIconBg")
    val iconTint by animateColorAsState(targetIconTint, colorSpec, label = "qsTileIconTint")
    val labelColor by animateColorAsState(targetLabelColor, colorSpec, label = "qsTileLabel")
    val secondaryLabelColor by
        animateColorAsState(targetSecondaryLabelColor, colorSpec, label = "qsTileSecLabel")

    val tileCornerRadius by
        animateDpAsState(
            targetValue =
                if (isActive) AviumTileDefaults.ActiveTileCornerRadius
                else AviumTileDefaults.InactiveTileCornerRadius,
            animationSpec = shapeSpec,
            label = "qsTileCorner",
        )
    val iconCornerRadius by
        animateDpAsState(
            targetValue =
                if (isActive) AviumTileDefaults.ActiveIconCornerRadius
                else AviumTileDefaults.InactiveIconCornerRadius,
            animationSpec = shapeSpec,
            label = "qsTileIconCorner",
        )

    val tileShape = RoundedCornerShape(tileCornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val labelText = tile.label.toString()
    val secondaryText = tile.secondaryLabel?.toString()?.takeIf { it.isNotBlank() }
    val contentDesc = tile.contentDescription?.toString()?.takeIf { it.isNotBlank() } ?: labelText
    val enabled = !isUnavailable

    val primaryClickHandler: () -> Unit = {
        if (enabled) {
            host.performTileClickHaptic(anchorView)
            val secondaryClick = tile.onSecondaryClick
            if (iconOnly && isDualTarget && secondaryClick != null) {
                secondaryClick.accept(anchorView)
            } else {
                tile.onClick?.accept(anchorView)
            }
        }
    }
    val longClickHandler: (() -> Unit)? =
        tile.onLongClick?.let { cb ->
            {
                if (enabled) {
                    host.performTileClickHaptic(anchorView)
                    cb.accept(anchorView)
                }
            }
        }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .graphicsLayer {
                    val sq = squishiness().coerceIn(0f, 1f)
                    if (sq < 0.999f) {
                        scaleY = sq
                        alpha = sq
                    }
                }
                .clip(tileShape)
                .background(bgColor, tileShape)
                .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true),
                    enabled = enabled || longClickHandler != null,
                    role = if (isDualTarget) Role.Button else Role.Switch,
                    onClick = primaryClickHandler,
                    onLongClick = longClickHandler,
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = contentDesc
                    if (!isDualTarget) {
                        toggleableState = if (isActive) ToggleableState.On else ToggleableState.Off
                    } else {
                        role = Role.Button
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        if (iconOnly) {
            AviumDrawableIcon(
                drawable = tile.icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(AviumTileDefaults.SmallIconSize),
            )
        } else {
            val toggleInteractionSource = remember { MutableInteractionSource() }
            val startPad = AviumTileDefaults.StartPadding
            val endPad =
                if (isDualTarget) AviumTileDefaults.DualTargetEndPadding
                else AviumTileDefaults.TileEndPadding
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AviumTileDefaults.TileArrangementPadding),
                modifier = Modifier.fillMaxSize().padding(start = startPad, end = endPad),
            ) {
                if (isDualTarget) {
                    val iconShape = RoundedCornerShape(iconCornerRadius)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.size(AviumTileDefaults.ToggleTargetSize)
                                .clip(iconShape)
                                .background(iconBgColor, iconShape)
                                .clickable(
                                    interactionSource = toggleInteractionSource,
                                    indication = ripple(bounded = true),
                                    enabled = enabled && tile.onSecondaryClick != null,
                                    role = Role.Switch,
                                ) {
                                    host.performTileClickHaptic(anchorView)
                                    (tile.onSecondaryClick ?: tile.onClick)?.accept(anchorView)
                                },
                    ) {
                        AviumDrawableIcon(
                            drawable = tile.icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(AviumTileDefaults.LargeTileIconSize),
                        )
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(start = 6.dp).size(AviumTileDefaults.LargeTileIconSize),
                    ) {
                        AviumDrawableIcon(
                            drawable = tile.icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(AviumTileDefaults.LargeTileIconSize),
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.weight(1f).padding(start = if (isDualTarget) 2.dp else 4.dp),
                ) {
                    Text(
                        text = labelText,
                        color = labelColor,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier.basicMarquee(
                                iterations = 1,
                                initialDelayMillis = 2000,
                            ),
                    )
                    if (secondaryText != null) {
                        Text(
                            text = secondaryText,
                            color = secondaryLabelColor,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier =
                                Modifier.basicMarquee(
                                    iterations = 1,
                                    initialDelayMillis = 2000,
                                ),
                        )
                    }
                }
            }
        }
    }
}
