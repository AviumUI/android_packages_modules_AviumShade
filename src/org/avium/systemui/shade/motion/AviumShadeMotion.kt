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

package org.avium.systemui.shade.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import com.android.compose.animation.scene.OverlayKey
import com.android.compose.animation.scene.SceneTransitionLayoutState
import com.android.compose.animation.scene.content.state.TransitionState
import com.android.compose.gesture.effect.ContentOverscrollEffect
import com.android.compose.gesture.effect.ContentOverscrollEffectOptions
import com.android.compose.gesture.effect.ContentOverscrollFactory
import com.android.compose.gesture.effect.RawDistance
import com.android.compose.gesture.effect.VisualDistance
import com.android.systemui.qs.panels.ui.compose.AviumQsOverPullController
import com.android.systemui.scene.shared.model.Overlays
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first

internal fun createAviumQsOverPullController(): AviumQsOverPullController =
    AviumQsOverPullControllerImpl()

private class AviumQsOverPullControllerImpl : AviumQsOverPullController {
    private val holder = AviumQsOverPullHolder()

    override val overPullPxProvider: () -> Float = { holder.currentOverPullPx }
    override val effectFactory: ContentOverscrollFactory = AviumQsOverPullEffectFactory(holder)

    override fun resetAll() {
        holder.resetAll()
    }
}

private class AviumQsOverPullHolder {
    private val _overPullPx = mutableFloatStateOf(0f)
    val currentOverPullPx: Float
        get() = _overPullPx.floatValue

    private val effects = LinkedHashSet<AviumQsOverPullEffect>()

    fun register(effect: AviumQsOverPullEffect) {
        effects.add(effect)
        updateFromEffects()
    }

    fun unregister(effect: AviumQsOverPullEffect) {
        if (effects.remove(effect)) {
            updateFromEffects()
        }
    }

    fun updateFromEffects() {
        var maxDist = 0f
        for (effect in effects) {
            val d = effect.rawDistance.value
            if (d > maxDist) maxDist = d
        }
        _overPullPx.floatValue = maxDist
    }

    fun resetAll() {
        for (effect in effects) {
            effect.resetInternal()
        }
        if (_overPullPx.floatValue != 0f) {
            _overPullPx.floatValue = 0f
        }
    }
}

private class AviumQsOverPullEffect(
    private val options: ContentOverscrollEffectOptions,
    private val holder: AviumQsOverPullHolder,
) : ContentOverscrollEffect {
    private val rawPxState = mutableFloatStateOf(0f)

    override val debugLabel: String?
        get() = options.debugLabel

    override val rawDistance: RawDistance
        get() = RawDistance(rawPxState.floatValue)

    override val visualDistance: VisualDistance
        get() = VisualDistance(rawPxState.floatValue)

    override val isInProgress: Boolean
        get() = rawPxState.floatValue > 0.001f

    // Track attachment lifecycle so detached effects are promptly removed from the holder.
    override val node: DelegatableNode =
        object : Modifier.Node() {
            override fun onAttach() {
                holder.register(this@AviumQsOverPullEffect)
            }

            override fun onDetach() {
                resetInternal()
                holder.unregister(this@AviumQsOverPullEffect)
            }
        }

    fun resetInternal() {
        if (rawPxState.floatValue != 0f) {
            rawPxState.floatValue = 0f
        }
    }

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset,
    ): Offset {
        val dy = delta.y
        val currentRaw = rawPxState.floatValue

        // Pre-scroll: unwind downward over-pull 1:1 before passing upward delta to STL.
        val consumedPre =
            if (dy < 0f && currentRaw > 0.001f) {
                val next = currentRaw + dy
                if (next <= 0f) {
                    rawPxState.floatValue = 0f
                    holder.updateFromEffects()
                    Offset(0f, -currentRaw)
                } else {
                    rawPxState.floatValue = next
                    holder.updateFromEffects()
                    Offset(0f, dy)
                }
            } else {
                Offset.Zero
            }

        val leftForScroll = delta - consumedPre
        val consumedScroll = performScroll(leftForScroll)
        val unconsumed = leftForScroll - consumedScroll

        // Post-scroll: accumulate downward UserInput deltas into over-pull tension.
        val consumedPost =
            if (source == NestedScrollSource.UserInput && unconsumed.y > 0.001f) {
                rawPxState.floatValue = (rawPxState.floatValue + unconsumed.y).coerceAtLeast(0f)
                holder.updateFromEffects()
                Offset(0f, unconsumed.y)
            } else {
                Offset.Zero
            }

        return consumedPre + consumedScroll + consumedPost
    }

    override suspend fun applyToFling(
        velocity: Velocity,
        performFling: suspend (Velocity) -> Velocity,
    ) {
        val hadOverPull = rawPxState.floatValue > 0.001f
        // Immediately release over-pull target to 0f on finger lift so each row's live 120Hz
        // spring recoils directly to rest with zero double-spring lag.
        rawPxState.floatValue = 0f
        holder.updateFromEffects()
        if (hadOverPull && options.alwaysConsumeFullFling) {
            performFling(Velocity.Zero)
        } else {
            performFling(velocity)
        }
    }
}

private data class AviumQsOverPullEffectFactory(
    private val holder: AviumQsOverPullHolder,
) : ContentOverscrollFactory {
    override fun createContentOverscrollEffect(
        options: ContentOverscrollEffectOptions
    ): ContentOverscrollEffect = AviumQsOverPullEffect(options = options, holder = holder)
}

/**
 * Shared full-bleed scrim alpha target state machine for both QuickSettingsShade and
 * NotificationsShade overlays: decoupled from the 72dp button threshold and rock-steady
 * when switching directly between the two dual-shade panels.
 */
@Composable
internal fun rememberAviumChasingScrimAlphaTarget(
    layoutState: SceneTransitionLayoutState,
    overlayKey: OverlayKey,
): () -> Float {
    val otherOverlay =
        if (overlayKey == Overlays.QuickSettingsShade) {
            Overlays.NotificationsShade
        } else {
            Overlays.QuickSettingsShade
        }
    val scrimMidHideCaught = remember(overlayKey) { booleanArrayOf(false) }
    val lastScrimTransitionRef =
        remember(overlayKey) { arrayOfNulls<TransitionState.Transition>(1) }

    return remember(layoutState, overlayKey, otherOverlay) {
        {
            val transitions = layoutState.currentTransitions
            val activeTs: TransitionState =
                if (transitions.isEmpty()) {
                    layoutState.transitionState
                } else {
                    transitions.lastOrNull {
                        it.fromContent == overlayKey || it.toContent == overlayKey
                    } ?: layoutState.transitionState
                }
            when (val ts = activeTs) {
                is TransitionState.Idle -> {
                    lastScrimTransitionRef[0] = null
                    scrimMidHideCaught[0] = false
                    if (overlayKey in ts.currentOverlays) 1f else 0f
                }
                is TransitionState.Transition ->
                    when {
                        (ts.fromContent == otherOverlay && ts.toContent == overlayKey) ||
                            (ts.fromContent == overlayKey && ts.toContent == otherOverlay) -> {
                            lastScrimTransitionRef[0] = ts
                            scrimMidHideCaught[0] = false
                            1f
                        }
                        ts.toContent == overlayKey -> {
                            if (lastScrimTransitionRef[0] !== ts) {
                                val prev = lastScrimTransitionRef[0]
                                scrimMidHideCaught[0] =
                                    prev != null &&
                                        (prev.fromContent == overlayKey ||
                                            prev.toContent == overlayKey)
                                lastScrimTransitionRef[0] = ts
                            }
                            val committedToOpen =
                                (ts as? TransitionState.Transition.ShowOrHideOverlay)
                                    ?.isEffectivelyShown ?: true
                            if (!ts.isUserInputOngoing) {
                                if (committedToOpen) 1f else 0f
                            } else if (scrimMidHideCaught[0]) {
                                1f
                            } else {
                                (ts.progress / 0.55f).coerceIn(0f, 1f)
                            }
                        }
                        ts.fromContent == overlayKey -> {
                            lastScrimTransitionRef[0] = ts
                            scrimMidHideCaught[0] = false
                            val stillShown =
                                (ts as? TransitionState.Transition.ShowOrHideOverlay)
                                    ?.isEffectivelyShown ?: false
                            if (!ts.isUserInputOngoing) {
                                if (stillShown) 1f else 0f
                            } else if (ts.progress <= 0.02f) {
                                1f
                            } else {
                                (1f - ts.progress / 0.65f).coerceIn(0f, 1f)
                            }
                        }
                        overlayKey in ts.currentOverlays -> {
                            lastScrimTransitionRef[0] = ts
                            1f
                        }
                        else -> {
                            lastScrimTransitionRef[0] = ts
                            scrimMidHideCaught[0] = false
                            0f
                        }
                    }
            }
        }
    }
}

/**
 * 120Hz critically-damped chasing scrim alpha modifier decoupled from foreground tiles.
 */
@Composable
internal fun Modifier.aviumChasingScrimAlpha(
    chasingAlphaTarget: () -> Float,
): Modifier {
    val hostView = LocalView.current
    val chasingAlpha =
        remember(chasingAlphaTarget) { mutableFloatStateOf(chasingAlphaTarget().coerceIn(0f, 1f)) }

    LaunchedEffect(chasingAlphaTarget) {
        var pos = chasingAlpha.floatValue
        var vel = 0f
        var lastNanos = 0L
        val kIn = 72f
        val cIn = 2f * 0.98f * sqrt(kIn)
        val kOut = 185f
        val cOut = 2f * 0.96f * sqrt(kOut)

        var frameRateAcquired = false
        try {
            while (true) {
                if (AviumDualShadeBackgroundBridge.isDriven) {
                    if (frameRateAcquired) {
                        AviumFrameTiming.releaseActiveFrameRate(hostView)
                        frameRateAcquired = false
                    }
                    vel = 0f
                    lastNanos = 0L
                    snapshotFlow { AviumDualShadeBackgroundBridge.isDriven }.first { !it }
                    continue
                }
                val targetNow = chasingAlphaTarget().coerceIn(0f, 1f)
                if (abs(targetNow - pos) <= 0.001f && abs(vel) <= 0.001f) {
                    if (frameRateAcquired) {
                        AviumFrameTiming.releaseActiveFrameRate(hostView)
                        frameRateAcquired = false
                    }
                    if (pos != targetNow) {
                        pos = targetNow
                        chasingAlpha.floatValue = pos
                    }
                    vel = 0f
                    lastNanos = 0L
                    snapshotFlow {
                        AviumDualShadeBackgroundBridge.isDriven ||
                            abs(chasingAlphaTarget().coerceIn(0f, 1f) - pos) > 0.001f
                    }.first { it }
                    continue
                }

                if (!frameRateAcquired) {
                    AviumFrameTiming.acquireActiveFrameRate(hostView)
                    frameRateAcquired = true
                }

                withFrameNanos { frameNanos ->
                    val target = chasingAlphaTarget().coerceIn(0f, 1f)
                    val dt = AviumFrameTiming.frameDeltaSeconds(frameNanos, lastNanos, hostView)
                    lastNanos = frameNanos

                    val isClearing = target < pos
                    val k = if (isClearing) kOut else kIn
                    val c = if (isClearing) cOut else cIn
                    val subSteps = AviumFrameTiming.subSteps(dt)
                    val subDt = dt / subSteps
                    repeat(subSteps) {
                        val accel = (target - pos) * k - vel * c
                        vel += accel * subDt
                        pos += vel * subDt
                    }
                    chasingAlpha.floatValue = pos.coerceIn(0f, 1f)
                }
            }
        } finally {
            if (frameRateAcquired) {
                AviumFrameTiming.releaseActiveFrameRate(hostView)
            }
        }
    }

    return this.graphicsLayer {
        compositingStrategy = CompositingStrategy.ModulateAlpha
        val raw =
            if (AviumDualShadeBackgroundBridge.isDriven) {
                AviumDualShadeBackgroundBridge.scrimAlpha.floatValue
            } else {
                chasingAlpha.floatValue
            }
        alpha = if (raw <= 0.015f) 0f else ((raw - 0.015f) / 0.985f).coerceIn(0f, 1f)
    }
}

/**
 * Unified waterfall progress state machine for full-bleed QuickSettingsShade:
 * - `-1f`: hard-locked hidden before 72dp pull-down threshold or when closed & idle
 * - `0f`: smooth dismissal animation
 * - `0f..1f`: subtle upward compression before crossing 72dp hide threshold
 * - `1f`: resting open
 * - `> 1f`: continuous rubber-band downward over-pull stretch
 */
@Composable
internal fun rememberAviumWaterfallProgress(
    layoutState: SceneTransitionLayoutState,
    overPullPxProvider: (() -> Float)?,
    swipeDistancePx: Float,
    overlayKey: OverlayKey = Overlays.QuickSettingsShade,
): () -> Float {
    val revealLatched = remember(overlayKey) { booleanArrayOf(false) }
    val midHideCaught = remember(overlayKey) { booleanArrayOf(false) }
    val lastTransitionRef = remember(overlayKey) { arrayOfNulls<TransitionState.Transition>(1) }
    val showPeakRef = remember(overlayKey) { floatArrayOf(0f) }
    val switchShowRef = remember(overlayKey) { booleanArrayOf(false) }

    return remember(layoutState, overlayKey, overPullPxProvider, swipeDistancePx) {
        {
            val overPullPx = overPullPxProvider?.invoke()?.coerceAtLeast(0f) ?: 0f
            val overP = if (swipeDistancePx > 0f) overPullPx / swipeDistancePx else 0f
            val transitions = layoutState.currentTransitions
            val activeTs: TransitionState =
                if (transitions.isEmpty()) {
                    layoutState.transitionState
                } else {
                    transitions.lastOrNull {
                        it.fromContent == overlayKey || it.toContent == overlayKey
                    } ?: layoutState.transitionState
                }
            when (val ts = activeTs) {
                is TransitionState.Idle -> {
                    lastTransitionRef[0] = null
                    midHideCaught[0] = false
                    showPeakRef[0] = 0f
                    switchShowRef[0] = false
                    val isOpen = overlayKey in ts.currentOverlays
                    revealLatched[0] = isOpen
                    if (isOpen) 1f + overP * 0.85f else -1f
                }
                is TransitionState.Transition -> {
                    when {
                        ts.toContent == overlayKey -> {
                            val p = ts.progress
                            val committedToOpen =
                                (ts as? TransitionState.Transition.ShowOrHideOverlay)
                                    ?.isEffectivelyShown ?: true
                            if (lastTransitionRef[0] !== ts) {
                                val prev = lastTransitionRef[0]
                                val wasMidHide =
                                    prev != null &&
                                        (prev.fromContent == overlayKey ||
                                            (prev.toContent == overlayKey &&
                                                revealLatched[0]))
                                // Preserve revealLatched when transitioning directly from Idle(open)
                                // into a reversed programmatic HideOverlay (where frame-0 p may be 0f).
                                val wasOpenBeforeReverseHide =
                                    !ts.isUserInputOngoing && !committedToOpen && revealLatched[0]
                                val otherOverlay =
                                    if (overlayKey == Overlays.QuickSettingsShade) {
                                        Overlays.NotificationsShade
                                    } else {
                                        Overlays.QuickSettingsShade
                                    }
                                switchShowRef[0] =
                                    ts.fromContent == otherOverlay ||
                                        transitions.any { it.fromContent == otherOverlay }
                                showPeakRef[0] = p.coerceIn(0f, 1f)
                                lastTransitionRef[0] = ts
                                midHideCaught[0] = wasMidHide
                                revealLatched[0] =
                                    wasMidHide || wasOpenBeforeReverseHide || p >= 0.24f
                            }
                            if (ts.isUserInputOngoing && p > showPeakRef[0]) {
                                showPeakRef[0] = p.coerceIn(0f, 1f)
                            }
                            if (!ts.isUserInputOngoing) {
                                if (!committedToOpen) {
                                    val wasShown = revealLatched[0]
                                    if (wasShown) 0f else -1f
                                } else {
                                    revealLatched[0] = true
                                    1f + overP * 0.85f
                                }
                            } else if (midHideCaught[0]) {
                                revealLatched[0] = true
                                1f + ((p + overP).coerceAtLeast(0f) * 0.55f)
                            } else if (
                                switchShowRef[0] &&
                                    showPeakRef[0] >= 0.24f &&
                                    p < showPeakRef[0] - 0.14f &&
                                    p < 0.55f
                            ) {
                                // User switched shades and reversed upward toward close without
                                // lifting finger: exit content smoothly in lockstep with background.
                                0f
                            } else {
                                if (p >= 0.24f) {
                                    revealLatched[0] = true
                                    val continuousStretch =
                                        ((p + overP) - 0.24f).coerceAtLeast(0f) * 0.65f
                                    1f + continuousStretch
                                } else if (revealLatched[0]) {
                                    0f
                                } else {
                                    -1f
                                }
                            }
                        }
                        ts.fromContent == overlayKey -> {
                            lastTransitionRef[0] = ts
                            midHideCaught[0] = false
                            val p = ts.progress
                            if (ts.isUserInputOngoing && overP > 0.001f && p <= 0.02f) {
                                revealLatched[0] = true
                                1f + overP * 0.85f
                            } else if (!ts.isUserInputOngoing) {
                                val stillShown =
                                    (ts as? TransitionState.Transition.ShowOrHideOverlay)
                                        ?.isEffectivelyShown ?: false
                                revealLatched[0] = stillShown
                                if (stillShown) 1f + overP * 0.85f else 0f
                            } else {
                                if (p >= 0.24f) {
                                    revealLatched[0] = false
                                    0f
                                } else {
                                    revealLatched[0] = true
                                    1f - (p / 0.24f) * 0.12f
                                }
                            }
                        }
                        overlayKey in ts.currentOverlays -> {
                            lastTransitionRef[0] = ts
                            val otherOverlay =
                                if (overlayKey == Overlays.QuickSettingsShade) {
                                    Overlays.NotificationsShade
                                } else {
                                    Overlays.QuickSettingsShade
                                }
                            val otherOpening =
                                transitions.lastOrNull { it.toContent == otherOverlay }
                            val otherRevealing =
                                otherOpening != null &&
                                    ((otherOpening.isUserInputOngoing &&
                                        otherOpening.progress >= 0.24f) ||
                                        (!otherOpening.isUserInputOngoing &&
                                            ((otherOpening as? TransitionState.Transition.ShowOrHideOverlay)
                                                ?.isEffectivelyShown ?: true)))
                            if (otherRevealing) {
                                revealLatched[0] = false
                                0f
                            } else {
                                1f + overP * 0.85f
                            }
                        }
                        else -> {
                            val wasShown = revealLatched[0]
                            lastTransitionRef[0] = ts
                            if (wasShown) 0f else -1f
                        }
                    }
                }
            }
        }
    }
}
