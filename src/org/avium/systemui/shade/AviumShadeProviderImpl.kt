/*
 * Copyright (C) 2026 The AviumUI Project
 */
package org.avium.systemui.shade

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.android.compose.animation.scene.ContentScope
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.haptics.msdl.qs.TileHapticsViewModel
import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel
import com.android.systemui.qs.panels.ui.compose.AviumShadeProvider
import com.android.systemui.qs.panels.ui.compose.EditTileListState
import com.android.systemui.qs.panels.ui.compose.QsModularWidgetRenderers
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditAction
import com.android.systemui.qs.panels.ui.compose.selection.MutableSelectionState
import com.android.systemui.qs.panels.ui.viewmodel.DetailsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.IconTilesViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TextFeedbackContentViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AudioStreamSliderViewModel
import org.avium.systemui.shade.qs.AviumModular2DQsGrid
import org.avium.systemui.shade.qs.AviumNativeAvailableWidgetsCard
import org.avium.systemui.shade.qs.AviumQsBrightnessTile
import org.avium.systemui.shade.qs.AviumQsMediaTile
import org.avium.systemui.shade.qs.AviumQsModularStore
import org.avium.systemui.shade.qs.AviumQsVolumeTile
import org.avium.systemui.shade.qs.ModularPagedCurrentTilesGrid
import org.avium.systemui.shade.qs.aviumWidgetIdFromSpec
import org.avium.systemui.shade.qs.isAviumWidgetTileSpec
import org.avium.systemui.shade.qs.rememberAviumQsModularState
import org.avium.systemui.shade.qs.removeAviumWidgetFromStore
import org.avium.systemui.shade.qs.removeRegularTileFromStore

class AviumShadeProviderImpl : AviumShadeProvider {
    @Composable
    override fun ContentScope.RenderModularMediaTile(
        colSpan: Int,
        rowSpan: Int,
        mediaViewModelFactory: MediaViewModel.Factory,
        onDismissed: () -> Unit,
        onOpenMusicApp: () -> Unit,
        modifier: Modifier,
    ) {
        AviumQsMediaTile(
            colSpan = colSpan,
            rowSpan = rowSpan,
            mediaViewModelFactory = mediaViewModelFactory,
            onDismissed = onDismissed,
            onOpenMusicApp = onOpenMusicApp,
            modifier = modifier,
        )
    }

    @Composable
    override fun ContentScope.RenderModularBrightnessTile(
        colSpan: Int,
        rowSpan: Int,
        viewModel: BrightnessSliderViewModel,
        isIdle: () -> Boolean,
        modifier: Modifier,
    ) {
        AviumQsBrightnessTile(
            colSpan = colSpan,
            rowSpan = rowSpan,
            viewModel = viewModel,
            isIdle = isIdle,
            modifier = modifier,
        )
    }

    @Composable
    override fun ContentScope.RenderModularVolumeTile(
        colSpan: Int,
        rowSpan: Int,
        viewModel: AudioStreamSliderViewModel?,
        isIdle: () -> Boolean,
        onOpenDetails: () -> Unit,
        modifier: Modifier,
    ) {
        AviumQsVolumeTile(
            colSpan = colSpan,
            rowSpan = rowSpan,
            viewModel = viewModel,
            isIdle = isIdle,
            onOpenDetails = onOpenDetails,
            modifier = modifier,
        )
    }

    @Composable
    override fun ContentScope.RenderModular2DGrid(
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
        modifier: Modifier,
    ) {
        AviumModular2DQsGrid(
            tiles = tiles,
            columns = columns,
            largeTilesSpan = largeTilesSpan,
            largeTiles = largeTiles,
            squishiness = squishiness,
            maxRowsPerPage = maxRowsPerPage,
            isQsClosedIdle = isQsClosedIdle,
            waterfallProgress = waterfallProgress,
            listening = listening,
            enableRevealEffect = enableRevealEffect,
            detailsViewModel = detailsViewModel,
            iconTilesViewModel = iconTilesViewModel,
            tileHapticsViewModelFactory = tileHapticsViewModelFactory,
            textFeedbackViewModel = textFeedbackViewModel,
            modularRenderers = modularRenderers,
            modifier = modifier,
        )
    }

    @Composable
    override fun RenderModularPagedEditGrid(
        listState: EditTileListState,
        selectionState: MutableSelectionState,
        maxRowsPerPage: Int,
        onEditAction: (EditAction) -> Unit,
    ) {
        ModularPagedCurrentTilesGrid(
            listState = listState,
            selectionState = selectionState,
            maxRowsPerPage = maxRowsPerPage,
            onEditAction = onEditAction,
        )
    }

    @Composable
    override fun RenderAvailableModularWidgetsCard(
        columns: Int,
        selectionState: MutableSelectionState,
        modifier: Modifier,
    ) {
        AviumNativeAvailableWidgetsCard(
            columns = columns,
            selectionState = selectionState,
            modifier = modifier,
        )
    }

    override fun isWidgetSpec(spec: TileSpec): Boolean = isAviumWidgetTileSpec(spec)

    @Composable
    override fun rememberIsActiveWidgetSpec(spec: TileSpec?): Boolean {
        val context = LocalContext.current
        val modularState = rememberAviumQsModularState(context)
        val widgetId = spec?.let { aviumWidgetIdFromSpec(it) } ?: return false
        return widgetId !in modularState.disabledWidgets
    }

    override fun removeWidget(context: Context, spec: TileSpec) {
        aviumWidgetIdFromSpec(spec)?.let { removeAviumWidgetFromStore(context, it) }
    }

    override fun removeRegularTile(context: Context, spec: String) {
        removeRegularTileFromStore(context, spec)
    }

    override fun resetModularLayout(context: Context) {
        AviumQsModularStore.reset(context)
    }
}
