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

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.database.ContentObserver
import android.hardware.display.ColorDisplayManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.avium.systemui.plugin.shade.ShadeBrightnessState
import org.avium.systemui.plugin.shade.ShadeVolumeState
import org.avium.systemui.shade.R as ShadeR
import org.avium.systemui.shade.ui.AviumTileDefaults
import org.avium.systemui.shade.ui.AviumTooltip
import org.avium.systemui.shade.ui.LocalAviumHostContext
import org.avium.systemui.shade.ui.LocalAviumModalDialogOpener
import org.avium.systemui.shade.ui.LocalAviumShadeHost
import org.avium.systemui.shade.ui.LocalAviumSurfaceColors

// ============================================================================
// Avium M3E Modular Control Center Tiles (Host-Slot Media 2x2 / 4x2, Brightness & Volume)
// ============================================================================

/** Unified corner radius matching AOSP native Media.DEFAULT_CORNER_RADIUS (26dp) across live & edit modes. */
internal val ModularTileCornerRadius = 26.dp

@Composable
internal fun AviumQsMediaTile(
    colSpan: Int,
    rowSpan: Int,
    onDismissed: () -> Unit,
    onOpenMusicApp: () -> Unit,
    isEditPreview: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val host = LocalAviumShadeHost.current
    val hostContext = LocalAviumHostContext.current
    var hasActiveMedia by remember { mutableStateOf(false) }
    val tileShape = RoundedCornerShape(ModularTileCornerRadius)
    val baseViewConfig = LocalViewConfiguration.current
    val currentOnDismissed by rememberUpdatedState(onDismissed)

    val suppressLongPressRelease =
        Modifier.pointerInput(baseViewConfig) {
            val slopSq = baseViewConfig.touchSlop * baseViewConfig.touchSlop
            val longPressMs = baseViewConfig.longPressTimeoutMillis
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val downPos = down.position
                val downTime = SystemClock.uptimeMillis()
                var moved = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change =
                        event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                            ?: break
                    val dx = change.position.x - downPos.x
                    val dy = change.position.y - downPos.y
                    if (dx * dx + dy * dy > slopSq) {
                        moved = true
                    }
                    if (!change.pressed) {
                        if (!moved && SystemClock.uptimeMillis() - downTime >= longPressMs) {
                            change.consume()
                        }
                        break
                    }
                }
            }
        }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .clip(tileShape)
                .then(if (isEditPreview) Modifier else suppressLongPressRelease)
    ) {
        // Native Media(Large) requires >= 176dp height so Row 3 secondary buttons do not clip
        // inside a 2-row QS slot (~152dp). Measure at native height and uniformly scale from (0, 0).
        val nativeMinHeight = AviumTileDefaults.MediaDefaultHeight
        val scale =
            if (maxHeight > 0.dp && maxHeight < nativeMinHeight) {
                (maxHeight / nativeMinHeight).coerceIn(0.65f, 1f)
            } else {
                1f
            }
        val scaledCornerRadiusDp = ModularTileCornerRadius.value / scale
        val scaledCornerShape = RoundedCornerShape(scaledCornerRadiusDp.dp)
        val hideSeekBar = colSpan < 4

        Box(
            modifier =
                Modifier.fillMaxSize()
                    .layout { measurable, constraints ->
                        val wPx = (constraints.maxWidth / scale).roundToInt().coerceAtLeast(1)
                        val hPx = (constraints.maxHeight / scale).roundToInt().coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.place(0, 0)
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
        ) {
            if (!hasActiveMedia) {
                AviumIdleMediaTile(
                    isWide = colSpan >= 4,
                    cornerShape = scaledCornerShape,
                    isEditPreview = isEditPreview,
                    onOpenMusicApp = onOpenMusicApp,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            key(hideSeekBar) {
                val createdSlotRef = remember { arrayOfNulls<View>(1) }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        val slot =
                            runCatching {
                                host.createMediaWidgetView(
                                    hostContext,
                                    hideSeekBar,
                                    scaledCornerRadiusDp,
                                    { active -> hasActiveMedia = active },
                                    { currentOnDismissed() },
                                )
                            }.getOrNull()
                        createdSlotRef[0] = slot
                        FrameLayout(ctx).apply {
                            clipChildren = false
                            clipToPadding = false
                            if (slot != null) {
                                (slot.parent as? ViewGroup)?.removeView(slot)
                                addView(
                                    slot,
                                    FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.MATCH_PARENT,
                                        FrameLayout.LayoutParams.MATCH_PARENT,
                                    ),
                                )
                            }
                        }
                    },
                    onRelease = { container ->
                        container.removeAllViews()
                        val slot = createdSlotRef[0]
                        createdSlotRef[0] = null
                        if (slot != null) {
                            runCatching { host.destroyHostSlotView(slot) }
                        }
                        hasActiveMedia = false
                    },
                )
            }
        }
    }
}

/**
 * 1:1 native AOSP Media(Large) 3-row layout placeholder rendered when no active/resumable
 * MediaSession exists. Uses the real system output switcher via [AviumShadeHostBridge].
 */
@Composable
internal fun AviumIdleMediaTile(
    isWide: Boolean,
    cornerShape: RoundedCornerShape = RoundedCornerShape(ModularTileCornerRadius),
    isEditPreview: Boolean = false,
    onOpenMusicApp: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val host = LocalAviumShadeHost.current
    val anchorView = LocalView.current
    val configuration = LocalConfiguration.current
    val surfaceColor = LocalAviumSurfaceColors.current.surfaceEffect1
    val primary = MaterialTheme.colorScheme.primary
    val titleColor = MaterialTheme.colorScheme.onSurface
    val mutedControlColor = titleColor.copy(alpha = 0.38f)
    val mediaTitle =
        remember(host, configuration) {
            host.getHostString("controls_media_title", "Media")
        }
    val notPlayingText = stringResource(ShadeR.string.avium_qs_media_not_playing)
    val outputChipLabel =
        remember(host, configuration) {
            host.getHostString("controls_media_output_chip", "Switch output")
        }

    val cardTapInteractionSource = remember { MutableInteractionSource() }
    Column(
        modifier =
            modifier
                .clip(cornerShape)
                .background(surfaceColor)
                .then(
                    if (isEditPreview) {
                        Modifier
                    } else {
                        Modifier.clickable(
                            interactionSource = cardTapInteractionSource,
                            indication = null,
                        ) {
                            onOpenMusicApp()
                        }
                    }
                )
    ) {
        // Row 1: Music icon (top-start, 16dp inset, 24dp) + Output Switcher chip (top-end)
        Box(modifier = Modifier.fillMaxWidth()) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = primary,
                modifier = Modifier.align(Alignment.TopStart).padding(top = 16.dp, start = 16.dp).size(24.dp),
            )
            val outputInteractionSource = remember { MutableInteractionSource() }
            Box(
                modifier =
                    Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 16.dp)
            ) {
                AviumTooltip(
                    text = outputChipLabel,
                    enabled = !isEditPreview,
                ) { tooltipMod ->
                    Box(
                        modifier =
                            tooltipMod
                                .heightIn(min = 48.dp)
                                .then(
                                    if (isEditPreview) {
                                        Modifier
                                    } else {
                                        Modifier.pointerHoverIcon(PointerIcon.Hand)
                                            .semantics {
                                                contentDescription = outputChipLabel
                                                role = Role.Button
                                            }
                                            .clickable(
                                                interactionSource = outputInteractionSource,
                                                indication = null,
                                                role = Role.Button,
                                                onClickLabel = outputChipLabel,
                                            ) {
                                                host.openMediaOutputDialog(anchorView)
                                            }
                                    }
                                )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier.clip(RoundedCornerShape(12.dp))
                                    .border(
                                        width = 1.dp,
                                        color = primary,
                                        shape = RoundedCornerShape(12.dp),
                                    )
                                    .indication(
                                        interactionSource = outputInteractionSource,
                                        indication =
                                            ripple(focusRingShape = RoundedCornerShape(12.dp)),
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cast,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))

        // Row 2: Localized "Not playing" title + 72x48dp pill Play button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier.padding(start = 16.dp, end = 16.dp)
                    .heightIn(min = 48.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "$mediaTitle, $notPlayingText"
                    },
        ) {
            Text(
                text = notPlayingText,
                color = titleColor,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(width = 72.dp, height = 48.dp)
                        .clip(CircleShape)
                        .background(titleColor.copy(alpha = 0.12f)),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = mutedControlColor,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        // Row 3: Prev / optional wide seekbar / Next
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 8.dp, bottom = 8.dp).fillMaxWidth(),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = null,
                    tint = mutedControlColor,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (isWide) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.weight(1f).height(48.dp).padding(horizontal = 4.dp),
                ) {
                    Box(
                        modifier =
                            Modifier.fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(titleColor.copy(alpha = 0.16f))
                    )
                    Box(
                        modifier =
                            Modifier.size(width = 3.dp, height = 14.dp)
                                .clip(CircleShape)
                                .background(titleColor.copy(alpha = 0.34f))
                    )
                }
            }
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = null,
                    tint = mutedControlColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

private fun toggleAutoBrightnessMode(hostContext: Context) {
    runCatching {
        val resolver = hostContext.contentResolver
        val currentMode =
            Settings.System.getIntForUser(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                UserHandle.USER_CURRENT,
            )
        val nextMode =
            if (currentMode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            } else {
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
            }
        Settings.System.putIntForUser(
            resolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            nextMode,
            UserHandle.USER_CURRENT,
        )
    }
}

@Composable
internal fun AviumQsBrightnessTile(
    colSpan: Int,
    rowSpan: Int,
    stateProvider: () -> ShadeBrightnessState?,
    modifier: Modifier = Modifier,
) {
    val hostContext = LocalAviumHostContext.current
    val modalOpener = LocalAviumModalDialogOpener.current
    val anchorView = LocalView.current
    val state = stateProvider()
    val isVertical = rowSpan > colSpan

    val minVal = (state?.minValue ?: 0).toFloat()
    val maxVal = (state?.maxValue ?: 65535).toFloat().coerceAtLeast(minVal + 1f)
    val externalFraction =
        if (state == null) 0.5f
        else ((state.value - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)
    val autoMode = state?.isAuto == true
    val isRestricted = state?.isRestricted == true
    val brightnessLabel =
        state?.label?.takeIf { it.isNotBlank() }
            ?: stringResource(ShadeR.string.avium_qs_widget_brightness)

    var activeDialogDismiss by remember { mutableStateOf<Runnable?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            activeDialogDismiss?.run()
            activeDialogDismiss = null
        }
    }

    AviumModularSliderTile(
        fraction = externalFraction,
        isVertical = isVertical,
        label = brightnessLabel,
        iconActionLabel = stringResource(ShadeR.string.avium_qs_auto_brightness),
        trackClickLabel = stringResource(ShadeR.string.avium_qs_open_controls_action),
        onDragStart = {},
        onDragFraction = { f ->
            val st = stateProvider() ?: return@AviumModularSliderTile
            if (!st.isRestricted) {
                val lo = st.minValue.toFloat()
                val hi = st.maxValue.toFloat().coerceAtLeast(lo + 1f)
                val targetGamma = (lo + f * (hi - lo)).roundToInt()
                st.onDragging?.accept(targetGamma)
            }
        },
        onDragEnd = { f ->
            val st = stateProvider() ?: return@AviumModularSliderTile
            if (!st.isRestricted) {
                val lo = st.minValue.toFloat()
                val hi = st.maxValue.toFloat().coerceAtLeast(lo + 1f)
                val targetGamma = (lo + f * (hi - lo)).roundToInt()
                st.onDragStopped?.accept(targetGamma)
            }
        },
        onIconClick = {
            if (!isRestricted) {
                toggleAutoBrightnessMode(hostContext)
            }
        },
        onTrackClick = {
            if (activeDialogDismiss != null) return@AviumModularSliderTile
            activeDialogDismiss =
                modalOpener.showDialog(
                    anchorView = anchorView,
                    onDismissed = { activeDialogDismiss = null },
                ) { dismiss ->
                    AviumBrightnessDisplayDialogContent(
                        stateProvider = stateProvider,
                        onDismiss = dismiss,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
        },
        icon = { tint, liveFraction, isDragging ->
            AviumAnimatedBrightnessIcon(
                fraction = liveFraction,
                autoMode = !isDragging && autoMode,
                tint = tint,
                size = 22.dp,
            )
        },
        modifier = modifier.systemGestureExclusion(),
    )
}

@Composable
internal fun AviumQsVolumeTile(
    colSpan: Int,
    rowSpan: Int,
    stateProvider: () -> ShadeVolumeState?,
    modifier: Modifier = Modifier,
) {
    val modalOpener = LocalAviumModalDialogOpener.current
    val anchorView = LocalView.current
    val state = stateProvider()
    val isVertical = rowSpan > colSpan

    val minVal = state?.minValue ?: 0f
    val maxVal = (state?.maxValue ?: 15f).coerceAtLeast(minVal + 1f)
    val externalFraction =
        if (state == null) 0f
        else if (state.isMuted) 0f
        else ((state.value - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)
    val volumeLabel =
        state?.label?.takeIf { it.isNotBlank() }
            ?: stringResource(ShadeR.string.avium_qs_widget_volume)

    var activeDialogDismiss by remember { mutableStateOf<Runnable?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            activeDialogDismiss?.run()
            activeDialogDismiss = null
        }
    }

    AviumModularSliderTile(
        fraction = externalFraction,
        isVertical = isVertical,
        label = volumeLabel,
        iconActionLabel = stringResource(ShadeR.string.avium_qs_media_mute),
        trackClickLabel = stringResource(ShadeR.string.avium_qs_open_controls_action),
        onDragStart = {},
        onDragFraction = { f ->
            val st = stateProvider() ?: return@AviumModularSliderTile
            if (st.isEnabled) {
                val lo = st.minValue
                val hi = st.maxValue.coerceAtLeast(lo + 1f)
                val targetVal = mapVolumeFractionToStreamValue(f, lo, hi)
                st.onValueChange?.accept(targetVal)
            }
        },
        onDragEnd = { f ->
            val st = stateProvider() ?: return@AviumModularSliderTile
            if (st.isEnabled) {
                val lo = st.minValue
                val hi = st.maxValue.coerceAtLeast(lo + 1f)
                val targetVal = mapVolumeFractionToStreamValue(f, lo, hi)
                st.onValueChange?.accept(targetVal)
                st.onValueChangeFinished?.run()
            }
        },
        onIconClick = {
            stateProvider()?.onIconClick?.run()
        },
        onTrackClick = {
            if (activeDialogDismiss != null) return@AviumModularSliderTile
            activeDialogDismiss =
                modalOpener.showDialog(
                    anchorView = anchorView,
                    onDismissed = { activeDialogDismiss = null },
                ) { dismiss ->
                    AviumVolumeDialogContent(
                        stateProvider = stateProvider,
                        onDismiss = dismiss,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
        },
        icon = { tint, liveFraction, _ ->
            AviumAnimatedVolumeIcon(
                fraction = liveFraction,
                tint = tint,
                size = 22.dp,
            )
        },
        modifier = modifier.systemGestureExclusion(),
    )
}

@Composable
private fun AviumModularSliderTile(
    fraction: Float,
    isVertical: Boolean,
    onDragStart: () -> Unit,
    onDragFraction: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onIconClick: () -> Unit,
    icon: @Composable (tint: Color, displayFraction: Float, isDragging: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onTrackClick: (() -> Unit)? = null,
    trackColorOverride: Color? = null,
    label: String = "",
    iconActionLabel: String = "",
    trackClickLabel: String? = null,
) {
    val tileShape = RoundedCornerShape(ModularTileCornerRadius)
    val trackColor = trackColorOverride ?: LocalAviumSurfaceColors.current.surfaceEffect1
    val fillColor = MaterialTheme.colorScheme.primary
    val onFillColor = MaterialTheme.colorScheme.onPrimary
    val onTrackColor = MaterialTheme.colorScheme.onSurface
    val haptic = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragFraction by rememberUpdatedState(onDragFraction)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnIconClick by rememberUpdatedState(onIconClick)
    val currentOnTrackClick by rememberUpdatedState(onTrackClick)
    val latestExternalFraction by rememberUpdatedState(fraction)

    val fillAnim = remember { Animatable(fraction.coerceIn(0f, 1f)) }
    val iconInteractionSource = remember { MutableInteractionSource() }
    val trackInteractionSource = remember { MutableInteractionSource() }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var isDragging by remember { mutableStateOf(false) }
    val liveDragFraction = remember { mutableFloatStateOf(fraction.coerceIn(0f, 1f)) }
    var holdUntilMs by remember { mutableLongStateOf(0L) }
    var holdFraction by remember { mutableFloatStateOf(fraction.coerceIn(0f, 1f)) }
    var tileSize by remember { mutableStateOf(IntSize.Zero) }
    var hitBoundary by remember { mutableStateOf(false) }

    val iconButtonSizeDp = 48.dp
    val iconVerticalBottomPadDp = 4.dp
    val iconHorizontalStartPadDp = 6.dp
    val iconButtonSizePx = with(density) { iconButtonSizeDp.toPx() }
    val iconVerticalBottomPadPx = with(density) { iconVerticalBottomPadDp.toPx() }
    val iconHorizontalStartPadPx = with(density) { iconHorizontalStartPadDp.toPx() }
    val iconHitRadiusPx = with(density) { 28.dp.toPx() }

    val sliderSyncSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val sliderJumpSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    suspend fun animateDisplayFractionTo(target: Float, spec: FiniteAnimationSpec<Float>) {
        val clampedTarget = target.coerceIn(0f, 1f)
        fillAnim.snapTo(liveDragFraction.floatValue.coerceIn(0f, 1f))
        fillAnim.animateTo(clampedTarget, spec) {
            liveDragFraction.floatValue = value.coerceIn(0f, 1f)
        }
        liveDragFraction.floatValue = clampedTarget
    }

    LaunchedEffect(fraction, isDragging) {
        if (isDragging) return@LaunchedEffect
        val clamped = fraction.coerceIn(0f, 1f)
        val now = SystemClock.uptimeMillis()
        val remaining = holdUntilMs - now
        if (remaining > 0L) {
            if (abs(clamped - holdFraction) <= 0.08f) {
                holdUntilMs = 0L
                val isBoundary = clamped <= 0.001f || clamped >= 0.999f
                if (isBoundary || abs(clamped - liveDragFraction.floatValue) > 0.04f) {
                    animateDisplayFractionTo(clamped, sliderSyncSpec)
                }
            } else {
                delay(remaining)
                if (!isDragging) {
                    val settled = latestExternalFraction.coerceIn(0f, 1f)
                    val isBoundary = settled <= 0.001f || settled >= 0.999f
                    if (isBoundary || abs(settled - liveDragFraction.floatValue) > 0.04f) {
                        animateDisplayFractionTo(settled, sliderSyncSpec)
                    }
                }
            }
        } else if (abs(clamped - liveDragFraction.floatValue) > 0.004f) {
            animateDisplayFractionTo(clamped, sliderSyncSpec)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (isDragging) {
                isDragging = false
                currentOnDragEnd(liveDragFraction.floatValue.coerceIn(0f, 1f))
            }
        }
    }

    val iconCenterDistPx =
        if (isVertical) iconVerticalBottomPadPx + iconButtonSizePx / 2f
        else iconHorizontalStartPadPx + iconButtonSizePx / 2f
    val rippleTint by
        remember(isVertical, iconCenterDistPx, onFillColor, onTrackColor) {
            derivedStateOf {
                val f = liveDragFraction.floatValue.coerceIn(0f, 1f)
                val span = if (isVertical) tileSize.height.toFloat() else tileSize.width.toFloat()
                if (tileSize.width > 0 && tileSize.height > 0 && f * span >= iconCenterDistPx) {
                    onFillColor
                } else {
                    onTrackColor
                }
            }
        }
    val quantizedIconFraction by
        remember {
            derivedStateOf {
                val f = liveDragFraction.floatValue.coerceIn(0f, 1f)
                when {
                    f <= 0.005f -> 0f
                    f <= 0.33f -> 0.25f
                    f <= 0.50f -> 0.45f
                    f <= 0.66f -> 0.58f
                    else -> 0.85f
                }
            }
        }
    val percentFormat = stringResource(ShadeR.string.avium_qs_slider_percent, 0)
    val toggleActionLabel = stringResource(ShadeR.string.avium_qs_toggle_action)
    fun commitAccessibleFraction(target: Float) {
        val clamped = target.coerceIn(0f, 1f)
        holdFraction = clamped
        holdUntilMs = SystemClock.uptimeMillis() + 500L
        coroutineScope.launch {
            animateDisplayFractionTo(clamped, sliderJumpSpec)
        }
        currentOnDragStart()
        currentOnDragFraction(clamped)
        currentOnDragEnd(clamped)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .clip(tileShape)
                    .background(trackColor)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .indication(
                        interactionSource = trackInteractionSource,
                        indication = ripple(focusRingShape = tileShape),
                    )
                    .focusable(interactionSource = trackInteractionSource)
                    .onKeyEvent { keyEvent ->
                        if (keyEvent.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (keyEvent.key) {
                            Key.DirectionLeft, Key.DirectionDown -> {
                                commitAccessibleFraction(
                                    liveDragFraction.floatValue.coerceIn(0f, 1f) - 0.05f
                                )
                                true
                            }
                            Key.DirectionRight, Key.DirectionUp -> {
                                commitAccessibleFraction(
                                    liveDragFraction.floatValue.coerceIn(0f, 1f) + 0.05f
                                )
                                true
                            }
                            Key.Enter, Key.Spacebar -> {
                                val trackHandler = currentOnTrackClick
                                if (trackHandler != null) trackHandler() else currentOnIconClick()
                                true
                            }
                            else -> false
                        }
                    }
                    .semantics {
                        if (label.isNotBlank()) {
                            contentDescription = label
                        }
                        val curFrac = liveDragFraction.floatValue.coerceIn(0f, 1f)
                        val curPct = (curFrac * 100f).roundToInt()
                        stateDescription = percentFormat.replace("0", curPct.toString())
                        progressBarRangeInfo =
                            ProgressBarRangeInfo(
                                current = curFrac,
                                range = 0f..1f,
                            )
                        setProgress { target ->
                            commitAccessibleFraction(target)
                            true
                        }
                        val actions = mutableListOf<CustomAccessibilityAction>()
                        if (iconActionLabel.isNotBlank()) {
                            actions.add(
                                CustomAccessibilityAction(iconActionLabel) {
                                    currentOnIconClick()
                                    true
                                }
                            )
                        }
                        val trackHandler = currentOnTrackClick
                        if (trackHandler != null && !trackClickLabel.isNullOrBlank()) {
                            actions.add(
                                CustomAccessibilityAction(trackClickLabel) {
                                    trackHandler()
                                    true
                                }
                            )
                        }
                        if (actions.isNotEmpty()) {
                            customActions = actions
                        }
                    }
                    .onSizeChanged { tileSize = it }
                    .pointerInput(isVertical, isRtl, iconButtonSizePx, iconHitRadiusPx) {
                        val slop = viewConfig.touchSlop * 0.65f
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startPos = down.position
                            val w = tileSize.width.toFloat().coerceAtLeast(1f)
                            val h = tileSize.height.toFloat().coerceAtLeast(1f)
                            val iconCenterX =
                                when {
                                    isVertical -> w / 2f
                                    isRtl -> w - (iconHorizontalStartPadPx + iconButtonSizePx / 2f)
                                    else -> iconHorizontalStartPadPx + iconButtonSizePx / 2f
                                }
                            val iconCenterY =
                                if (isVertical) h - iconVerticalBottomPadPx - iconButtonSizePx / 2f
                                else h / 2f
                            val dxIcon = startPos.x - iconCenterX
                            val dyIcon = startPos.y - iconCenterY
                            val startedInIconCircle =
                                dxIcon * dxIcon + dyIcon * dyIcon <= iconHitRadiusPx * iconHitRadiusPx

                            var activeIconPress: PressInteraction.Press? = null
                            if (startedInIconCircle) {
                                val localPressOffset =
                                    Offset(
                                        x = (startPos.x - (iconCenterX - iconButtonSizePx / 2f))
                                            .coerceIn(0f, iconButtonSizePx),
                                        y = (startPos.y - (iconCenterY - iconButtonSizePx / 2f))
                                            .coerceIn(0f, iconButtonSizePx),
                                    )
                                val press = PressInteraction.Press(localPressOffset)
                                activeIconPress = press
                                coroutineScope.launch { iconInteractionSource.emit(press) }
                            }

                            var locked = false
                            var dragEnded = false
                            var rejected = false
                            var currentF = fillAnim.value.coerceIn(0f, 1f)
                            var totalDx = 0f
                            var totalDy = 0f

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
                                            dragEnded = true
                                            liveDragFraction.floatValue = currentF
                                            holdFraction = currentF
                                            holdUntilMs = SystemClock.uptimeMillis() + 500L
                                            isDragging = false
                                            currentOnDragEnd(currentF)
                                        } else if (!rejected) {
                                            change.consume()
                                            if (startedInIconCircle) {
                                                activeIconPress?.let { press ->
                                                    activeIconPress = null
                                                    coroutineScope.launch {
                                                        iconInteractionSource.emit(
                                                            PressInteraction.Release(press)
                                                        )
                                                    }
                                                }
                                                haptic.performHapticFeedback(
                                                    HapticFeedbackType.ContextClick
                                                )
                                                holdUntilMs = 0L
                                                currentOnIconClick()
                                            } else {
                                                val trackHandler = currentOnTrackClick
                                                if (trackHandler != null) {
                                                    holdUntilMs = 0L
                                                    trackHandler()
                                                } else {
                                                    val jumpF =
                                                        when {
                                                            isVertical -> (1f - startPos.y / h).coerceIn(0f, 1f)
                                                            isRtl -> (1f - startPos.x / w).coerceIn(0f, 1f)
                                                            else -> (startPos.x / w).coerceIn(0f, 1f)
                                                        }
                                                    holdFraction = jumpF
                                                    holdUntilMs = SystemClock.uptimeMillis() + 500L
                                                    coroutineScope.launch {
                                                        animateDisplayFractionTo(
                                                            jumpF,
                                                            sliderJumpSpec,
                                                        )
                                                    }
                                                    currentOnDragFraction(jumpF)
                                                    currentOnDragEnd(jumpF)
                                                }
                                            }
                                        }
                                        break
                                    }

                                    val delta = change.positionChange()
                                    totalDx += delta.x
                                    totalDy += delta.y

                                    if (!locked && !rejected) {
                                        val primaryDelta = if (isVertical) abs(totalDy) else abs(totalDx)
                                        val crossDelta = if (isVertical) abs(totalDx) else abs(totalDy)
                                        if (primaryDelta >= slop && primaryDelta >= crossDelta * 0.9f) {
                                            locked = true
                                            isDragging = true
                                            activeIconPress?.let { press ->
                                                activeIconPress = null
                                                coroutineScope.launch {
                                                    iconInteractionSource.emit(
                                                        PressInteraction.Cancel(press)
                                                    )
                                                }
                                            }
                                            currentF = liveDragFraction.floatValue.coerceIn(0f, 1f)
                                            coroutineScope.launch { fillAnim.stop() }
                                            hitBoundary = false
                                            currentOnDragStart()
                                            change.consume()
                                        } else if (crossDelta >= slop * 1.3f && crossDelta > primaryDelta) {
                                            rejected = true
                                            activeIconPress?.let { press ->
                                                activeIconPress = null
                                                coroutineScope.launch {
                                                    iconInteractionSource.emit(
                                                        PressInteraction.Cancel(press)
                                                    )
                                                }
                                            }
                                        }
                                    } else if (locked) {
                                        change.consume()
                                        val span =
                                            if (isVertical) tileSize.height.toFloat().coerceAtLeast(1f)
                                            else tileSize.width.toFloat().coerceAtLeast(1f)
                                        val df =
                                            when {
                                                isVertical -> (-delta.y / span) * 1.15f
                                                isRtl -> (-delta.x / span) * 1.15f
                                                else -> (delta.x / span) * 1.15f
                                            }
                                        val nextF = (currentF + df).coerceIn(0f, 1f)
                                        if ((nextF <= 0f || nextF >= 1f) && !hitBoundary) {
                                            hitBoundary = true
                                            haptic.performHapticFeedback(
                                                HapticFeedbackType.TextHandleMove
                                            )
                                        } else if (nextF > 0.02f && nextF < 0.98f) {
                                            hitBoundary = false
                                        }
                                        currentF = nextF
                                        liveDragFraction.floatValue = nextF
                                        currentOnDragFraction(nextF)
                                    }
                                }
                            } finally {
                                if (locked && !dragEnded) {
                                    dragEnded = true
                                    liveDragFraction.floatValue = currentF
                                    holdFraction = currentF
                                    holdUntilMs = SystemClock.uptimeMillis() + 500L
                                    isDragging = false
                                    currentOnDragEnd(currentF)
                                }
                                activeIconPress?.let { press ->
                                    coroutineScope.launch {
                                        iconInteractionSource.emit(PressInteraction.Cancel(press))
                                    }
                                }
                            }
                        }
                    }
        ) {
            val iconSlotModifier =
                (if (isVertical) {
                        Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = iconVerticalBottomPadDp)
                    } else {
                        Modifier.align(Alignment.CenterStart)
                            .padding(start = iconHorizontalStartPadDp)
                    })
                    .size(iconButtonSizeDp)

            // Layer 1: Track-side icon
            Box(contentAlignment = Alignment.Center, modifier = iconSlotModifier) {
                icon(onTrackColor, quantizedIconFraction, isDragging)
            }

            // Layer 2: Real-time pixel-clipped fill + fill-side icon (pixel-exact inversion)
            Box(
                modifier =
                    Modifier.fillMaxSize().drawWithContent {
                        val f = liveDragFraction.floatValue.coerceIn(0f, 1f)
                        if (f > 0.0005f) {
                            if (isVertical) {
                                val topPx = size.height * (1f - f)
                                clipRect(top = topPx) { this@drawWithContent.drawContent() }
                            } else if (isRtl) {
                                val leftPx = size.width * (1f - f)
                                clipRect(left = leftPx) { this@drawWithContent.drawContent() }
                            } else {
                                val rightPx = size.width * f
                                clipRect(right = rightPx) { this@drawWithContent.drawContent() }
                            }
                        }
                    }
            ) {
                Box(modifier = Modifier.fillMaxSize().background(fillColor))
                Box(contentAlignment = Alignment.Center, modifier = iconSlotModifier) {
                    icon(onFillColor, quantizedIconFraction, isDragging)
                }
            }

            // Layer 3: Transparent nested circular ripple overlay on top of both layers
            Box(modifier = iconSlotModifier) {
                CompositionLocalProvider(LocalContentColor provides rippleTint) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .hoverable(iconInteractionSource)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .indication(
                                    interactionSource = iconInteractionSource,
                                    indication = ripple(bounded = true, color = rippleTint),
                                )
                                .semantics {
                                    if (iconActionLabel.isNotBlank()) {
                                        contentDescription = iconActionLabel
                                        role = Role.Button
                                        onClick(label = toggleActionLabel) {
                                            haptic.performHapticFeedback(
                                                HapticFeedbackType.ContextClick
                                            )
                                            currentOnIconClick()
                                            true
                                        }
                                    }
                                }
                    )
                }
            }
        }
    }
}

private fun mapVolumeFractionToStreamValue(f: Float, minVal: Float, maxVal: Float): Float {
    val clamped = f.coerceIn(0f, 1f)
    if (clamped <= 0.004f) return minVal
    val raw = minVal + clamped * (maxVal - minVal)
    return if (maxVal - minVal >= 1f) raw.coerceAtLeast(minVal + 1f) else raw
}

@Composable
private fun rememberAviumIconPopScale(triggerKey: Any): () -> Float {
    val popScale = remember { Animatable(1f) }
    var firstRender by remember { mutableStateOf(true) }
    val popSpatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    LaunchedEffect(triggerKey) {
        if (firstRender) {
            firstRender = false
            return@LaunchedEffect
        }
        popScale.snapTo(0.76f)
        popScale.animateTo(1f, popSpatialSpec)
    }
    return remember(popScale) { { popScale.value } }
}

@Composable
private fun AviumAnimatedBrightnessIcon(
    fraction: Float,
    autoMode: Boolean,
    tint: Color,
    size: Dp,
) {
    val stage =
        when {
            autoMode -> 3
            fraction <= 0.25f -> 0
            fraction >= 0.75f -> 2
            else -> 1
        }
    var lastStage by remember { mutableStateOf(stage) }
    var targetRotation by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(stage) {
        if (stage != lastStage) {
            val delta = if (stage > lastStage) 45f else -45f
            targetRotation += delta
            lastStage = stage
        }
    }
    val rotation by
        animateFloatAsState(
            targetValue = targetRotation,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "BrightnessStarburstRot",
        )
    val autoProgress by
        animateFloatAsState(
            targetValue = if (stage == 3) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "BrightnessAutoCenter",
        )
    val halfProgress by
        animateFloatAsState(
            targetValue = if (stage == 1) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "BrightnessHalfCenter",
        )
    val fullProgress by
        animateFloatAsState(
            targetValue = if (stage == 2) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "BrightnessFullCenter",
        )

    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
        Icon(
            imageVector = AviumQsIcons.BrightnessLow,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = rotation },
        )
        if (halfProgress > 0.01f) {
            Icon(
                imageVector = AviumQsIcons.BrightnessCenterHalf,
                contentDescription = null,
                tint = tint,
                modifier =
                    Modifier.fillMaxSize().graphicsLayer {
                        alpha = halfProgress.coerceIn(0f, 1f)
                        val s = 0.60f + 0.40f * halfProgress
                        scaleX = s
                        scaleY = s
                    },
            )
        }
        if (fullProgress > 0.01f) {
            Icon(
                imageVector = AviumQsIcons.BrightnessCenterFull,
                contentDescription = null,
                tint = tint,
                modifier =
                    Modifier.fillMaxSize().graphicsLayer {
                        alpha = fullProgress.coerceIn(0f, 1f)
                        val s = 0.60f + 0.40f * fullProgress
                        scaleX = s
                        scaleY = s
                    },
            )
        }
        if (autoProgress > 0.01f) {
            Icon(
                imageVector = AviumQsIcons.BrightnessCenterAutoA,
                contentDescription = null,
                tint = tint,
                modifier =
                    Modifier.fillMaxSize().graphicsLayer {
                        alpha = autoProgress.coerceIn(0f, 1f)
                        val s = 0.58f + 0.42f * autoProgress
                        scaleX = s
                        scaleY = s
                    },
            )
        }
    }
}

@Composable
private fun AviumAnimatedVolumeIcon(
    fraction: Float,
    tint: Color,
    size: Dp,
) {
    val isMuted = fraction <= 0.001f
    val showInnerWave = !isMuted && fraction > 0.20f
    val showOuterWave = !isMuted && fraction >= 0.65f

    val muteProgress by
        animateFloatAsState(
            targetValue = if (isMuted) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "VolMuteProgress",
        )
    val innerWaveProgress by
        animateFloatAsState(
            targetValue = if (showInnerWave) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "VolInnerWave",
        )
    val outerWaveProgress by
        animateFloatAsState(
            targetValue = if (showOuterWave) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "VolOuterWave",
        )
    val popScale = rememberAviumIconPopScale(isMuted)

    val density = LocalDensity.current
    val shiftPx = with(density) { 2.5.dp.toPx() }

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.size(size).graphicsLayer {
                val s = popScale()
                scaleX = s
                scaleY = s
            },
    ) {
        val activeAlpha = (1f - muteProgress).coerceIn(0f, 1f)
        if (activeAlpha > 0.01f) {
            Icon(
                imageVector = AviumQsIcons.VolumeZeroWave,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = activeAlpha },
            )
            if (innerWaveProgress > 0.01f) {
                Icon(
                    imageVector = AviumQsIcons.VolumeInnerWaveOnly,
                    contentDescription = null,
                    tint = tint,
                    modifier =
                        Modifier.fillMaxSize().graphicsLayer {
                            alpha = (innerWaveProgress * activeAlpha).coerceIn(0f, 1f)
                            val s = 0.58f + 0.42f * innerWaveProgress
                            scaleX = s
                            scaleY = s
                            translationX = -(1f - innerWaveProgress) * shiftPx
                        },
                )
            }
            if (outerWaveProgress > 0.01f) {
                Icon(
                    imageVector = AviumQsIcons.VolumeOuterWaveOnly,
                    contentDescription = null,
                    tint = tint,
                    modifier =
                        Modifier.fillMaxSize().graphicsLayer {
                            alpha = (outerWaveProgress * activeAlpha).coerceIn(0f, 1f)
                            val s = 0.55f + 0.45f * outerWaveProgress
                            scaleX = s
                            scaleY = s
                            translationX = -(1f - outerWaveProgress) * shiftPx * 1.4f
                        },
                )
            }
        }
        if (muteProgress > 0.01f) {
            Icon(
                imageVector = AviumQsIcons.VolumeMute,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = muteProgress.coerceIn(0f, 1f) },
            )
        }
    }
}

@Composable
private fun AviumSliderPopupDialogLayout(
    title: String,
    onDismiss: () -> Unit,
    sliderContent: @Composable (trackColor: Color) -> Unit,
    actionButtons: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val sliderTrackColor =
        if (isDark) MaterialTheme.colorScheme.surfaceContainerHighest
        else MaterialTheme.colorScheme.surfaceContainerHigh

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.padding(horizontal = 24.dp, vertical = 24.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(22.dp))

        Box(modifier = Modifier.fillMaxWidth().height(56.dp)) {
            sliderContent(sliderTrackColor)
        }

        Spacer(modifier = Modifier.height(24.dp))

        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth(),
        ) {
            actionButtons()
        }

        Spacer(modifier = Modifier.height(20.dp))

        AviumDialogDoneButtonRow(onDismiss = onDismiss)
    }
}

@Composable
private fun AviumBrightnessDisplayDialogContent(
    stateProvider: () -> ShadeBrightnessState?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val host = LocalAviumShadeHost.current
    val hostContext = LocalAviumHostContext.current
    val configuration = LocalConfiguration.current
    val haptic = LocalHapticFeedback.current
    val state = stateProvider()

    val activeUserContext =
        remember(hostContext) {
            runCatching {
                hostContext.createContextAsUser(UserHandle.of(ActivityManager.getCurrentUser()), 0)
            }.getOrDefault(hostContext)
        }
    val colorDisplayManager =
        remember(activeUserContext) {
            activeUserContext.getSystemService(ColorDisplayManager::class.java)
        }
    val uiModeManager =
        remember(hostContext) { hostContext.getSystemService(UiModeManager::class.java) }
    val nightLightAvailable =
        remember(hostContext) { ColorDisplayManager.isNightDisplayAvailable(hostContext) }

    val minVal = (state?.minValue ?: 0).toFloat()
    val maxVal = (state?.maxValue ?: 65535).toFloat().coerceAtLeast(minVal + 1f)
    val externalFraction =
        if (state == null) 0.5f
        else ((state.value - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)
    val autoBrightness = state?.isAuto == true

    var nightLightOn by
        remember(colorDisplayManager) {
            mutableStateOf(colorDisplayManager?.isNightDisplayActivated == true)
        }
    DisposableEffect(hostContext, colorDisplayManager) {
        val resolver = hostContext.contentResolver
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    nightLightOn = colorDisplayManager?.isNightDisplayActivated == true
                }
            }
        runCatching {
            resolver.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.NIGHT_DISPLAY_ACTIVATED),
                false,
                observer,
                UserHandle.USER_ALL,
            )
        }
        onDispose { runCatching { resolver.unregisterContentObserver(observer) } }
    }

    val systemIsDark =
        (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    var darkModeOn by remember { mutableStateOf(systemIsDark) }
    LaunchedEffect(systemIsDark) { darkModeOn = systemIsDark }

    val nightDisplayLabel =
        remember(host, configuration) {
            host.getHostString("quick_settings_night_display_label", "Night Light")
        }
    val darkThemeLabel =
        remember(host, configuration) {
            host.getHostString("quick_settings_ui_mode_night_label", "Dark theme")
        }
    val brightnessLabel =
        state?.label?.takeIf { it.isNotBlank() }
            ?: stringResource(ShadeR.string.avium_qs_widget_brightness)

    AviumSliderPopupDialogLayout(
        title = stringResource(ShadeR.string.avium_qs_brightness_dialog_title),
        onDismiss = onDismiss,
        modifier = modifier,
        sliderContent = { sliderTrackColor ->
            AviumModularSliderTile(
                fraction = externalFraction,
                isVertical = false,
                trackColorOverride = sliderTrackColor,
                label = brightnessLabel,
                iconActionLabel = stringResource(ShadeR.string.avium_qs_auto_brightness),
                onDragStart = {},
                onDragFraction = { f ->
                    val st = stateProvider() ?: return@AviumModularSliderTile
                    if (!st.isRestricted) {
                        val lo = st.minValue.toFloat()
                        val hi = st.maxValue.toFloat().coerceAtLeast(lo + 1f)
                        st.onDragging?.accept((lo + f * (hi - lo)).roundToInt())
                    }
                },
                onDragEnd = { f ->
                    val st = stateProvider() ?: return@AviumModularSliderTile
                    if (!st.isRestricted) {
                        val lo = st.minValue.toFloat()
                        val hi = st.maxValue.toFloat().coerceAtLeast(lo + 1f)
                        st.onDragStopped?.accept((lo + f * (hi - lo)).roundToInt())
                    }
                },
                onIconClick = {
                    if (stateProvider()?.isRestricted != true) {
                        toggleAutoBrightnessMode(hostContext)
                    }
                },
                icon = { tint, liveFraction, isDragging ->
                    AviumAnimatedBrightnessIcon(
                        fraction = liveFraction,
                        autoMode = !isDragging && autoBrightness,
                        tint = tint,
                        size = 22.dp,
                    )
                },
                modifier = Modifier.fillMaxSize(),
            )
        },
        actionButtons = {
            AviumCircularDisplayButton(
                label = stringResource(ShadeR.string.avium_qs_auto_brightness),
                active = autoBrightness,
                enabled = state?.isRestricted != true,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    toggleAutoBrightnessMode(hostContext)
                },
            ) { iconTint ->
                AviumAnimatedBrightnessIcon(
                    fraction = 0.5f,
                    autoMode = autoBrightness,
                    tint = iconTint,
                    size = 26.dp,
                )
            }

            AviumCircularDisplayButton(
                label = nightDisplayLabel,
                active = nightLightOn,
                enabled = nightLightAvailable && colorDisplayManager != null,
                onClick = {
                    if (nightLightAvailable && colorDisplayManager != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        val target = !nightLightOn
                        nightLightOn = target
                        colorDisplayManager.setNightDisplayActivated(target)
                    }
                },
            ) { iconTint ->
                Icon(
                    imageVector = if (nightLightOn) Icons.Rounded.Bedtime else Icons.Outlined.Bedtime,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(26.dp),
                )
            }

            AviumCircularDisplayButton(
                label = darkThemeLabel,
                active = darkModeOn,
                enabled = uiModeManager != null,
                onClick = {
                    if (uiModeManager != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        val target = !darkModeOn
                        darkModeOn = target
                        uiModeManager.setNightModeActivated(target)
                    }
                },
            ) { iconTint ->
                Icon(
                    imageVector = if (darkModeOn) Icons.Rounded.DarkMode else Icons.Outlined.DarkMode,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(26.dp),
                )
            }
        },
    )
}

@Composable
private fun AviumVolumeDialogContent(
    stateProvider: () -> ShadeVolumeState?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val host = LocalAviumShadeHost.current
    val hostContext = LocalAviumHostContext.current
    val configuration = LocalConfiguration.current
    val haptic = LocalHapticFeedback.current
    val audioManager = remember(hostContext) { hostContext.getSystemService(AudioManager::class.java) }
    val state = stateProvider()

    val minVal = state?.minValue ?: 0f
    val maxVal = (state?.maxValue ?: 15f).coerceAtLeast(minVal + 1f)
    val externalFraction =
        if (state == null) 0f
        else if (state.isMuted) 0f
        else ((state.value - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)
    val isMediaMuted = externalFraction <= 0.001f

    var ringerMode by
        remember(audioManager) {
            mutableStateOf(audioManager?.ringerModeInternal ?: AudioManager.RINGER_MODE_NORMAL)
        }
    DisposableEffect(hostContext, audioManager) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    audioManager?.let { ringerMode = it.ringerModeInternal }
                }
            }
        val filter =
            IntentFilter().apply {
                addAction(AudioManager.INTERNAL_RINGER_MODE_CHANGED_ACTION)
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            }
        runCatching { hostContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED) }
        onDispose { runCatching { hostContext.unregisterReceiver(receiver) } }
    }

    val ringerPopScale = rememberAviumIconPopScale(ringerMode)

    val ringerLabel =
        remember(host, configuration, ringerMode) {
            when (ringerMode) {
                AudioManager.RINGER_MODE_VIBRATE ->
                    host.getHostString("volume_ringer_status_vibrate", "Vibrate")
                AudioManager.RINGER_MODE_SILENT ->
                    host.getHostString("volume_ringer_status_silent", "Mute")
                else -> host.getHostString("volume_ringer_status_normal", "Ring")
            }
        }
    val ringerIcon =
        when (ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE -> AviumQsIcons.RingerVibrate
            AudioManager.RINGER_MODE_SILENT -> AviumQsIcons.RingerSilent
            else -> AviumQsIcons.RingerNormal
        }
    val ringerActive = ringerMode != AudioManager.RINGER_MODE_SILENT
    val volumeLabel =
        state?.label?.takeIf { it.isNotBlank() }
            ?: stringResource(ShadeR.string.avium_qs_widget_volume)

    AviumSliderPopupDialogLayout(
        title = stringResource(ShadeR.string.avium_qs_volume_dialog_title),
        onDismiss = onDismiss,
        modifier = modifier,
        sliderContent = { sliderTrackColor ->
            AviumModularSliderTile(
                fraction = externalFraction,
                isVertical = false,
                trackColorOverride = sliderTrackColor,
                label = volumeLabel,
                iconActionLabel = stringResource(ShadeR.string.avium_qs_media_mute),
                onDragStart = {},
                onDragFraction = { f ->
                    val st = stateProvider() ?: return@AviumModularSliderTile
                    if (st.isEnabled) {
                        val lo = st.minValue
                        val hi = st.maxValue.coerceAtLeast(lo + 1f)
                        st.onValueChange?.accept(mapVolumeFractionToStreamValue(f, lo, hi))
                    }
                },
                onDragEnd = { f ->
                    val st = stateProvider() ?: return@AviumModularSliderTile
                    if (st.isEnabled) {
                        val lo = st.minValue
                        val hi = st.maxValue.coerceAtLeast(lo + 1f)
                        st.onValueChange?.accept(mapVolumeFractionToStreamValue(f, lo, hi))
                        st.onValueChangeFinished?.run()
                    }
                },
                onIconClick = { stateProvider()?.onIconClick?.run() },
                icon = { tint, liveFraction, _ ->
                    AviumAnimatedVolumeIcon(
                        fraction = liveFraction,
                        tint = tint,
                        size = 22.dp,
                    )
                },
                modifier = Modifier.fillMaxSize(),
            )
        },
        actionButtons = {
            AviumCircularDisplayButton(
                label = stringResource(ShadeR.string.avium_qs_media_mute),
                active = isMediaMuted,
                enabled = state?.onIconClick != null,
                onClick = {
                    val iconClick = stateProvider()?.onIconClick ?: return@AviumCircularDisplayButton
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    iconClick.run()
                },
            ) { iconTint ->
                AviumAnimatedVolumeIcon(
                    fraction = if (isMediaMuted) 0f else externalFraction.coerceAtLeast(0.75f),
                    tint = iconTint,
                    size = 26.dp,
                )
            }

            AviumCircularDisplayButton(
                label = ringerLabel,
                active = ringerActive,
                enabled = audioManager != null,
                isToggleSwitch = false,
                stateDesc = ringerLabel,
                actionLabel = stringResource(ShadeR.string.avium_qs_cycle_ringer_action),
                onClick = {
                    if (audioManager != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        val nextMode =
                            when (ringerMode) {
                                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                                AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
                                else -> AudioManager.RINGER_MODE_NORMAL
                            }
                        ringerMode = nextMode
                        runCatching { audioManager.setRingerModeInternal(nextMode) }
                    }
                },
            ) { iconTint ->
                Icon(
                    imageVector = ringerIcon,
                    contentDescription = ringerLabel,
                    tint = iconTint,
                    modifier =
                        Modifier.size(26.dp).graphicsLayer {
                            val s = ringerPopScale()
                            scaleX = s
                            scaleY = s
                        },
                )
            }
        },
    )
}

@Composable
private fun AviumDialogDoneButtonRow(
    onDismiss: () -> Unit,
) {
    val host = LocalAviumShadeHost.current
    val configuration = LocalConfiguration.current
    val doneLabel =
        remember(host, configuration) {
            host.getHostString("quick_settings_done", "Done")
        }
    Row(
        horizontalArrangement = Arrangement.End,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Button(
            onClick = onDismiss,
            shape = CircleShape,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
        ) {
            Text(
                text = doneLabel,
                style = MaterialTheme.typography.labelLargeEmphasized,
            )
        }
    }
}

@Composable
private fun AviumCircularDisplayButton(
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    isToggleSwitch: Boolean = true,
    stateDesc: String? = null,
    actionLabel: String? = null,
    icon: @Composable (tint: Color) -> Unit,
) {
    val isDark = isSystemInDarkTheme()
    val inactiveBg =
        if (isDark) MaterialTheme.colorScheme.surfaceContainerHighest
        else MaterialTheme.colorScheme.surfaceContainerHigh
    val bgColor by
        animateColorAsState(
            targetValue = if (active && enabled) MaterialTheme.colorScheme.primary else inactiveBg,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "DisplayBtnBg",
        )
    val iconTint by
        animateColorAsState(
            targetValue =
                if (active && enabled) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurface,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "DisplayBtnTint",
        )
    val buttonCornerRadius by
        animateDpAsState(
            targetValue = if (active && enabled) 18.dp else 30.dp,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "DisplayBtnShape",
        )
    val buttonShape = RoundedCornerShape(buttonCornerRadius)
    val onStateText = stringResource(ShadeR.string.avium_qs_state_on)
    val offStateText = stringResource(ShadeR.string.avium_qs_state_off)
    val resolvedStateDesc = stateDesc ?: if (active) onStateText else offStateText
    val resolvedActionLabel = actionLabel ?: stringResource(ShadeR.string.avium_qs_toggle_action)
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.width(84.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(60.dp)
                    .clip(buttonShape)
                    .background(bgColor)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .then(
                        if (isToggleSwitch) {
                            Modifier.toggleable(
                                value = active,
                                interactionSource = interactionSource,
                                indication = ripple(bounded = true),
                                enabled = enabled,
                                role = Role.Switch,
                                onValueChange = { onClick() },
                            )
                        } else {
                            Modifier.clickable(
                                interactionSource = interactionSource,
                                indication = ripple(bounded = true),
                                enabled = enabled,
                                role = Role.Button,
                                onClickLabel = resolvedActionLabel,
                                onClick = onClick,
                            )
                        }
                    )
                    .semantics {
                        contentDescription = label
                        stateDescription = resolvedStateDesc
                    },
        ) {
            icon(iconTint)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color =
                if (active && enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal object AviumQsIcons {

    private const val STARBURST_RING =
        "M346,800L240,800Q207,800 183.5,776.5Q160,753 160,720L160,614L83,536" +
            "Q72,524 66,509.5Q60,495 60,480Q60,465 66,450.5Q72,436 83,424L160,346" +
            "L160,240Q160,207 183.5,183.5Q207,160 240,160L346,160L424,83" +
            "Q436,72 450.5,66Q465,60 480,60Q495,60 509.5,66Q524,72 536,83L614,160" +
            "L720,160Q753,160 776.5,183.5Q800,207 800,240L800,346L877,424" +
            "Q888,436 894,450.5Q900,465 900,480Q900,495 894,509.5Q888,524 877,536L800,614" +
            "L800,720Q800,753 776.5,776.5Q753,800 720,800L614,800L536,877" +
            "Q524,888 509.5,894Q495,900 480,900Q465,900 450.5,894Q436,888 424,877L346,800Z" +
            "M380,720L480,820L580,720L720,720L720,580L820,480L720,380L720,240" +
            "L580,240L480,140L380,240L240,240L240,380L140,480L240,580L240,720L380,720Z"

    private const val CENTER_HALF_CIRCLE =
        "M480,680Q563,680 621.5,621.5Q680,563 680,480Q680,397 621.5,338.5Q563,280 480,280L480,680Z"

    private const val CENTER_FULL_CIRCLE =
        "M480,680Q563,680 621.5,621.5Q680,563 680,480Q680,397 621.5,338.5Q563,280 480,280" +
            "Q397,280 338.5,338.5Q280,397 280,480Q280,563 338.5,621.5Q397,680 480,680Z"

    private const val CENTER_AUTO_A =
        "M440,316L520,316L632,636L558,636L532,558L428,558L402,636L328,636L440,316Z" +
            "M449,498L511,498L480,398L449,498Z"

    private const val SPEAKER_BODY =
        "M120,600L120,360L280,360L480,160L480,800L280,600L120,600Z"

    private const val SPEAKER_INNER_WAVE =
        "M560,640L560,318Q607,340 633.5,384Q660,428 660,480" +
            "Q660,531 633.5,574.5Q607,618 560,640Z"

    private const val SPEAKER_OUTER_WAVE =
        "M560,829L560,747Q650,721 705,647Q760,573 760,479Q760,385 705,311" +
            "Q650,237 560,211L560,129Q684,157 762,254.5Q840,352 840,479" +
            "Q840,606 762,703.5Q684,801 560,829Z"

    private const val SPEAKER_MUTE_FILLED =
        "M792,904L671,783Q646,799 618,810.5Q590,822 560,829L560,747" +
            "Q574,742 587.5,737Q601,732 613,725L480,592L480,800L280,600L120,600" +
            "L120,360L248,360L56,168L112,112L848,848L792,904Z" +
            "M784,672L726,614Q743,583 751.5,549Q760,515 760,479Q760,385 705,311" +
            "Q650,237 560,211L560,129Q684,157 762,254.5Q840,352 840,479" +
            "Q840,532 825.5,581Q811,630 784,672Z" +
            "M650,538L560,448L560,318Q607,340 633.5,384Q660,428 660,480" +
            "Q660,495 657.5,509.5Q655,524 650,538Z" +
            "M480,368L376,264L480,160L480,368Z"

    private const val RINGER_BELL_FILLED =
        "M160,760L160,680L240,680L240,400Q240,299 300.5,221.5Q345,144 440,126L440,100" +
            "Q440,83 451.5,71.5Q463,60 480,60Q497,60 508.5,71.5Q520,83 520,100L520,126" +
            "Q615,144 699.5,221.5Q760,299 760,400L760,680L840,680L840,760L160,760Z" +
            "M480,880Q447,880 423.5,856.5Q400,833 400,800L560,800Q560,833 536.5,856.5Q513,880 480,880Z"

    private const val RINGER_VIBRATE_FILLED =
        "M0,600L0,360L80,360L80,600L0,600Z" +
            "M120,680L120,280L200,280L200,680L120,680Z" +
            "M880,600L880,360L960,360L960,600L880,600Z" +
            "M760,680L760,280L840,280L840,680L760,680Z" +
            "M300,840Q275,840 257.5,822.5Q240,805 240,780L240,180Q240,155 257.5,137.5Q275,120 300,120" +
            "L660,120Q685,120 702.5,137.5Q720,155 720,180L720,780Q720,805 702.5,822.5Q685,840 660,840L300,840Z"

    private const val RINGER_SILENT_FILLED =
        "M792,904L648,760L160,760L160,680L240,680L240,400Q240,382 242,364" +
            "L56,168L112,112L848,848L792,904Z" +
            "M760,628L326,194Q357,168 393,150Q429,132 440,126L440,100" +
            "Q440,83 451.5,71.5Q463,60 480,60Q497,60 508.5,71.5Q520,83 520,100L520,126" +
            "Q615,144 687.5,221.5Q760,299 760,400L760,628Z" +
            "M480,880Q447,880 423.5,856.5Q400,833 400,800L560,800Q560,833 536.5,856.5Q513,880 480,880Z"

    private fun buildVector(
        name: String,
        paths: List<Pair<String, PathFillType>>,
    ): ImageVector {
        val builder =
            ImageVector.Builder(
                name = name,
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 960f,
                viewportHeight = 960f,
            )
        for ((pathData, fillType) in paths) {
            builder.addPath(
                pathData = PathParser().parsePathString(pathData).toNodes(),
                pathFillType = fillType,
                fill = SolidColor(Color.White),
            )
        }
        return builder.build()
    }

    val BrightnessLow: ImageVector by lazy {
        buildVector(
            "AviumBrightnessLow",
            listOf(STARBURST_RING to PathFillType.NonZero),
        )
    }

    val BrightnessFull: ImageVector by lazy {
        buildVector(
            "AviumBrightnessFull",
            listOf(
                STARBURST_RING to PathFillType.NonZero,
                CENTER_FULL_CIRCLE to PathFillType.NonZero,
            ),
        )
    }

    val BrightnessCenterAutoA: ImageVector by lazy {
        buildVector(
            "AviumBrightnessCenterAutoA",
            listOf(CENTER_AUTO_A to PathFillType.EvenOdd),
        )
    }

    val BrightnessCenterHalf: ImageVector by lazy {
        buildVector(
            "AviumBrightnessCenterHalf",
            listOf(CENTER_HALF_CIRCLE to PathFillType.NonZero),
        )
    }

    val BrightnessCenterFull: ImageVector by lazy {
        buildVector(
            "AviumBrightnessCenterFull",
            listOf(CENTER_FULL_CIRCLE to PathFillType.NonZero),
        )
    }

    val VolumeZeroWave: ImageVector by lazy {
        buildVector(
            "AviumVolumeZeroWave",
            listOf(SPEAKER_BODY to PathFillType.NonZero),
        )
    }

    val VolumeInnerWaveOnly: ImageVector by lazy {
        buildVector(
            "AviumVolumeInnerWaveOnly",
            listOf(SPEAKER_INNER_WAVE to PathFillType.NonZero),
        )
    }

    val VolumeOuterWaveOnly: ImageVector by lazy {
        buildVector(
            "AviumVolumeOuterWaveOnly",
            listOf(SPEAKER_OUTER_WAVE to PathFillType.NonZero),
        )
    }

    val RingerNormal: ImageVector by lazy {
        buildVector(
            "AviumRingerNormal",
            listOf(RINGER_BELL_FILLED to PathFillType.NonZero),
        )
    }

    val RingerVibrate: ImageVector by lazy {
        buildVector(
            "AviumRingerVibrate",
            listOf(RINGER_VIBRATE_FILLED to PathFillType.NonZero),
        )
    }

    val RingerSilent: ImageVector by lazy {
        buildVector(
            "AviumRingerSilent",
            listOf(RINGER_SILENT_FILLED to PathFillType.NonZero),
        )
    }

    val VolumeMute: ImageVector by lazy {
        buildVector(
            "AviumVolumeMute",
            listOf(SPEAKER_MUTE_FILLED to PathFillType.NonZero),
        )
    }

    val VolumeHigh: ImageVector by lazy {
        buildVector(
            "AviumVolumeHigh",
            listOf(
                SPEAKER_BODY to PathFillType.NonZero,
                SPEAKER_INNER_WAVE to PathFillType.NonZero,
                SPEAKER_OUTER_WAVE to PathFillType.NonZero,
            ),
        )
    }
}
