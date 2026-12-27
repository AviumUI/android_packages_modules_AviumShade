/*
 * Copyright (C) 2026 The AviumUI Project
 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.avium.systemui.shade.qs

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.os.UserHandle
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.content.res.Configuration
import android.database.ContentObserver
import android.hardware.display.ColorDisplayManager
import android.os.Handler
import android.os.Looper
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF as AndroidRectF
import android.os.SystemClock
import android.util.PathParser as AndroidPathParser
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroupOverlay
import android.view.ViewRootImpl
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import com.android.internal.jank.InteractionJankMonitor
import com.android.systemui.animation.DialogCuj
import com.android.systemui.animation.DialogTransitionAnimator
import com.android.systemui.animation.TransitionAnimator
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.systemui.media.remedia.ui.compose.LocalMediaActiveCallback
import com.android.systemui.util.policy.PolicyRestriction
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ripple
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compose.animation.Expandable
import com.android.compose.animation.rememberExpandableController
import com.android.compose.animation.scene.ContentScope
import com.android.compose.ui.graphics.painter.rememberDrawablePainter
import com.android.systemui.animation.Expandable as SysUiExpandable
import com.android.systemui.statusbar.phone.create
import org.avium.systemui.shade.dagger.AviumShadeDialogServices
import com.android.compose.lifecycle.DisposableEffectWithLifecycle
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.compose.ui.graphics.drawInOverlay
import com.android.systemui.brightness.domain.model.GammaBrightness
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.brightness.ui.viewmodel.Drag
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.media.remedia.ui.compose.LocalMediaHideSeekBar
import com.android.systemui.media.remedia.ui.compose.Media
import com.android.systemui.media.remedia.ui.compose.MediaPresentationStyle
import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel
import com.android.systemui.qs.ui.composable.QuickSettingsShade.systemGestureExclusionInShade
import com.android.systemui.qs.ui.viewmodel.QuickSettingsContainerViewModel
import com.android.systemui.qs.panels.ui.compose.Tooltip
import com.android.systemui.res.R
import org.avium.systemui.shade.R as ShadeR
import com.android.systemui.statusbar.phone.SystemUIDialog
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.width
import com.android.systemui.common.shared.model.Icon as SysUiIcon
import com.android.systemui.qs.panels.ui.compose.infinitegrid.SmallTileContent
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AudioStreamSliderViewModel
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.SliderState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

// ============================================================================
// Avium M3E Modular Control Center Tiles (Native Media 2x2 / 4x2, Brightness & Volume)
// ============================================================================

/** Unified corner radius matching AOSP native Media.DEFAULT_CORNER_RADIUS (26dp) across live & edit modes. */
internal val ModularTileCornerRadius = 26.dp

@Composable
internal fun AviumQsMediaTile(
    colSpan: Int,
    rowSpan: Int,
    mediaViewModelFactory: MediaViewModel.Factory,
    onDismissed: () -> Unit,
    onOpenMusicApp: () -> Unit,
    isEditPreview: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var hasActiveMedia by remember { mutableStateOf(false) }
    val tileShape = RoundedCornerShape(ModularTileCornerRadius)
    val baseViewConfig = LocalViewConfiguration.current
    // Suppress Media's long-press guts ("媒体控件") while preserving clicks, seekbar scrub,
    // and horizontal SwipeToReveal settings gestures.
    val noLongPressViewConfig =
        remember(baseViewConfig) {
            object : ViewConfiguration by baseViewConfig {
                override val longPressTimeoutMillis: Long
                    get() = 3_600_000L
            }
        }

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
                            // Cancel combinedClickable's onClick after a stationary long press
                            // so long-pressing Media neither opens guts nor launches the app.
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
        // AOSP's native Media(Large) requires >= Media.DEFAULT_HEIGHT (176dp) so Row 3's
        // SecondaryAction buttons (size 48dp with 13dp padding = 26dp vertical padding) do
        // not get squeezed to 0px inside a 2-row QS slot (~156dp). Measure at native 176dp
        // height and uniformly scale from (0, 0) into the exact tile bounds.
        val nativeMinHeight = Media.DEFAULT_HEIGHT
        val scale =
            if (maxHeight > 0.dp && maxHeight < nativeMinHeight) {
                (maxHeight / nativeMinHeight).coerceIn(0.65f, 1f)
            } else {
                1f
            }
        val scaledCornerShape = RoundedCornerShape(ModularTileCornerRadius / scale)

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
                    modifier = Modifier.fillMaxSize(),
                )
            }

            CompositionLocalProvider(
                LocalMediaHideSeekBar provides (colSpan < 4),
                LocalViewConfiguration provides noLongPressViewConfig,
                LocalMediaActiveCallback provides { active -> hasActiveMedia = active },
            ) {
                Media(
                    viewModelFactory = mediaViewModelFactory,
                    presentationStyle = MediaPresentationStyle.Large,
                    behavior = QuickSettingsContainerViewModel.mediaUiBehavior,
                    onDismissed = onDismissed,
                    modifier = Modifier.fillMaxSize(),
                    location = Media.Location.QS,
                    canShowMediaSettings = { false },
                    cornerShape = scaledCornerShape,
                )
            }
        }
    }
}

/**
 * 1:1 native AOSP Media(Large) 3-row layout placeholder rendered when no active/resumable
 * MediaSession exists (since AOSP's Media composable hides itself when cards are empty).
 * Reuses the real system MediaOutputDialogManager switcher chip and native SystemUI media icons.
 */
@Composable
internal fun AviumIdleMediaTile(
    isWide: Boolean,
    cornerShape: RoundedCornerShape = RoundedCornerShape(ModularTileCornerRadius),
    isEditPreview: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val surfaceColor = LocalAndroidColorScheme.current.surfaceEffect1
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val titleColor = MaterialTheme.colorScheme.onSurface
    val mutedControlColor = titleColor.copy(alpha = 0.38f)
    val mediaTitle = stringResource(R.string.controls_media_title)
    val notPlayingText = stringResource(ShadeR.string.avium_qs_media_not_playing)
    val outputChipLabel = stringResource(R.string.controls_media_output_chip)
    val playDrawable = remember(context) { context.getDrawable(R.drawable.ic_media_play_button) }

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
                        // Consume taps on the idle card so they never bubble to OverlayPanel's
                        // background scrim and collapse Control Center.
                        Modifier.clickable(
                            interactionSource = cardTapInteractionSource,
                            indication = null,
                        ) {}
                    }
                )
    ) {
        // Row 1: App icon (top-start, 16dp inset, 24dp) + native Output Switcher chip (top-end)
        Box(modifier = Modifier.fillMaxWidth()) {
            Icon(
                painter = painterResource(R.drawable.ic_music_note),
                contentDescription = null,
                tint = primary,
                modifier = Modifier.align(Alignment.TopStart).padding(top = 16.dp, start = 16.dp).size(24.dp),
            )
            // Exact Media.kt DeviceChip geometry: outer Box provides 48dp touch height while
            // inner Expandable stays top-aligned at top=16dp, end=16dp (level with the top-start icon).
            val outputInteractionSource = remember { MutableInteractionSource() }
            val outputExpandable = remember { SysUiExpandable.empty() }
            Box(
                modifier =
                    Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 16.dp)
            ) {
            Tooltip(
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
                                            AviumShadeDialogServices.mediaOutputDialogManager
                                                ?.createAndShowForSystemRouting(
                                                    userHandle =
                                                        UserHandle.of(
                                                            ActivityManager.getCurrentUser()
                                                        ),
                                                    dialogContext = context,
                                                    controller =
                                                        outputExpandable
                                                            .dialogTransitionController(),
                                                )
                                        }
                                }
                            )
                ) {
                Expandable(
                    expandable = outputExpandable,
                    controller =
                        rememberExpandableController(
                            color = Color.Transparent,
                            shape = RoundedCornerShape(12.dp),
                        ),
                    defaultMinSize = false,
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
                            painter = painterResource(R.drawable.ic_cast),
                            contentDescription = null,
                            tint = primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                }
            }
            }
        }

        Spacer(Modifier.weight(1f))

        // Row 2: Localized "Not playing" title + native 72x48dp pill Play button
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
                    painter = rememberDrawablePainter(playDrawable),
                    contentDescription = null,
                    tint = mutedControlColor,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        // Row 3: Native SystemUI ic_media_prev/ic_media_next at intrinsic 12dp inside 48dp slots
        // (matching PlatformIconButton in Media.kt which renders the vector at intrinsic size).
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 8.dp, bottom = 8.dp).fillMaxWidth(),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_media_prev),
                    contentDescription = null,
                    tint = mutedControlColor,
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
                    painter = painterResource(R.drawable.ic_media_next),
                    contentDescription = null,
                    tint = mutedControlColor,
                )
            }
        }
    }
}

@Composable
internal fun AviumQsBrightnessTile(
    colSpan: Int,
    rowSpan: Int,
    viewModel: BrightnessSliderViewModel,
    isIdle: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val composeViewRoot = LocalView.current
    val density = LocalDensity.current
    val isVertical = rowSpan > colSpan
    val policyRestriction by
        viewModel.policyRestriction.collectAsStateWithLifecycle(PolicyRestriction.NoRestriction)
    val minVal = viewModel.minBrightness.value.toFloat()
    val maxVal = viewModel.maxBrightness.value.toFloat().coerceAtLeast(minVal + 1f)
    val gamma = viewModel.currentBrightness.value
    val externalFraction =
        if (gamma == BrightnessSliderViewModel.initialValue.value) 0.5f
        else ((gamma - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)
    val autoMode = viewModel.autoMode
    val coroutineScope = rememberCoroutineScope()
    var activeDialog by remember { mutableStateOf<SystemUIDialog?>(null) }
    val coordsRef = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var hideLiveTile by remember { mutableStateOf(false) }
    var keepMirrorOverlay by remember { mutableStateOf(false) }
    LaunchedEffect(viewModel.showMirror) {
        if (viewModel.showMirror) {
            keepMirrorOverlay = true
        } else if (keepMirrorOverlay) {
            delay(280L)
            keepMirrorOverlay = false
        }
    }

    val trackColor = LocalAndroidColorScheme.current.surfaceEffect1
    val fillColor = MaterialTheme.colorScheme.primary
    val onFillColor = MaterialTheme.colorScheme.onPrimary
    val onTrackColor = MaterialTheme.colorScheme.onSurface
    val cornerRadiusPx = with(density) { ModularTileCornerRadius.toPx() }
    val iconSizePx = with(density) { 22.dp.toPx() }
    val bottomPadPx = with(density) { 17.dp.toPx() }
    val startPadPx = with(density) { 19.dp.toPx() }

    val liveAppearanceState =
        rememberUpdatedState(
            SliderMorphAppearance(
                iconKind = SliderIconKind.Brightness,
                trackColorArgb = trackColor.toArgb(),
                fillColorArgb = fillColor.toArgb(),
                onFillColorArgb = onFillColor.toArgb(),
                onTrackColorArgb = onTrackColor.toArgb(),
                fraction = externalFraction,
                autoMode = autoMode,
                isVertical = isVertical,
                cornerRadiusPx = cornerRadiusPx,
                iconSizePx = iconSizePx,
                bottomPadPx = bottomPadPx,
                startPadPx = startPadPx,
            )
        )
    val isComposedRef = remember { booleanArrayOf(true) }

    val transitionController =
        remember(composeViewRoot) {
            AviumSliderDialogTransitionController(
                composeViewRoot = composeViewRoot,
                boundsProvider = { coordsRef[0]?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero },
                appearanceProvider = { liveAppearanceState.value },
                isComposedProvider = { isComposedRef[0] },
                onHideLiveTileChanged = { hideLiveTile = it },
            )
        }

    DisposableEffectWithLifecycle(Unit) {
        isComposedRef[0] = true
        onDispose {
            isComposedRef[0] = false
            keepMirrorOverlay = false
            viewModel.setIsDragging(false)
            transitionController.cleanupOverlay()
            activeDialog?.let { if (it.isShowing) it.dismiss() }
            activeDialog = null
        }
    }

    AviumModularSliderTile(
        fraction = externalFraction,
        isVertical = isVertical,
        label = stringResource(R.string.accessibility_brightness),
        iconActionLabel = stringResource(ShadeR.string.avium_qs_auto_brightness),
        trackClickLabel = stringResource(ShadeR.string.avium_qs_open_controls_action),
        onDragStart = {
            val restriction = policyRestriction
            if (restriction is PolicyRestriction.Restricted) {
                viewModel.showPolicyRestrictionDialog(restriction)
            } else {
                viewModel.setIsDragging(true)
            }
        },
        onDragFraction = { f ->
            if (policyRestriction !is PolicyRestriction.Restricted) {
                val targetGamma = (minVal + f * (maxVal - minVal)).roundToInt()
                coroutineScope.launch {
                    viewModel.onDrag(Drag.Dragging(GammaBrightness(targetGamma)))
                }
            }
        },
        onDragEnd = { f ->
            if (policyRestriction !is PolicyRestriction.Restricted) {
                val targetGamma = (minVal + f * (maxVal - minVal)).roundToInt()
                viewModel.setIsDragging(false)
                viewModel.emitBrightnessTouchForFalsing()
                coroutineScope.launch {
                    viewModel.onDrag(Drag.Stopped(GammaBrightness(targetGamma)))
                }
            }
        },
        onIconClick = { viewModel.onIconClick() },
        onTrackClick = {
            activeDialog?.let { if (it.isShowing) return@AviumModularSliderTile }
            val dialog =
                showAviumBrightnessSystemDialog(
                    context = context,
                    viewModel = viewModel,
                    controller = transitionController,
                    onDismissed = {
                        hideLiveTile = false
                        activeDialog = null
                    },
                )
            activeDialog = dialog
        },
        icon = { tint, liveFraction, isDragging ->
            AviumAnimatedBrightnessIcon(
                fraction = liveFraction,
                autoMode = !isDragging && autoMode,
                tint = tint,
                size = 22.dp,
            )
        },
        modifier =
            modifier
                .onPlaced { coords -> coordsRef[0] = coords }
                .drawWithContent {
                    if (!hideLiveTile) {
                        drawContent()
                    }
                }
                .then(
                    if (viewModel.showMirror || (keepMirrorOverlay && isIdle())) {
                        Modifier.drawInOverlay()
                    } else {
                        Modifier
                    }
                )
                .systemGestureExclusionInShade(enabled = isIdle),
    )
}

@Composable
internal fun AviumQsVolumeTile(
    colSpan: Int,
    rowSpan: Int,
    viewModel: AudioStreamSliderViewModel?,
    isIdle: () -> Boolean,
    @Suppress("UNUSED_PARAMETER") onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val composeViewRoot = LocalView.current
    val density = LocalDensity.current
    val isVertical = rowSpan > colSpan
    val sliderState =
        if (viewModel != null) {
            viewModel.slider.collectAsStateWithLifecycle().value
        } else {
            SliderState.Empty
        }
    val minVal = sliderState.valueRange.start
    val maxVal = sliderState.valueRange.endInclusive.coerceAtLeast(minVal + 1f)
    val externalFraction = ((sliderState.value - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)

    var activeDialog by remember { mutableStateOf<SystemUIDialog?>(null) }
    val coordsRef = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var hideLiveTile by remember { mutableStateOf(false) }

    val trackColor = LocalAndroidColorScheme.current.surfaceEffect1
    val fillColor = MaterialTheme.colorScheme.primary
    val onFillColor = MaterialTheme.colorScheme.onPrimary
    val onTrackColor = MaterialTheme.colorScheme.onSurface
    val cornerRadiusPx = with(density) { ModularTileCornerRadius.toPx() }
    val iconSizePx = with(density) { 22.dp.toPx() }
    val bottomPadPx = with(density) { 17.dp.toPx() }
    val startPadPx = with(density) { 19.dp.toPx() }

    val liveAppearanceState =
        rememberUpdatedState(
            SliderMorphAppearance(
                iconKind = SliderIconKind.Volume,
                trackColorArgb = trackColor.toArgb(),
                fillColorArgb = fillColor.toArgb(),
                onFillColorArgb = onFillColor.toArgb(),
                onTrackColorArgb = onTrackColor.toArgb(),
                fraction = externalFraction,
                autoMode = false,
                isVertical = isVertical,
                cornerRadiusPx = cornerRadiusPx,
                iconSizePx = iconSizePx,
                bottomPadPx = bottomPadPx,
                startPadPx = startPadPx,
            )
        )
    val isComposedRef = remember { booleanArrayOf(true) }

    val transitionController =
        remember(composeViewRoot) {
            AviumSliderDialogTransitionController(
                composeViewRoot = composeViewRoot,
                boundsProvider = { coordsRef[0]?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero },
                appearanceProvider = { liveAppearanceState.value },
                isComposedProvider = { isComposedRef[0] },
                onHideLiveTileChanged = { hideLiveTile = it },
            )
        }

    DisposableEffectWithLifecycle(Unit) {
        isComposedRef[0] = true
        onDispose {
            isComposedRef[0] = false
            transitionController.cleanupOverlay()
            activeDialog?.let { if (it.isShowing) it.dismiss() }
            activeDialog = null
        }
    }

    AviumModularSliderTile(
        fraction = externalFraction,
        isVertical = isVertical,
        label = stringResource(R.string.media_output_dialog_accessibility_seekbar),
        iconActionLabel = stringResource(ShadeR.string.avium_qs_media_mute),
        trackClickLabel = stringResource(ShadeR.string.avium_qs_open_controls_action),
        onDragStart = {},
        onDragFraction = { f ->
            if (viewModel != null && sliderState.isEnabled) {
                val targetVal = mapVolumeFractionToStreamValue(f, minVal, maxVal)
                viewModel.onValueChanged(sliderState, targetVal)
            }
        },
        onDragEnd = { f ->
            if (viewModel != null && sliderState.isEnabled) {
                val targetVal = mapVolumeFractionToStreamValue(f, minVal, maxVal)
                viewModel.onValueChanged(sliderState, targetVal)
                viewModel.onValueChangeFinished()
            }
        },
        onIconClick = {
            if (viewModel != null && sliderState.isMutable) {
                viewModel.toggleMuted(sliderState)
            }
        },
        onTrackClick = {
            activeDialog?.let { if (it.isShowing) return@AviumModularSliderTile }
            val dialog =
                showAviumVolumeSystemDialog(
                    context = context,
                    viewModel = viewModel,
                    controller = transitionController,
                    onDismissed = {
                        hideLiveTile = false
                        activeDialog = null
                    },
                )
            activeDialog = dialog
        },
        icon = { tint, liveFraction, _ ->
            AviumAnimatedVolumeIcon(
                fraction = liveFraction,
                tint = tint,
                size = 22.dp,
            )
        },
        modifier =
            modifier
                .onPlaced { coords -> coordsRef[0] = coords }
                .drawWithContent {
                    if (!hideLiveTile) {
                        drawContent()
                    }
                }
                .systemGestureExclusionInShade(enabled = isIdle),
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
    val trackColor = trackColorOverride ?: LocalAndroidColorScheme.current.surfaceEffect1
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
    // Slightly larger circular hit target (radius 28dp = 56dp diameter) around the 48dp ripple button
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

    // Smoothly reconcile external changes (hardware volume buttons, auto-brightness) without
    // EVER snapping back to a stale ViewModel value when the user lifts their finger.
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
    // Quantize icon fraction to discrete tier buckets so icon composables never recompose at 120Hz.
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
                                        // Always consume clean taps so they never bubble up to
                                        // OverlayPanel's onScrimClicked and close Control Center.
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

        // Layer 1: Track-side icon (onTrackColor), visible wherever the fill has not covered it.
        Box(contentAlignment = Alignment.Center, modifier = iconSlotModifier) {
            icon(onTrackColor, quantizedIconFraction, isDragging)
        }

        // Layer 2: Real-time pixel-clipped fill + fill-side icon (onFillColor).
        // Clipping both the fill background and the onFillColor icon to the EXACT same sub-pixel
        // boundary guarantees true real-time color inversion pixel-for-pixel across any tile size
        // or orientation without any hardcoded percentage threshold.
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

        // Layer 3: Transparent nested circular ripple overlay on top of both layers.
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

private enum class SliderIconKind {
    Brightness,
    Volume,
}

private data class SliderMorphAppearance(
    val iconKind: SliderIconKind,
    val trackColorArgb: Int,
    val fillColorArgb: Int,
    val onFillColorArgb: Int,
    val onTrackColorArgb: Int,
    val fraction: Float,
    val autoMode: Boolean,
    val isVertical: Boolean,
    val cornerRadiusPx: Float,
    val iconSizePx: Float,
    val bottomPadPx: Float,
    val startPadPx: Float,
)

/**
 * Full-bleed [DialogTransitionAnimator.Controller] for modular slider tiles (Brightness & Volume).
 *
 * Stretches both the track and the live slider fill edge-to-edge across 100% of the animated
 * [TransitionAnimator.State] bounds and exact corner radii on every frame so there is zero
 * double-capsule detachment or white border halo when expanding or collapsing.
 */
private class AviumSliderDialogTransitionController(
    private val composeViewRoot: View,
    private val boundsProvider: () -> Rect,
    private val appearanceProvider: () -> SliderMorphAppearance,
    private val isComposedProvider: () -> Boolean,
    private val onHideLiveTileChanged: (Boolean) -> Unit,
) : DialogTransitionAnimator.Controller {

    private var currentHostViewGroup: ViewGroup? = null
    private var currentOverlay: ViewGroupOverlay? = null
    private var overlayView: AviumSliderMorphOverlayView? = null
    private val tmpLoc = IntArray(2)

    override val viewRoot: ViewRootImpl?
        get() = composeViewRoot.viewRootImpl

    override val dialogIdentity: Any = this

    override val cuj: DialogCuj? = null

    override fun startDrawingInOverlayOf(viewGroup: ViewGroup) {
        val newOverlay = viewGroup.overlay as ViewGroupOverlay
        if (overlayView == null) {
            overlayView = AviumSliderMorphOverlayView(composeViewRoot.context, appearanceProvider)
        }
        val view = overlayView!!
        if (currentOverlay !== newOverlay) {
            currentOverlay?.remove(view)
            currentHostViewGroup = viewGroup
            currentOverlay = newOverlay
            newOverlay.add(view)
        }
        val dm = viewGroup.resources.displayMetrics
        val w = maxOf(viewGroup.width, dm.widthPixels)
        val h = maxOf(viewGroup.height, dm.heightPixels)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, w, h)
        view.updateFromState(createSnapshotState(), viewGroup)
        onHideLiveTileChanged(true)
    }

    override fun stopDrawingInOverlay() {
        cleanupOverlay()
    }

    fun cleanupOverlay() {
        overlayView?.let { view -> currentOverlay?.remove(view) }
        overlayView = null
        currentOverlay = null
        currentHostViewGroup = null
        onHideLiveTileChanged(false)
    }

    override fun createTransitionController(): TransitionAnimator.Controller {
        return createInternalAnimatorController(isExit = false)
    }

    override fun createExitController(): TransitionAnimator.Controller {
        return createInternalAnimatorController(isExit = true)
    }

    override fun shouldAnimateExit(): Boolean {
        return isComposedProvider() &&
            composeViewRoot.isAttachedToWindow &&
            composeViewRoot.isShown &&
            boundsProvider().width > 1f &&
            boundsProvider().height > 1f
    }

    override fun onExitAnimationCancelled() {
        cleanupOverlay()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun jankConfigurationBuilder(): InteractionJankMonitor.Configuration.Builder? = null

    private fun createSnapshotState(): TransitionAnimator.State {
        composeViewRoot.getLocationOnScreen(tmpLoc)
        val b = boundsProvider()
        val left = (tmpLoc[0] + b.left).roundToInt()
        val top = (tmpLoc[1] + b.top).roundToInt()
        val right = (tmpLoc[0] + b.left + b.width).roundToInt()
        val bottom = (tmpLoc[1] + b.top + b.height).roundToInt()
        val app = appearanceProvider()
        val maxR = minOf(b.width, b.height) / 2f
        val r = app.cornerRadiusPx.coerceAtMost(maxR).coerceAtLeast(0f)
        return TransitionAnimator.State(
            top = top,
            bottom = bottom,
            left = left,
            right = right,
            topCornerRadius = r,
            bottomCornerRadius = r,
        )
    }

    private fun createInternalAnimatorController(isExit: Boolean): TransitionAnimator.Controller {
        return object : TransitionAnimator.Controller {
            override var transitionContainer: ViewGroup = composeViewRoot.rootView as ViewGroup
            override val isLaunching: Boolean = true

            override fun createAnimatorState(): TransitionAnimator.State {
                return createSnapshotState()
            }

            override fun onTransitionAnimationProgress(
                state: TransitionAnimator.State,
                progress: Float,
                linearProgress: Float,
            ) {
                val host = currentHostViewGroup ?: transitionContainer
                overlayView?.updateFromState(state, host)
            }

            override fun onTransitionAnimationEnd(isExpandingFullyAbove: Boolean) {
                if (!isExit) {
                    overlayView?.clearVisible()
                    onHideLiveTileChanged(true)
                } else {
                    overlayView?.clearVisible()
                }
            }
        }
    }
}

private class AviumSliderMorphOverlayView(
    context: Context,
    private val appearanceProvider: () -> SliderMorphAppearance,
) : View(context) {
    private val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
    private val clipPath = AndroidPath()
    private val drawRect = AndroidRectF()
    private val radii = FloatArray(8)
    private val hostLoc = IntArray(2)
    private var isStateVisible = false
    private var topR = 0f
    private var bottomR = 0f

    fun updateFromState(state: TransitionAnimator.State, hostViewGroup: ViewGroup) {
        hostViewGroup.getLocationOnScreen(hostLoc)
        drawRect.set(
            state.left.toFloat() - hostLoc[0],
            state.top.toFloat() - hostLoc[1],
            state.right.toFloat() - hostLoc[0],
            state.bottom.toFloat() - hostLoc[1],
        )
        topR = state.topCornerRadius
        bottomR = state.bottomCornerRadius
        isStateVisible = state.visible
        invalidate()
    }

    fun clearVisible() {
        if (isStateVisible) {
            isStateVisible = false
            invalidate()
        }
    }

    override fun onDraw(canvas: AndroidCanvas) {
        if (!isStateVisible || drawRect.width() <= 0.5f || drawRect.height() <= 0.5f) return
        val app = appearanceProvider()

        radii[0] = topR
        radii[1] = topR
        radii[2] = topR
        radii[3] = topR
        radii[4] = bottomR
        radii[5] = bottomR
        radii[6] = bottomR
        radii[7] = bottomR

        clipPath.reset()
        clipPath.addRoundRect(drawRect, radii, AndroidPath.Direction.CW)

        val saveCount = canvas.save()
        canvas.clipPath(clipPath)

        val frac = app.fraction.coerceIn(0f, 1f)
        val iconSize = app.iconSizePx
        val cx: Float
        val cy: Float
        if (app.isVertical) {
            cx = drawRect.centerX()
            cy = drawRect.bottom - app.bottomPadPx - iconSize / 2f
        } else {
            cx = drawRect.left + app.startPadPx + iconSize / 2f
            cy = drawRect.centerY()
        }

        fun drawSliderIcon(colorArgb: Int) {
            paint.color = colorArgb
            val iconSave = canvas.save()
            canvas.translate(cx - iconSize / 2f, cy - iconSize / 2f)
            val s = iconSize / 960f
            canvas.scale(s, s)
            when (app.iconKind) {
                SliderIconKind.Brightness -> {
                    canvas.drawPath(AviumQsIcons.nativeStarburstPath, paint)
                    when {
                        app.autoMode -> canvas.drawPath(AviumQsIcons.nativeCenterAutoAPath, paint)
                        frac >= 0.75f -> canvas.drawPath(AviumQsIcons.nativeCenterFullPath, paint)
                        frac > 0.25f -> canvas.drawPath(AviumQsIcons.nativeCenterHalfPath, paint)
                    }
                }
                SliderIconKind.Volume -> {
                    when {
                        frac <= 0.001f -> canvas.drawPath(AviumQsIcons.nativeSpeakerMutePath, paint)
                        frac <= 0.20f -> canvas.drawPath(AviumQsIcons.nativeSpeakerBodyPath, paint)
                        frac < 0.65f -> {
                            canvas.drawPath(AviumQsIcons.nativeSpeakerBodyPath, paint)
                            canvas.drawPath(AviumQsIcons.nativeSpeakerInnerWavePath, paint)
                        }
                        else -> {
                            canvas.drawPath(AviumQsIcons.nativeSpeakerBodyPath, paint)
                            canvas.drawPath(AviumQsIcons.nativeSpeakerInnerWavePath, paint)
                            canvas.drawPath(AviumQsIcons.nativeSpeakerOuterWavePath, paint)
                        }
                    }
                }
            }
            canvas.restoreToCount(iconSave)
        }

        // 1. Full-bleed track + track-colored icon
        paint.style = AndroidPaint.Style.FILL
        paint.color = app.trackColorArgb
        canvas.drawRect(drawRect, paint)
        drawSliderIcon(app.onTrackColorArgb)

        // 2. Full-bleed fill + fill-colored icon clipped to exact fill region (pixel-exact inversion)
        if (frac > 0.001f) {
            val fillSave = canvas.save()
            if (app.isVertical) {
                val fillTop = drawRect.bottom - drawRect.height() * frac
                canvas.clipRect(drawRect.left, fillTop, drawRect.right, drawRect.bottom)
            } else {
                val fillRight = drawRect.left + drawRect.width() * frac
                canvas.clipRect(drawRect.left, drawRect.top, fillRight, drawRect.bottom)
            }
            paint.color = app.fillColorArgb
            canvas.drawRect(drawRect, paint)
            drawSliderIcon(app.onFillColorArgb)
            canvas.restoreToCount(fillSave)
        }

        canvas.restoreToCount(saveCount)
    }
}

private fun showAviumBrightnessSystemDialog(
    context: Context,
    viewModel: BrightnessSliderViewModel,
    controller: DialogTransitionAnimator.Controller,
    onDismissed: () -> Unit,
): SystemUIDialog? {
    val factory = AviumShadeDialogServices.systemUIDialogFactory ?: return null
    val animator = AviumShadeDialogServices.dialogTransitionAnimator
    val dialog =
        factory.create(
            context = context,
            refreshBackgroundOnThemeChange = true,
        ) { dlg ->
            AviumBrightnessDisplayDialogContent(
                viewModel = viewModel,
                onDismiss = { dlg.dismiss() },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    dialog.setOnDismissListener { onDismissed() }
    if (animator != null) {
        animator.show(dialog, controller, animateBackgroundBoundsChange = true)
    } else {
        dialog.show()
    }
    return dialog
}

private fun showAviumVolumeSystemDialog(
    context: Context,
    viewModel: AudioStreamSliderViewModel?,
    controller: DialogTransitionAnimator.Controller,
    onDismissed: () -> Unit,
): SystemUIDialog? {
    val factory = AviumShadeDialogServices.systemUIDialogFactory ?: return null
    val animator = AviumShadeDialogServices.dialogTransitionAnimator
    val dialog =
        factory.create(
            context = context,
            refreshBackgroundOnThemeChange = true,
        ) { dlg ->
            AviumVolumeDialogContent(
                viewModel = viewModel,
                onDismiss = { dlg.dismiss() },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    dialog.setOnDismissListener { onDismissed() }
    if (animator != null) {
        animator.show(dialog, controller, animateBackgroundBoundsChange = true)
    } else {
        dialog.show()
    }
    return dialog
}

/**
 * Maps continuous slider fraction [0f..1f] to discrete AudioStream value without premature muting:
 * because AudioStreamSliderViewModel rounds to the nearest integer step (e.g. 0..15), raw values
 * below 0.5 (~3.3%) would mute while the bar is still visibly non-zero. Keep >= minVal+1 while
 * above 0.4% and only mute when the bar actually reaches the bottom.
 */
private fun mapVolumeFractionToStreamValue(f: Float, minVal: Float, maxVal: Float): Float {
    val clamped = f.coerceIn(0f, 1f)
    if (clamped <= 0.004f) return minVal
    val raw = minVal + clamped * (maxVal - minVal)
    return if (maxVal - minVal >= 1f) raw.coerceAtLeast(minVal + 1f) else raw
}

/**
 * Subtle spring scale-pop animation (gentle brief overshoot expansion & settle, zero translation)
 * shared across sound mute & ringer mode icon switches.
 */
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

/**
 * Animated 4-stage Brightness icon (Auto 'A' + Manual Low / Medium / High).
 * Outer 8-point starburst rotates ±45° with spring overshoot on every tier or auto-mode change
 * (landing symmetrically upright), while center 'A' / half-sun / full-sun morph smoothly.
 */
@Composable
private fun AviumAnimatedBrightnessIcon(
    fraction: Float,
    autoMode: Boolean,
    tint: Color,
    size: androidx.compose.ui.unit.Dp,
) {
    // 0 = Low, 1 = Mid, 2 = High, 3 = Auto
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

/**
 * Animated 4-stage Volume icon:
 * - Muted (<= 0.001f): solid muted speaker with clean upward hop on mute/unmute toggle
 * - Lowest active (0.001f .. 0.20f): pure solid speaker with NO waves
 * - Medium active (0.20f .. 0.65f): solid speaker + inner wave springs outward
 * - High active (>= 0.65f): solid speaker + inner wave + outer wave springs outward
 */
@Composable
private fun AviumAnimatedVolumeIcon(
    fraction: Float,
    tint: Color,
    size: androidx.compose.ui.unit.Dp,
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

/**
 * Shared M3E popup layout reused by both「亮度与显示」and「音量与声音」dialogs:
 * centered title -> 56dp horizontal slider -> evenly spaced 60dp circular action buttons -> Done pill.
 */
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
    viewModel: BrightnessSliderViewModel,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val activeUserContext =
        remember(context) {
            runCatching {
                context.createContextAsUser(UserHandle.of(ActivityManager.getCurrentUser()), 0)
            }.getOrDefault(context)
        }
    val colorDisplayManager =
        remember(activeUserContext) {
            activeUserContext.getSystemService(ColorDisplayManager::class.java)
        }
    val uiModeManager = remember(context) { context.getSystemService(UiModeManager::class.java) }
    val nightLightAvailable =
        remember(context) { ColorDisplayManager.isNightDisplayAvailable(context) }

    val minVal = viewModel.minBrightness.value.toFloat()
    val maxVal = viewModel.maxBrightness.value.toFloat().coerceAtLeast(minVal + 1f)
    val gamma = viewModel.currentBrightness.value
    val externalFraction =
        if (gamma == BrightnessSliderViewModel.initialValue.value) 0.5f
        else ((gamma - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)

    val autoBrightness = viewModel.autoMode
    var nightLightOn by
        remember(colorDisplayManager) {
            mutableStateOf(colorDisplayManager?.isNightDisplayActivated == true)
        }
    DisposableEffect(context, colorDisplayManager) {
        val resolver = context.contentResolver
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

    val configuration = LocalConfiguration.current
    val systemIsDark =
        (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    var darkModeOn by remember { mutableStateOf(systemIsDark) }
    LaunchedEffect(systemIsDark) { darkModeOn = systemIsDark }

    AviumSliderPopupDialogLayout(
        title = stringResource(ShadeR.string.avium_qs_brightness_dialog_title),
        onDismiss = onDismiss,
        modifier = modifier,
        sliderContent = { sliderTrackColor ->
            AviumModularSliderTile(
                fraction = externalFraction,
                isVertical = false,
                trackColorOverride = sliderTrackColor,
                label = stringResource(R.string.accessibility_brightness),
                iconActionLabel = stringResource(ShadeR.string.avium_qs_auto_brightness),
                onDragStart = {},
                onDragFraction = { f ->
                    val targetGamma = (minVal + f * (maxVal - minVal)).roundToInt()
                    coroutineScope.launch {
                        viewModel.onDrag(Drag.Dragging(GammaBrightness(targetGamma)))
                    }
                },
                onDragEnd = { f ->
                    val targetGamma = (minVal + f * (maxVal - minVal)).roundToInt()
                    viewModel.emitBrightnessTouchForFalsing()
                    coroutineScope.launch {
                        viewModel.onDrag(Drag.Stopped(GammaBrightness(targetGamma)))
                    }
                },
                onIconClick = { viewModel.onIconClick() },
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
                enabled = true,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    viewModel.onIconClick()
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
                label = stringResource(R.string.quick_settings_night_display_label),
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
                val resId =
                    if (nightLightOn) R.drawable.qs_nightlight_icon_on
                    else R.drawable.qs_nightlight_icon_off
                SmallTileContent(
                    iconProvider = { SysUiIcon.Resource(resId, null) },
                    color = iconTint,
                    size = { 26.dp },
                )
            }

            AviumCircularDisplayButton(
                label = stringResource(R.string.quick_settings_ui_mode_night_label),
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
                val resId =
                    if (darkModeOn) R.drawable.qs_light_dark_theme_icon_on
                    else R.drawable.qs_light_dark_theme_icon_off
                SmallTileContent(
                    iconProvider = { SysUiIcon.Resource(resId, null) },
                    color = iconTint,
                    size = { 26.dp },
                )
            }
        },
    )
}

@Composable
private fun AviumVolumeDialogContent(
    viewModel: AudioStreamSliderViewModel?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }

    val sliderState =
        if (viewModel != null) {
            viewModel.slider.collectAsStateWithLifecycle().value
        } else {
            SliderState.Empty
        }
    val minVal = sliderState.valueRange.start
    val maxVal = sliderState.valueRange.endInclusive.coerceAtLeast(minVal + 1f)
    val externalFraction = ((sliderState.value - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)
    val isMediaMuted = externalFraction <= 0.001f

    var ringerMode by
        remember(audioManager) {
            mutableStateOf(audioManager?.ringerModeInternal ?: AudioManager.RINGER_MODE_NORMAL)
        }
    DisposableEffect(context, audioManager) {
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
        runCatching { context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED) }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    val ringerPopScale = rememberAviumIconPopScale(ringerMode)

    val ringerLabel =
        when (ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE -> stringResource(R.string.volume_ringer_status_vibrate)
            AudioManager.RINGER_MODE_SILENT -> stringResource(R.string.volume_ringer_status_silent)
            else -> stringResource(R.string.volume_ringer_status_normal)
        }
    val ringerIcon =
        when (ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE -> AviumQsIcons.RingerVibrate
            AudioManager.RINGER_MODE_SILENT -> AviumQsIcons.RingerSilent
            else -> AviumQsIcons.RingerNormal
        }
    val ringerActive = ringerMode != AudioManager.RINGER_MODE_SILENT

    AviumSliderPopupDialogLayout(
        title = stringResource(ShadeR.string.avium_qs_volume_dialog_title),
        onDismiss = onDismiss,
        modifier = modifier,
        sliderContent = { sliderTrackColor ->
            AviumModularSliderTile(
                fraction = externalFraction,
                isVertical = false,
                trackColorOverride = sliderTrackColor,
                label = stringResource(R.string.media_output_dialog_accessibility_seekbar),
                iconActionLabel = stringResource(ShadeR.string.avium_qs_media_mute),
                onDragStart = {},
                onDragFraction = { f ->
                    if (viewModel != null && sliderState.isEnabled) {
                        val targetVal = mapVolumeFractionToStreamValue(f, minVal, maxVal)
                        viewModel.onValueChanged(sliderState, targetVal)
                    }
                },
                onDragEnd = { f ->
                    if (viewModel != null && sliderState.isEnabled) {
                        val targetVal = mapVolumeFractionToStreamValue(f, minVal, maxVal)
                        viewModel.onValueChanged(sliderState, targetVal)
                        viewModel.onValueChangeFinished()
                    }
                },
                onIconClick = {
                    if (viewModel != null && sliderState.isMutable) {
                        viewModel.toggleMuted(sliderState)
                    }
                },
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
            // 1. Media Mute circular button (same style as Brightness dialog buttons)
            AviumCircularDisplayButton(
                label = stringResource(ShadeR.string.avium_qs_media_mute),
                active = isMediaMuted,
                enabled = viewModel != null && sliderState.isMutable,
                onClick = {
                    if (viewModel != null && sliderState.isMutable) {
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        viewModel.toggleMuted(sliderState)
                    }
                },
            ) { iconTint ->
                AviumAnimatedVolumeIcon(
                    fraction = if (isMediaMuted) 0f else externalFraction.coerceAtLeast(0.75f),
                    tint = iconTint,
                    size = 26.dp,
                )
            }

            // 2. Single circular button cycling Ringer Mode: Ring -> Vibrate -> Mute -> Ring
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
                text = stringResource(R.string.quick_settings_done),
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

    // Shared Material Symbols 960x960 rounded 8-point starburst outline (outer CW + inner CCW).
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

    // Clean geometric Material Symbols 'A' centered inside the 240..720 starburst opening.
    private const val CENTER_AUTO_A =
        "M440,316L520,316L632,636L558,636L532,558L428,558L402,636L328,636L440,316Z" +
            "M449,498L511,498L480,398L449,498Z"

    // Shared Material Symbols 960x960 solid-filled speaker & sound waves.
    private const val SPEAKER_BODY =
        "M120,600L120,360L280,360L480,160L480,800L280,600L120,600Z"

    private const val SPEAKER_INNER_WAVE =
        "M560,640L560,318Q607,340 633.5,384Q660,428 660,480" +
            "Q660,531 633.5,574.5Q607,618 560,640Z"

    private const val SPEAKER_OUTER_WAVE =
        "M560,829L560,747Q650,721 705,647Q760,573 760,479Q760,385 705,311" +
            "Q650,237 560,211L560,129Q684,157 762,254.5Q840,352 840,479" +
            "Q840,606 762,703.5Q684,801 560,829Z"

    // Official Material Symbols 960x960 solid-filled volume_off (no hollow body cutout).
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

    val nativeStarburstPath: AndroidPath by lazy {
        AndroidPathParser.createPathFromPathData(STARBURST_RING).apply {
            fillType = AndroidPath.FillType.WINDING
        }
    }

    val nativeCenterHalfPath: AndroidPath by lazy {
        AndroidPathParser.createPathFromPathData(CENTER_HALF_CIRCLE).apply {
            fillType = AndroidPath.FillType.WINDING
        }
    }

    val nativeCenterFullPath: AndroidPath by lazy {
        AndroidPathParser.createPathFromPathData(CENTER_FULL_CIRCLE).apply {
            fillType = AndroidPath.FillType.WINDING
        }
    }

    val nativeCenterAutoAPath: AndroidPath by lazy {
        AndroidPathParser.createPathFromPathData(CENTER_AUTO_A).apply {
            fillType = AndroidPath.FillType.EVEN_ODD
        }
    }

    val nativeSpeakerBodyPath: AndroidPath by lazy {
        AndroidPathParser.createPathFromPathData(SPEAKER_BODY).apply {
            fillType = AndroidPath.FillType.WINDING
        }
    }

    val nativeSpeakerInnerWavePath: AndroidPath by lazy {
        AndroidPathParser.createPathFromPathData(SPEAKER_INNER_WAVE).apply {
            fillType = AndroidPath.FillType.WINDING
        }
    }

    val nativeSpeakerOuterWavePath: AndroidPath by lazy {
        AndroidPathParser.createPathFromPathData(SPEAKER_OUTER_WAVE).apply {
            fillType = AndroidPath.FillType.WINDING
        }
    }

    val nativeSpeakerMutePath: AndroidPath by lazy {
        AndroidPathParser.createPathFromPathData(SPEAKER_MUTE_FILLED).apply {
            fillType = AndroidPath.FillType.WINDING
        }
    }

    // Unified Material Symbols 960x960 solid-filled ringer mode icons (Normal / Vibrate / Silent)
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

    val BrightnessMedium: ImageVector by lazy {
        buildVector(
            "AviumBrightnessMedium",
            listOf(
                STARBURST_RING to PathFillType.NonZero,
                CENTER_HALF_CIRCLE to PathFillType.NonZero,
            ),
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

    val BrightnessAuto: ImageVector by lazy {
        buildVector(
            "AviumBrightnessAuto",
            listOf(
                STARBURST_RING to PathFillType.NonZero,
                CENTER_AUTO_A to PathFillType.EvenOdd,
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

    val VolumeLow: ImageVector by lazy {
        buildVector(
            "AviumVolumeLow",
            listOf(
                SPEAKER_BODY to PathFillType.NonZero,
                SPEAKER_INNER_WAVE to PathFillType.NonZero,
            ),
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

    fun brightnessForFraction(fraction: Float): ImageVector =
        when {
            fraction <= 0.25f -> BrightnessLow
            fraction >= 0.75f -> BrightnessFull
            else -> BrightnessMedium
        }

    fun volumeForFraction(fraction: Float): ImageVector =
        when {
            fraction <= 0.001f -> VolumeMute
            fraction < 0.50f -> VolumeLow
            else -> VolumeHigh
        }
}
