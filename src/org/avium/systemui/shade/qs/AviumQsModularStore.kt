/*
 * Copyright (C) 2026 The AviumUI Project
 */
package org.avium.systemui.shade.qs

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.avium.systemui.plugin.shade.ShadeModularStoreListener
import org.avium.systemui.plugin.shade.ShadeTileSnapshot

// ============================================================================
// Avium Modular 2D Quick Settings Grid Engine & Settings Persistence
// ============================================================================

object AviumQsWidgetIds {
    const val MEDIA = "media"
    const val BRIGHTNESS = "brightness"
    const val VOLUME = "volume"

    val ALL = listOf(MEDIA, BRIGHTNESS, VOLUME)

    fun allowedSizes(id: String): List<Pair<Int, Int>> =
        when (id) {
            MEDIA -> listOf(2 to 2, 4 to 2)
            BRIGHTNESS -> listOf(1 to 2, 2 to 1, 4 to 1)
            VOLUME -> listOf(1 to 2, 2 to 1, 4 to 1)
            else -> listOf(1 to 1)
        }

    fun defaultSize(id: String): Pair<Int, Int> = allowedSizes(id).first()

    fun nextSize(id: String, currentColSpan: Int, currentRowSpan: Int): Pair<Int, Int> {
        val allowed = allowedSizes(id)
        val idx = allowed.indexOfFirst { it.first == currentColSpan && it.second == currentRowSpan }
        return if (idx < 0) allowed.first() else allowed[(idx + 1) % allowed.size]
    }
}

sealed interface AviumQsLayoutEntry {
    data class Widget(val id: String, val colSpan: Int, val rowSpan: Int) : AviumQsLayoutEntry

    data class Tile(val spec: String) : AviumQsLayoutEntry
}

data class AviumQsModularState(
    val entries: List<AviumQsLayoutEntry>,
    val disabledWidgets: Set<String>,
) {
    companion object {
        val Default =
            AviumQsModularState(
                entries =
                    listOf(
                        AviumQsLayoutEntry.Widget(AviumQsWidgetIds.MEDIA, 2, 2),
                        AviumQsLayoutEntry.Widget(AviumQsWidgetIds.BRIGHTNESS, 1, 2),
                        AviumQsLayoutEntry.Widget(AviumQsWidgetIds.VOLUME, 1, 2),
                    ),
                disabledWidgets = emptySet(),
            )
    }
}

object AviumQsModularStore {
    const val SETTING_KEY = "avium_qs_modular_layout"

    fun read(context: Context): AviumQsModularState {
        val raw =
            try {
                Settings.Secure.getStringForUser(
                    context.contentResolver,
                    SETTING_KEY,
                    UserHandle.USER_CURRENT,
                )
            } catch (_: Throwable) {
                null
            }
        if (raw.isNullOrBlank()) return AviumQsModularState.Default

        val entries = mutableListOf<AviumQsLayoutEntry>()
        val disabled = mutableSetOf<String>()
        val seenWidgets = mutableSetOf<String>()
        val seenTiles = mutableSetOf<String>()

        for (token in raw.split(',')) {
            val trimmed = token.trim()
            if (trimmed.isEmpty()) continue
            when {
                trimmed.startsWith("w:") -> {
                    val parts = trimmed.split(':')
                    if (parts.size == 3) {
                        val id = parts[1]
                        val dims = parts[2].split('x')
                        if (id in AviumQsWidgetIds.ALL && dims.size == 2 && seenWidgets.add(id)) {
                            val c = dims[0].toIntOrNull()
                            val r = dims[1].toIntOrNull()
                            val allowed = AviumQsWidgetIds.allowedSizes(id)
                            val valid =
                                if (c != null && r != null && (c to r) in allowed) (c to r)
                                else AviumQsWidgetIds.defaultSize(id)
                            entries.add(AviumQsLayoutEntry.Widget(id, valid.first, valid.second))
                        }
                    }
                }
                trimmed.startsWith("d:") -> {
                    val id = trimmed.removePrefix("d:")
                    if (id in AviumQsWidgetIds.ALL) {
                        disabled.add(id)
                    }
                }
                trimmed.startsWith("t:") -> {
                    val spec = trimmed.removePrefix("t:")
                    if (spec.isNotEmpty() && seenTiles.add(spec)) {
                        entries.add(AviumQsLayoutEntry.Tile(spec))
                    }
                }
            }
        }

        val missingWidgets =
            AviumQsWidgetIds.ALL.filter { it !in seenWidgets && it !in disabled }.map { id ->
                val (c, r) = AviumQsWidgetIds.defaultSize(id)
                AviumQsLayoutEntry.Widget(id, c, r)
            }
        val finalEntries =
            if (entries.isEmpty() && disabled.isEmpty()) AviumQsModularState.Default.entries
            else missingWidgets + entries
        return AviumQsModularState(entries = finalEntries, disabledWidgets = disabled)
    }

    private val lock = Any()
    @Volatile private var observerInitialized = false
    private var registeredAppContext: Context? = null
    private var contentObserver: ContentObserver? = null
    private var userSwitchReceiver: BroadcastReceiver? = null
    private val sharedStateFlow = MutableStateFlow(AviumQsModularState.Default)
    private val undoStack = ArrayDeque<AviumQsModularState>()
    private val listeners = CopyOnWriteArraySet<ShadeModularStoreListener>()
    private const val MAX_UNDO_HISTORY = 16

    fun addListener(listener: ShadeModularStoreListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: ShadeModularStoreListener) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        for (listener in listeners) {
            runCatching { listener.onModularStoreChanged() }
        }
    }

    fun observe(context: Context): StateFlow<AviumQsModularState> {
        ensureObserverRegistered(context.applicationContext ?: context)
        return sharedStateFlow.asStateFlow()
    }

    fun currentState(context: Context): AviumQsModularState {
        ensureObserverRegistered(context.applicationContext ?: context)
        return sharedStateFlow.value
    }

    private fun ensureObserverRegistered(appContext: Context) {
        if (observerInitialized) return
        synchronized(lock) {
            if (observerInitialized) return
            sharedStateFlow.value = read(appContext)
            val resolver = appContext.contentResolver
            val uri = Settings.Secure.getUriFor(SETTING_KEY)
            val observer =
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        val updated = read(appContext)
                        if (sharedStateFlow.value != updated) {
                            sharedStateFlow.value = updated
                            notifyListeners()
                        }
                    }
                }
            try {
                resolver.registerContentObserver(uri, false, observer, UserHandle.USER_ALL)
            } catch (_: Throwable) {
                runCatching { resolver.registerContentObserver(uri, false, observer) }
            }
            val userReceiver =
                object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        synchronized(lock) { undoStack.clear() }
                        sharedStateFlow.value = read(appContext)
                        notifyListeners()
                    }
                }
            runCatching {
                appContext.registerReceiver(
                    userReceiver,
                    IntentFilter(Intent.ACTION_USER_SWITCHED),
                    Context.RECEIVER_NOT_EXPORTED,
                )
            }
            registeredAppContext = appContext
            contentObserver = observer
            userSwitchReceiver = userReceiver
            observerInitialized = true
        }
    }

    fun clearListenersAndUnregister() {
        listeners.clear()
        synchronized(lock) {
            val appCtx = registeredAppContext
            val obs = contentObserver
            val rec = userSwitchReceiver
            registeredAppContext = null
            contentObserver = null
            userSwitchReceiver = null
            observerInitialized = false
            undoStack.clear()
            if (appCtx != null) {
                if (obs != null) {
                    runCatching { appCtx.contentResolver.unregisterContentObserver(obs) }
                }
                if (rec != null) {
                    runCatching { appCtx.unregisterReceiver(rec) }
                }
            }
        }
    }

    fun write(context: Context, state: AviumQsModularState, recordUndo: Boolean = true) {
        val appCtx = context.applicationContext ?: context
        ensureObserverRegistered(appCtx)
        synchronized(lock) {
            if (recordUndo && sharedStateFlow.value != state) {
                undoStack.addLast(sharedStateFlow.value)
                while (undoStack.size > MAX_UNDO_HISTORY) {
                    undoStack.removeFirst()
                }
            }
            sharedStateFlow.value = state
        }
        val tokens = mutableListOf<String>()
        for (entry in state.entries) {
            when (entry) {
                is AviumQsLayoutEntry.Widget ->
                    tokens.add("w:${entry.id}:${entry.colSpan}x${entry.rowSpan}")
                is AviumQsLayoutEntry.Tile -> tokens.add("t:${entry.spec}")
            }
        }
        for (id in state.disabledWidgets) {
            if (id in AviumQsWidgetIds.ALL) {
                tokens.add("d:$id")
            }
        }
        try {
            Settings.Secure.putStringForUser(
                appCtx.contentResolver,
                SETTING_KEY,
                tokens.joinToString(","),
                UserHandle.USER_CURRENT,
            )
        } catch (_: Throwable) {
            // Ignore write errors in restricted states.
        }
        notifyListeners()
    }

    fun undo(context: Context) {
        val previous =
            synchronized(lock) {
                if (undoStack.isNotEmpty()) undoStack.removeLast() else null
            } ?: return
        write(context, previous, recordUndo = false)
    }

    fun reset(context: Context) {
        val appCtx = context.applicationContext ?: context
        ensureObserverRegistered(appCtx)
        synchronized(lock) {
            undoStack.clear()
            sharedStateFlow.value = AviumQsModularState.Default
        }
        try {
            Settings.Secure.putStringForUser(
                appCtx.contentResolver,
                SETTING_KEY,
                "",
                UserHandle.USER_CURRENT,
            )
        } catch (_: Throwable) {
            // Ignore reset errors in restricted states.
        }
        notifyListeners()
    }
}

@Composable
fun rememberAviumQsModularState(context: Context): AviumQsModularState {
    val state by AviumQsModularStore.observe(context).collectAsStateWithLifecycle()
    return state
}

sealed interface QsModularGridSlot {
    val stableKey: Any
    val colSpan: Int
    val rowSpan: Int

    data class Widget(
        val id: String,
        override val colSpan: Int,
        override val rowSpan: Int,
    ) : QsModularGridSlot {
        override val stableKey: Any = "avium_widget_$id"
    }

    data class RegularTile(
        val tile: ShadeTileSnapshot,
        override val colSpan: Int,
    ) : QsModularGridSlot {
        override val rowSpan: Int = 1
        override val stableKey: Any = tile.spec
    }
}

data class PlacedQsSlot(
    val slot: QsModularGridSlot,
    val page: Int,
    val row: Int,
    val col: Int,
    val colSpan: Int,
    val rowSpan: Int,
)

fun reconcileModularQsSlots(
    state: AviumQsModularState,
    tiles: List<ShadeTileSnapshot>,
    largeTilesSpan: Int,
    columns: Int,
): List<QsModularGridSlot> {
    val tileMap = tiles.associateBy { it.spec }
    val placedSpecs = mutableSetOf<String>()
    val result = mutableListOf<QsModularGridSlot>()

    for (entry in state.entries) {
        when (entry) {
            is AviumQsLayoutEntry.Widget -> {
                if (entry.id !in state.disabledWidgets) {
                    result.add(
                        QsModularGridSlot.Widget(
                            id = entry.id,
                            colSpan = entry.colSpan.coerceIn(1, columns),
                            rowSpan = entry.rowSpan.coerceIn(1, 2),
                        )
                    )
                }
            }
            is AviumQsLayoutEntry.Tile -> {
                val tile = tileMap[entry.spec]
                if (tile != null && placedSpecs.add(entry.spec)) {
                    val span =
                        if (tile.isLarge) largeTilesSpan.coerceIn(1, columns) else 1
                    result.add(QsModularGridSlot.RegularTile(tile = tile, colSpan = span))
                }
            }
        }
    }

    for (tile in tiles) {
        if (placedSpecs.add(tile.spec)) {
            val span = if (tile.isLarge) largeTilesSpan.coerceIn(1, columns) else 1
            result.add(QsModularGridSlot.RegularTile(tile = tile, colSpan = span))
        }
    }
    return result
}

fun packModularQsPages(
    slots: List<QsModularGridSlot>,
    columns: Int,
    maxRowsPerPage: Int,
): List<List<PlacedQsSlot>> {
    val safeCols = columns.coerceAtLeast(1)
    val safeMaxRows = maxRowsPerPage.coerceAtLeast(2)
    val pages = mutableListOf<MutableList<PlacedQsSlot>>()
    var pageIdx = 0
    var occupied = BooleanArray(safeMaxRows * safeCols)
    var currentPageItems = mutableListOf<PlacedQsSlot>()

    fun canFit(occ: BooleanArray, r: Int, c: Int, cs: Int, rs: Int): Boolean {
        if (r + rs > safeMaxRows || c + cs > safeCols) return false
        for (dr in 0 until rs) {
            val rowOff = (r + dr) * safeCols
            for (dc in 0 until cs) {
                if (occ[rowOff + c + dc]) return false
            }
        }
        return true
    }

    fun mark(occ: BooleanArray, r: Int, c: Int, cs: Int, rs: Int) {
        for (dr in 0 until rs) {
            val rowOff = (r + dr) * safeCols
            for (dc in 0 until cs) {
                occ[rowOff + c + dc] = true
            }
        }
    }

    fun findSpot(occ: BooleanArray, cs: Int, rs: Int): Pair<Int, Int>? {
        for (r in 0..(safeMaxRows - rs)) {
            for (c in 0..(safeCols - cs)) {
                if (canFit(occ, r, c, cs, rs)) return r to c
            }
        }
        return null
    }

    for (slot in slots) {
        val cs = slot.colSpan.coerceIn(1, safeCols)
        val rs = slot.rowSpan.coerceIn(1, safeMaxRows)
        var spot = findSpot(occupied, cs, rs)
        if (spot == null) {
            if (currentPageItems.isNotEmpty()) {
                pages.add(currentPageItems)
            }
            pageIdx++
            occupied = BooleanArray(safeMaxRows * safeCols)
            currentPageItems = mutableListOf()
            spot = findSpot(occupied, cs, rs) ?: (0 to 0)
        }
        mark(occupied, spot.first, spot.second, cs, rs)
        currentPageItems.add(
            PlacedQsSlot(
                slot = slot,
                page = pageIdx,
                row = spot.first,
                col = spot.second,
                colSpan = cs,
                rowSpan = rs,
            )
        )
    }

    if (currentPageItems.isNotEmpty() || pages.isEmpty()) {
        pages.add(currentPageItems)
    }
    return pages
}

@Composable
fun Modular2DGrid(
    columns: Int,
    rowHeight: Dp,
    columnSpacing: Dp,
    rowSpacing: Dp,
    placedItems: List<PlacedQsSlot>,
    modifier: Modifier = Modifier,
    content: @Composable (PlacedQsSlot) -> Unit,
) {
    Layout(
        content = {
            placedItems.forEach { placed ->
                androidx.compose.runtime.key(placed.slot.stableKey) { content(placed) }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val safeCols = columns.coerceAtLeast(1)
        val colSpacingPx = columnSpacing.roundToPx()
        val rowSpacingPx = rowSpacing.roundToPx()
        val rowHeightPx = rowHeight.roundToPx()
        val totalWidth = constraints.maxWidth
        val totalSpacing = colSpacingPx * (safeCols - 1)
        val baseCellWidth = ((totalWidth - totalSpacing).coerceAtLeast(0)) / safeCols
        val extraPx = ((totalWidth - totalSpacing).coerceAtLeast(0)) - baseCellWidth * safeCols

        fun colStart(col: Int): Int {
            return col * (baseCellWidth + colSpacingPx) + col.coerceAtMost(extraPx)
        }

        fun spanWidth(col: Int, colSpan: Int): Int {
            val endCol = (col + colSpan).coerceAtMost(safeCols)
            val startX = colStart(col)
            val endX =
                if (endCol >= safeCols) totalWidth
                else colStart(endCol) - colSpacingPx
            return (endX - startX).coerceAtLeast(0)
        }

        var maxBottomRow = 0
        val placeables =
            measurables.mapIndexed { idx, measurable ->
                val placed = placedItems[idx]
                val w = spanWidth(placed.col, placed.colSpan)
                val h =
                    (placed.rowSpan * rowHeightPx + (placed.rowSpan - 1) * rowSpacingPx)
                        .coerceAtLeast(0)
                val bottomRow = placed.row + placed.rowSpan
                if (bottomRow > maxBottomRow) maxBottomRow = bottomRow
                measurable.measure(Constraints.fixed(w, h))
            }

        val totalHeight =
            if (maxBottomRow == 0) 0
            else (maxBottomRow * rowHeightPx + (maxBottomRow - 1) * rowSpacingPx).coerceAtLeast(0)

        layout(totalWidth, totalHeight) {
            placeables.forEachIndexed { idx, placeable ->
                val placed = placedItems[idx]
                val x = colStart(placed.col)
                val y = placed.row * (rowHeightPx + rowSpacingPx)
                placeable.placeRelative(x, y)
            }
        }
    }
}

data class Placed2DCell<T>(
    val item: T,
    val stableKey: Any,
    val page: Int,
    val row: Int,
    val col: Int,
    val colSpan: Int,
    val rowSpan: Int,
)

fun <T> pack2DCells(
    items: List<T>,
    columns: Int,
    maxRowsPerPage: Int,
    keyOf: (T) -> Any,
    colSpanOf: (T) -> Int,
    rowSpanOf: (T) -> Int,
): List<List<Placed2DCell<T>>> {
    val safeCols = columns.coerceAtLeast(1)
    val safeMaxRows = maxRowsPerPage.coerceAtLeast(2)
    val pages = mutableListOf<MutableList<Placed2DCell<T>>>()
    var pageIdx = 0
    var occupied = BooleanArray(safeMaxRows * safeCols)
    var currentPageItems = mutableListOf<Placed2DCell<T>>()

    fun canFit(occ: BooleanArray, r: Int, c: Int, cs: Int, rs: Int): Boolean {
        if (r + rs > safeMaxRows || c + cs > safeCols) return false
        for (dr in 0 until rs) {
            val rowOff = (r + dr) * safeCols
            for (dc in 0 until cs) {
                if (occ[rowOff + c + dc]) return false
            }
        }
        return true
    }

    fun mark(occ: BooleanArray, r: Int, c: Int, cs: Int, rs: Int) {
        for (dr in 0 until rs) {
            val rowOff = (r + dr) * safeCols
            for (dc in 0 until cs) {
                occ[rowOff + c + dc] = true
            }
        }
    }

    fun findSpot(occ: BooleanArray, cs: Int, rs: Int): Pair<Int, Int>? {
        for (r in 0..(safeMaxRows - rs)) {
            for (c in 0..(safeCols - cs)) {
                if (canFit(occ, r, c, cs, rs)) return r to c
            }
        }
        return null
    }

    for (item in items) {
        val cs = colSpanOf(item).coerceIn(1, safeCols)
        val rs = rowSpanOf(item).coerceIn(1, safeMaxRows)
        var spot = findSpot(occupied, cs, rs)
        if (spot == null) {
            if (currentPageItems.isNotEmpty()) {
                pages.add(currentPageItems)
            }
            pageIdx++
            occupied = BooleanArray(safeMaxRows * safeCols)
            currentPageItems = mutableListOf()
            spot = findSpot(occupied, cs, rs) ?: (0 to 0)
        }
        mark(occupied, spot.first, spot.second, cs, rs)
        currentPageItems.add(
            Placed2DCell(
                item = item,
                stableKey = keyOf(item),
                page = pageIdx,
                row = spot.first,
                col = spot.second,
                colSpan = cs,
                rowSpan = rs,
            )
        )
    }

    if (currentPageItems.isNotEmpty() || pages.isEmpty()) {
        pages.add(currentPageItems)
    }
    return pages
}

@Composable
fun <T> Generic2DGrid(
    columns: Int,
    rowHeight: Dp,
    columnSpacing: Dp,
    rowSpacing: Dp,
    placedItems: List<Placed2DCell<T>>,
    minRows: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable (Placed2DCell<T>) -> Unit,
) {
    Layout(
        content = {
            placedItems.forEach { placed ->
                androidx.compose.runtime.key(placed.stableKey) { content(placed) }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val safeCols = columns.coerceAtLeast(1)
        val colSpacingPx = columnSpacing.roundToPx()
        val rowSpacingPx = rowSpacing.roundToPx()
        val rowHeightPx = rowHeight.roundToPx()
        val totalWidth = constraints.maxWidth
        val totalSpacing = colSpacingPx * (safeCols - 1)
        val baseCellWidth = ((totalWidth - totalSpacing).coerceAtLeast(0)) / safeCols
        val extraPx = ((totalWidth - totalSpacing).coerceAtLeast(0)) - baseCellWidth * safeCols

        fun colStart(col: Int): Int {
            return col * (baseCellWidth + colSpacingPx) + col.coerceAtMost(extraPx)
        }

        fun spanWidth(col: Int, colSpan: Int): Int {
            val endCol = (col + colSpan).coerceAtMost(safeCols)
            val startX = colStart(col)
            val endX =
                if (endCol >= safeCols) totalWidth
                else colStart(endCol) - colSpacingPx
            return (endX - startX).coerceAtLeast(0)
        }

        var maxBottomRow = minRows
        val placeables =
            measurables.mapIndexed { idx, measurable ->
                val placed = placedItems[idx]
                val w = spanWidth(placed.col, placed.colSpan)
                val h =
                    (placed.rowSpan * rowHeightPx + (placed.rowSpan - 1) * rowSpacingPx)
                        .coerceAtLeast(0)
                val bottomRow = placed.row + placed.rowSpan
                if (bottomRow > maxBottomRow) maxBottomRow = bottomRow
                measurable.measure(Constraints.fixed(w, h))
            }

        val totalHeight =
            if (maxBottomRow == 0) 0
            else (maxBottomRow * rowHeightPx + (maxBottomRow - 1) * rowSpacingPx).coerceAtLeast(0)

        layout(totalWidth, totalHeight) {
            placeables.forEachIndexed { idx, placeable ->
                val placed = placedItems[idx]
                val x = colStart(placed.col)
                val y = placed.row * (rowHeightPx + rowSpacingPx)
                placeable.placeRelative(x, y)
            }
        }
    }
}
