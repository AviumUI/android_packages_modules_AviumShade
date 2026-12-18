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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalView
import com.android.compose.animation.scene.ContentKey
import com.android.compose.animation.scene.SceneTransitionLayoutState
import com.android.compose.animation.scene.content.state.TransitionState
import com.android.compose.snapshot.ObserveReads
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.scene.shared.model.Scenes
import com.android.systemui.scene.ui.viewmodel.SceneTransitionBlurViewModel
import com.android.systemui.window.shared.model.BlurEffect
import kotlin.math.abs
import org.avium.motion.blur.AviumBlurFocusCurve
import org.avium.motion.blur.AviumBlurPresets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * Shared 120Hz state bridge driven by [AviumDualShadeWindowBlur] so window blur, both dual-shade
 * OverlayScrim instances, and the Home Status Bar delayed fade stay in 100% lockstep:
 * - Direct NotificationsShade <-> QuickSettingsShade switches keep blur, scale, and dark scrim
 *   completely rock-steady unchanged (zero dip, zero flash, zero double-scrim).
 * - Reversing upward mid-switch without lifting the finger smoothly clears blur & scrim following
 *   the finger and smoothly fades the Home Status Bar back in (zero snap to 0).
 */
internal object AviumDualShadeBackgroundBridge {
    private val activeDrivers = mutableIntStateOf(0)
    val isDriven: Boolean
        get() = activeDrivers.intValue > 0
    val scrimAlpha = mutableFloatStateOf(0f)
    val statusBarFadeAlpha = MutableStateFlow(1f)

    fun acquireDriver() {
        activeDrivers.intValue += 1
    }

    fun releaseDriver() {
        val next = (activeDrivers.intValue - 1).coerceAtLeast(0)
        activeDrivers.intValue = next
        if (next == 0) {
            scrimAlpha.floatValue = 0f
            statusBarFadeAlpha.value = 1f
        }
    }
}

private val STEADY_QS_IDLE_STATE =
    TransitionState.Idle(
        currentScene = Scenes.Gone,
        currentOverlays = setOf(Overlays.QuickSettingsShade),
    )

private data class DualShadeBgTargets(
    val dualShadeInvolved: Boolean,
    val targetRadius: Float,
    val targetScrim: Float,
    val targetStatusBarAlpha: Float,
    val instantClear: Boolean,
)

private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Dual-shade window background blur, shared scrim alpha, and delayed Home Status Bar fade driven
 * by a single 120Hz critically-damped chase spring decoupled from foreground button visibility.
 */
@Composable
internal fun AviumDualShadeWindowBlur(
    viewModel: SceneTransitionBlurViewModel,
    layoutState: SceneTransitionLayoutState,
    brightnessMirrorBlurProgress: Float,
) {
    val hostView = LocalView.current
    val brightnessMirrorProgressState = remember { mutableFloatStateOf(brightnessMirrorBlurProgress) }
    brightnessMirrorProgressState.floatValue = brightnessMirrorBlurProgress
    val chasingRadius = remember { mutableFloatStateOf(0f) }
    val cachedMaxRadius = remember { floatArrayOf(0f) }
    val cachedMinScale = remember { floatArrayOf(1f) }
    val isQsBlurChasing = remember { mutableStateOf(false) }
    val blurMidHideCaught = remember { booleanArrayOf(false) }
    val lastBlurTransitionRef = remember { arrayOfNulls<TransitionState.Transition>(1) }
    val prevWasIdleInDualShade = remember { booleanArrayOf(false) }
    val instantCleared = remember { booleanArrayOf(false) }

    // Track incoming transition of a dual-shade switch (Notif <-> QS) so we keep the background
    // rock-steady during forward switch, yet immediately release to smooth fade-out if the user
    // drags back up without lifting or cancels to Gone.
    val switchIncomingRef = remember { arrayOfNulls<TransitionState.Transition>(1) }
    val switchIncomingPeak = remember { floatArrayOf(0f) }
    val switchIncomingReversing = remember { booleanArrayOf(false) }

    fun isDualShadeOverlay(key: ContentKey?): Boolean =
        key == Overlays.QuickSettingsShade || key == Overlays.NotificationsShade

    fun readBgTargets(): DualShadeBgTargets {
        val ts = layoutState.transitionState
        val inDualShadeIdle =
            ts is TransitionState.Idle &&
                (Overlays.QuickSettingsShade in ts.currentOverlays ||
                    Overlays.NotificationsShade in ts.currentOverlays)
        val transitions = layoutState.currentTransitions
        val outgoing = transitions.lastOrNull { isDualShadeOverlay(it.fromContent) }
        val incoming = transitions.lastOrNull { isDualShadeOverlay(it.toContent) }
        val isDirectReplace =
            ts is TransitionState.Transition &&
                isDualShadeOverlay(ts.fromContent) &&
                isDualShadeOverlay(ts.toContent)
        val hasParallelSwitch =
            outgoing != null && incoming != null && outgoing.fromContent != incoming.toContent

        val dualShadeInvolved =
            isDirectReplace ||
                hasParallelSwitch ||
                outgoing != null ||
                incoming != null ||
                ts.isTransitioningFromOrTo(Overlays.QuickSettingsShade) ||
                ts.isTransitioningFromOrTo(Overlays.NotificationsShade) ||
                Overlays.QuickSettingsShade in ts.currentOverlays ||
                Overlays.NotificationsShade in ts.currentOverlays

        // Latch switch origin for the lifetime of `incoming` (even after `outgoing` finishes).
        if (hasParallelSwitch && incoming != null) {
            if (switchIncomingRef[0] !== incoming) {
                switchIncomingRef[0] = incoming
                switchIncomingPeak[0] = incoming.progress.coerceIn(0f, 1f)
                switchIncomingReversing[0] = false
            }
        } else if (ts is TransitionState.Idle || (incoming != null && switchIncomingRef[0] !== incoming)) {
            if (ts is TransitionState.Idle || !transitions.any { it === switchIncomingRef[0] }) {
                switchIncomingRef[0] = null
                switchIncomingPeak[0] = 0f
                switchIncomingReversing[0] = false
            }
        }

        // Detect instant Idle(in dualShade) -> Idle(empty) jump (e.g. Activity launch end).
        val jumpedFromIdleToEmpty =
            ts is TransitionState.Idle && !dualShadeInvolved && prevWasIdleInDualShade[0]
        if (ts is TransitionState.Idle) {
            prevWasIdleInDualShade[0] = inDualShadeIdle
            if (inDualShadeIdle) instantCleared[0] = false
        } else {
            prevWasIdleInDualShade[0] = false
            instantCleared[0] = false
        }
        if (jumpedFromIdleToEmpty) {
            instantCleared[0] = true
        }

        val rawBlur =
            viewModel.calculateBackgroundBlur(
                transitionState = ts,
                aodBlurRadius = viewModel.aodBlurRadius,
            ) ?: BlurEffect(0f, 1f)

        if (dualShadeInvolved && (cachedMaxRadius[0] <= 1f || inDualShadeIdle)) {
            if (inDualShadeIdle && rawBlur.radius > 1f) {
                cachedMaxRadius[0] = rawBlur.radius
                if (rawBlur.scale < 0.999f) {
                    cachedMinScale[0] = rawBlur.scale.coerceIn(0.85f, 1f)
                }
            } else if (cachedMaxRadius[0] <= 1f) {
                val steadyTarget =
                    viewModel.calculateBackgroundBlur(
                        transitionState = STEADY_QS_IDLE_STATE,
                        aodBlurRadius = 0f,
                    )
                if (steadyTarget != null && steadyTarget.radius > 1f) {
                    cachedMaxRadius[0] = steadyTarget.radius
                    if (steadyTarget.scale < 0.999f) {
                        cachedMinScale[0] = steadyTarget.scale.coerceIn(0.85f, 1f)
                    }
                }
            }
        }

        val maxRadius = if (cachedMaxRadius[0] > 1f) cachedMaxRadius[0] else rawBlur.radius

        if (ts is TransitionState.Idle) {
            lastBlurTransitionRef[0] = null
            blurMidHideCaught[0] = false
            val scrim = if (inDualShadeIdle) 1f else 0f
            val sbAlpha = if (inDualShadeIdle) 0f else 1f
            return DualShadeBgTargets(
                dualShadeInvolved = dualShadeInvolved,
                targetRadius = rawBlur.radius,
                targetScrim = scrim,
                targetStatusBarAlpha = sbAlpha,
                instantClear = instantCleared[0],
            )
        }

        if (isDirectReplace) {
            lastBlurTransitionRef[0] = ts as TransitionState.Transition
            blurMidHideCaught[0] = false
            return DualShadeBgTargets(
                dualShadeInvolved = true,
                targetRadius = maxRadius,
                targetScrim = 1f,
                targetStatusBarAlpha = 0f,
                instantClear = false,
            )
        }

        // Prioritize the incoming Show transition during a parallel switch or after outgoing ends.
        val activeTs = incoming ?: outgoing ?: (ts as TransitionState.Transition)
        val isSwitchIncoming = incoming != null && switchIncomingRef[0] === incoming

        if (isSwitchIncoming && incoming != null) {
            lastBlurTransitionRef[0] = incoming
            blurMidHideCaught[0] = false
            val p = incoming.progress.coerceIn(0f, 1f)
            val committedToOpen =
                (incoming as? TransitionState.Transition.ShowOrHideOverlay)?.isEffectivelyShown
                    ?: true

            if (incoming.isUserInputOngoing) {
                if (p > switchIncomingPeak[0]) {
                    switchIncomingPeak[0] = p
                }
                if (switchIncomingPeak[0] >= 0.08f && p < switchIncomingPeak[0] - 0.04f) {
                    switchIncomingReversing[0] = true
                } else if (
                    switchIncomingReversing[0] &&
                        (p >= 0.70f || p >= switchIncomingPeak[0] - 0.01f)
                ) {
                    switchIncomingReversing[0] = false
                }
                // Once the user reverses upward toward close without lifting their finger,
                // smoothly fade blur, scrim, and status bar following the finger instead of
                // keeping blur locked at 100%.
                return if (switchIncomingReversing[0]) {
                    val bgFrac = (p / 0.65f).coerceIn(0f, 1f)
                    val sbAlpha = 1f - smoothStep(0.12f, 0.34f, p)
                    DualShadeBgTargets(
                        dualShadeInvolved = true,
                        targetRadius = (maxRadius * bgFrac).coerceAtMost(maxRadius),
                        targetScrim = bgFrac,
                        targetStatusBarAlpha = sbAlpha,
                        instantClear = false,
                    )
                } else {
                    DualShadeBgTargets(
                        dualShadeInvolved = true,
                        targetRadius = maxRadius,
                        targetScrim = 1f,
                        targetStatusBarAlpha = 0f,
                        instantClear = false,
                    )
                }
            } else {
                // Released or programmatic switch:
                // - Committed open: keep background 100% rock-steady unchanged!
                // - Cancelled closed (!committedToOpen): immediately clear blur/scrim to 0
                //   and restore Home Status Bar smoothly during the 440ms hide settle window!
                return if (committedToOpen) {
                    DualShadeBgTargets(
                        dualShadeInvolved = true,
                        targetRadius = maxRadius,
                        targetScrim = 1f,
                        targetStatusBarAlpha = 0f,
                        instantClear = false,
                    )
                } else {
                    DualShadeBgTargets(
                        dualShadeInvolved = true,
                        targetRadius = viewModel.aodBlurRadius,
                        targetScrim = 0f,
                        targetStatusBarAlpha = 1f,
                        instantClear = false,
                    )
                }
            }
        }

        if (isDualShadeOverlay(activeTs.toContent)) {
            if (lastBlurTransitionRef[0] !== activeTs) {
                val prev = lastBlurTransitionRef[0]
                blurMidHideCaught[0] =
                    prev != null &&
                        (prev.fromContent == activeTs.toContent ||
                            prev.toContent == activeTs.toContent)
                lastBlurTransitionRef[0] = activeTs
            }
            val committedToOpen =
                (activeTs as? TransitionState.Transition.ShowOrHideOverlay)?.isEffectivelyShown
                    ?: true
            val p = activeTs.progress.coerceIn(0f, 1f)
            val resolvedMaxR =
                when {
                    cachedMaxRadius[0] > 1f -> cachedMaxRadius[0]
                    p > 0.005f -> rawBlur.radius / p
                    else -> rawBlur.radius
                }
            val (bgFrac, targetR, sbAlpha) =
                if (!activeTs.isUserInputOngoing) {
                    if (committedToOpen) {
                        Triple(1f, resolvedMaxR, 1f - smoothStep(0.12f, 0.34f, p))
                    } else {
                        Triple(0f, viewModel.aodBlurRadius, 1f - smoothStep(0.12f, 0.34f, p))
                    }
                } else if (blurMidHideCaught[0]) {
                    Triple(1f, resolvedMaxR, 0f)
                } else {
                    val frac = (p / 0.55f).coerceIn(0f, 1f)
                    val sb = 1f - smoothStep(0.12f, 0.34f, p)
                    Triple(frac, (resolvedMaxR * frac).coerceAtMost(resolvedMaxR), sb)
                }
            return DualShadeBgTargets(
                dualShadeInvolved = true,
                targetRadius = targetR,
                targetScrim = bgFrac,
                targetStatusBarAlpha = sbAlpha,
                instantClear = false,
            )
        }

        if (isDualShadeOverlay(activeTs.fromContent)) {
            lastBlurTransitionRef[0] = activeTs
            blurMidHideCaught[0] = false
            val stillShown =
                (activeTs as? TransitionState.Transition.ShowOrHideOverlay)?.isEffectivelyShown
                    ?: false
            val p = activeTs.progress.coerceIn(0f, 1f)
            val (bgFrac, targetR, sbAlpha) =
                if (!activeTs.isUserInputOngoing) {
                    if (stillShown) {
                        Triple(1f, maxRadius, 0f)
                    } else {
                        Triple(0f, viewModel.aodBlurRadius, smoothStep(0.28f, 0.60f, p))
                    }
                } else if (p <= 0.02f) {
                    Triple(1f, maxRadius, 0f)
                } else {
                    val frac = (1f - p / 0.65f).coerceIn(0f, 1f)
                    val sb = smoothStep(0.32f, 0.62f, p)
                    Triple(frac, (maxRadius * frac).coerceAtMost(maxRadius), sb)
                }
            return DualShadeBgTargets(
                dualShadeInvolved = true,
                targetRadius = targetR,
                targetScrim = bgFrac,
                targetStatusBarAlpha = sbAlpha,
                instantClear = false,
            )
        }

        lastBlurTransitionRef[0] = activeTs
        blurMidHideCaught[0] = false
        val anyOpen =
            Overlays.QuickSettingsShade in activeTs.currentOverlays ||
                Overlays.NotificationsShade in activeTs.currentOverlays
        return DualShadeBgTargets(
            dualShadeInvolved = dualShadeInvolved,
            targetRadius = rawBlur.radius,
            targetScrim = if (anyOpen) 1f else 0f,
            targetStatusBarAlpha = if (anyOpen) 0f else 1f,
            instantClear = false,
        )
    }

    DisposableEffect(Unit) {
        AviumDualShadeBackgroundBridge.acquireDriver()
        onDispose { AviumDualShadeBackgroundBridge.releaseDriver() }
    }

    LaunchedEffect(viewModel, layoutState) {
        var rPos = chasingRadius.floatValue
        var rVel = 0f
        var scrimPos = AviumDualShadeBackgroundBridge.scrimAlpha.floatValue
        var scrimVel = 0f
        var sbPos = AviumDualShadeBackgroundBridge.statusBarFadeAlpha.value
        var sbVel = 0f
        var lastNanos = 0L

        val blurIn = AviumBlurPresets.BLUR_IN
        val blurOut = AviumBlurPresets.BLUR_OUT
        val scrimIn = AviumBlurPresets.SCRIM_IN
        val scrimOut = AviumBlurPresets.SCRIM_OUT
        val sbSpec = AviumBlurPresets.STATUS_BAR

        fun publishStates() {
            chasingRadius.floatValue = rPos.coerceAtLeast(0f)
            AviumDualShadeBackgroundBridge.scrimAlpha.floatValue = scrimPos.coerceIn(0f, 1f)
            val clampedSb =
                when {
                    sbPos <= 0.004f -> 0f
                    sbPos >= 0.996f -> 1f
                    else -> sbPos
                }
            if (AviumDualShadeBackgroundBridge.statusBarFadeAlpha.value != clampedSb) {
                AviumDualShadeBackgroundBridge.statusBarFadeAlpha.value = clampedSb
            }
        }

        var frameRateAcquired = false
        fun setFrameRateActive(active: Boolean) {
            if (active == frameRateAcquired) return
            frameRateAcquired = active
            if (active) {
                AviumFrameTiming.acquireActiveFrameRate(hostView)
            } else {
                AviumFrameTiming.releaseActiveFrameRate(hostView)
            }
        }

        try {
            while (true) {
                val targets = readBgTargets()
                if (targets.instantClear) {
                    setFrameRateActive(false)
                    isQsBlurChasing.value = false
                    rPos = 0f
                    rVel = 0f
                    scrimPos = 0f
                    scrimVel = 0f
                    sbPos = 1f
                    sbVel = 0f
                    lastNanos = 0L
                    publishStates()
                    snapshotFlow { readBgTargets() }.first { it.dualShadeInvolved && !it.instantClear }
                    continue
                }

                val rSettled =
                    abs(targets.targetRadius - rPos) <= AviumBlurFocusCurve.RADIUS_POSITION_EPSILON_PX &&
                        abs(rVel) <= AviumBlurFocusCurve.RADIUS_VELOCITY_EPSILON_PX
                val scrimSettled =
                    abs(targets.targetScrim - scrimPos) <= AviumBlurFocusCurve.SCRIM_POSITION_EPSILON &&
                        abs(scrimVel) <= AviumBlurFocusCurve.SCRIM_VELOCITY_EPSILON
                val sbSettled = abs(targets.targetStatusBarAlpha - sbPos) <= 0.002f && abs(sbVel) <= 0.005f

                if (!targets.dualShadeInvolved && rPos <= 1.0f && scrimPos <= 0.005f && sbSettled) {
                    setFrameRateActive(false)
                    isQsBlurChasing.value = false
                    rPos = 0f
                    rVel = 0f
                    scrimPos = 0f
                    scrimVel = 0f
                    sbPos = targets.targetStatusBarAlpha
                    sbVel = 0f
                    lastNanos = 0L
                    publishStates()
                    snapshotFlow { readBgTargets() }.first {
                        it.dualShadeInvolved || abs(it.targetStatusBarAlpha - sbPos) > 0.002f
                    }
                    continue
                }

                if (rSettled && scrimSettled && sbSettled) {
                    setFrameRateActive(false)
                    if (!targets.dualShadeInvolved) {
                        isQsBlurChasing.value = false
                        rPos = 0f
                        rVel = 0f
                        scrimPos = 0f
                        scrimVel = 0f
                        sbPos = targets.targetStatusBarAlpha
                        sbVel = 0f
                        lastNanos = 0L
                        publishStates()
                        snapshotFlow { readBgTargets() }.first {
                            it.dualShadeInvolved || abs(it.targetStatusBarAlpha - sbPos) > 0.002f
                        }
                        continue
                    }
                    isQsBlurChasing.value = true
                    rPos = targets.targetRadius
                    rVel = 0f
                    scrimPos = targets.targetScrim
                    scrimVel = 0f
                    sbPos = targets.targetStatusBarAlpha
                    sbVel = 0f
                    lastNanos = 0L
                    publishStates()
                    snapshotFlow { readBgTargets() }.first { next ->
                        next.instantClear ||
                            !next.dualShadeInvolved ||
                            abs(next.targetRadius - rPos) > AviumBlurFocusCurve.RADIUS_POSITION_EPSILON_PX ||
                            abs(next.targetScrim - scrimPos) > AviumBlurFocusCurve.SCRIM_POSITION_EPSILON ||
                            abs(next.targetStatusBarAlpha - sbPos) > 0.002f
                    }
                    continue
                }

                setFrameRateActive(true)
                isQsBlurChasing.value = true
                withFrameNanos { frameNanos ->
                val live = readBgTargets()
                if (live.instantClear) {
                    isQsBlurChasing.value = false
                    rPos = 0f
                    rVel = 0f
                    scrimPos = 0f
                    scrimVel = 0f
                    sbPos = 1f
                    sbVel = 0f
                    lastNanos = 0L
                    publishStates()
                    return@withFrameNanos
                }
                val dt = AviumFrameTiming.frameDeltaSeconds(frameNanos, lastNanos, hostView)
                lastNanos = frameNanos

                val rSpec = if (live.targetRadius < rPos) blurOut else blurIn
                val sSpec = if (live.targetScrim < scrimPos) scrimOut else scrimIn

                val subSteps = AviumFrameTiming.subSteps(dt)
                val subDt = dt / subSteps
                repeat(subSteps) {
                    val rAcc = (live.targetRadius - rPos) * rSpec.stiffness - rVel * rSpec.damping
                    rVel += rAcc * subDt
                    rPos += rVel * subDt
                    if (live.targetRadius <= 0.01f && rPos <= 0f) {
                        rPos = 0f
                        rVel = 0f
                    }

                    val sAcc = (live.targetScrim - scrimPos) * sSpec.stiffness - scrimVel * sSpec.damping
                    scrimVel += sAcc * subDt
                    scrimPos += scrimVel * subDt
                    if (live.targetScrim <= 0.001f && scrimPos <= 0f) {
                        scrimPos = 0f
                        scrimVel = 0f
                    } else if (live.targetScrim >= 0.999f && scrimPos >= 1f) {
                        scrimPos = 1f
                        scrimVel = 0f
                    }

                    val sbAcc = (live.targetStatusBarAlpha - sbPos) * sbSpec.stiffness - sbVel * sbSpec.damping
                    sbVel += sbAcc * subDt
                    sbPos += sbVel * subDt
                }
                    publishStates()
                }
            }
        } finally {
            setFrameRateActive(false)
        }
    }

    val applyBlurBlock =
        remember(viewModel, layoutState) {
            {
                val transitionState = layoutState.transitionState
                val dualShadeInvolved =
                    transitionState.isTransitioningFromOrTo(Overlays.QuickSettingsShade) ||
                        transitionState.isTransitioningFromOrTo(Overlays.NotificationsShade) ||
                        Overlays.QuickSettingsShade in transitionState.currentOverlays ||
                        Overlays.NotificationsShade in transitionState.currentOverlays

                val instantDismiss =
                    transitionState is TransitionState.Idle &&
                        !dualShadeInvolved &&
                        (prevWasIdleInDualShade[0] || instantCleared[0])

                val baseBlurEffect =
                    if (!instantDismiss && (dualShadeInvolved || isQsBlurChasing.value)) {
                        val rawLinearR = chasingRadius.floatValue.coerceAtLeast(0f)
                        val maxR = cachedMaxRadius[0]
                        val r =
                            if (maxR > 1f) {
                                AviumBlurFocusCurve.mapWindowBlurRadius(
                                    linearRadiusPx = rawLinearR,
                                    maxRadiusPx = maxR,
                                    floorRadiusPx = viewModel.aodBlurRadius,
                                )
                            } else {
                                rawLinearR
                            }
                        val scale =
                            if (maxR <= 1f || r <= 0.5f) {
                                1f
                            } else {
                                val frac = (r / maxR).coerceIn(0f, 1f)
                                val minScale = cachedMinScale[0].coerceIn(0.85f, 1f)
                                1f - (1f - minScale) * frac
                            }
                        BlurEffect(
                            radius = r,
                            scale = scale,
                        )
                    } else {
                        viewModel.calculateBackgroundBlur(
                            transitionState = transitionState,
                            aodBlurRadius = viewModel.aodBlurRadius,
                        ) ?: BlurEffect(0f, 1f)
                    }

                val mirrorProgress = brightnessMirrorProgressState.floatValue
                val finalBlurRadius = baseBlurEffect.radius * mirrorProgress
                val finalScale = 1f + (baseBlurEffect.scale - 1f) * mirrorProgress

                viewModel.requestWindowBackgroundBlur(
                    transitionState = transitionState,
                    blurEffect = BlurEffect(finalBlurRadius, finalScale),
                )
            }
        }
    ObserveReads(applyBlurBlock)
}

/**
 * Legacy blur path counterpart (when DepthControllerCleanupFlag is disabled).
 */
@Composable
internal fun AviumLegacyChasingWindowBlur(
    blurViewModel: SceneTransitionBlurViewModel,
    state: SceneTransitionLayoutState,
) {
    val hostView = LocalView.current
    val chasingRadius = remember { mutableFloatStateOf(0f) }
    val chasingScale = remember { mutableFloatStateOf(1f) }
    val cachedLegacyMaxRadius = remember { floatArrayOf(0f) }
    val isQsBlurChasing = remember { mutableStateOf(false) }

    fun readTarget(): Pair<Boolean, BlurEffect?> {
        val ts = state.transitionState
        val qsInvolved =
            ts.isTransitioningFromOrTo(Overlays.QuickSettingsShade) ||
                Overlays.QuickSettingsShade in ts.currentOverlays
        val rawBlur = blurViewModel.computeLegacyBackgroundBlur(ts)
        val shapedBlur =
            if (
                rawBlur != null &&
                    ts is TransitionState.Transition &&
                    ts.toContent == Overlays.QuickSettingsShade
            ) {
                val p = ts.progress.coerceIn(0f, 1f)
                val maxRadius = if (p > 0.001f) rawBlur.radius / p else rawBlur.radius
                if (maxRadius > 1f) cachedLegacyMaxRadius[0] = maxRadius
                val shapedFraction = if (p >= 0.26f) 1f else (p / 0.30f).coerceIn(0f, 0.85f)
                BlurEffect(
                    radius = (maxRadius * shapedFraction).coerceAtMost(maxRadius),
                    scale = rawBlur.scale,
                )
            } else {
                if (rawBlur != null && rawBlur.radius > cachedLegacyMaxRadius[0]) {
                    cachedLegacyMaxRadius[0] = rawBlur.radius
                }
                rawBlur
            }
        return qsInvolved to shapedBlur
    }

    LaunchedEffect(blurViewModel, state) {
        var rPos = chasingRadius.floatValue
        var rVel = 0f
        var sPos = chasingScale.floatValue
        var sVel = 0f
        var lastNanos = 0L
        val legacySpec = AviumBlurPresets.LEGACY_BLUR

        while (true) {
            val (qsInvolved, targetBlur) = readTarget()
            if (targetBlur == null) {
                lastNanos = 0L
                snapshotFlow { readTarget() }.first { it.second != null }
                continue
            }

            if (!qsInvolved && rPos <= 1.0f) {
                // Exhaustive idle branch: whenever QS is not involved and our tail has cleared
                // (even if NotificationsShade / Lockscreen / Bouncer has non-zero blur), hand off
                // immediately to stock blur and suspend at 0% CPU until QS becomes involved again.
                isQsBlurChasing.value = false
                rPos = 0f
                rVel = 0f
                sPos = 1f
                sVel = 0f
                chasingRadius.floatValue = 0f
                chasingScale.floatValue = 1f
                lastNanos = 0L
                snapshotFlow { readTarget().first }.first { it }
                continue
            } else {
                isQsBlurChasing.value = true
                val settled =
                    abs(targetBlur.radius - rPos) <= AviumBlurFocusCurve.RADIUS_POSITION_EPSILON_PX &&
                        abs(rVel) <= AviumBlurFocusCurve.RADIUS_VELOCITY_EPSILON_PX &&
                        abs(targetBlur.scale - sPos) <= 0.0005f &&
                        abs(sVel) <= 0.001f
                if (settled) {
                    if (!qsInvolved) {
                        isQsBlurChasing.value = false
                        rPos = 0f
                        rVel = 0f
                        sPos = 1f
                        sVel = 0f
                        chasingRadius.floatValue = 0f
                        chasingScale.floatValue = 1f
                        lastNanos = 0L
                        snapshotFlow { readTarget().first }.first { it }
                        continue
                    }
                    rPos = targetBlur.radius
                    rVel = 0f
                    sPos = targetBlur.scale
                    sVel = 0f
                    chasingRadius.floatValue = rPos
                    chasingScale.floatValue = sPos
                    lastNanos = 0L
                    snapshotFlow { readTarget() }.first { (nextQs, b) ->
                        !nextQs ||
                            (b != null &&
                                (abs(b.radius - rPos) > 0.25f || abs(b.scale - sPos) > 0.0005f))
                    }
                    continue
                }

                withFrameNanos { frameNanos ->
                    val (_, liveTarget) = readTarget()
                    val tRadius = liveTarget?.radius ?: rPos
                    val tScale = liveTarget?.scale ?: sPos
                    val dt = AviumFrameTiming.frameDeltaSeconds(frameNanos, lastNanos, hostView)
                    lastNanos = frameNanos

                    val subSteps = AviumFrameTiming.subSteps(dt)
                    val subDt = dt / subSteps
                    repeat(subSteps) {
                        val rAcc = (tRadius - rPos) * legacySpec.stiffness - rVel * legacySpec.damping
                        rVel += rAcc * subDt
                        rPos += rVel * subDt
                        if (tRadius <= 0.01f && rPos <= 0f) {
                            rPos = 0f
                            rVel = 0f
                        }

                        val sAcc = (tScale - sPos) * legacySpec.stiffness - sVel * legacySpec.damping
                        sVel += sAcc * subDt
                        sPos += sVel * subDt
                    }
                    val rClamped = rPos.coerceAtLeast(0f)
                    chasingRadius.floatValue = rClamped
                    chasingScale.floatValue = sPos
                    if (!AviumDualShadeBackgroundBridge.isDriven) {
                        val sbFrac = if (tRadius > 1f) (1f - (rClamped / tRadius)).coerceIn(0f, 1f) else 1f
                        AviumDualShadeBackgroundBridge.statusBarFadeAlpha.value = sbFrac
                    }
                }
            }
        }
    }

    val applyLegacyBlurBlock =
        remember(blurViewModel, state) {
            {
                val ts = state.transitionState
                val qsInvolved =
                    ts.isTransitioningFromOrTo(Overlays.QuickSettingsShade) ||
                        Overlays.QuickSettingsShade in ts.currentOverlays
                if (qsInvolved || isQsBlurChasing.value) {
                    blurViewModel.requestWindowBackgroundBlur(
                        transitionState = ts,
                        blurEffect =
                            BlurEffect(
                                if (cachedLegacyMaxRadius[0] > 1f) {
                                    AviumBlurFocusCurve.mapWindowBlurRadius(
                                        chasingRadius.floatValue.coerceAtLeast(0f),
                                        cachedLegacyMaxRadius[0],
                                    )
                                } else {
                                    chasingRadius.floatValue.coerceAtLeast(0f)
                                },
                                chasingScale.floatValue,
                            ),
                    )
                } else {
                    blurViewModel.requestWindowBackgroundBlur(ts)
                }
            }
        }
    ObserveReads(applyLegacyBlurBlock)
}
