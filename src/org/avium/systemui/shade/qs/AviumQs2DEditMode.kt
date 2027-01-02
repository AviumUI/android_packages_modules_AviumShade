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

import android.content.Context
import android.view.PointerIcon as AndroidPointerIcon
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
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
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.avium.motion.blur.rememberAviumDampedBlurDpState
import org.avium.systemui.plugin.shade.ShadeEditActionListener
import org.avium.systemui.plugin.shade.ShadeEditGridState
import org.avium.systemui.plugin.shade.ShadeEditTileSnapshot
import org.avium.systemui.shade.R as ShadeR
import org.avium.systemui.shade.motion.AviumFrameTiming
import org.avium.systemui.shade.ui.AviumDrawableIcon
import org.avium.systemui.shade.ui.AviumTileDefaults
import org.avium.systemui.shade.ui.AviumTooltip
import org.avium.systemui.shade.ui.LocalAviumHostContext
import org.avium.systemui.shade.ui.LocalAviumShadeHost
import org.avium.systemui.shade.ui.LocalAviumSurfaceColors

// ============================================================================
// Avium Native-AOSP 2D Modular Paged Edit Mode (Self-Contained Plugin)
// ============================================================================

private const val AVIUM_WIDGET_SPEC_PREFIX = "__avium_widget_"

internal fun aviumWidgetSpec(widgetId: String): String = AVIUM_WIDGET_SPEC_PREFIX + widgetId

internal fun isAviumWidgetSpec(spec: String): Boolean = spec.startsWith(AVIUM_WIDGET_SPEC_PREFIX)

internal fun aviumWidgetIdFromSpec(spec: String): String? =
    if (spec.startsWith(AVIUM_WIDGET_SPEC_PREFIX)) {
        spec.removePrefix(AVIUM_WIDGET_SPEC_PREFIX)
    } else {
        null
    }

private data class AviumEditTileColors(
    val background: Color,
    val iconBackground: Color,
    val label: Color,
    val secondaryLabel: Color,
    val icon: Color,
)

@Composable
private fun rememberAviumEditTileColors(): AviumEditTileColors {
    val surfaces = LocalAviumSurfaceColors.current
    return AviumEditTileColors(
        background = surfaces.surfaceEffect1,
        iconBackground = surfaces.surfaceEffect2,
        label = MaterialTheme.colorScheme.onSurface,
        secondaryLabel = MaterialTheme.colorScheme.onSurfaceVariant,
        icon = MaterialTheme.colorScheme.onSurface,
    )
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
                imageVector = Icons.Rounded.MusicNote,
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

internal fun removeAviumWidgetFromStore(context: Context, widgetId: String) {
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

internal fun removeRegularTileFromStore(context: Context, specStr: String) {
    val cur = AviumQsModularStore.read(context)
    val nextEntries =
        cur.entries.filterNot { it is AviumQsLayoutEntry.Tile && it.spec == specStr }
    AviumQsModularStore.write(
        context,
        AviumQsModularState(entries = nextEntries, disabledWidgets = cur.disabledWidgets),
    )
}

private fun gridHeight(
    rows: Int,
    tileHeight: Dp,
    tilePadding: Dp,
    gridPadding: Dp,
): Dp = tileHeight * rows + tilePadding * (rows - 1).coerceAtLeast(0) + gridPadding * 2

private sealed interface ModularEditItem {
    val stableKey: String
    val selectionSpec: String
    val colSpan: Int
    val rowSpan: Int

    data class Widget(
        val id: String,
        override val colSpan: Int,
        override val rowSpan: Int,
    ) : ModularEditItem {
        override val stableKey: String = "w:$id"
        override val selectionSpec: String = aviumWidgetSpec(id)
    }

    data class Tile(
        val tile: ShadeEditTileSnapshot,
        val largeTilesSpan: Int,
        val overrideColSpan: Int? = null,
    ) : ModularEditItem {
        override val stableKey: String = "t:${tile.spec}"
        override val selectionSpec: String = tile.spec
        override val colSpan: Int = overrideColSpan ?: if (tile.isLarge) largeTilesSpan else 1
        override val rowSpan: Int = 1
    }
}

private fun reconcileModularEditItems(
    state: AviumQsModularState,
    tiles: List<ShadeEditTileSnapshot>,
    columns: Int,
    largeTilesSpan: Int,
): List<ModularEditItem> {
    val tileMap = tiles.associateBy { it.spec }
    val seenTiles = mutableSetOf<String>()
    val result = mutableListOf<ModularEditItem>()
    val clampedLarge = largeTilesSpan.coerceIn(1, columns.coerceAtLeast(1))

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
                val snap = tileMap[entry.spec]
                if (snap != null && seenTiles.add(entry.spec)) {
                    result.add(ModularEditItem.Tile(snap, clampedLarge))
                }
            }
        }
    }

    for (snap in tiles) {
        if (seenTiles.add(snap.spec)) {
            result.add(ModularEditItem.Tile(snap, clampedLarge))
        }
    }
    return result
}

private fun commitModularEditOrder(
    context: Context,
    items: List<ModularEditItem>,
    disabledWidgets: Set<String>,
    actionListener: ShadeEditActionListener,
) {
    val entries =
        items.map { item ->
            when (item) {
                is ModularEditItem.Widget ->
                    AviumQsLayoutEntry.Widget(item.id, item.colSpan, item.rowSpan)
                is ModularEditItem.Tile -> AviumQsLayoutEntry.Tile(item.tile.spec)
            }
        }
    AviumQsModularStore.write(
        context,
        AviumQsModularState(entries = entries, disabledWidgets = disabledWidgets),
    )
    val regularSpecs = items.filterIsInstance<ModularEditItem.Tile>().map { it.tile.spec }
    actionListener.onSetTiles(regularSpecs)
}

@Composable
internal fun ModularPagedCurrentTilesGrid(
    state: ShadeEditGridState,
) {
    val hostContext = LocalAviumHostContext.current
    val coroutineScope = rememberCoroutineScope()
    val primaryColor = MaterialTheme.colorScheme.primary
    val edgePadding = AviumTileDefaults.HorizontalPadding
    val modularState = rememberAviumQsModularState(hostContext)
    val columns = state.columns.coerceAtLeast(1)
    val largeTilesSpan = state.largeTilesSpan.coerceIn(1, columns)
    val maxRowsPerPage = state.maxRowsPerPage.coerceAtLeast(2)
    val selectedSpec = state.selectedSpec
    val actionListener = state.actionListener

    val reconciledItems =
        remember(modularState, state.tiles, columns, largeTilesSpan) {
            if (state.tiles.isEmpty()) emptyList()
            else reconcileModularEditItems(modularState, state.tiles, columns, largeTilesSpan)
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

    val pageCellBounds = remember { mutableMapOf<Int, MutableMap<String, Rect>>() }
    var activeDraggedItem by remember { mutableStateOf<ModularEditItem?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            draggingKey = null
            activeDraggedItem = null
            cornerResizingKey = null
        }
    }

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

    var lastScrolledSelection by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selectedSpec, packedPages) {
        if (
            selectedSpec == null ||
                selectedSpec == lastScrolledSelection ||
                draggingKey != null ||
                cornerResizingKey != null
        ) {
            if (selectedSpec == null) lastScrolledSelection = null
            return@LaunchedEffect
        }
        val targetPage =
            packedPages.indexOfFirst { page ->
                page.any { it.item.selectionSpec == selectedSpec }
            }
        if (targetPage >= 0) {
            lastScrolledSelection = selectedSpec
            if (targetPage != pagerState.settledPage) {
                coroutineScope.launch { pagerState.animateScrollToPage(targetPage) }
            }
        }
    }

    val tileHeight = AviumTileDefaults.TileHeight
    val tileArrangementPadding = AviumTileDefaults.TileArrangementPadding
    val currentTilesGridPadding = AviumTileDefaults.CurrentTilesGridPadding
    val gridBgCornerRadius = AviumTileDefaults.GridBackgroundCornerRadius

    val pageBoxHeight =
        gridHeight(maxRowsPerPage, tileHeight, tileArrangementPadding, currentTilesGridPadding)
    val density = LocalDensity.current
    val tileHeightPx = with(density) { tileHeight.toPx() }
    val spacingPx = with(density) { tileArrangementPadding.toPx() }
    val edgeThresholdPx = with(density) { (edgePadding + 32.dp).toPx() }
    val dropOutMarginPx = with(density) { 28.dp.toPx() }

    var pagerBoxPos by remember { mutableStateOf(Offset.Zero) }
    var pagerBoxSize by remember { mutableStateOf(IntSize.Zero) }
    val pageInnerOrigins = remember { mutableMapOf<Int, Offset>() }
    val pageInnerWidths = remember { mutableMapOf<Int, Float>() }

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
        if (pointerRoot.y > pagerBoxPos.y + pagerBoxSize.height + dropOutMarginPx) return

        val nowNanos = System.nanoTime()
        if (nowNanos - lastReorderNanosRef[0] < 75_000_000L) return

        val curItems = workingItems
        val currentIdx = curItems.indexOfFirst { it.stableKey == activeKey }
        if (currentIdx < 0) return

        val cellW = (innerW - spacingPx * (columns - 1)) / columns
        val stepX = cellW + spacingPx
        val stepY = tileHeightPx + spacingPx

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
    val currentActionListener by rememberUpdatedState(actionListener)

    fun finishDrag(draggedItem: ModularEditItem, dropRoot: Offset) {
        draggingKey = null
        val droppedOutsideBottom =
            pagerBoxSize.height > 0 && dropRoot.y > pagerBoxPos.y + pagerBoxSize.height + dropOutMarginPx
        if (droppedOutsideBottom) {
            when (draggedItem) {
                is ModularEditItem.Widget -> {
                    currentActionListener.onSelectTile(null)
                    val updated = currentWorkingItems.filterNot { it.stableKey == draggedItem.stableKey }
                    workingItems = updated
                    commitModularEditOrder(
                        context = hostContext,
                        items = updated,
                        disabledWidgets = currentDisabledWidgets + draggedItem.id,
                        actionListener = currentActionListener,
                    )
                }
                is ModularEditItem.Tile -> {
                    if (draggedItem.tile.isRemovable) {
                        currentActionListener.onSelectTile(null)
                        val updated =
                            currentWorkingItems.filterNot { it.stableKey == draggedItem.stableKey }
                        workingItems = updated
                        removeRegularTileFromStore(hostContext, draggedItem.tile.spec)
                        currentActionListener.onRemoveTile(draggedItem.tile.spec)
                    } else {
                        commitModularEditOrder(
                            hostContext,
                            currentWorkingItems,
                            currentDisabledWidgets,
                            currentActionListener,
                        )
                    }
                }
            }
        } else {
            commitModularEditOrder(
                context = hostContext,
                items = currentWorkingItems,
                disabledWidgets = currentDisabledWidgets,
                actionListener = currentActionListener,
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
                                currentActionListener.onSelectTile(hitItem.selectionSpec)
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
                modifier = Modifier.fillMaxWidth(),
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
                            .height(pageBoxHeight)
                            .border(
                                width = 2.dp,
                                color = primaryColor,
                                shape = RoundedCornerShape(gridBgCornerRadius),
                            )
                            .drawBehind {
                                drawRoundRect(
                                    primaryColor,
                                    cornerRadius = CornerRadius(gridBgCornerRadius.toPx()),
                                    alpha = .15f,
                                )
                            }
                            .padding(currentTilesGridPadding)
                            .onGloballyPositioned { coords ->
                                pageInnerOrigins[pageIndex] = coords.positionInRoot()
                                pageInnerWidths[pageIndex] = coords.size.width.toFloat()
                            }
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val totalWidthPx = constraints.maxWidth
                        val colSpacingPx = with(density) { tileArrangementPadding.roundToPx() }
                        val rowSpacingPx = colSpacingPx
                        val rowHeightPx = with(density) { tileHeight.roundToPx() }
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
                                val isSelected = selectedSpec == item.selectionSpec

                                val animOffset by
                                    animateIntOffsetAsState(
                                        targetValue = IntOffset(targetX, targetY),
                                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                        label = "edit2dOffset",
                                    )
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
                                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                        label = "edit2dDragScale",
                                    )
                                val dragAlpha by
                                    animateFloatAsState(
                                        targetValue = if (isDragging) 0.92f else 1f,
                                        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                                        label = "edit2dDragAlpha",
                                    )

                                val flightSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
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

                                val minBoxW = (baseCellW * 0.82f).roundToInt().coerceAtLeast(1)
                                val minBoxH = (rowHeightPx * 0.82f).roundToInt().coerceAtLeast(1)

                                if (isDragging) {
                                    val ghostRadius =
                                        if (item is ModularEditItem.Widget) ModularTileCornerRadius
                                        else AviumTileDefaults.InactiveTileCornerRadius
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
                                                        hostContext,
                                                        list,
                                                        currentDisabledWidgets,
                                                        currentActionListener,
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
                                                        hostContext,
                                                        list,
                                                        currentDisabledWidgets,
                                                        currentActionListener,
                                                    )
                                                }
                                            }
                                        } else {
                                            null
                                        }
                                    when (item) {
                                        is ModularEditItem.Tile -> {
                                            NativeModularRegularEditCell(
                                                tile = item.tile,
                                                effectiveIsIcon = item.colSpan <= 1,
                                                isSelected = isSelected,
                                                largeTilesSpan = largeTilesSpan,
                                                baseCellWidthPx = baseCellW,
                                                colSpacingPx = colSpacingPx,
                                                onSelect = { spec ->
                                                    currentActionListener.onSelectTile(spec)
                                                },
                                                onMoveEarlier = moveEarlierAction,
                                                onMoveLater = moveLaterAction,
                                                onRemove = {
                                                    currentActionListener.onSelectTile(null)
                                                    removeRegularTileFromStore(
                                                        hostContext,
                                                        item.tile.spec,
                                                    )
                                                    currentActionListener.onRemoveTile(item.tile.spec)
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
                                                    val nextSpan = if (toIcon) 1 else largeTilesSpan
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
                                                    val isIcon = !item.tile.isLarge
                                                    if (isIcon != toIcon) {
                                                        currentActionListener.onResizeTile(
                                                            item.tile.spec,
                                                            toIcon,
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                        is ModularEditItem.Widget -> {
                                            NativeModularWidgetEditCell(
                                                widget = item,
                                                isSelected = isSelected,
                                                baseCellWidthPx = baseCellW,
                                                colSpacingPx = colSpacingPx,
                                                rowHeightPx = rowHeightPx,
                                                rowSpacingPx = rowSpacingPx,
                                                onSelect = { spec ->
                                                    currentActionListener.onSelectTile(spec)
                                                },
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
                                                        hostContext,
                                                        updated,
                                                        currentDisabledWidgets,
                                                        currentActionListener,
                                                    )
                                                },
                                                onRemove = {
                                                    currentActionListener.onSelectTile(null)
                                                    val updated =
                                                        currentWorkingItems.filterNot {
                                                            it.stableKey == item.stableKey
                                                        }
                                                    workingItems = updated
                                                    commitModularEditOrder(
                                                        hostContext,
                                                        updated,
                                                        currentDisabledWidgets + item.id,
                                                        currentActionListener,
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
            AviumFastPagerDots(
                pageCount = pageCount,
                scrollFractionProvider = {
                    (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                        .coerceIn(0f, (pageCount - 1).toFloat())
                },
                settledPageProvider = { pagerState.settledPage },
                onSelectPage = { target ->
                    coroutineScope.launch { pagerState.animateScrollToPage(target) }
                },
                activeColor = MaterialTheme.colorScheme.onSurface,
                nonActiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.wrapContentWidth(),
                dotSize = 7.dp,
                spaceSize = 6.dp,
            )
        }
    }
}

private fun magneticStretchPx(deltaPx: Float, maxStretchPx: Float): Int {
    if (deltaPx == 0f || maxStretchPx <= 0f) return 0
    val ratio = (abs(deltaPx) / (maxStretchPx * 3.0f)).coerceAtMost(3.5f)
    val resisted = maxStretchPx * tanh(ratio.toDouble()).toFloat()
    return (if (deltaPx >= 0f) resisted else -resisted).roundToInt()
}

@Composable
private fun rememberDampedChaseBlurDpState(
    targetBlurDp: () -> Float,
    snapPulseCount: () -> Int,
    snapPeakDp: Float = 11.5f,
): FloatState =
    rememberAviumDampedBlurDpState(
        targetBlurDp = targetBlurDp,
        snapPulseCount = snapPulseCount,
        snapPeakDp = snapPeakDp,
    )

@Composable
private fun AviumEditTileContent(
    tile: ShadeEditTileSnapshot,
    progress: () -> Float,
    colors: AviumEditTileColors,
    modifier: Modifier = Modifier,
) {
    val p = progress().coerceIn(0f, 1f)
    val labelText = tile.label.toString()
    val appNameText = tile.appName?.toString()?.takeIf { it.isNotBlank() }

    Box(modifier = modifier.fillMaxSize()) {
        if (p < 0.35f) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize(),
            ) {
                AviumDrawableIcon(
                    drawable = tile.icon,
                    contentDescription = null,
                    tint = colors.icon,
                    modifier = Modifier.size(AviumTileDefaults.SmallIconSize),
                )
            }
        } else {
            val labelAlpha = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = spacedBy(AviumTileDefaults.TileArrangementPadding),
                modifier =
                    Modifier.fillMaxSize()
                        .padding(
                            start = AviumTileDefaults.StartPadding + 6.dp,
                            end = AviumTileDefaults.TileEndPadding,
                        ),
            ) {
                AviumDrawableIcon(
                    drawable = tile.icon,
                    contentDescription = null,
                    tint = colors.icon,
                    modifier = Modifier.size(AviumTileDefaults.LargeTileIconSize),
                )
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier =
                        Modifier.weight(1f)
                            .padding(start = 4.dp)
                            .graphicsLayer { alpha = labelAlpha },
                ) {
                    Text(
                        text = labelText,
                        color = colors.label,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (appNameText != null) {
                        Text(
                            text = appNameText,
                            color = colors.secondaryLabel,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NativeModularRegularEditCell(
    tile: ShadeEditTileSnapshot,
    effectiveIsIcon: Boolean,
    isSelected: Boolean,
    largeTilesSpan: Int,
    baseCellWidthPx: Int,
    colSpacingPx: Int,
    onSelect: (String?) -> Unit,
    onMoveEarlier: (() -> Unit)?,
    onMoveLater: (() -> Unit)?,
    onRemove: () -> Unit,
    onStretchChange: (active: Boolean, stretchW: Int) -> Unit,
    onLiveSnapToIcon: (toIcon: Boolean) -> Unit,
    onCommitResizeToIcon: (toIcon: Boolean) -> Unit,
) {
    val host = LocalAviumShadeHost.current
    val hostContext = LocalAviumHostContext.current
    val config = LocalConfiguration.current
    val tileSpec = tile.spec

    val w1 = baseCellWidthPx.toFloat().coerceAtLeast(1f)
    val w2 =
        (largeTilesSpan * baseCellWidthPx + (largeTilesSpan - 1) * colSpacingPx)
            .toFloat()
            .coerceAtLeast(w1 + 1f)
    val stepW = (w2 - w1).coerceAtLeast(1f)

    val colors = rememberAviumEditTileColors()
    val primary = MaterialTheme.colorScheme.primary
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val density = LocalDensity.current
    val maxStretchPx = with(density) { 22.dp.toPx() }

    val currentIsIcon by rememberUpdatedState(effectiveIsIcon)
    val currentIsSelected by rememberUpdatedState(isSelected)
    val currentOnSelect by rememberUpdatedState(onSelect)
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

    val effectiveSelected = isSelected || isArcDragging
    val borderAlpha by
        animateFloatAsState(if (effectiveSelected) 1f else 0f, label = "regularBorderAlpha")
    val arcStrokeDp by
        animateDpAsState(
            targetValue =
                when {
                    isArcDragging -> 4.5.dp
                    effectiveSelected -> 3.8.dp
                    else -> 2.8.dp
                },
            label = "regularArcStroke",
        )
    val arcAlpha by
        animateFloatAsState(
            targetValue = if (effectiveSelected) 1f else 0.42f,
            label = "regularArcAlpha",
        )
    val animEditProgress by
        animateFloatAsState(
            targetValue = if (effectiveIsIcon) 0f else 1f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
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
                                    change.consume()
                                    currentOnSelect(tileSpec)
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
                                    currentOnSelect(tileSpec)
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
                                    currentOnLiveSnap(curSnappedIcon)
                                    currentOnStretchChange(true, 0)
                                } else {
                                    val canPullThisWay =
                                        (curSnappedIcon && dx > 0f) || (!curSnappedIcon && dx < 0f)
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
    val cornerRadiusDp = AviumTileDefaults.InactiveTileCornerRadius
    val tileShape = RoundedCornerShape(cornerRadiusDp)
    val tileLabel = tile.label.toString()
    val selectLabel =
        remember(host, config) { host.getHostString("accessibility_qs_edit_select", "Select") }
    val unselectLabel =
        remember(host, config) { host.getHostString("accessibility_qs_edit_unselect", "Unselect") }
    val moveEarlierLabel = stringResource(ShadeR.string.avium_qs_edit_move_earlier)
    val moveLaterLabel = stringResource(ShadeR.string.avium_qs_edit_move_later)
    val toggleSizeLabel = stringResource(ShadeR.string.avium_qs_edit_cycle_size)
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
        remember(hostContext) {
            PointerIcon(
                AndroidPointerIcon.getSystemIcon(
                    hostContext,
                    AndroidPointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW,
                )
            )
        }

    AviumTooltip(text = tileLabel, enabled = !isArcDragging) { tooltipMod ->
        Box(
            modifier =
                tooltipMod
                    .fillMaxSize()
                    .pointerHoverIcon(PointerIcon.Hand)
                    .semantics(mergeDescendants = true) {
                        contentDescription = tileLabel
                        selected = effectiveSelected
                        stateDescription =
                            if (effectiveSelected) "$selectedStateLabel, $sizeDesc" else sizeDesc
                        val actions = mutableListOf<CustomAccessibilityAction>()
                        actions.add(
                            CustomAccessibilityAction(if (effectiveSelected) unselectLabel else selectLabel) {
                                currentOnSelect(if (currentIsSelected) null else tileSpec)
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
                        if (tile.isRemovable) {
                            actions.add(
                                CustomAccessibilityAction(removeLabel) {
                                    onRemove()
                                    true
                                }
                            )
                        }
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
                        .clip(tileShape)
                        .background(colors.background, tileShape)
                        .indication(
                            interactionSource = interactionSource,
                            indication = ripple(focusRingShape = tileShape),
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                        ) {
                            currentOnSelect(if (currentIsSelected) null else tileSpec)
                        }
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
                    AviumEditTileContent(
                        tile = tile,
                        progress = { animEditProgress },
                        colors = colors,
                    )
                }

                Box(
                    modifier =
                        Modifier.align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .size(
                                width = if (effectiveIsIcon) 28.dp else 40.dp,
                                height = AviumTileDefaults.TileHeight,
                            )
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

@Composable
private fun NativeModularWidgetEditCell(
    widget: ModularEditItem.Widget,
    isSelected: Boolean,
    baseCellWidthPx: Int,
    colSpacingPx: Int,
    rowHeightPx: Int,
    rowSpacingPx: Int,
    onSelect: (String?) -> Unit,
    onMoveEarlier: (() -> Unit)?,
    onMoveLater: (() -> Unit)?,
    onStretchChange: (active: Boolean, stretchW: Int, stretchH: Int) -> Unit,
    onLiveSnapSize: (Int, Int) -> Unit,
    onCommitResize: (Int, Int) -> Unit,
    onRemove: () -> Unit,
) {
    val host = LocalAviumShadeHost.current
    val hostContext = LocalAviumHostContext.current
    val config = LocalConfiguration.current
    val widgetSpec = widget.selectionSpec

    val colors = rememberAviumEditTileColors()
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val density = LocalDensity.current
    val maxStretchW = with(density) { 26.dp.toPx() }
    val maxStretchH = with(density) { 18.dp.toPx() }

    val currentWidget by rememberUpdatedState(widget)
    val currentIsSelected by rememberUpdatedState(isSelected)
    val currentOnSelect by rememberUpdatedState(onSelect)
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

    val effectiveSelected = isSelected || isCornerDragging
    val borderAlpha by
        animateFloatAsState(if (effectiveSelected) 1f else 0f, label = "modularBorderAlpha")
    val arcStrokeDp by
        animateDpAsState(
            targetValue =
                when {
                    isCornerDragging -> 4.5.dp
                    effectiveSelected -> 3.8.dp
                    else -> 3.dp
                },
            label = "cornerArcStroke",
        )

    val isVertical = widget.rowSpan > widget.colSpan
    val handleOverPrimaryFill = widget.id != AviumQsWidgetIds.MEDIA && isVertical
    val arcColor =
        if (handleOverPrimaryFill) {
            onPrimary.copy(alpha = if (effectiveSelected) 0.96f else 0.72f)
        } else {
            primary.copy(alpha = if (effectiveSelected) 1f else 0.62f)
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
                                    currentOnSelect(wInit.selectionSpec)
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
                                    currentOnSelect(wInit.selectionSpec)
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
                                    currentOnLiveSnap(curCols, curRows)
                                    currentOnStretchChange(true, 0, 0)
                                } else {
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
    val widgetLabel = aviumWidgetLabel(widget.id)
    val selectLabel =
        remember(host, config) { host.getHostString("accessibility_qs_edit_select", "Select") }
    val unselectLabel =
        remember(host, config) { host.getHostString("accessibility_qs_edit_unselect", "Unselect") }
    val moveEarlierLabel = stringResource(ShadeR.string.avium_qs_edit_move_earlier)
    val moveLaterLabel = stringResource(ShadeR.string.avium_qs_edit_move_later)
    val cycleSizeLabel = stringResource(ShadeR.string.avium_qs_edit_cycle_size)
    val removeLabel = stringResource(ShadeR.string.avium_qs_edit_remove_item, widgetLabel)
    val resizeHandleLabel = stringResource(ShadeR.string.avium_qs_edit_resize_handle, widgetLabel)
    val selectedStateLabel = stringResource(ShadeR.string.avium_qs_edit_selected_state)
    val sizeDesc =
        stringResource(ShadeR.string.avium_qs_edit_size_format, widget.colSpan, widget.rowSpan)
    val cornerResizeCursor =
        remember(hostContext) {
            PointerIcon(
                AndroidPointerIcon.getSystemIcon(
                    hostContext,
                    AndroidPointerIcon.TYPE_TOP_LEFT_DIAGONAL_DOUBLE_ARROW,
                )
            )
        }

    AviumTooltip(text = widgetLabel, enabled = !isCornerDragging) { tooltipMod ->
        Box(
            modifier =
                tooltipMod
                    .fillMaxSize()
                    .clip(widgetShape)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .semantics(mergeDescendants = true) {
                        contentDescription = widgetLabel
                        selected = effectiveSelected
                        stateDescription =
                            if (effectiveSelected) "$selectedStateLabel, $sizeDesc" else sizeDesc
                        val actions = mutableListOf<CustomAccessibilityAction>()
                        actions.add(
                            CustomAccessibilityAction(if (effectiveSelected) unselectLabel else selectLabel) {
                                currentOnSelect(if (currentIsSelected) null else widgetSpec)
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
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                ) {
                                    currentOnSelect(if (currentIsSelected) null else widgetSpec)
                                }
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
                            AviumQsMediaTile(
                                colSpan = widget.colSpan,
                                rowSpan = widget.rowSpan,
                                onDismissed = {},
                                onOpenMusicApp = {},
                                isEditPreview = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        AviumQsWidgetIds.BRIGHTNESS,
                        AviumQsWidgetIds.VOLUME -> {
                            val fillFraction =
                                if (widget.id == AviumQsWidgetIds.BRIGHTNESS) 0.66f else 0.50f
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
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                if (isMediaWidget) {
                    Box(
                        modifier =
                            Modifier.fillMaxSize()
                                .indication(
                                    interactionSource = interactionSource,
                                    indication = ripple(focusRingShape = widgetShape),
                                )
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                ) {
                                    currentOnSelect(if (currentIsSelected) null else widgetSpec)
                                }
                    )
                }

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
 * Available modular widgets category card for Media / Brightness / Volume:
 * dimmed 0.38f when already added, full opacity + top-end circular '+' badge when removed.
 */
@Composable
internal fun AviumNativeAvailableWidgetsCard(
    columns: Int,
    @Suppress("UNUSED_PARAMETER") selectedSpec: String?,
    actionListener: ShadeEditActionListener,
    modifier: Modifier = Modifier,
) {
    val host = LocalAviumShadeHost.current
    val hostContext = LocalAviumHostContext.current
    val config = LocalConfiguration.current
    val modularState = rememberAviumQsModularState(hostContext)
    val colors = rememberAviumEditTileColors()
    val currentActionListener by rememberUpdatedState(actionListener)

    val addActionFormat =
        remember(host, config) {
            host.getHostString("accessibility_qs_edit_named_tile_add_action", "Add %1\$s")
        }
    val alreadyAddedLabel =
        remember(host, config) {
            host.getHostString("accessibility_qs_edit_tile_already_added", "Already added")
        }

    Column(
        verticalArrangement = spacedBy(16.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .background(
                    brush = SolidColor(MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(AviumTileDefaults.GridBackgroundCornerRadius),
                    alpha = AviumTileDefaults.AvailableTilesGridAlpha,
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
                imageVector = Icons.Rounded.Tune,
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
            horizontalArrangement = spacedBy(AviumTileDefaults.TileArrangementPadding),
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
        ) {
            AviumQsWidgetIds.ALL.forEach { widgetId ->
                val isCurrent = widgetId !in modularState.disabledWidgets
                val alpha by animateFloatAsState(if (isCurrent) .38f else 1f, label = "availWidgetAlpha")
                val label = aviumWidgetLabel(widgetId)
                val addActionLabel =
                    runCatching { String.format(addActionFormat, label) }.getOrDefault("Add $label")
                val onAdd: () -> Unit = {
                    val latest = AviumQsModularStore.currentState(hostContext)
                    if (widgetId in latest.disabledWidgets) {
                        val (dc, dr) = AviumQsWidgetIds.defaultSize(widgetId)
                        val filteredEntries =
                            latest.entries.filterNot {
                                it is AviumQsLayoutEntry.Widget && it.id == widgetId
                            }
                        val nextEntries =
                            listOf(AviumQsLayoutEntry.Widget(widgetId, dc, dr)) + filteredEntries
                        AviumQsModularStore.write(
                            hostContext,
                            AviumQsModularState(
                                entries = nextEntries,
                                disabledWidgets = latest.disabledWidgets - widgetId,
                            ),
                        )
                        currentActionListener.onSelectTile(aviumWidgetSpec(widgetId))
                    }
                }
                val interactionSource = remember { MutableInteractionSource() }
                val tileShape = RoundedCornerShape(AviumTileDefaults.InactiveTileCornerRadius)

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = spacedBy(AviumTileDefaults.StartPadding, Alignment.Top),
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
                    AviumTooltip(text = label) { tooltipMod ->
                        Box(tooltipMod.fillMaxWidth().height(AviumTileDefaults.TileHeight)) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier =
                                    Modifier.fillMaxSize()
                                        .then(
                                            if (!isCurrent) Modifier.pointerHoverIcon(PointerIcon.Hand)
                                            else Modifier
                                        )
                                        .clip(tileShape)
                                        .background(colors.background, tileShape)
                                        .indication(
                                            interactionSource = interactionSource,
                                            indication = ripple(focusRingShape = tileShape),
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

                            if (!isCurrent) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier =
                                        Modifier.align(Alignment.TopEnd)
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = addActionLabel,
                                                onClick = onAdd,
                                            ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = addActionLabel,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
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
