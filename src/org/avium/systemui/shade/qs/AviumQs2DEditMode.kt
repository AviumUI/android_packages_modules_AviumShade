/*
 * Copyright (C) 2026 The AviumUI Project
 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.avium.systemui.shade.qs

import android.os.SystemClock
import android.view.PointerIcon as AndroidPointerIcon
import org.avium.systemui.shade.dagger.AviumShadeDialogServices
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlinx.coroutines.flow.first
import org.avium.systemui.shade.motion.AviumFrameTiming
import androidx.compose.ui.zIndex
import com.android.compose.modifiers.height
import com.android.systemui.common.ui.compose.PagerDots
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.qs.panels.ui.compose.EditTileListState
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.InactiveTileCornerRadius
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.TileArrangementPadding
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.TileHeight
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditAction
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeTileDefaults
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeTileDefaults.AVAILABLE_TILES_GRID_ALPHA
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeTileDefaults.CurrentTilesGridPadding
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditModeTileDefaults.GridBackgroundCornerRadius
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditTile
import com.android.systemui.qs.panels.ui.compose.infinitegrid.gridHeight
import com.android.systemui.qs.panels.ui.compose.infinitegrid.rememberTileState
import com.android.systemui.qs.panels.ui.compose.infinitegrid.tileBackground
import com.android.systemui.qs.panels.ui.compose.selection.InteractiveTileContainer
import com.android.systemui.qs.panels.ui.compose.selection.MutableSelectionState
import com.android.systemui.qs.panels.ui.compose.selection.QSDragAnchorsData
import com.android.systemui.qs.panels.ui.compose.selection.ResizingState
import com.android.systemui.qs.panels.ui.compose.selection.ResizingState.ResizeOperation
import com.android.systemui.qs.panels.ui.compose.selection.ResizingState.ResizeOperation.FinalResizeOperation
import com.android.systemui.qs.panels.ui.compose.selection.StaticTileBadge
import com.android.systemui.qs.panels.ui.compose.selection.TileState
import com.android.systemui.qs.panels.ui.compose.selection.rememberResizingState
import com.android.systemui.qs.panels.ui.compose.selection.selectableTile
import com.android.systemui.qs.panels.ui.model.TileGridCell
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.ui.composable.QuickSettingsShade
import com.android.systemui.qs.panels.ui.compose.Tooltip
import com.android.systemui.res.R
import org.avium.systemui.shade.R as ShadeR
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ============================================================================
// Avium Native-AOSP 2D Modular Paged Edit Mode
// ============================================================================

private const val AVIUM_WIDGET_SPEC_PREFIX = "__avium_widget_"

private fun aviumWidgetTileSpec(widgetId: String): TileSpec =
    TileSpec.create(AVIUM_WIDGET_SPEC_PREFIX + widgetId)

internal fun isAviumWidgetTileSpec(spec: TileSpec): Boolean =
    spec.spec.startsWith(AVIUM_WIDGET_SPEC_PREFIX)

internal fun aviumWidgetIdFromSpec(spec: TileSpec): String? =
    if (spec.spec.startsWith(AVIUM_WIDGET_SPEC_PREFIX)) {
        spec.spec.removePrefix(AVIUM_WIDGET_SPEC_PREFIX)
    } else {
        null
    }

@Composable
private fun aviumWidgetLabel(widgetId: String): String =
    when (widgetId) {
        AviumQsWidgetIds.MEDIA -> stringResource(ShadeR.string.avium_qs_widget_media)
        AviumQsWidgetIds.BRIGHTNESS -> stringResource(ShadeR.string.avium_qs_widget_brightness)
        AviumQsWidgetIds.VOLUME -> stringResource(ShadeR.string.avium_qs_widget_volume)
        else -> widgetId
    }

@Composable
private fun AviumWidgetIcon(
    widgetId: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    when (widgetId) {
        AviumQsWidgetIds.MEDIA ->
            Icon(
                painter = painterResource(R.drawable.ic_music_note),
                contentDescription = null,
                tint = tint,
                modifier = modifier,
            )
        AviumQsWidgetIds.BRIGHTNESS ->
            Icon(
                imageVector = AviumQsIcons.BrightnessFull,
                contentDescription = null,
                tint = tint,
                modifier = modifier,
            )
        else ->
            Icon(
                imageVector = AviumQsIcons.VolumeHigh,
                contentDescription = null,
                tint = tint,
                modifier = modifier,
            )
    }
}

internal fun removeAviumWidgetFromStore(context: android.content.Context, widgetId: String) {
    val cur = AviumQsModularStore.read(context)
    val nextEntries =
        cur.entries.filterNot { it is AviumQsLayoutEntry.Widget && it.id == widgetId }
    AviumQsModularStore.write(
        context,
        AviumQsModularState(
            entries = nextEntries,
            disabledWidgets = cur.disabledWidgets + widgetId,
        ),
    )
}

internal fun removeRegularTileFromStore(context: android.content.Context, specStr: String) {
    val cur = AviumQsModularStore.read(context)
    val nextEntries =
        cur.entries.filterNot { it is AviumQsLayoutEntry.Tile && it.spec == specStr }
    AviumQsModularStore.write(
        context,
        AviumQsModularState(entries = nextEntries, disabledWidgets = cur.disabledWidgets),
    )
}

private sealed interface ModularEditItem {
    val stableKey: String
    val selectionSpec: TileSpec
    val colSpan: Int
    val rowSpan: Int

    data class Widget(
        val id: String,
        override val colSpan: Int,
        override val rowSpan: Int,
    ) : ModularEditItem {
        override val stableKey: String = "w:$id"
        override val selectionSpec: TileSpec = aviumWidgetTileSpec(id)
    }

    data class Tile(
        val cell: TileGridCell,
        val overrideColSpan: Int? = null,
    ) : ModularEditItem {
        override val stableKey: String = "t:${cell.tile.tileSpec.spec}"
        override val selectionSpec: TileSpec = cell.tile.tileSpec
        override val colSpan: Int = overrideColSpan ?: cell.width
        override val rowSpan: Int = 1
    }
}

private fun reconcileModularEditItems(
    state: AviumQsModularState,
    tileCells: List<TileGridCell>,
    columns: Int,
): List<ModularEditItem> {
    val cellMap = tileCells.associateBy { it.tile.tileSpec.spec }
    val seenTiles = mutableSetOf<String>()
    val result = mutableListOf<ModularEditItem>()

    for (entry in state.entries) {
        when (entry) {
            is AviumQsLayoutEntry.Widget -> {
                if (entry.id !in state.disabledWidgets) {
                    result.add(
                        ModularEditItem.Widget(
                            id = entry.id,
                            colSpan = entry.colSpan.coerceIn(1, columns),
                            rowSpan = entry.rowSpan.coerceIn(1, 2),
                        )
                    )
                }
            }
            is AviumQsLayoutEntry.Tile -> {
                val cell = cellMap[entry.spec]
                if (cell != null && seenTiles.add(entry.spec)) {
                    result.add(ModularEditItem.Tile(cell))
                }
            }
        }
    }

    for (cell in tileCells) {
        if (seenTiles.add(cell.tile.tileSpec.spec)) {
            result.add(ModularEditItem.Tile(cell))
        }
    }
    return result
}

private fun commitModularEditOrder(
    context: android.content.Context,
    items: List<ModularEditItem>,
    disabledWidgets: Set<String>,
    onEditAction: (EditAction) -> Unit,
) {
    val entries =
        items.map { item ->
            when (item) {
                is ModularEditItem.Widget ->
                    AviumQsLayoutEntry.Widget(item.id, item.colSpan, item.rowSpan)
                is ModularEditItem.Tile -> AviumQsLayoutEntry.Tile(item.cell.tile.tileSpec.spec)
            }
        }
    AviumQsModularStore.write(
        context,
        AviumQsModularState(entries = entries, disabledWidgets = disabledWidgets),
    )
    val regularSpecs =
        items.filterIsInstance<ModularEditItem.Tile>().map { it.cell.tile.tileSpec }
    onEditAction(EditAction.SetTiles(regularSpecs))
}

@Composable
internal fun ModularPagedCurrentTilesGrid(
    listState: EditTileListState,
    selectionState: MutableSelectionState,
    maxRowsPerPage: Int,
    onEditAction: (EditAction) -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val primaryColor = MaterialTheme.colorScheme.primary
    val edgePadding = QuickSettingsShade.Dimensions.HorizontalPadding
    val modularState = rememberAviumQsModularState(context)

    val tileCells =
        remember(listState.tiles.toList()) { listState.tiles.filterIsInstance<TileGridCell>() }
    val reconciledItems =
        remember(modularState, tileCells, listState.columns) {
            // Wait until EditTileListState has hydrated regular tiles so Media/Brightness/Volume
            // never mount at temporary wrong coordinates on frame 1 and then slide across the grid.
            if (tileCells.isEmpty()) emptyList()
            else reconcileModularEditItems(modularState, tileCells, listState.columns)
        }

    var workingItems by remember { mutableStateOf(reconciledItems) }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var cornerResizingKey by remember { mutableStateOf<String?>(null) }
    val cornerStretchWState = remember { mutableIntStateOf(0) }
    val cornerStretchHState = remember { mutableIntStateOf(0) }
    var dragFingerRoot by remember { mutableStateOf(Offset.Zero) }
    var dragStartFingerRoot by remember { mutableStateOf(Offset.Zero) }
    var dragStartCellOrigin by remember { mutableStateOf(Offset.Zero) }
    var dragCardSizePx by remember { mutableStateOf(Offset.Zero) }
    val lastReorderNanosRef = remember { longArrayOf(0L) }
    val gridHaptic = LocalHapticFeedback.current
    var isAutoPaging by remember { mutableStateOf(false) }

    LaunchedEffect(reconciledItems, draggingKey, cornerResizingKey) {
        if (draggingKey == null && cornerResizingKey == null) {
            workingItems = reconciledItems
        }
    }

    // Persistent bounds map (pageIndex -> stableKey -> root Rect) so the outer Box outside
    // HorizontalPager can own long-press cross-page drags without ever being disposed mid-drag.
    val pageCellBounds = remember { mutableMapOf<Int, MutableMap<String, Rect>>() }
    var activeDraggedItem by remember { mutableStateOf<ModularEditItem?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            draggingKey = null
            activeDraggedItem = null
            cornerResizingKey = null
        }
    }

    val columns = listState.columns
    val packedPages =
        remember(workingItems, columns, maxRowsPerPage) {
            pack2DCells(
                items = workingItems,
                columns = columns,
                maxRowsPerPage = maxRowsPerPage,
                keyOf = { it.stableKey },
                colSpanOf = { it.colSpan },
                rowSpanOf = { it.rowSpan },
            )
        }
    val showTrailingDragPage =
        draggingKey != null &&
            (packedPages.lastOrNull()?.maxOfOrNull { it.row + it.rowSpan } ?: 0) >= maxRowsPerPage
    val pageCount = (packedPages.size + if (showTrailingDragPage) 1 else 0).coerceAtLeast(1)
    val pagerState = rememberPagerState(initialPage = 0) { pageCount }

    // Scroll to the page containing the newly selected item (matches native PagedCurrentTilesGrid)
    var lastScrolledSelection by remember { mutableStateOf<TileSpec?>(null) }
    LaunchedEffect(selectionState.selection, packedPages) {
        val selected = selectionState.selection
        if (selected == null || selected == lastScrolledSelection || draggingKey != null || cornerResizingKey != null) {
            if (selected == null) lastScrolledSelection = null
            return@LaunchedEffect
        }
        val targetPage =
            packedPages.indexOfFirst { page ->
                page.any { it.item.selectionSpec == selected }
            }
        if (targetPage >= 0) {
            lastScrolledSelection = selected
            if (targetPage != pagerState.settledPage) {
                coroutineScope.launch { pagerState.animateScrollToPage(targetPage) }
            }
        }
    }

    val pageBoxHeight =
        gridHeight(maxRowsPerPage, TileHeight, TileArrangementPadding, CurrentTilesGridPadding)
    val density = LocalDensity.current
    val tileHeightPx = with(density) { TileHeight.toPx() }
    val spacingPx = with(density) { TileArrangementPadding.toPx() }
    val edgeThresholdPx = with(density) { (edgePadding + 32.dp).toPx() }
    val dropOutMarginPx = with(density) { 28.dp.toPx() }

    var pagerBoxPos by remember { mutableStateOf(Offset.Zero) }
    var pagerBoxSize by remember { mutableStateOf(IntSize.Zero) }
    val pageInnerOrigins = remember { mutableMapOf<Int, Offset>() }
    val pageInnerWidths = remember { mutableMapOf<Int, Float>() }

    // Auto-flip page when holding dragged item near left/right edges
    val dragEdgeDir by
        remember(pagerState, draggingKey) {
            derivedStateOf {
                if (draggingKey == null || pagerBoxSize.width <= 0) {
                    0
                } else {
                    val relX = dragFingerRoot.x - pagerBoxPos.x
                    val relY = dragFingerRoot.y - pagerBoxPos.y
                    val insideY = relY >= -edgeThresholdPx && relY <= pagerBoxSize.height + dropOutMarginPx
                    when {
                        !insideY -> 0
                        relX < edgeThresholdPx && pagerState.settledPage > 0 -> -1
                        relX > pagerBoxSize.width - edgeThresholdPx &&
                            pagerState.settledPage < pagerState.pageCount - 1 -> 1
                        else -> 0
                    }
                }
            }
        }
    LaunchedEffect(dragEdgeDir, draggingKey, isAutoPaging) {
        if (draggingKey == null || dragEdgeDir == 0 || isAutoPaging) return@LaunchedEffect
        delay(350L)
        val target = (pagerState.settledPage + dragEdgeDir).coerceIn(0, pagerState.pageCount - 1)
        if (target != pagerState.settledPage) {
            isAutoPaging = true
            coroutineScope.launch {
                try {
                    pagerState.animateScrollToPage(target)
                } finally {
                    isAutoPaging = false
                }
            }
        }
    }

    fun reorderDraggedToCardCenter(cardTopLeftRoot: Offset, pointerRoot: Offset) {
        val activeKey = draggingKey ?: return
        if (isAutoPaging || pagerState.isScrollInProgress) return
        val curPage = pagerState.settledPage
        val origin = pageInnerOrigins[curPage] ?: return
        val innerW = pageInnerWidths[curPage] ?: return
        if (innerW <= 1f) return
        // If dragged below the grid box (remove zone), don't churn order
        if (pointerRoot.y > pagerBoxPos.y + pagerBoxSize.height + dropOutMarginPx) return

        // Brief cooldown prevents micro-jitter while keeping response snappy
        val nowNanos = System.nanoTime()
        if (nowNanos - lastReorderNanosRef[0] < 75_000_000L) return

        val curItems = workingItems
        val currentIdx = curItems.indexOfFirst { it.stableKey == activeKey }
        if (currentIdx < 0) return

        val cellW = (innerW - spacingPx * (columns - 1)) / columns
        val stepX = cellW + spacingPx
        val stepY = tileHeightPx + spacingPx

        // Use the visual center of the dragged card itself (not the thumb grab point)
        val cardW = dragCardSizePx.x.coerceAtLeast(cellW)
        val cardH = dragCardSizePx.y.coerceAtLeast(tileHeightPx)
        val desiredCenterX = (cardTopLeftRoot.x - origin.x) + cardW * 0.5f
        val desiredCenterY = (cardTopLeftRoot.y - origin.y) + cardH * 0.5f

        val moved = curItems[currentIdx]
        val others = curItems.toMutableList().apply { removeAt(currentIdx) }

        fun placementCenterDistSq(candidateList: List<ModularEditItem>): Float {
            val pages =
                pack2DCells(
                    items = candidateList,
                    columns = columns,
                    maxRowsPerPage = maxRowsPerPage,
                    keyOf = { it.stableKey },
                    colSpanOf = { it.colSpan },
                    rowSpanOf = { it.rowSpan },
                )
            val pageCells = pages.getOrNull(curPage) ?: return Float.POSITIVE_INFINITY
            val placed = pageCells.firstOrNull { it.stableKey == activeKey } ?: return Float.POSITIVE_INFINITY
            val cx = placed.col * stepX + (placed.colSpan * cellW + (placed.colSpan - 1) * spacingPx) * 0.5f
            val cy = placed.row * stepY + (placed.rowSpan * tileHeightPx + (placed.rowSpan - 1) * spacingPx) * 0.5f
            val dx = cx - desiredCenterX
            val dy = cy - desiredCenterY
            return dx * dx + dy * dy
        }

        val currentDistSq = placementCenterDistSq(curItems)
        var bestIdx = currentIdx
        var bestDistSq = currentDistSq
        var bestList: List<ModularEditItem>? = null

        val probe = ArrayList<ModularEditItem>(curItems.size)
        for (candIdx in 0..others.size) {
            if (candIdx == currentIdx) continue
            probe.clear()
            probe.addAll(others)
            probe.add(candIdx, moved)
            val dSq = placementCenterDistSq(probe)
            if (dSq < bestDistSq) {
                bestDistSq = dSq
                bestIdx = candIdx
                bestList = probe.toList()
            }
        }

        // Strict hysteresis: only switch when the new simulated 2D placement is unambiguously
        // closer (~26%+ closer in Euclidean distance) than the current placement — mathematically
        // eliminates A <-> B ping-pong oscillation!
        val thresholdSq =
            if (currentDistSq.isInfinite()) Float.POSITIVE_INFINITY else currentDistSq * 0.55f
        if (bestList != null && bestIdx != currentIdx && bestDistSq < thresholdSq) {
            lastReorderNanosRef[0] = nowNanos
            workingItems = bestList
            gridHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val currentWorkingItems by rememberUpdatedState(workingItems)
    val currentDisabledWidgets by rememberUpdatedState(modularState.disabledWidgets)

    fun finishDrag(draggedItem: ModularEditItem, dropRoot: Offset) {
        draggingKey = null
        val droppedOutsideBottom =
            pagerBoxSize.height > 0 && dropRoot.y > pagerBoxPos.y + pagerBoxSize.height + dropOutMarginPx
        if (droppedOutsideBottom) {
            when (draggedItem) {
                is ModularEditItem.Widget -> {
                    selectionState.unSelect()
                    val updated = currentWorkingItems.filterNot { it.stableKey == draggedItem.stableKey }
                    workingItems = updated
                    commitModularEditOrder(
                        context = context,
                        items = updated,
                        disabledWidgets = currentDisabledWidgets + draggedItem.id,
                        onEditAction = onEditAction,
                    )
                }
                is ModularEditItem.Tile -> {
                    if (draggedItem.cell.tile.isRemovable) {
                        selectionState.unSelect()
                        val updated =
                            currentWorkingItems.filterNot { it.stableKey == draggedItem.stableKey }
                        workingItems = updated
                        removeRegularTileFromStore(context, draggedItem.cell.tile.tileSpec.spec)
                        onEditAction(EditAction.RemoveTile(draggedItem.cell.tile.tileSpec))
                    } else {
                        commitModularEditOrder(
                            context,
                            currentWorkingItems,
                            currentDisabledWidgets,
                            onEditAction,
                        )
                    }
                }
            }
        } else {
            commitModularEditOrder(
                context = context,
                items = currentWorkingItems,
                disabledWidgets = currentDisabledWidgets,
                onEditAction = onEditAction,
            )
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        val currentPackedPages by rememberUpdatedState(packedPages)
        val currentCornerResizingKey by rememberUpdatedState(cornerResizingKey)
        val currentReorderDragged by rememberUpdatedState(::reorderDraggedToCardCenter)
        val currentFinishDrag by rememberUpdatedState(::finishDrag)
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        pagerBoxPos = coords.positionInRoot()
                        pagerBoxSize = coords.size
                    }
                    .pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { localOffset ->
                                if (currentCornerResizingKey != null) return@detectDragGesturesAfterLongPress
                                val fingerRoot = pagerBoxPos + localOffset
                                val curPage = pagerState.settledPage
                                val boundsMap = pageCellBounds[curPage] ?: return@detectDragGesturesAfterLongPress
                                val hitEntry =
                                    boundsMap.entries.firstOrNull { (_, rect) ->
                                        rect.contains(fingerRoot)
                                    } ?: return@detectDragGesturesAfterLongPress
                                val hitItem =
                                    currentPackedPages
                                        .getOrNull(curPage)
                                        ?.firstOrNull { it.item.stableKey == hitEntry.key }
                                        ?.item
                                        ?: currentWorkingItems.firstOrNull { it.stableKey == hitEntry.key }
                                        ?: return@detectDragGesturesAfterLongPress
                                val hitRect = hitEntry.value
                                activeDraggedItem = hitItem
                                draggingKey = hitItem.stableKey
                                selectionState.select(hitItem.selectionSpec)
                                dragStartCellOrigin = hitRect.topLeft
                                dragStartFingerRoot = fingerRoot
                                dragFingerRoot = fingerRoot
                                dragCardSizePx = Offset(hitRect.width, hitRect.height)
                                lastReorderNanosRef[0] = 0L
                                gridHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDrag = { change, dragAmount ->
                                if (draggingKey == null) return@detectDragGesturesAfterLongPress
                                change.consume()
                                dragFingerRoot += dragAmount
                                val cardTopLeft =
                                    dragStartCellOrigin + (dragFingerRoot - dragStartFingerRoot)
                                currentReorderDragged(cardTopLeft, dragFingerRoot)
                            },
                            onDragEnd = {
                                val item = activeDraggedItem
                                activeDraggedItem = null
                                if (item != null) {
                                    currentFinishDrag(item, dragFingerRoot)
                                } else {
                                    draggingKey = null
                                }
                            },
                            onDragCancel = {
                                activeDraggedItem = null
                                draggingKey = null
                                workingItems = reconciledItems
                            },
                        )
                    }
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth().sysuiResTag("CurrentTilesGrid"),
                contentPadding = PaddingValues(horizontal = edgePadding),
                pageSpacing = 12.dp,
                userScrollEnabled = draggingKey == null && cornerResizingKey == null && pageCount > 1,
                beyondViewportPageCount = 1,
                verticalAlignment = Alignment.Top,
            ) { pageIndex ->
                val pageItems = packedPages.getOrElse(pageIndex) { emptyList() }
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .height { pageBoxHeight.roundToPx() }
                            .border(
                                width = 2.dp,
                                color = primaryColor,
                                shape = RoundedCornerShape(GridBackgroundCornerRadius),
                            )
                            .drawBehind {
                                drawRoundRect(
                                    primaryColor,
                                    cornerRadius = CornerRadius(GridBackgroundCornerRadius.toPx()),
                                    alpha = .15f,
                                )
                            }
                            .padding(CurrentTilesGridPadding)
                            .onGloballyPositioned { coords ->
                                pageInnerOrigins[pageIndex] = coords.positionInRoot()
                                pageInnerWidths[pageIndex] = coords.size.width.toFloat()
                            }
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val totalWidthPx = constraints.maxWidth
                        val colSpacingPx = with(density) { TileArrangementPadding.roundToPx() }
                        val rowSpacingPx = colSpacingPx
                        val rowHeightPx = with(density) { TileHeight.roundToPx() }
                        val totalSpacing = colSpacingPx * (columns - 1)
                        val baseCellW = ((totalWidthPx - totalSpacing).coerceAtLeast(0)) / columns
                        val extraPx =
                            ((totalWidthPx - totalSpacing).coerceAtLeast(0)) - baseCellW * columns

                        fun colStartPx(col: Int): Int =
                            col * (baseCellW + colSpacingPx) + col.coerceAtMost(extraPx)

                        fun spanWidthPx(col: Int, colSpan: Int): Int {
                            val endCol = (col + colSpan).coerceAtMost(columns)
                            val startX = colStartPx(col)
                            val endX =
                                if (endCol >= columns) totalWidthPx
                                else colStartPx(endCol) - colSpacingPx
                            return (endX - startX).coerceAtLeast(0)
                        }

                        if (totalWidthPx <= 0) return@BoxWithConstraints
                        pageItems.forEach { placed ->
                            val item = placed.item
                            key(item.stableKey) {
                                val targetX = colStartPx(placed.col)
                                val targetY = placed.row * (rowHeightPx + rowSpacingPx)
                                val targetW = spanWidthPx(placed.col, placed.colSpan)
                                val targetH =
                                    (placed.rowSpan * rowHeightPx +
                                            (placed.rowSpan - 1) * rowSpacingPx)
                                        .coerceAtLeast(0)

                                val isDragging = draggingKey == item.stableKey
                                val isCornerResizing = cornerResizingKey == item.stableKey
                                val isSelected = selectionState.selection == item.selectionSpec

                                val animOffset by
                                    animateIntOffsetAsState(
                                        targetValue = IntOffset(targetX, targetY),
                                        animationSpec =
                                            spring(
                                                stiffness = Spring.StiffnessMediumLow,
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                            ),
                                        label = "edit2dOffset",
                                    )
                                // Zero-recomposition 120Hz critically-damped width/height chase spring:
                                // never cancels/restarts coroutines on drag events and drives size
                                // purely in the Layout phase (0 recompositions/sec while dragging).
                                val targetWRef = rememberUpdatedState(targetW.toFloat())
                                val targetHRef = rememberUpdatedState(targetH.toFloat())
                                val resizingRef = rememberUpdatedState(isCornerResizing)
                                val editHostView = LocalView.current
                                val liveWidthPx = remember { mutableFloatStateOf(targetW.toFloat()) }
                                val liveHeightPx = remember { mutableFloatStateOf(targetH.toFloat()) }

                                LaunchedEffect(Unit) {
                                    var wPos = liveWidthPx.floatValue
                                    var wVel = 0f
                                    var hPos = liveHeightPx.floatValue
                                    var hVel = 0f
                                    var lastBaseW = targetWRef.value
                                    var lastBaseH = targetHRef.value
                                    var snapFlightSecW = 0f
                                    var snapFlightSecH = 0f
                                    var lastNanos = 0L

                                    val kPull = 520f
                                    val cPull = 2f * 0.98f * sqrt(kPull)
                                    val kSnap = 280f
                                    val cSnap = 2f * 0.88f * sqrt(kSnap)

                                    fun readGoal(): Pair<Float, Float> {
                                        val bw = targetWRef.value
                                        val bh = targetHRef.value
                                        val active = resizingRef.value
                                        val sw = if (active) cornerStretchWState.intValue.toFloat() else 0f
                                        val sh = if (active) cornerStretchHState.intValue.toFloat() else 0f
                                        return (bw + sw) to (bh + sh)
                                    }

                                    while (true) {
                                        val (gw, gh) = readGoal()
                                        val settled =
                                            abs(gw - wPos) <= 0.35f &&
                                                abs(wVel) <= 1.5f &&
                                                abs(gh - hPos) <= 0.35f &&
                                                abs(hVel) <= 1.5f
                                        if (settled) {
                                            wPos = gw
                                            wVel = 0f
                                            hPos = gh
                                            hVel = 0f
                                            liveWidthPx.floatValue = wPos
                                            liveHeightPx.floatValue = hPos
                                            lastBaseW = targetWRef.value
                                            lastBaseH = targetHRef.value
                                            snapFlightSecW = 0f
                                            snapFlightSecH = 0f
                                            lastNanos = 0L
                                            snapshotFlow { readGoal() }.first { (nw, nh) ->
                                                abs(nw - wPos) > 0.4f || abs(nh - hPos) > 0.4f
                                            }
                                            continue
                                        }

                                        withFrameNanos { frameNanos ->
                                            val dt =
                                                AviumFrameTiming.frameDeltaSeconds(
                                                    frameNanos,
                                                    lastNanos,
                                                    editHostView,
                                                )
                                            lastNanos = frameNanos

                                            val bw = targetWRef.value
                                            val bh = targetHRef.value
                                            if (abs(bw - lastBaseW) > 0.5f) {
                                                lastBaseW = bw
                                                snapFlightSecW = 0.28f
                                            }
                                            if (abs(bh - lastBaseH) > 0.5f) {
                                                lastBaseH = bh
                                                snapFlightSecH = 0.28f
                                            }
                                            if (snapFlightSecW > 0f) snapFlightSecW = (snapFlightSecW - dt).coerceAtLeast(0f)
                                            if (snapFlightSecH > 0f) snapFlightSecH = (snapFlightSecH - dt).coerceAtLeast(0f)

                                            val (liveGw, liveGh) = readGoal()
                                            val active = resizingRef.value
                                            val kw = if (active && snapFlightSecW <= 0f) kPull else kSnap
                                            val cw = if (active && snapFlightSecW <= 0f) cPull else cSnap
                                            val kh = if (active && snapFlightSecH <= 0f) kPull else kSnap
                                            val ch = if (active && snapFlightSecH <= 0f) cPull else cSnap

                                            val subSteps = AviumFrameTiming.subSteps(dt)
                                            val subDt = dt / subSteps
                                            repeat(subSteps) {
                                                val wAcc = (liveGw - wPos) * kw - wVel * cw
                                                wVel += wAcc * subDt
                                                wPos += wVel * subDt

                                                val hAcc = (liveGh - hPos) * kh - hVel * ch
                                                hVel += hAcc * subDt
                                                hPos += hVel * subDt
                                            }
                                            liveWidthPx.floatValue = wPos
                                            liveHeightPx.floatValue = hPos
                                        }
                                    }
                                }

                                val cellOriginRef = remember { arrayOf(Offset.Zero) }
                                val lastDragDeltaRef = remember { arrayOf(Offset.Zero) }
                                val dropOffsetX = remember { Animatable(0f) }
                                val dropOffsetY = remember { Animatable(0f) }
                                var isDropFlying by remember { mutableStateOf(false) }
                                var dropInitialized by remember { mutableStateOf(false) }

                                val dragScale by
                                    animateFloatAsState(
                                        targetValue = if (isDragging) 1.05f else 1f,
                                        animationSpec =
                                            spring(
                                                stiffness = Spring.StiffnessMedium,
                                                dampingRatio = 0.82f,
                                            ),
                                        label = "edit2dDragScale",
                                    )
                                val dragAlpha by
                                    animateFloatAsState(
                                        targetValue = if (isDragging) 0.92f else 1f,
                                        animationSpec =
                                            spring(
                                                stiffness = Spring.StiffnessMedium,
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                            ),
                                        label = "edit2dDragAlpha",
                                    )

                                LaunchedEffect(isDragging) {
                                    if (isDragging) {
                                        isDropFlying = false
                                        dropInitialized = false
                                        dropOffsetX.snapTo(0f)
                                        dropOffsetY.snapTo(0f)
                                    } else {
                                        val startDelta = lastDragDeltaRef[0]
                                        if (hypot(startDelta.x.toDouble(), startDelta.y.toDouble()) > 1f) {
                                            dropOffsetX.snapTo(startDelta.x)
                                            dropOffsetY.snapTo(startDelta.y)
                                            dropInitialized = true
                                            isDropFlying = true
                                            lastDragDeltaRef[0] = Offset.Zero
                                            val flightSpec =
                                                spring<Float>(
                                                    stiffness = Spring.StiffnessMediumLow,
                                                    dampingRatio = 0.86f,
                                                )
                                            coroutineScope {
                                                launch { dropOffsetX.animateTo(0f, flightSpec) }
                                                launch { dropOffsetY.animateTo(0f, flightSpec) }
                                            }
                                            isDropFlying = false
                                            dropInitialized = false
                                        } else {
                                            lastDragDeltaRef[0] = Offset.Zero
                                        }
                                    }
                                }

                                DisposableEffect(pageIndex, item.stableKey) {
                                    onDispose {
                                        pageCellBounds[pageIndex]?.remove(item.stableKey)
                                    }
                                }
                                // Dragging is handled by the persistent outer Box wrapping HorizontalPager
                                // so cross-page moves never dispose/cancel the active pointer gesture.
                                val dragGestureModifier = Modifier

                                val minBoxW = (baseCellW * 0.82f).roundToInt().coerceAtLeast(1)
                                val minBoxH = (rowHeightPx * 0.82f).roundToInt().coerceAtLeast(1)

                                // Soft reserved landing-slot ghost while dragging this card
                                if (isDragging) {
                                    val ghostRadius =
                                        if (item is ModularEditItem.Widget) ModularTileCornerRadius
                                        else InactiveTileCornerRadius
                                    Box(
                                        modifier =
                                            Modifier.offset { animOffset }
                                                .layout { measurable, _ ->
                                                    val wPx =
                                                        liveWidthPx.floatValue
                                                            .roundToInt()
                                                            .coerceAtLeast(minBoxW)
                                                    val hPx =
                                                        liveHeightPx.floatValue
                                                            .roundToInt()
                                                            .coerceAtLeast(minBoxH)
                                                    val placeable =
                                                        measurable.measure(
                                                            Constraints.fixed(wPx, hPx)
                                                        )
                                                    layout(wPx, hPx) { placeable.place(0, 0) }
                                                }
                                                .zIndex(0.5f)
                                                .clip(RoundedCornerShape(ghostRadius))
                                                .background(primaryColor.copy(alpha = 0.14f))
                                                .border(
                                                    width = 1.5.dp,
                                                    color = primaryColor.copy(alpha = 0.45f),
                                                    shape = RoundedCornerShape(ghostRadius),
                                                )
                                    )
                                }

                                Box(
                                    modifier =
                                        Modifier.offset { animOffset }
                                            .layout { measurable, _ ->
                                                val wPx = liveWidthPx.floatValue.roundToInt().coerceAtLeast(minBoxW)
                                                val hPx = liveHeightPx.floatValue.roundToInt().coerceAtLeast(minBoxH)
                                                val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
                                                layout(wPx, hPx) { placeable.place(0, 0) }
                                            }
                                            .zIndex(
                                                when {
                                                    isCornerResizing -> 25f
                                                    isDragging -> 22f
                                                    isDropFlying -> 20f
                                                    isSelected -> 5f
                                                    else -> 1f
                                                }
                                            )
                                            .onGloballyPositioned {
                                                val pos = it.positionInRoot()
                                                if (!isDragging && !isDropFlying && !isCornerResizing) {
                                                    cellOriginRef[0] = pos
                                                }
                                                val sz = it.size
                                                if (sz.width > 0 && sz.height > 0) {
                                                    pageCellBounds
                                                        .getOrPut(pageIndex) { mutableMapOf() }[
                                                        item.stableKey
                                                    ] =
                                                        Rect(
                                                            left = pos.x,
                                                            top = pos.y,
                                                            right = pos.x + sz.width,
                                                            bottom = pos.y + sz.height,
                                                        )
                                                }
                                            }
                                            .graphicsLayer {
                                                if (isDragging) {
                                                    val desiredRoot =
                                                        dragStartCellOrigin +
                                                            (dragFingerRoot - dragStartFingerRoot)
                                                    val currentSlotRoot =
                                                        (pageInnerOrigins[pageIndex] ?: Offset.Zero) +
                                                            Offset(
                                                                animOffset.x.toFloat(),
                                                                animOffset.y.toFloat(),
                                                            )
                                                    val delta = desiredRoot - currentSlotRoot
                                                    lastDragDeltaRef[0] = delta
                                                    translationX = delta.x
                                                    translationY = delta.y
                                                } else if (dropInitialized && isDropFlying) {
                                                    translationX = dropOffsetX.value
                                                    translationY = dropOffsetY.value
                                                } else if (
                                                    lastDragDeltaRef[0] != Offset.Zero &&
                                                        !dropInitialized
                                                ) {
                                                    // Zero 1-frame snap between release and LaunchedEffect start
                                                    translationX = lastDragDeltaRef[0].x
                                                    translationY = lastDragDeltaRef[0].y
                                                }
                                                scaleX = dragScale
                                                scaleY = dragScale
                                                alpha = dragAlpha
                                            }
                                ) {
                                    val itemFlatIndex =
                                        workingItems.indexOfFirst { it.stableKey == item.stableKey }
                                    val moveEarlierAction: (() -> Unit)? =
                                        if (itemFlatIndex > 0) {
                                            {
                                                val list = currentWorkingItems.toMutableList()
                                                val curIdx =
                                                    list.indexOfFirst {
                                                        it.stableKey == item.stableKey
                                                    }
                                                if (curIdx > 0) {
                                                    val moved = list.removeAt(curIdx)
                                                    list.add(curIdx - 1, moved)
                                                    workingItems = list
                                                    commitModularEditOrder(
                                                        context,
                                                        list,
                                                        currentDisabledWidgets,
                                                        onEditAction,
                                                    )
                                                }
                                            }
                                        } else {
                                            null
                                        }
                                    val moveLaterAction: (() -> Unit)? =
                                        if (itemFlatIndex in 0 until workingItems.lastIndex) {
                                            {
                                                val list = currentWorkingItems.toMutableList()
                                                val curIdx =
                                                    list.indexOfFirst {
                                                        it.stableKey == item.stableKey
                                                    }
                                                if (curIdx in 0 until list.lastIndex) {
                                                    val moved = list.removeAt(curIdx)
                                                    list.add(curIdx + 1, moved)
                                                    workingItems = list
                                                    commitModularEditOrder(
                                                        context,
                                                        list,
                                                        currentDisabledWidgets,
                                                        onEditAction,
                                                    )
                                                }
                                            }
                                        } else {
                                            null
                                        }
                                    when (item) {
                                        is ModularEditItem.Tile -> {
                                            NativeModularRegularEditCell(
                                                cell = item.cell,
                                                effectiveIsIcon = item.colSpan <= 1,
                                                selectionState = selectionState,
                                                largeTilesSpan = listState.largeTilesSpan,
                                                baseCellWidthPx = baseCellW,
                                                colSpacingPx = colSpacingPx,
                                                dragModifier = dragGestureModifier,
                                                onMoveEarlier = moveEarlierAction,
                                                onMoveLater = moveLaterAction,
                                                onRemove = {
                                                    selectionState.unSelect()
                                                    removeRegularTileFromStore(
                                                        context,
                                                        item.cell.tile.tileSpec.spec,
                                                    )
                                                    onEditAction(
                                                        EditAction.RemoveTile(
                                                            item.cell.tile.tileSpec
                                                        )
                                                    )
                                                },
                                                onStretchChange = { active, sw ->
                                                    if (active) {
                                                        cornerResizingKey = item.stableKey
                                                        cornerStretchWState.intValue = sw
                                                        cornerStretchHState.intValue = 0
                                                    } else if (cornerResizingKey == item.stableKey) {
                                                        cornerResizingKey = null
                                                        cornerStretchWState.intValue = 0
                                                        cornerStretchHState.intValue = 0
                                                    }
                                                },
                                                onLiveSnapToIcon = { toIcon ->
                                                    val nextSpan =
                                                        if (toIcon) 1 else listState.largeTilesSpan
                                                    workingItems =
                                                        currentWorkingItems.map {
                                                            if (it.stableKey == item.stableKey && it is ModularEditItem.Tile) {
                                                                it.copy(overrideColSpan = nextSpan)
                                                            } else {
                                                                it
                                                            }
                                                        }
                                                },
                                                onCommitResizeToIcon = { toIcon ->
                                                    val isIcon =
                                                        item.cell.tile.tileSpec !in
                                                            listState.largeTilesSpecs
                                                    if (isIcon != toIcon) {
                                                        onEditAction(
                                                            EditAction.ResizeTile(
                                                                item.cell.tile.tileSpec,
                                                                toIcon,
                                                            )
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                        is ModularEditItem.Widget -> {
                                            NativeModularWidgetEditCell(
                                                widget = item,
                                                selectionState = selectionState,
                                                baseCellWidthPx = baseCellW,
                                                colSpacingPx = colSpacingPx,
                                                rowHeightPx = rowHeightPx,
                                                rowSpacingPx = rowSpacingPx,
                                                dragModifier = dragGestureModifier,
                                                onMoveEarlier = moveEarlierAction,
                                                onMoveLater = moveLaterAction,
                                                onStretchChange = { active, sw, sh ->
                                                    if (active) {
                                                        cornerResizingKey = item.stableKey
                                                        cornerStretchWState.intValue = sw
                                                        cornerStretchHState.intValue = sh
                                                    } else if (cornerResizingKey == item.stableKey) {
                                                        cornerResizingKey = null
                                                        cornerStretchWState.intValue = 0
                                                        cornerStretchHState.intValue = 0
                                                    }
                                                },
                                                onLiveSnapSize = { newCol, newRow ->
                                                    workingItems =
                                                        currentWorkingItems.map {
                                                            if (it.stableKey == item.stableKey && it is ModularEditItem.Widget) {
                                                                it.copy(
                                                                    colSpan = newCol,
                                                                    rowSpan = newRow,
                                                                )
                                                            } else {
                                                                it
                                                            }
                                                        }
                                                },
                                                onCommitResize = { newCol, newRow ->
                                                    val updated =
                                                        currentWorkingItems.map {
                                                            if (it.stableKey == item.stableKey && it is ModularEditItem.Widget) {
                                                                it.copy(
                                                                    colSpan = newCol,
                                                                    rowSpan = newRow,
                                                                )
                                                            } else {
                                                                it
                                                            }
                                                        }
                                                    workingItems = updated
                                                    commitModularEditOrder(
                                                        context,
                                                        updated,
                                                        currentDisabledWidgets,
                                                        onEditAction,
                                                    )
                                                },
                                                onRemove = {
                                                    selectionState.unSelect()
                                                    val updated =
                                                        currentWorkingItems.filterNot {
                                                            it.stableKey == item.stableKey
                                                        }
                                                    workingItems = updated
                                                    commitModularEditOrder(
                                                        context,
                                                        updated,
                                                        currentDisabledWidgets + item.id,
                                                        onEditAction,
                                                    )
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (pageCount > 1) {
            Spacer(Modifier.height(10.dp))
            PagerDots(
                pagerState = pagerState,
                activeColor = MaterialTheme.colorScheme.onSurface,
                nonActiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.wrapContentWidth(),
                dotSize = 7.dp,
                spaceSize = 6.dp,
                clickToCyclePages = true,
            )
        }
    }
}

/**
 * Progressive magnetic resistance curve: small pulls away from the currently snapped detent
 * feel firm (~25-30% follow ratio) and smoothly saturate toward [maxStretchPx] until the
 * finger crosses the snap threshold and clicks cleanly into the next size.
 */
private fun magneticStretchPx(deltaPx: Float, maxStretchPx: Float): Int {
    if (deltaPx == 0f || maxStretchPx <= 0f) return 0
    val ratio = (abs(deltaPx) / (maxStretchPx * 3.0f)).coerceAtMost(3.5f)
    val resisted = maxStretchPx * tanh(ratio.toDouble()).toFloat()
    return (if (deltaPx >= 0f) resisted else -resisted).roundToInt()
}

/**
 * Exact same 120Hz critically-damped chase physics used by WindowBackgroundBlur
 * (kIn=72 zeta=0.98 blurring in, kOut=125 zeta=0.96 clearing out, 2x sub-stepped):
 * parks at 0% CPU when settled, chases finger pull with silky momentum, and clears
 * after a size snap with the identical organic damped tail.
 */
@Composable
private fun rememberDampedChaseBlurDpState(
    targetBlurDp: () -> Float,
    snapPulseCount: () -> Int,
    snapPeakDp: Float = 11.5f,
): FloatState {
    val blurHostView = LocalView.current
    val chasingDp = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var pos = 0f
        var vel = 0f
        var lastNanos = 0L
        var lastPulse = snapPulseCount()
        var holdRemainingSec = 0f

        val kIn = 72f
        val cIn = 2f * 0.98f * sqrt(kIn)
        val kOut = 125f
        val cOut = 2f * 0.96f * sqrt(kOut)

        while (true) {
            val curPulse = snapPulseCount()
            if (curPulse != lastPulse) {
                lastPulse = curPulse
                if (pos < snapPeakDp * 0.85f) {
                    pos = maxOf(pos, snapPeakDp * 0.92f)
                }
                if (vel < 0f) vel = 0f
                holdRemainingSec = 0.045f
            }

            val rawTarget = targetBlurDp().coerceAtLeast(0f)
            val effectiveTarget = if (holdRemainingSec > 0f) maxOf(rawTarget, snapPeakDp) else rawTarget

            val settled =
                holdRemainingSec <= 0f &&
                    abs(effectiveTarget - pos) <= 0.08f &&
                    abs(vel) <= 0.15f

            if (settled) {
                pos = effectiveTarget
                vel = 0f
                chasingDp.floatValue = pos.coerceAtLeast(0f)
                lastNanos = 0L
                snapshotFlow { targetBlurDp() to snapPulseCount() }.first { (t, p) ->
                    p != lastPulse || abs(t.coerceAtLeast(0f) - pos) > 0.1f
                }
                continue
            }

            withFrameNanos { frameNanos ->
                val livePulse = snapPulseCount()
                if (livePulse != lastPulse) {
                    lastPulse = livePulse
                    if (pos < snapPeakDp * 0.85f) {
                        pos = maxOf(pos, snapPeakDp * 0.92f)
                    }
                    if (vel < 0f) vel = 0f
                    holdRemainingSec = 0.045f
                }
                val dt = AviumFrameTiming.frameDeltaSeconds(frameNanos, lastNanos, blurHostView)
                lastNanos = frameNanos
                if (holdRemainingSec > 0f) {
                    holdRemainingSec = (holdRemainingSec - dt).coerceAtLeast(0f)
                }

                val liveRaw = targetBlurDp().coerceAtLeast(0f)
                val liveTarget =
                    if (holdRemainingSec > 0f) maxOf(liveRaw, snapPeakDp) else liveRaw

                val isClearing = liveTarget < pos
                val k = if (isClearing) kOut else kIn
                val c = if (isClearing) cOut else cIn
                val subSteps = AviumFrameTiming.subSteps(dt)
                val subDt = dt / subSteps
                repeat(subSteps) {
                    val acc = (liveTarget - pos) * k - vel * c
                    vel += acc * subDt
                    pos += vel * subDt
                }
                if (pos < 0f) {
                    pos = 0f
                    vel = 0f
                }
                chasingDp.floatValue = pos
            }
        }
    }

    return chasingDp
}

/**
 * Regular 1-row EditTile cell featuring a concentric right-edge curved arc resize handle
 * with magnetic resistance, snap detent threshold, and immediate live layout reflow.
 */
@Composable
private fun NativeModularRegularEditCell(
    cell: TileGridCell,
    effectiveIsIcon: Boolean,
    selectionState: MutableSelectionState,
    largeTilesSpan: Int,
    baseCellWidthPx: Int,
    colSpacingPx: Int,
    dragModifier: Modifier,
    onMoveEarlier: (() -> Unit)?,
    onMoveLater: (() -> Unit)?,
    onRemove: () -> Unit,
    onStretchChange: (active: Boolean, stretchW: Int) -> Unit,
    onLiveSnapToIcon: (toIcon: Boolean) -> Unit,
    onCommitResizeToIcon: (toIcon: Boolean) -> Unit,
) {
    val tileSpec = cell.tile.tileSpec
    val tileState by rememberTileState(cell.tile, selectionState)
    val resizingState = rememberResizingState(tileSpec, effectiveIsIcon)

    val w1 = baseCellWidthPx.toFloat().coerceAtLeast(1f)
    val w2 =
        (largeTilesSpan * baseCellWidthPx + (largeTilesSpan - 1) * colSpacingPx)
            .toFloat()
            .coerceAtLeast(w1 + 1f)
    val stepW = (w2 - w1).coerceAtLeast(1f)

    LaunchedEffect(effectiveIsIcon, baseCellWidthPx, largeTilesSpan, colSpacingPx) {
        if (baseCellWidthPx > 0) {
            val curW = if (effectiveIsIcon) w1.roundToInt() else w2.roundToInt()
            resizingState.updateAnchors(
                QSDragAnchorsData(effectiveIsIcon, curW),
                largeTilesSpan,
                colSpacingPx,
            )
            resizingState.updateCurrentValue(effectiveIsIcon)
        }
    }

    val colors = EditModeTileDefaults.editTileColors()
    val primary = MaterialTheme.colorScheme.primary
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val density = LocalDensity.current
    val maxStretchPx = with(density) { 22.dp.toPx() }

    val currentIsIcon by rememberUpdatedState(effectiveIsIcon)
    val currentOnStretchChange by rememberUpdatedState(onStretchChange)
    val currentOnLiveSnap by rememberUpdatedState(onLiveSnapToIcon)
    val currentOnCommit by rememberUpdatedState(onCommitResizeToIcon)

    var isArcDragging by remember { mutableStateOf(false) }
    var pullBlurProgress by remember { mutableFloatStateOf(0f) }
    var snapBlurPulse by remember { mutableIntStateOf(0) }
    val handleOriginRef = remember { arrayOf(Offset.Zero) }

    val dampedBlurState =
        rememberDampedChaseBlurDpState(
            targetBlurDp = { pullBlurProgress * 11.5f },
            snapPulseCount = { snapBlurPulse },
            snapPeakDp = 11.5f,
        )

    fun triggerSnapClarify() {
        snapBlurPulse += 1
    }

    val isSelected = tileState == TileState.Selected || isArcDragging
    val showBorder = isSelected || tileState == TileState.Placeable
    val borderAlpha by animateFloatAsState(if (showBorder) 1f else 0f, label = "regularBorderAlpha")
    val arcStrokeDp by
        animateDpAsState(
            targetValue =
                when {
                    isArcDragging -> 4.5.dp
                    isSelected -> 3.8.dp
                    else -> 2.8.dp
                },
            label = "regularArcStroke",
        )
    val arcAlpha by
        animateFloatAsState(
            targetValue = if (isSelected) 1f else 0.42f,
            label = "regularArcAlpha",
        )
    val animEditProgress by
        animateFloatAsState(
            targetValue = if (effectiveIsIcon) 0f else 1f,
            animationSpec =
                spring(
                    stiffness = Spring.StiffnessMedium,
                    dampingRatio = Spring.DampingRatioNoBouncy,
                ),
            label = "regularEditProgress",
        )

    val rightArcDragModifier =
        Modifier.onGloballyPositioned { handleOriginRef[0] = it.positionInRoot() }
            .pointerInput(tileSpec, baseCellWidthPx, colSpacingPx, largeTilesSpan) {
                val slop = viewConfig.touchSlop * 0.45f
                val snapThreshold = stepW * 0.56f
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val startFingerRoot = handleOriginRef[0] + down.position
                    val downTimeMs = down.uptimeMillis
                    var detentFingerX = startFingerRoot.x
                    var locked = false
                    var rejected = false

                    val initialIcon = currentIsIcon
                    var curSnappedIcon = initialIcon
                    var resizeEnded = false

                    try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change =
                            event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break

                        if (!change.pressed) {
                            if (locked) {
                                change.consume()
                                resizeEnded = true
                                isArcDragging = false
                                pullBlurProgress = 0f
                                currentOnStretchChange(false, 0)
                                if (curSnappedIcon != initialIcon) {
                                    currentOnCommit(curSnappedIcon)
                                }
                            } else if (
                                !rejected &&
                                    !change.isConsumed &&
                                    (change.uptimeMillis - downTimeMs) <
                                        viewConfig.longPressTimeoutMillis
                            ) {
                                // Clean tap on right curved arc: select & toggle 1x1 <-> 2x1
                                change.consume()
                                selectionState.select(tileSpec)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                triggerSnapClarify()
                                currentOnLiveSnap(!initialIcon)
                                currentOnCommit(!initialIcon)
                            }
                            break
                        }

                        if (!locked && change.isConsumed) {
                            rejected = true
                            continue
                        }

                        val fingerRoot = handleOriginRef[0] + change.position
                        val totalDx = fingerRoot.x - startFingerRoot.x
                        val totalDy = fingerRoot.y - startFingerRoot.y

                        if (!locked && !rejected) {
                            if (hypot(totalDx.toDouble(), totalDy.toDouble()) >= slop) {
                                locked = true
                                isArcDragging = true
                                selectionState.select(tileSpec)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                change.consume()
                            }
                        }

                        if (locked) {
                            change.consume()
                            val dx = fingerRoot.x - detentFingerX
                            val shouldSnapToLarge = curSnappedIcon && dx >= snapThreshold
                            val shouldSnapToIcon = !curSnappedIcon && dx <= -snapThreshold

                            if (shouldSnapToLarge || shouldSnapToIcon) {
                                curSnappedIcon = !curSnappedIcon
                                detentFingerX = fingerRoot.x
                                pullBlurProgress = 0f
                                triggerSnapClarify()
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                // Snap IMMEDIATELY -> real-time layout reflow while finger is down!
                                currentOnLiveSnap(curSnappedIcon)
                                currentOnStretchChange(true, 0)
                            } else {
                                // Magnetic pull resistance only toward valid resize direction; solid stop at bounds
                                val canPullThisWay = (curSnappedIcon && dx > 0f) || (!curSnappedIcon && dx < 0f)
                                val sw = if (canPullThisWay) magneticStretchPx(dx, maxStretchPx) else 0
                                pullBlurProgress =
                                    if (canPullThisWay) (abs(dx) / snapThreshold).coerceIn(0f, 1f)
                                    else 0f
                                currentOnStretchChange(true, sw)
                            }
                        }
                    }
                    } finally {
                        if (locked && !resizeEnded) {
                            resizeEnded = true
                            isArcDragging = false
                            pullBlurProgress = 0f
                            currentOnStretchChange(false, 0)
                            if (curSnappedIcon != initialIcon) {
                                currentOnCommit(curSnappedIcon)
                            }
                        }
                    }
                }
            }

    DisposableEffect(tileSpec) {
        onDispose {
            if (isArcDragging) {
                isArcDragging = false
                pullBlurProgress = 0f
                currentOnStretchChange(false, 0)
            }
        }
    }

    val borderWidthDp = 2.dp
    val cornerRadiusDp = InactiveTileCornerRadius
    val context = LocalContext.current
    val tileLabel = cell.tile.label.text
    val selectLabel = stringResource(R.string.accessibility_qs_edit_select)
    val unselectLabel = stringResource(R.string.accessibility_qs_edit_unselect)
    val moveEarlierLabel = stringResource(ShadeR.string.avium_qs_edit_move_earlier)
    val moveLaterLabel = stringResource(ShadeR.string.avium_qs_edit_move_later)
    val toggleSizeLabel =
        stringResource(
            if (effectiveIsIcon) R.string.accessibility_qs_edit_increase_tile_size_action
            else R.string.accessibility_qs_edit_decrease_tile_size_action,
            tileLabel,
        )
    val removeLabel = stringResource(ShadeR.string.avium_qs_edit_remove_item, tileLabel)
    val resizeHandleLabel = stringResource(ShadeR.string.avium_qs_edit_resize_handle, tileLabel)
    val selectedStateLabel = stringResource(ShadeR.string.avium_qs_edit_selected_state)
    val sizeDesc =
        stringResource(
            ShadeR.string.avium_qs_edit_size_format,
            if (effectiveIsIcon) 1 else largeTilesSpan,
            1,
        )
    val horizontalResizeCursor =
        remember(context) {
            PointerIcon(
                AndroidPointerIcon.getSystemIcon(
                    context,
                    AndroidPointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW,
                )
            )
        }

    Tooltip(text = tileLabel, enabled = !isArcDragging) { tooltipMod ->
    Box(
        modifier =
            tooltipMod
                .fillMaxSize()
                .pointerHoverIcon(PointerIcon.Hand)
                .semantics(mergeDescendants = true) {
                    contentDescription = tileLabel
                    selected = isSelected
                    stateDescription =
                        if (isSelected) "$selectedStateLabel, $sizeDesc" else sizeDesc
                    val actions = mutableListOf<CustomAccessibilityAction>()
                    actions.add(
                        CustomAccessibilityAction(if (isSelected) unselectLabel else selectLabel) {
                            if (isSelected) selectionState.unSelect()
                            else selectionState.select(tileSpec)
                            true
                        }
                    )
                    actions.add(
                        CustomAccessibilityAction(toggleSizeLabel) {
                            val nextIcon = !currentIsIcon
                            currentOnLiveSnap(nextIcon)
                            currentOnCommit(nextIcon)
                            true
                        }
                    )
                    if (onMoveEarlier != null) {
                        actions.add(
                            CustomAccessibilityAction(moveEarlierLabel) {
                                onMoveEarlier()
                                true
                            }
                        )
                    }
                    if (onMoveLater != null) {
                        actions.add(
                            CustomAccessibilityAction(moveLaterLabel) {
                                onMoveLater()
                                true
                            }
                        )
                    }
                    actions.add(
                        CustomAccessibilityAction(removeLabel) {
                            onRemove()
                            true
                        }
                    )
                    customActions = actions
                }
                .drawWithContent {
                    drawContent()
                    if (borderAlpha > 0.001f) {
                        val bw = borderWidthDp.toPx()
                        val outerCr =
                            cornerRadiusDp.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
                        val strokeCr = (outerCr - bw / 2f).coerceAtLeast(0f)
                        drawRoundRect(
                            brush = SolidColor(primary),
                            cornerRadius = CornerRadius(strokeCr, strokeCr),
                            topLeft = Offset(bw / 2f, bw / 2f),
                            size = Size(size.width - bw, size.height - bw),
                            style = Stroke(bw),
                            alpha = borderAlpha,
                        )
                    }
                }
    ) {
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .indication(
                        interactionSource = interactionSource,
                        indication =
                            ripple(focusRingShape = RoundedCornerShape(InactiveTileCornerRadius)),
                    )
                    .then(dragModifier)
                    .tileBackground(
                        cornerRadius = InactiveTileCornerRadius,
                        color = { colors.background },
                    )
                    .selectableTile(tileSpec, selectionState)
        ) {
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .graphicsLayer {
                            val blurDp = dampedBlurState.floatValue
                            val blurPx = (blurDp * this.density).coerceAtLeast(0f)
                            renderEffect =
                                if (blurPx >= 0.5f) {
                                    BlurEffect(blurPx, blurPx, TileMode.Decal)
                                } else {
                                    null
                                }
                            alpha = 1f - (blurDp / 12f).coerceIn(0f, 1f) * 0.20f
                        }
            ) {
                EditTile(
                    tile = cell.tile,
                    state = resizingState,
                    progress = { animEditProgress },
                    colors = colors,
                )
            }

            // Concentric right-edge curved arc resize handle (centered at 0 deg / 3 o'clock)
            Box(
                modifier =
                    Modifier.align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .size(width = if (effectiveIsIcon) 28.dp else 40.dp, height = TileHeight)
                        .pointerHoverIcon(horizontalResizeCursor)
                        .semantics {
                            contentDescription = resizeHandleLabel
                            role = Role.Button
                        }
                        .systemGestureExclusion()
                        .then(rightArcDragModifier)
                        .drawBehind {
                            val outerR =
                                cornerRadiusDp.toPx().coerceAtMost(size.height / 2f)
                            val inset = 7.dp.toPx()
                            val arcR = (outerR - inset).coerceAtLeast(8.dp.toPx())
                            val diameter = arcR * 2f
                            val topLeft =
                                Offset(
                                    x = size.width - inset - diameter,
                                    y = size.height / 2f - arcR,
                                )
                            drawArc(
                                color = primary.copy(alpha = arcAlpha),
                                startAngle = -20f,
                                sweepAngle = 40f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = Size(diameter, diameter),
                                style =
                                    Stroke(
                                        width = arcStrokeDp.toPx(),
                                        cap = StrokeCap.Round,
                                    ),
                            )
                        }
            )
        }
    }
    }
}

/**
 * Modular widget edit cell for Media / Brightness / Volume featuring a concentric curved arc
 * resize handle tucked cleanly inside the bottom-right rounded corner, with magnetic pull
 * resistance, detent snap thresholds, and immediate live layout reflow while dragging.
 */
@Composable
private fun NativeModularWidgetEditCell(
    widget: ModularEditItem.Widget,
    selectionState: MutableSelectionState,
    baseCellWidthPx: Int,
    colSpacingPx: Int,
    rowHeightPx: Int,
    rowSpacingPx: Int,
    dragModifier: Modifier,
    onMoveEarlier: (() -> Unit)?,
    onMoveLater: (() -> Unit)?,
    onStretchChange: (active: Boolean, stretchW: Int, stretchH: Int) -> Unit,
    onLiveSnapSize: (Int, Int) -> Unit,
    onCommitResize: (Int, Int) -> Unit,
    onRemove: () -> Unit,
) {
    val widgetSpec = widget.selectionSpec
    val tileState =
        when {
            selectionState.placementEnabled && selectionState.selection == widgetSpec ->
                TileState.Placeable
            selectionState.placementEnabled -> TileState.GreyedOut
            selectionState.selection == widgetSpec -> TileState.Selected
            else -> TileState.None
        }

    val colors = EditModeTileDefaults.editTileColors()
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val density = LocalDensity.current
    val maxStretchW = with(density) { 26.dp.toPx() }
    val maxStretchH = with(density) { 18.dp.toPx() }

    val currentWidget by rememberUpdatedState(widget)
    val currentOnStretchChange by rememberUpdatedState(onStretchChange)
    val currentOnLiveSnap by rememberUpdatedState(onLiveSnapSize)
    val currentOnCommit by rememberUpdatedState(onCommitResize)

    var isCornerDragging by remember { mutableStateOf(false) }
    var pullBlurProgress by remember { mutableFloatStateOf(0f) }
    var snapBlurPulse by remember { mutableIntStateOf(0) }
    val handleOriginRef = remember { arrayOf(Offset.Zero) }

    val dampedBlurState =
        rememberDampedChaseBlurDpState(
            targetBlurDp = { pullBlurProgress * 11.5f },
            snapPulseCount = { snapBlurPulse },
            snapPeakDp = 11.5f,
        )

    fun triggerSnapClarify() {
        snapBlurPulse += 1
    }

    val isSelected = tileState == TileState.Selected || isCornerDragging
    val showBorder = isSelected || tileState == TileState.Placeable
    val borderAlpha by animateFloatAsState(if (showBorder) 1f else 0f, label = "modularBorderAlpha")
    val arcStrokeDp by
        animateDpAsState(
            targetValue =
                when {
                    isCornerDragging -> 4.5.dp
                    isSelected -> 3.8.dp
                    else -> 3.dp
                },
            label = "cornerArcStroke",
        )

    val isVertical = widget.rowSpan > widget.colSpan

    // Keep high contrast on both dark primary fill (1x2 sliders) and light card surface (Media / 2x1 / 4x1).
    val handleOverPrimaryFill = widget.id != AviumQsWidgetIds.MEDIA && isVertical
    val arcColor =
        if (handleOverPrimaryFill) {
            onPrimary.copy(alpha = if (isSelected) 0.96f else 0.72f)
        } else {
            primary.copy(alpha = if (isSelected) 1f else 0.62f)
        }

    fun wForCols(cols: Int): Float =
        (cols * baseCellWidthPx + (cols - 1) * colSpacingPx).toFloat().coerceAtLeast(1f)

    fun hForRows(rows: Int): Float =
        (rows * rowHeightPx + (rows - 1) * rowSpacingPx).toFloat().coerceAtLeast(1f)

    val cornerDragModifier =
        Modifier.onGloballyPositioned { handleOriginRef[0] = it.positionInRoot() }
            .pointerInput(widget.id, baseCellWidthPx, colSpacingPx, rowHeightPx, rowSpacingPx) {
                val slop = viewConfig.touchSlop * 0.45f
                val step12 = (wForCols(2) - wForCols(1)).coerceAtLeast(1f)
                val step24 = (wForCols(4) - wForCols(2)).coerceAtLeast(1f)
                val stepH = (hForRows(2) - hForRows(1)).coerceAtLeast(1f)

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val startFingerRoot = handleOriginRef[0] + down.position
                    var detentFingerRoot = startFingerRoot
                    var locked = false

                    val wInit = currentWidget
                    val initialCols = wInit.colSpan
                    val initialRows = wInit.rowSpan
                    var curCols = initialCols
                    var curRows = initialRows
                    var resizeEnded = false

                    try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change =
                            event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break

                        if (!change.pressed) {
                            change.consume()
                            if (locked) {
                                resizeEnded = true
                                isCornerDragging = false
                                pullBlurProgress = 0f
                                currentOnStretchChange(false, 0, 0)
                                if (curCols != initialCols || curRows != initialRows) {
                                    currentOnCommit(curCols, curRows)
                                }
                            } else {
                                // Clean tap on curved corner arc: select & cycle size immediately
                                selectionState.select(wInit.selectionSpec)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                triggerSnapClarify()
                                val (nextCol, nextRow) =
                                    AviumQsWidgetIds.nextSize(wInit.id, initialCols, initialRows)
                                currentOnCommit(nextCol, nextRow)
                            }
                            break
                        }

                        val fingerRoot = handleOriginRef[0] + change.position
                        val totalDx = fingerRoot.x - startFingerRoot.x
                        val totalDy = fingerRoot.y - startFingerRoot.y

                        if (!locked) {
                            if (hypot(totalDx.toDouble(), totalDy.toDouble()) >= slop) {
                                locked = true
                                isCornerDragging = true
                                selectionState.select(wInit.selectionSpec)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                change.consume()
                            }
                        }

                        if (locked) {
                            change.consume()
                            val dx = fingerRoot.x - detentFingerRoot.x
                            val dy = fingerRoot.y - detentFingerRoot.y

                            val nextTarget: Pair<Int, Int>? =
                                if (wInit.id == AviumQsWidgetIds.MEDIA) {
                                    val thresh24 = step24 * 0.48f
                                    when {
                                        curCols <= 2 && dx >= thresh24 -> 4 to 2
                                        curCols >= 4 && dx <= -thresh24 -> 2 to 2
                                        else -> null
                                    }
                                } else {
                                    // Brightness / Volume: 1x2 <-> 2x1 <-> 4x1 magnetic detent thresholds
                                    val thresh12 = step12 * 0.56f
                                    val thresh24 = step24 * 0.46f
                                    val threshH = stepH * 0.54f
                                    when {
                                        curCols == 1 && curRows == 2 && dx >= thresh12 -> 2 to 1
                                        curCols == 2 && curRows == 1 && dx >= thresh24 -> 4 to 1
                                        curCols == 2 && curRows == 1 &&
                                            (dx <= -thresh12 || dy >= threshH) -> 1 to 2
                                        curCols == 4 && curRows == 1 && dx <= -thresh24 -> 2 to 1
                                        else -> null
                                    }
                                }

                            if (nextTarget != null) {
                                curCols = nextTarget.first
                                curRows = nextTarget.second
                                detentFingerRoot = fingerRoot
                                pullBlurProgress = 0f
                                triggerSnapClarify()
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                // Snap IMMEDIATELY -> real-time 2D grid reflow while finger stays down!
                                currentOnLiveSnap(curCols, curRows)
                                currentOnStretchChange(true, 0, 0)
                            } else {
                                // Firm magnetic pull resistance only toward valid resize directions; solid stop at bounds
                                val canGrowX =
                                    (wInit.id == AviumQsWidgetIds.MEDIA && curCols <= 2) ||
                                        (wInit.id != AviumQsWidgetIds.MEDIA && curCols < 4)
                                val canShrinkX =
                                    (wInit.id == AviumQsWidgetIds.MEDIA && curCols >= 4) ||
                                        (wInit.id != AviumQsWidgetIds.MEDIA && curCols > 1)
                                val validX = (dx > 0f && canGrowX) || (dx < 0f && canShrinkX)
                                val sw = if (validX) magneticStretchPx(dx, maxStretchW) else 0
                                val canGrowY = wInit.id != AviumQsWidgetIds.MEDIA && curRows == 1
                                val canShrinkY = wInit.id != AviumQsWidgetIds.MEDIA && curRows == 2
                                val validY = (dy > 0f && canGrowY) || (dy < 0f && canShrinkY)
                                val sh = if (validY) magneticStretchPx(dy, maxStretchH) else 0

                                val xThresh =
                                    if (wInit.id == AviumQsWidgetIds.MEDIA) step24 * 0.48f
                                    else if (curCols == 1 || (curCols == 2 && dx < 0f)) step12 * 0.56f
                                    else step24 * 0.46f
                                val px = if (validX) (abs(dx) / xThresh).coerceIn(0f, 1f) else 0f
                                val py =
                                    if (validY && curCols == 2 && curRows == 1 && dy > 0f) {
                                        (abs(dy) / (stepH * 0.54f)).coerceIn(0f, 1f)
                                    } else {
                                        0f
                                    }
                                pullBlurProgress = maxOf(px, py)
                                currentOnStretchChange(true, sw, sh)
                            }
                        }
                    }
                    } finally {
                        if (locked && !resizeEnded) {
                            resizeEnded = true
                            isCornerDragging = false
                            pullBlurProgress = 0f
                            currentOnStretchChange(false, 0, 0)
                            if (curCols != initialCols || curRows != initialRows) {
                                currentOnCommit(curCols, curRows)
                            }
                        }
                    }
                }
            }

    DisposableEffect(widget.id) {
        onDispose {
            if (isCornerDragging) {
                isCornerDragging = false
                pullBlurProgress = 0f
                currentOnStretchChange(false, 0, 0)
            }
        }
    }

    val borderWidthDp = 2.dp

    val widgetShape = RoundedCornerShape(ModularTileCornerRadius)

    val isMediaWidget = widget.id == AviumQsWidgetIds.MEDIA
    val context = LocalContext.current
    val widgetLabel = aviumWidgetLabel(widget.id)
    val selectLabel = stringResource(R.string.accessibility_qs_edit_select)
    val unselectLabel = stringResource(R.string.accessibility_qs_edit_unselect)
    val moveEarlierLabel = stringResource(ShadeR.string.avium_qs_edit_move_earlier)
    val moveLaterLabel = stringResource(ShadeR.string.avium_qs_edit_move_later)
    val cycleSizeLabel = stringResource(ShadeR.string.avium_qs_edit_cycle_size)
    val removeLabel = stringResource(ShadeR.string.avium_qs_edit_remove_item, widgetLabel)
    val resizeHandleLabel = stringResource(ShadeR.string.avium_qs_edit_resize_handle, widgetLabel)
    val selectedStateLabel = stringResource(ShadeR.string.avium_qs_edit_selected_state)
    val sizeDesc =
        stringResource(ShadeR.string.avium_qs_edit_size_format, widget.colSpan, widget.rowSpan)
    val cornerResizeCursor =
        remember(context) {
            PointerIcon(
                AndroidPointerIcon.getSystemIcon(
                    context,
                    AndroidPointerIcon.TYPE_TOP_LEFT_DIAGONAL_DOUBLE_ARROW,
                )
            )
        }

    Tooltip(text = widgetLabel, enabled = !isCornerDragging) { tooltipMod ->
    Box(
        modifier =
            tooltipMod
                .fillMaxSize()
                .clip(widgetShape)
                .pointerHoverIcon(PointerIcon.Hand)
                .semantics(mergeDescendants = true) {
                    contentDescription = widgetLabel
                    selected = isSelected
                    stateDescription =
                        if (isSelected) "$selectedStateLabel, $sizeDesc" else sizeDesc
                    val actions = mutableListOf<CustomAccessibilityAction>()
                    actions.add(
                        CustomAccessibilityAction(if (isSelected) unselectLabel else selectLabel) {
                            if (isSelected) selectionState.unSelect()
                            else selectionState.select(widgetSpec)
                            true
                        }
                    )
                    val allowedSizes = AviumQsWidgetIds.allowedSizes(widget.id)
                    if (allowedSizes.size > 1) {
                        actions.add(
                            CustomAccessibilityAction(cycleSizeLabel) {
                                val cur = currentWidget
                                val idx =
                                    allowedSizes.indexOfFirst {
                                        it.first == cur.colSpan && it.second == cur.rowSpan
                                    }
                                val (nc, nr) = allowedSizes[(idx + 1) % allowedSizes.size]
                                currentOnLiveSnap(nc, nr)
                                currentOnCommit(nc, nr)
                                true
                            }
                        )
                    }
                    if (onMoveEarlier != null) {
                        actions.add(
                            CustomAccessibilityAction(moveEarlierLabel) {
                                onMoveEarlier()
                                true
                            }
                        )
                    }
                    if (onMoveLater != null) {
                        actions.add(
                            CustomAccessibilityAction(moveLaterLabel) {
                                onMoveLater()
                                true
                            }
                        )
                    }
                    actions.add(
                        CustomAccessibilityAction(removeLabel) {
                            onRemove()
                            true
                        }
                    )
                    customActions = actions
                }
                .then(
                    if (isMediaWidget) {
                        Modifier
                    } else {
                        Modifier.indication(
                                interactionSource = interactionSource,
                                indication = ripple(focusRingShape = widgetShape),
                            )
                            .then(dragModifier)
                            .selectableTile(widgetSpec, selectionState)
                    }
                )
                .drawWithContent {
                    drawContent()
                    if (borderAlpha > 0.001f) {
                        val bw = borderWidthDp.toPx()
                        val outerCr =
                            ModularTileCornerRadius.toPx()
                                .coerceAtMost(minOf(size.width, size.height) / 2f)
                        val strokeCr = (outerCr - bw / 2f).coerceAtLeast(0f)
                        drawRoundRect(
                            brush = SolidColor(primary),
                            cornerRadius = CornerRadius(strokeCr, strokeCr),
                            topLeft = Offset(bw / 2f, bw / 2f),
                            size = Size(size.width - bw, size.height - bw),
                            style = Stroke(bw),
                            alpha = borderAlpha,
                        )
                    }
                }
    ) {
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .then(
                        if (widget.id == AviumQsWidgetIds.MEDIA) {
                            Modifier.background(colors.background)
                        } else {
                            Modifier
                        }
                    )
        ) {
            val blurTileMode =
                if (widget.id == AviumQsWidgetIds.MEDIA) TileMode.Decal else TileMode.Clamp
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .graphicsLayer {
                            val blurDp = dampedBlurState.floatValue
                            val blurPx = (blurDp * this.density).coerceAtLeast(0f)
                            renderEffect =
                                if (blurPx >= 0.5f) {
                                    BlurEffect(blurPx, blurPx, blurTileMode)
                                } else {
                                    null
                                }
                        }
            ) {
            when (widget.id) {
                AviumQsWidgetIds.MEDIA -> {
                    val mediaFactory = AviumShadeDialogServices.mediaViewModelFactory
                    if (mediaFactory != null) {
                        AviumQsMediaTile(
                            colSpan = widget.colSpan,
                            rowSpan = widget.rowSpan,
                            mediaViewModelFactory = mediaFactory,
                            onDismissed = {},
                            onOpenMusicApp = {},
                            isEditPreview = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        AviumIdleMediaTile(
                            isWide = widget.colSpan >= 4,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                AviumQsWidgetIds.BRIGHTNESS,
                AviumQsWidgetIds.VOLUME -> {
                    val fillFraction =
                        if (widget.id == AviumQsWidgetIds.BRIGHTNESS) 0.66f else 0.50f
                    // Non-overlapping track + fill split prevents light track AA bleed under dark fill
                    if (isVertical) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .weight(1f - fillFraction)
                                        .background(colors.background)
                            )
                            Box(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .weight(fillFraction)
                                        .background(primary)
                            )
                        }
                    } else {
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier =
                                    Modifier.fillMaxHeight()
                                        .weight(fillFraction)
                                        .background(primary)
                            )
                            Box(
                                modifier =
                                    Modifier.fillMaxHeight()
                                        .weight(1f - fillFraction)
                                        .background(colors.background)
                            )
                        }
                    }
                    if (isVertical) {
                        AviumWidgetIcon(
                            widgetId = widget.id,
                            tint = onPrimary,
                            modifier =
                                Modifier.align(Alignment.BottomCenter)
                                    .padding(bottom = 14.dp)
                                    .size(22.dp),
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = spacedBy(8.dp),
                            modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp),
                        ) {
                            AviumWidgetIcon(
                                widgetId = widget.id,
                                tint = onPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = aviumWidgetLabel(widget.id),
                                color = onPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            }

            // Sibling touch overlay for live Media preview so Edit Mode selection & drag-reorder
            // capture all touches without leaking clicks/scrubs into AOSP's Media composable.
            if (isMediaWidget) {
                Box(
                    modifier =
                        Modifier.fillMaxSize()
                            .indication(
                                interactionSource = interactionSource,
                                indication = ripple(focusRingShape = widgetShape),
                            )
                            .then(dragModifier)
                            .selectableTile(widgetSpec, selectionState)
                )
            }

            // Concentric curved corner arc resize handle tucked inside the bottom-right corner
            Box(
                modifier =
                    Modifier.align(Alignment.BottomEnd)
                        .size(52.dp)
                        .pointerHoverIcon(cornerResizeCursor)
                        .semantics {
                            contentDescription = resizeHandleLabel
                            role = Role.Button
                        }
                        .systemGestureExclusion()
                        .then(cornerDragModifier)
                        .drawBehind {
                            val outerR = ModularTileCornerRadius.toPx()
                            val inset = 7.dp.toPx()
                            val arcR = (outerR - inset).coerceAtLeast(8.dp.toPx())
                            val diameter = arcR * 2f
                            val topLeft =
                                Offset(
                                    x = size.width - inset - diameter,
                                    y = size.height - inset - diameter,
                                )
                            drawArc(
                                color = arcColor,
                                startAngle = 14f,
                                sweepAngle = 62f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = Size(diameter, diameter),
                                style =
                                    Stroke(
                                        width = arcStrokeDp.toPx(),
                                        cap = StrokeCap.Round,
                                    ),
                            )
                        }
            )
        }
    }
    }
}

/**
 * Native AOSP AvailableTileGrid category card for Media / Brightness / Volume:
 * matches stock AvailableTileGrid visuals 1:1 (dimmed 0.38f when already added,
 * full opacity + top-end circular '+' StaticTileBadge when removed).
 */
@Composable
internal fun AviumNativeAvailableWidgetsCard(
    columns: Int,
    selectionState: MutableSelectionState,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val modularState = rememberAviumQsModularState(context)
    val colors = EditModeTileDefaults.editTileColors()

    Column(
        verticalArrangement = spacedBy(16.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .background(
                    brush = SolidColor(MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(GridBackgroundCornerRadius),
                    alpha = AVAILABLE_TILES_GRID_ALPHA,
                )
                .padding(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = spacedBy(8.dp),
            modifier =
                Modifier.fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .semantics(mergeDescendants = true) { heading() },
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_tuner),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(ShadeR.string.avium_qs_control_center),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        Row(
            horizontalArrangement = spacedBy(TileArrangementPadding),
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
        ) {
            AviumQsWidgetIds.ALL.forEach { widgetId ->
                val isCurrent = widgetId !in modularState.disabledWidgets
                val alpha by animateFloatAsState(if (isCurrent) .38f else 1f)
                val label = aviumWidgetLabel(widgetId)
                val addActionLabel =
                    stringResource(R.string.accessibility_qs_edit_named_tile_add_action, label)
                val alreadyAddedLabel =
                    stringResource(R.string.accessibility_qs_edit_tile_already_added)
                val onAdd: () -> Unit = {
                    val latest = AviumQsModularStore.currentState(context)
                    if (widgetId in latest.disabledWidgets) {
                        val (dc, dr) = AviumQsWidgetIds.defaultSize(widgetId)
                        val filteredEntries =
                            latest.entries.filterNot {
                                it is AviumQsLayoutEntry.Widget && it.id == widgetId
                            }
                        val nextEntries =
                            listOf(AviumQsLayoutEntry.Widget(widgetId, dc, dr)) + filteredEntries
                        AviumQsModularStore.write(
                            context,
                            AviumQsModularState(
                                entries = nextEntries,
                                disabledWidgets = latest.disabledWidgets - widgetId,
                            ),
                        )
                        selectionState.select(aviumWidgetTileSpec(widgetId))
                    }
                }
                val interactionSource = remember { MutableInteractionSource() }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = spacedBy(CommonTileDefaults.StartPadding, Alignment.Top),
                    modifier =
                        Modifier.weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer { this.alpha = alpha }
                            .semantics(mergeDescendants = true) {
                                contentDescription = label
                                if (isCurrent) {
                                    stateDescription = alreadyAddedLabel
                                }
                            },
                ) {
                    Tooltip(text = label) { tooltipMod ->
                    Box(tooltipMod.fillMaxWidth().height(TileHeight)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier =
                                Modifier.fillMaxSize()
                                    .then(
                                        if (!isCurrent) Modifier.pointerHoverIcon(PointerIcon.Hand)
                                        else Modifier
                                    )
                                    .tileBackground(cornerRadius = InactiveTileCornerRadius) {
                                        colors.background
                                    }
                                    .indication(
                                        interactionSource = interactionSource,
                                        indication =
                                            ripple(
                                                focusRingShape =
                                                    RoundedCornerShape(InactiveTileCornerRadius)
                                            ),
                                    )
                                    .clickable(
                                        interactionSource = interactionSource,
                                        indication = null,
                                        enabled = !isCurrent,
                                        role = Role.Button,
                                        onClickLabel = addActionLabel,
                                        onClick = onAdd,
                                    ),
                        ) {
                            AviumWidgetIcon(
                                widgetId = widgetId,
                                tint = colors.icon,
                                modifier = Modifier.size(24.dp),
                            )
                        }

                        StaticTileBadge(
                            icon = Icons.Default.Add,
                            contentDescription = addActionLabel,
                            enabled = !isCurrent,
                            onClick = onAdd,
                        )
                    }
                    }

                    Box(Modifier.fillMaxSize()) {
                        Text(
                            text = label,
                            maxLines = 2,
                            color = colors.label,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelMedium.copy(hyphens = Hyphens.Auto),
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }
                }
            }

            repeat((columns - AviumQsWidgetIds.ALL.size).coerceAtLeast(0)) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

