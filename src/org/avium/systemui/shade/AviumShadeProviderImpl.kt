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

package org.avium.systemui.shade

import android.content.Context
import android.view.View
import android.graphics.RenderEffect
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.ElementKey
import com.android.compose.animation.scene.OverlayKey
import com.android.compose.animation.scene.SceneTransitionLayoutState
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.haptics.msdl.qs.TileHapticsViewModel
import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel
import com.android.systemui.qs.panels.ui.compose.AviumQsOverPullController
import com.android.systemui.qs.panels.ui.compose.AviumNotificationPolicy
import com.android.systemui.qs.panels.ui.compose.AviumNotificationWaterfallController
import com.android.systemui.qs.panels.ui.compose.AviumShadeProvider
import com.android.systemui.qs.panels.ui.compose.EditTileListState
import com.android.systemui.qs.panels.ui.compose.QsModularWidgetRenderers
import com.android.systemui.qs.panels.ui.compose.QsPaginationConfig
import com.android.systemui.qs.panels.ui.compose.infinitegrid.EditAction
import com.android.systemui.qs.panels.ui.compose.selection.MutableSelectionState
import com.android.systemui.qs.panels.ui.viewmodel.DetailsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.IconTilesViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TextFeedbackContentViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.panels.ui.viewmodel.toolbar.ToolbarViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.scene.ui.viewmodel.SceneTransitionBlurViewModel
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AudioStreamSliderViewModel
import org.avium.systemui.shade.motion.AviumDualShadeWindowBlur
import org.avium.systemui.shade.motion.AviumDualShadeBackgroundBridge
import kotlinx.coroutines.flow.StateFlow
import org.avium.systemui.shade.motion.AviumLegacyChasingWindowBlur
import org.avium.systemui.shade.motion.aviumChasingScrimAlpha
import org.avium.systemui.shade.motion.createAviumQsOverPullController
import org.avium.systemui.shade.motion.rememberAviumChasingScrimAlphaTarget
import org.avium.systemui.shade.motion.rememberAviumLockscreenPreviewTarget
import org.avium.systemui.shade.motion.rememberAviumWaterfallProgress
import org.avium.systemui.shade.notifications.AviumNotificationShadeClearAllButton
import org.avium.systemui.shade.notifications.AviumNotificationPolicyImpl
import org.avium.systemui.shade.notifications.AviumNotificationForegroundHost
import org.avium.systemui.shade.notifications.AviumNotificationWaterfallControllerImpl
import org.avium.systemui.shade.notifications.AviumProgressiveEdgeFade
import org.avium.systemui.shade.notifications.AviumNotificationShadeHeader
import org.avium.systemui.shade.qs.AviumCompactHeaderToolbar
import org.avium.systemui.shade.qs.AviumEditModeExitWrapper
import org.avium.systemui.shade.qs.AviumModular2DQsGrid
import org.avium.systemui.shade.qs.AviumNativeAvailableWidgetsCard
import org.avium.systemui.shade.qs.AviumQsModularStore
import org.avium.systemui.shade.qs.AviumQuickSettingsHeader
import org.avium.systemui.shade.qs.AviumShadeSettingsButton
import org.avium.systemui.shade.qs.ModularPagedCurrentTilesGrid
import org.avium.systemui.shade.qs.aviumClearAllFadeScale
import org.avium.systemui.shade.qs.aviumQsWaterfallRow
import org.avium.systemui.shade.qs.aviumWidgetIdFromSpec
import org.avium.systemui.shade.qs.isAviumWidgetTileSpec
import org.avium.systemui.shade.qs.rememberAviumModularWidgetRenderers
import org.avium.systemui.shade.qs.rememberAviumQsModularState
import org.avium.systemui.shade.qs.rememberAviumQsPaginationConfig
import org.avium.systemui.shade.qs.removeAviumWidgetFromStore
import org.avium.systemui.shade.qs.removeRegularTileFromStore

/**
 * Reflection-instantiated SPI provider for `packages/modules/AviumShade`.
 * Kept in proguard.flags so R8 preserves the no-arg constructor.
 */
class AviumShadeProviderImpl : AviumShadeProvider {
    override val notificationPolicy: AviumNotificationPolicy = AviumNotificationPolicyImpl()

    override val notificationWaterfallController: AviumNotificationWaterfallController =
        AviumNotificationWaterfallControllerImpl()

    override val homeStatusBarShadeAlpha: StateFlow<Float>
        get() = AviumDualShadeBackgroundBridge.statusBarFadeAlpha

    override suspend fun bindHomeStatusBarFadeAlpha(
        rootView: View,
        statusBarContents: View,
        fadeAlphaFlow: kotlinx.coroutines.flow.Flow<Float>,
    ) {
        val sbAlphaTx = android.view.SurfaceControl.Transaction()
        var lastFadeAlpha = 1f
        var lastAppliedSc: android.view.SurfaceControl? = null
        val preDrawListener =
            android.view.ViewTreeObserver.OnPreDrawListener {
                val sc = rootView.viewRootImpl?.surfaceControl
                if (sc != null && sc.isValid) {
                    if (lastFadeAlpha < 0.999f) {
                        sbAlphaTx.setAlpha(sc, lastFadeAlpha).apply()
                        lastAppliedSc = sc
                    } else if (lastAppliedSc != null) {
                        sbAlphaTx.setAlpha(sc, 1f).apply()
                        lastAppliedSc = null
                    }
                } else {
                    lastAppliedSc = null
                }
                true
            }
        val vto = rootView.viewTreeObserver
        vto.addOnPreDrawListener(preDrawListener)
        try {
            fadeAlphaFlow.collect { fadeAlpha ->
                val clamped = fadeAlpha.coerceIn(0f, 1f)
                lastFadeAlpha = clamped
                val sc = rootView.viewRootImpl?.surfaceControl
                if (sc != null && sc.isValid) {
                    if (statusBarContents.alpha != 1f) {
                        statusBarContents.alpha = 1f
                    }
                    sbAlphaTx.setAlpha(sc, clamped).apply()
                    lastAppliedSc = if (clamped >= 0.999f) null else sc
                } else {
                    statusBarContents.alpha = clamped
                    lastAppliedSc = null
                }
            }
        } finally {
            if (vto.isAlive) {
                vto.removeOnPreDrawListener(preDrawListener)
            } else {
                val currentVto = rootView.viewTreeObserver
                if (currentVto.isAlive) {
                    currentVto.removeOnPreDrawListener(preDrawListener)
                }
            }
            lastAppliedSc = null
            val sc = rootView.viewRootImpl?.surfaceControl
            if (sc != null && sc.isValid) {
                sbAlphaTx.setAlpha(sc, 1f).apply()
            }
            sbAlphaTx.close()
        }
    }

    override fun isCompactLandscapeControlCenter(
        screenWidthDp: Int,
        screenHeightDp: Int,
    ): Boolean = org.avium.systemui.shade.qs.isAviumCompactPhoneLandscape(screenWidthDp, screenHeightDp)

    override fun createQsOverPullController(): AviumQsOverPullController =
        createAviumQsOverPullController()

    @Composable
    override fun rememberChasingScrimAlphaTarget(
        layoutState: SceneTransitionLayoutState,
        overlayKey: OverlayKey,
    ): () -> Float = rememberAviumChasingScrimAlphaTarget(layoutState, overlayKey)

    @Composable
    override fun Modifier.applyChasingScrimAlpha(
        chasingAlphaTarget: () -> Float,
    ): Modifier = aviumChasingScrimAlpha(chasingAlphaTarget)

    @Composable
    override fun rememberWaterfallProgress(
        layoutState: SceneTransitionLayoutState,
        overPullPxProvider: (() -> Float)?,
        swipeDistancePx: Float,
    ): () -> Float =
        rememberAviumWaterfallProgress(layoutState, overPullPxProvider, swipeDistancePx)

    @Composable
    override fun rememberOverlayWaterfallProgress(
        layoutState: SceneTransitionLayoutState,
        overlayKey: OverlayKey,
        overPullPxProvider: (() -> Float)?,
        swipeDistancePx: Float,
    ): () -> Float =
        rememberAviumWaterfallProgress(
            layoutState = layoutState,
            overPullPxProvider = overPullPxProvider,
            swipeDistancePx = swipeDistancePx,
            overlayKey = overlayKey,
        )

    @Composable
    override fun rememberLockscreenPreviewTarget(
        layoutState: SceneTransitionLayoutState,
    ): () -> Float = rememberAviumLockscreenPreviewTarget(layoutState)

    @Composable
    override fun RenderDualShadeWindowBlur(
        viewModel: SceneTransitionBlurViewModel,
        layoutState: SceneTransitionLayoutState,
        brightnessMirrorBlurProgress: Float,
    ) {
        AviumDualShadeWindowBlur(
            viewModel = viewModel,
            layoutState = layoutState,
            brightnessMirrorBlurProgress = brightnessMirrorBlurProgress,
        )
    }

    @Composable
    override fun RenderLegacyChasingWindowBlur(
        blurViewModel: SceneTransitionBlurViewModel,
        state: SceneTransitionLayoutState,
    ) {
        AviumLegacyChasingWindowBlur(
            blurViewModel = blurViewModel,
            state = state,
        )
    }

    @Composable
    override fun rememberQsPaginationConfig(
        containerHeightDp: Dp,
        statusBarTopDp: Dp,
        navBarBottomDp: Dp,
        verticalPadding: Dp,
        tileHeight: Dp,
        tileVerticalMargin: Dp,
        isQsClosedIdle: () -> Boolean,
    ): QsPaginationConfig =
        rememberAviumQsPaginationConfig(
            containerHeightDp = containerHeightDp,
            statusBarTopDp = statusBarTopDp,
            navBarBottomDp = navBarBottomDp,
            verticalPadding = verticalPadding,
            tileHeight = tileHeight,
            tileVerticalMargin = tileVerticalMargin,
            isQsClosedIdle = isQsClosedIdle,
        )

    @Composable
    override fun RenderEditModeExitWrapper(
        layoutState: SceneTransitionLayoutState,
        navBarBottomDp: Dp,
        onStopEditing: () -> Unit,
        content: @Composable () -> Unit,
    ) {
        AviumEditModeExitWrapper(
            layoutState = layoutState,
            navBarBottomDp = navBarBottomDp,
            onStopEditing = onStopEditing,
            content = content,
        )
    }

    @Composable
    override fun ContentScope.rememberModularWidgetRenderers(
        mediaViewModelFactory: MediaViewModel.Factory,
        brightnessSliderViewModel: BrightnessSliderViewModel,
        volumeSliderViewModel: AudioStreamSliderViewModel?,
        mediaElementKey: ElementKey,
        onMediaDismissed: () -> Unit,
        onOpenVolumeDetails: () -> Unit,
        onCollapseQuickSettings: () -> Unit,
    ): QsModularWidgetRenderers =
        rememberAviumModularWidgetRenderers(
            mediaViewModelFactory = mediaViewModelFactory,
            brightnessSliderViewModel = brightnessSliderViewModel,
            volumeSliderViewModel = volumeSliderViewModel,
            mediaElementKey = mediaElementKey,
            onMediaDismissed = onMediaDismissed,
            onOpenVolumeDetails = onOpenVolumeDetails,
            onCollapseQuickSettings = onCollapseQuickSettings,
        )

    @Composable
    override fun RenderCompactHeaderToolbar(
        viewModel: ToolbarViewModel,
        isFullyVisible: () -> Boolean,
        modifier: Modifier,
    ) {
        AviumCompactHeaderToolbar(
            viewModel = viewModel,
            isFullyVisible = isFullyVisible,
            modifier = modifier,
        )
    }

    @Composable
    override fun RenderShadeSettingsButton(modifier: Modifier) {
        AviumShadeSettingsButton(modifier = modifier)
    }

    @Composable
    override fun RenderQuickSettingsHeader(
        actions: @Composable () -> Unit,
        statusRow: @Composable () -> Unit,
        modifier: Modifier,
        carrier: (@Composable () -> Unit)?,
        statusIcons: (@Composable () -> Unit)?,
    ) {
        AviumQuickSettingsHeader(
            actions = actions,
            statusRow = statusRow,
            carrier = carrier,
            statusIcons = statusIcons,
            modifier = modifier,
        )
    }

    @Composable
    override fun RenderNotificationShadeHeader(
        carrier: @Composable () -> Unit,
        statusIcons: @Composable () -> Unit,
        onClockClicked: () -> Unit,
        modifier: Modifier,
    ) {
        AviumNotificationShadeHeader(
            carrier = carrier,
            statusIcons = statusIcons,
            onClockClicked = onClockClicked,
            modifier = modifier,
        )
    }

    @Composable
    override fun RenderNotificationShadeClearAllButton(
        onClearAll: (hideSilentSection: Boolean) -> Unit,
        modifier: Modifier,
    ) {
        AviumNotificationShadeClearAllButton(
            onClearAll = onClearAll,
            modifier = modifier,
        )
    }

    override fun setNotificationForegroundChrome(content: (@Composable BoxScope.() -> Unit)?) {
        AviumNotificationForegroundHost.setContent(value = content)
    }

    @Composable
    override fun RenderNotificationForegroundChrome(
        onHasContentChanged: (Boolean) -> Unit,
        modifier: Modifier,
    ) {
        AviumNotificationForegroundHost.Render(
            onHasContentChanged = onHasContentChanged,
            modifier = modifier,
        )
    }

    override fun createNotificationEdgeFadeRenderEffect(
        statusBarTopPx: Float,
        headerBottomPx: Float,
        navBarBottomPx: Float,
        viewportHeightPx: Float,
        density: Float,
    ): RenderEffect? =
        AviumProgressiveEdgeFade.createRenderEffect(
            statusBarTopPx = statusBarTopPx,
            headerBottomPx = headerBottomPx,
            navBarBottomPx = navBarBottomPx,
            viewportHeightPx = viewportHeightPx,
            density = density,
        )

    @Composable
    override fun Modifier.applyWaterfallRow(
        rowIndex: Int,
        progressProvider: (() -> Float)?,
        minScale: Float,
    ): Modifier = aviumQsWaterfallRow(rowIndex, progressProvider, minScale)

    @Composable
    override fun Modifier.applyClearAllFadeScale(
        progressProvider: (() -> Float)?,
    ): Modifier = aviumClearAllFadeScale(progressProvider)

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

    override fun undoModularStore(context: Context) {
        AviumQsModularStore.undo(context)
    }
}
