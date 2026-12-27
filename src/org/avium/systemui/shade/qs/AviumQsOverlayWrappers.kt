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

package org.avium.systemui.shade.qs

import android.content.Intent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.ElementKey
import com.android.compose.animation.scene.SceneTransitionLayoutState
import com.android.compose.animation.scene.content.state.TransitionState
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel
import com.android.systemui.qs.panels.ui.compose.QsModularWidgetRenderers
import com.android.systemui.qs.panels.ui.compose.QsPaginationConfig
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AudioStreamSliderViewModel
import kotlin.math.abs

@Composable
internal fun rememberAviumQsPaginationConfig(
    containerHeightDp: Dp,
    statusBarTopDp: Dp,
    navBarBottomDp: Dp,
    verticalPadding: Dp,
    tileHeight: Dp,
    tileVerticalMargin: Dp,
    isQsClosedIdle: () -> Boolean,
): QsPaginationConfig {
    val isPhoneLandscape = isAviumPhoneLandscape()
    val deviceMaxRows =
        if (isPhoneLandscape) {
            // Compact phone landscape fits 3 full rows cleanly beneath the 38dp single-row header.
            3
        } else {
            val editorialHeaderReserve = 84.dp + verticalPadding
            val pagerAndBottomReserve = 64.dp + navBarBottomDp + verticalPadding
            val rowPitch = tileHeight + tileVerticalMargin
            val availableGridHeightDp =
                (containerHeightDp - statusBarTopDp - editorialHeaderReserve - pagerAndBottomReserve)
                    .coerceAtLeast(tileHeight * 2 + tileVerticalMargin)
            ((availableGridHeightDp + tileVerticalMargin) / rowPitch).toInt().coerceIn(3, 7)
        }

    return remember(deviceMaxRows, isQsClosedIdle) {
        QsPaginationConfig(
            maxRowsPerPage = deviceMaxRows,
            editMaxRowsPerPage = deviceMaxRows,
            isQsClosedIdle = isQsClosedIdle,
        )
    }
}

/**
 * Wraps EditMode with smooth overlay-exit fade/scale and bottom-edge swipe-up interception so
 * dismissing Edit Mode always returns gracefully to Control Center first.
 */
@Composable
internal fun AviumEditModeExitWrapper(
    layoutState: SceneTransitionLayoutState,
    navBarBottomDp: Dp,
    onStopEditing: () -> Unit,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val editExitSwipeThresholdPx = with(density) { 36.dp.toPx() }
    val editExitSlidePx = with(density) { 40.dp.toPx() }
    val editExitAlpha =
        remember(layoutState) {
            {
                when (val ts = layoutState.transitionState) {
                    is TransitionState.Transition ->
                        if (ts.fromContent == Overlays.QuickSettingsShade) {
                            (1f - ts.progress * 1.45f).coerceIn(0f, 1f)
                        } else {
                            1f
                        }
                    is TransitionState.Idle ->
                        if (Overlays.QuickSettingsShade in ts.currentOverlays) 1f else 0f
                }
            }
        }

    Box(
        modifier =
            Modifier.fillMaxSize().graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                val a = editExitAlpha()
                alpha = a
                val s = 0.94f + 0.06f * a
                scaleX = s
                scaleY = s
                translationY = -editExitSlidePx * (1f - a)
            }
    ) {
        content()

        Box(
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(navBarBottomDp + 24.dp)
                    .pointerInput(onStopEditing) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var totalDx = 0f
                            var totalDy = 0f
                            var triggered = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change =
                                    event.changes.firstOrNull { it.id == down.id }
                                        ?: event.changes.firstOrNull()
                                        ?: break
                                if (!change.pressed) break
                                val delta = change.positionChange()
                                totalDx += delta.x
                                totalDy += delta.y
                                if (
                                    !triggered &&
                                        totalDy <= -editExitSwipeThresholdPx &&
                                        abs(totalDy) > abs(totalDx) * 1.15f
                                ) {
                                    triggered = true
                                    change.consume()
                                    onStopEditing()
                                    break
                                }
                            }
                        }
                    }
        )
    }
}

/**
 * Builds the modular Media / Brightness / Volume widget renderers inside `AviumShade`.
 */
@Composable
internal fun ContentScope.rememberAviumModularWidgetRenderers(
    mediaViewModelFactory: MediaViewModel.Factory,
    brightnessSliderViewModel: BrightnessSliderViewModel,
    volumeSliderViewModel: AudioStreamSliderViewModel?,
    mediaElementKey: ElementKey,
    onMediaDismissed: () -> Unit,
    onOpenVolumeDetails: () -> Unit,
    onCollapseQuickSettings: () -> Unit,
): QsModularWidgetRenderers {
    val context = LocalContext.current
    return remember(
        mediaViewModelFactory,
        brightnessSliderViewModel,
        volumeSliderViewModel,
        mediaElementKey,
        onMediaDismissed,
        onOpenVolumeDetails,
        onCollapseQuickSettings,
    ) {
        QsModularWidgetRenderers { widgetId, colSpan, rowSpan, slotModifier ->
            when (widgetId) {
                "media" ->
                    AviumQsMediaTile(
                        colSpan = colSpan,
                        rowSpan = rowSpan,
                        mediaViewModelFactory = mediaViewModelFactory,
                        onDismissed = onMediaDismissed,
                        onOpenMusicApp = {
                            try {
                                val musicIntent =
                                    Intent.makeMainSelectorActivity(
                                            Intent.ACTION_MAIN,
                                            Intent.CATEGORY_APP_MUSIC,
                                        )
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(musicIntent)
                                onCollapseQuickSettings()
                            } catch (_: Throwable) {
                                // No default music app installed.
                            }
                        },
                        modifier = slotModifier.element(mediaElementKey),
                    )
                "brightness" ->
                    AviumQsBrightnessTile(
                        colSpan = colSpan,
                        rowSpan = rowSpan,
                        viewModel = brightnessSliderViewModel,
                        isIdle = { layoutState.transitionState is TransitionState.Idle },
                        modifier = slotModifier,
                    )
                "volume" ->
                    AviumQsVolumeTile(
                        colSpan = colSpan,
                        rowSpan = rowSpan,
                        viewModel = volumeSliderViewModel,
                        isIdle = { layoutState.transitionState is TransitionState.Idle },
                        onOpenDetails = onOpenVolumeDetails,
                        modifier = slotModifier,
                    )
            }
        }
    }
}
