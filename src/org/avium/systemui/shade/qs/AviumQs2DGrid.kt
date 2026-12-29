/*
 * Copyright (C) 2026 The AviumUI Project
 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.avium.systemui.shade.qs

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.pageLeft
import androidx.compose.ui.semantics.pageRight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.OverlayKey
import com.android.compose.modifiers.padding as lambdaPadding
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.haptics.msdl.qs.TileHapticsViewModel
import com.android.systemui.qs.panels.shared.model.SizedTileImpl
import com.android.systemui.qs.panels.ui.compose.LocalQsTileBaseRowIndex
import com.android.systemui.qs.panels.ui.compose.Tooltip
import com.android.systemui.qs.panels.ui.compose.QsModularWidgetRenderers
import com.android.systemui.qs.panels.ui.compose.bounceableInfo
import com.android.systemui.qs.panels.ui.compose.infinitegrid.Tile
import com.android.systemui.qs.panels.ui.viewmodel.BounceableTileViewModel
import com.android.systemui.qs.panels.ui.viewmodel.DetailsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.IconTilesViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TextFeedbackContentViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.shared.ui.QuickSettings.Elements.toElementKey
import com.android.systemui.qs.ui.composable.QuickSettingsShade
import com.android.systemui.res.R
import org.avium.systemui.shade.R as ShadeR
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal val LocalIsCurrentQsPage = compositionLocalOf<() -> Boolean> { { true } }

@Composable
internal fun ContentScope.AviumModular2DQsGrid(
    tiles: List<TileViewModel>,
    columns: Int,
    largeTilesSpan: Int,
    largeTiles: Set<TileSpec>,
    squishiness: () -> Float,
    maxRowsPerPage: Int,
    isQsClosedIdle: () -> Boolean,
    waterfallProgress: (() -> Float)?,
    listening: () -> Boolean,
    enableRevealEffect: Boolean,
    detailsViewModel: DetailsViewModel,
    iconTilesViewModel: IconTilesViewModel,
    tileHapticsViewModelFactory: TileHapticsViewModel.Factory,
    textFeedbackViewModel: TextFeedbackContentViewModel,
    modularRenderers: QsModularWidgetRenderers,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isPhoneLandscape = isAviumCompactPhoneLandscape(config.screenWidthDp, config.screenHeightDp)
    val effectiveColumns = if (isPhoneLandscape) 8 else columns
    val columnSpacing =
        if (isPhoneLandscape) 10.dp else dimensionResource(R.dimen.qs_tile_margin_horizontal)
    val rowSpacing =
        if (isPhoneLandscape) 10.dp else dimensionResource(R.dimen.qs_tile_margin_vertical)
    val baseTileHeight = dimensionResource(R.dimen.common_tile_default_tile_height)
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
            // Single-row header (38dp) + gap (8dp) + pager dots & bottom breathing (22dp)
            val availableGridH =
                config.screenHeightDp.dp - topReserve - 38.dp - 8.dp - 22.dp - bottomReserve
            val safeRows = maxRowsPerPage.coerceAtLeast(1)
            ((availableGridH - rowSpacing * (safeRows - 1)) / safeRows)
                .coerceIn(56.dp, baseTileHeight)
        } else {
            baseTileHeight
        }
    val modularState = rememberAviumQsModularState(context)
    val modularPages =
        remember(modularState, tiles, largeTiles, largeTilesSpan, effectiveColumns, maxRowsPerPage) {
            val slots =
                reconcileModularQsSlots(
                    state = modularState,
                    tiles = tiles,
                    largeTiles = largeTiles,
                    largeTilesSpan = largeTilesSpan,
                    columns = effectiveColumns,
                )
            packModularQsPages(slots, effectiveColumns, maxRowsPerPage)
        }

    if (modularPages.size > 1) {
        val pageCount = modularPages.size
        val isRtl = layoutDirection == LayoutDirection.Rtl
        val baseEdgePadding = QuickSettingsShade.Dimensions.HorizontalPadding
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

        // Scroll state lives purely in a Float state read ONLY inside graphicsLayer & Canvas draw,
        // so horizontal swiping performs ZERO recomposition, ZERO measure/layout, and ZERO
        // onPlaced/onGloballyPositioned callbacks across all pages.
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

        // Clamp settled page & scroll offset if pageCount shrinks (e.g. after editing tiles).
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

        // Safety net: if a drag gesture is cancelled without performFling, settle cleanly.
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

        // Reset to page 0 when Control Center finishes closing, cancelling any in-flight fling.
        LaunchedEffect(isQsClosedIdle, scrollableState) {
            snapshotFlow { isQsClosedIdle() }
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

        val userScrollEnabled =
            isAlwaysComposedContentVisible() &&
                (contentKey !is OverlayKey ||
                    layoutState.currentOverlays.any { it == contentKey })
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
                                        squishiness = squishiness,
                                        waterfallProgress = waterfallProgress,
                                        listening = listening,
                                        enableRevealEffect = enableRevealEffect,
                                        scope = scope,
                                        detailsViewModel = detailsViewModel,
                                        iconTilesViewModel = iconTilesViewModel,
                                        tileHapticsViewModelFactory = tileHapticsViewModelFactory,
                                        textFeedbackViewModel = textFeedbackViewModel,
                                        modularRenderers = modularRenderers,
                                        pageModifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                },
                modifier =
                    Modifier.sysuiResTag("qs_pager")
                        .fillMaxWidth()
                        .lambdaPadding(
                            start = { -edgeStartPadding.roundToPx() },
                            end = { -edgeEndPadding.roundToPx() },
                        )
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
                        // Place every page aligned to leftEdgePx; visual + hit-test motion is
                        // driven purely by graphicsLayer.translationX so swipes do zero layout.
                        placeable.place(leftEdgePx, 0)
                    }
                }
            }

            val tileBaseRow = LocalQsTileBaseRowIndex.current
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(top = if (isPhoneLandscape) 8.dp else 12.dp)
                        .aviumQsWaterfallRow(
                            rowIndex = (tileBaseRow + maxRowsPerPage).coerceAtMost(8),
                            progressProvider = waterfallProgress,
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
            squishiness = squishiness,
            waterfallProgress = waterfallProgress,
            listening = listening,
            enableRevealEffect = enableRevealEffect,
            scope = scope,
            detailsViewModel = detailsViewModel,
            iconTilesViewModel = iconTilesViewModel,
            tileHapticsViewModelFactory = tileHapticsViewModelFactory,
            textFeedbackViewModel = textFeedbackViewModel,
            modularRenderers = modularRenderers,
            pageModifier = modifier,
        )
    }
}

/**
 * Draw-phase-only pager indicator dots: reads [scrollFractionProvider] solely inside [Canvas]
 * draw so dragging smoothly morphs the active pill at 0 recomposition / 0 layout cost.
 */
@Composable
private fun AviumFastPagerDots(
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
    val activeDotWidth = dotSize * 2
    val totalWidth =
        activeDotWidth + (dotSize * (pageCount - 1)) + (spaceSize * (pageCount - 1))
    val resources = LocalResources.current
    val cycleActionLabel = stringResource(ShadeR.string.avium_qs_pager_cycle_action)

    Tooltip(text = cycleActionLabel) { tooltipMod ->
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
                            resources.getString(
                                R.string.accessibility_quick_settings_page,
                                cur + 1,
                                pageCount,
                            )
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
private fun ContentScope.RenderAviumModular2DPage(
    placedItems: List<PlacedQsSlot>,
    columns: Int,
    rowHeight: Dp,
    columnSpacing: Dp,
    rowSpacing: Dp,
    squishiness: () -> Float,
    waterfallProgress: (() -> Float)?,
    listening: () -> Boolean,
    enableRevealEffect: Boolean,
    scope: CoroutineScope,
    detailsViewModel: DetailsViewModel,
    iconTilesViewModel: IconTilesViewModel,
    tileHapticsViewModelFactory: TileHapticsViewModel.Factory,
    textFeedbackViewModel: TextFeedbackContentViewModel,
    modularRenderers: QsModularWidgetRenderers,
    pageModifier: Modifier,
) {
    val tileBaseRow = LocalQsTileBaseRowIndex.current
    val isCurrentPage = LocalIsCurrentQsPage.current
    val bounceables = remember(placedItems.size) { List(placedItems.size) { BounceableTileViewModel() } }

    // Precompute index lookup & true 2D horizontal neighbors on the same row.
    val indexByPlaced =
        remember(placedItems) {
            java.util.IdentityHashMap<PlacedQsSlot, Int>(placedItems.size).apply {
                for (i in placedItems.indices) {
                    put(placedItems[i], i)
                }
            }
        }
    val rowNeighborPairs =
        remember(placedItems) {
            Array(placedItems.size) { i ->
                val cur = placedItems[i]
                if (cur.slot !is QsModularGridSlot.RegularTile) {
                    intArrayOf(-1, -1)
                } else {
                    var prevIdx = -1
                    var nextIdx = -1
                    for (j in placedItems.indices) {
                        if (j == i) continue
                        val other = placedItems[j]
                        if (other.slot !is QsModularGridSlot.RegularTile) continue
                        if (other.row != cur.row || other.rowSpan != cur.rowSpan) continue
                        if (other.col + other.colSpan == cur.col) prevIdx = j
                        if (other.col == cur.col + cur.colSpan) nextIdx = j
                    }
                    intArrayOf(prevIdx, nextIdx)
                }
            }
        }

    // Map grid row coordinates to dense consecutive visual row ranks so 2-row modules (Media/Sliders)
    // never leave a skipped 2x stagger gap before the tile row directly beneath them.
    val denseVisualRowByGridRow =
        remember(placedItems) {
            val sortedRows = placedItems.map { it.row }.distinct().sorted()
            HashMap<Int, Int>(sortedRows.size).apply {
                for (i in sortedRows.indices) {
                    put(sortedRows[i], i)
                }
            }
        }

    // Share one physics coroutine per distinct (rowIdx, isLargeModule) on the visible page;
    // offscreen pages sleep at 0% CPU.
    val distinctRowKeys =
        remember(placedItems, tileBaseRow, denseVisualRowByGridRow) {
            val keys = LinkedHashSet<Int>()
            for (i in placedItems.indices) {
                val p = placedItems[i]
                val visualRow = denseVisualRowByGridRow[p.row] ?: p.row
                val r = (tileBaseRow + visualRow).coerceAtMost(8)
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
        val idx = indexByPlaced[placed] ?: 0
        val visualRow = denseVisualRowByGridRow[placed.row] ?: placed.row
        val rowIdx = (tileBaseRow + visualRow).coerceAtMost(8)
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
                modularRenderers.renderWidget(
                    slot.id,
                    placed.colSpan,
                    placed.rowSpan,
                    waterfallModifier,
                )
            }
            is QsModularGridSlot.RegularTile -> {
                val neighbors = rowNeighborPairs[idx]
                val prevTile = neighbors[0].takeIf { it >= 0 }?.let { bounceables[it] }
                val nextTile = neighbors[1].takeIf { it >= 0 }?.let { bounceables[it] }
                val onLastColumn = placed.col + placed.colSpan >= columns
                Element(slot.tile.spec.toElementKey(enableRevealEffect), waterfallModifier) {
                    Tile(
                        tile = slot.tile,
                        iconOnly = iconTilesViewModel.isIconTile(slot.tile.spec),
                        squishiness = squishiness,
                        tileHapticsViewModelFactory = tileHapticsViewModelFactory,
                        coroutineScope = scope,
                        bounceableInfo =
                            com.android.systemui.qs.panels.ui.compose.BounceableInfo(
                                bounceable = bounceables[idx],
                                previousTile = prevTile,
                                nextTile = nextTile,
                                bounceEnd = !onLastColumn,
                            ),
                        detailsViewModel = detailsViewModel,
                        isVisible = listening,
                        requestToggleTextFeedback = textFeedbackViewModel::requestShowFeedback,
                        enableRevealEffect = enableRevealEffect,
                    )
                }
            }
        }
    }
}
