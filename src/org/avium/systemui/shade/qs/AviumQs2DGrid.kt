/*
 * Copyright (C) 2026 The AviumUI Project
 */
package org.avium.systemui.shade.qs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.OverlayKey
import com.android.compose.modifiers.padding as lambdaPadding
import com.android.systemui.common.ui.compose.PagerDots
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.haptics.msdl.qs.TileHapticsViewModel
import com.android.systemui.qs.panels.shared.model.SizedTileImpl
import com.android.systemui.qs.panels.ui.compose.LocalQsTileBaseRowIndex
import com.android.systemui.qs.panels.ui.compose.QsModularWidgetRenderers
import com.android.systemui.qs.panels.ui.compose.bounceableInfo
import com.android.systemui.qs.panels.ui.compose.infinitegrid.Tile
import com.android.systemui.qs.panels.ui.compose.qsWaterfallRow
import com.android.systemui.qs.panels.ui.viewmodel.BounceableTileViewModel
import com.android.systemui.qs.panels.ui.viewmodel.DetailsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.IconTilesViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TextFeedbackContentViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.shared.ui.QuickSettings.Elements.toElementKey
import com.android.systemui.qs.ui.composable.QuickSettingsShade
import com.android.systemui.res.R
import kotlinx.coroutines.CoroutineScope

internal val LocalIsCurrentQsPage = staticCompositionLocalOf { true }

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
    val columnSpacing = dimensionResource(R.dimen.qs_tile_margin_horizontal)
    val rowSpacing = dimensionResource(R.dimen.qs_tile_margin_vertical)
    val tileHeight = dimensionResource(R.dimen.common_tile_default_tile_height)
    val modularState = rememberAviumQsModularState(context)
    val modularPages =
        remember(modularState, tiles, largeTiles, largeTilesSpan, columns, maxRowsPerPage) {
            val slots =
                reconcileModularQsSlots(
                    state = modularState,
                    tiles = tiles,
                    largeTiles = largeTiles,
                    largeTilesSpan = largeTilesSpan,
                    columns = columns,
                )
            packModularQsPages(slots, columns, maxRowsPerPage)
        }

    if (modularPages.size > 1) {
        val pagerState =
            rememberPagerState(initialPage = 0) { modularPages.size.coerceAtLeast(1) }

        LaunchedEffect(pagerState, isQsClosedIdle) {
            snapshotFlow { isQsClosedIdle() }
                .collect { closedIdle ->
                    if (closedIdle && pagerState.currentPage != 0) {
                        pagerState.scrollToPage(0)
                    }
                }
        }

        val edgePadding = QuickSettingsShade.Dimensions.HorizontalPadding
        val topClipAllowance = 120.dp
        val bottomClipAllowance = 220.dp
        val pageGridHeight = tileHeight * maxRowsPerPage + rowSpacing * (maxRowsPerPage - 1)

        Column(modifier = modifier) {
            HorizontalPager(
                state = pagerState,
                modifier =
                    Modifier.sysuiResTag("qs_pager")
                        .fillMaxWidth()
                        .lambdaPadding(
                            start = { -edgePadding.roundToPx() },
                            end = { -edgePadding.roundToPx() },
                            top = { -topClipAllowance.roundToPx() },
                            bottom = { -bottomClipAllowance.roundToPx() },
                        )
                        .heightIn(min = pageGridHeight + topClipAllowance + bottomClipAllowance),
                contentPadding =
                    PaddingValues(
                        start = edgePadding,
                        end = edgePadding,
                        top = topClipAllowance,
                        bottom = bottomClipAllowance,
                    ),
                userScrollEnabled =
                    isAlwaysComposedContentVisible() &&
                        (contentKey !is OverlayKey ||
                            layoutState.currentOverlays.any { it == contentKey }),
                pageSpacing = 16.dp,
                beyondViewportPageCount = 1,
                verticalAlignment = Alignment.Top,
            ) { pageIndex ->
                val pagePlaced = modularPages.getOrElse(pageIndex) { emptyList() }
                CompositionLocalProvider(LocalIsCurrentQsPage provides (pagerState.currentPage == pageIndex)) {
                RenderAviumModular2DPage(
                    placedItems = pagePlaced,
                    columns = columns,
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

            val tileBaseRow = LocalQsTileBaseRowIndex.current
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(top = 12.dp)
                        .qsWaterfallRow(
                            rowIndex = (tileBaseRow + maxRowsPerPage).coerceAtMost(8),
                            progressProvider = waterfallProgress,
                            minScale = 0.90f,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                PagerDots(
                    pagerState = pagerState,
                    activeColor = MaterialTheme.colorScheme.onSurface,
                    nonActiveColor =
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.wrapContentWidth(),
                    dotSize = 7.dp,
                    spaceSize = 6.dp,
                    clickToCyclePages = true,
                )
            }
        }
    } else {
        RenderAviumModular2DPage(
            placedItems = modularPages.firstOrNull().orEmpty(),
            columns = columns,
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
    val bounceables = remember(placedItems.size) { List(placedItems.size) { BounceableTileViewModel() } }

    Modular2DGrid(
        columns = columns,
        rowHeight = rowHeight,
        columnSpacing = columnSpacing,
        rowSpacing = rowSpacing,
        placedItems = placedItems,
        modifier = pageModifier,
    ) { placed ->
        val idx = placedItems.indexOf(placed).coerceAtLeast(0)
        val rowIdx = (tileBaseRow + placed.row).coerceAtMost(8)
        val isLargeModule = placed.colSpan >= 2 || placed.rowSpan >= 2
        val waterfallModifier =
            if (waterfallProgress != null) {
                Modifier.qsWaterfallRow(
                    rowIndex = rowIdx,
                    progressProvider = waterfallProgress,
                    minScale = if (isLargeModule) 0.94f else 0.80f,
                )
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
                Element(slot.tile.spec.toElementKey(enableRevealEffect), waterfallModifier) {
                    Tile(
                        tile = slot.tile,
                        iconOnly = iconTilesViewModel.isIconTile(slot.tile.spec),
                        squishiness = squishiness,
                        tileHapticsViewModelFactory = tileHapticsViewModelFactory,
                        coroutineScope = scope,
                        bounceableInfo =
                            bounceables.bounceableInfo(
                                SizedTileImpl(slot.tile, placed.colSpan),
                                index = idx,
                                column = placed.col,
                                columns = columns,
                                isFirstInRow = placed.col == 0,
                                isLastInRow = placed.col + placed.colSpan >= columns,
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
