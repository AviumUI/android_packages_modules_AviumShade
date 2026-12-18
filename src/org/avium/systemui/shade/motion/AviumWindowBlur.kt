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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import com.android.compose.animation.scene.ContentKey
import com.android.compose.animation.scene.SceneTransitionLayoutState
import com.android.compose.animation.scene.content.state.TransitionState
import com.android.compose.snapshot.ObserveReads
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.scene.shared.model.Scenes
import com.android.systemui.scene.ui.viewmodel.SceneTransitionBlurViewModel
import com.android.systemui.window.shared.model.BlurEffect
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first

/**
 * Dual-shade window background blur with independent 120Hz critically-damped chase spring
 * decoupled from foreground button visibility:
 * - Background pushback scale is derived strictly in 1:1 lockstep from live `chasingRadius / maxRadius`
 *   so zoom reaches 1.000f smoothly right as blur clears (zero snap when SurfaceFlinger drops blur 1 -> 0).
 * - Instant Idle(in shade) -> Idle(empty) dismissals (e.g. Activity launch transition end) snap
 *   immediately to 0 instead of re-applying stale blur over the newly launched app window.
 */
@Composable
internal fun AviumDualShadeWindowBlur(
    viewModel: SceneTransitionBlurViewModel,
    layoutState: SceneTransitionLayoutState,
    brightnessMirrorBlurProgress: Float,
) {
    val chasingRadius = remember { mutableFloatStateOf(0f) }
    val cachedMaxRadius = remember { floatArrayOf(0f) }
    val cachedMinScale = remember { floatArrayOf(1f) }
    val isQsBlurChasing = remember { mutableStateOf(false) }
    val blurMidHideCaught = remember { booleanArrayOf(false) }
    val lastBlurTransitionRef = remember { arrayOfNulls<TransitionState.Transition>(1) }
    val prevWasIdleInDualShade = remember { booleanArrayOf(false) }
    val instantCleared = remember { booleanArrayOf(false) }

    fun isDualShadeOverlay(key: ContentKey?): Boolean =
        key == Overlays.QuickSettingsShade || key == Overlays.NotificationsShade

    fun syncedScaleForRadius(radius: Float): Float {
        val maxR = cachedMaxRadius[0]
        if (maxR <= 1f || radius <= 0.5f) return 1f
        val frac = (radius / maxR).coerceIn(0f, 1f)
        val minScale = cachedMinScale[0].coerceIn(0.85f, 1f)
        return 1f - (1f - minScale) * frac
    }

    fun readQsBlurTarget(): Triple<Boolean, Float, Boolean> {
        val ts = layoutState.transitionState
        val inDualShadeIdle =
            ts is TransitionState.Idle &&
                (Overlays.QuickSettingsShade in ts.currentOverlays ||
                    Overlays.NotificationsShade in ts.currentOverlays)
        val dualShadeInvolved =
            ts.isTransitioningFromOrTo(Overlays.QuickSettingsShade) ||
                ts.isTransitioningFromOrTo(Overlays.NotificationsShade) ||
                Overlays.QuickSettingsShade in ts.currentOverlays ||
                Overlays.NotificationsShade in ts.currentOverlays

        // Detect instant Idle(in dualShade) -> Idle(empty) jump (e.g. ActivityTransitionAnimator
        // ending and synchronously clearing shade blur in onActivityTransitionAnimationEnd).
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

        // Read exact steady-state dual-shade target blur/scale directly from ViewModel so
        // pulling down from an already-blurred Lockscreen never overshoots via `radius / progress`.
        if (dualShadeInvolved) {
            val steadyTarget =
                viewModel.calculateBackgroundBlur(
                    transitionState =
                        TransitionState.Idle(
                            currentScene = Scenes.Gone,
                            currentOverlays = setOf(Overlays.QuickSettingsShade),
                        ),
                    aodBlurRadius = 0f,
                )
            if (steadyTarget != null && steadyTarget.radius > 1f) {
                cachedMaxRadius[0] = steadyTarget.radius
                if (steadyTarget.scale < 0.999f) {
                    cachedMinScale[0] = steadyTarget.scale.coerceIn(0.85f, 1f)
                }
            } else if (inDualShadeIdle && rawBlur.radius > 1f) {
                cachedMaxRadius[0] = rawBlur.radius
                if (rawBlur.scale < 0.999f) {
                    cachedMinScale[0] = rawBlur.scale.coerceIn(0.85f, 1f)
                }
            }
        }

        val targetRadius =
            when {
                ts is TransitionState.Idle -> {
                    lastBlurTransitionRef[0] = null
                    blurMidHideCaught[0] = false
                    rawBlur.radius
                }
                ts is TransitionState.Transition &&
                    isDualShadeOverlay(ts.fromContent) &&
                    isDualShadeOverlay(ts.toContent) -> {
                    lastBlurTransitionRef[0] = ts
                    blurMidHideCaught[0] = false
                    if (cachedMaxRadius[0] > 1f) cachedMaxRadius[0] else rawBlur.radius
                }
                ts is TransitionState.Transition && isDualShadeOverlay(ts.toContent) -> {
                    if (lastBlurTransitionRef[0] !== ts) {
                        val prev = lastBlurTransitionRef[0]
                        blurMidHideCaught[0] =
                            prev != null &&
                                (prev.fromContent == ts.toContent ||
                                    prev.toContent == ts.toContent)
                        lastBlurTransitionRef[0] = ts
                    }
                    val committedToOpen =
                        (ts as? TransitionState.Transition.ShowOrHideOverlay)?.isEffectivelyShown
                            ?: true
                    val p = ts.progress.coerceIn(0f, 1f)
                    val maxRadius =
                        when {
                            cachedMaxRadius[0] > 1f -> cachedMaxRadius[0]
                            p > 0.005f -> rawBlur.radius / p
                            else -> rawBlur.radius
                        }
                    if (!ts.isUserInputOngoing) {
                        if (committedToOpen) maxRadius else viewModel.aodBlurRadius
                    } else if (blurMidHideCaught[0]) {
                        maxRadius
                    } else {
                        val frac = (p / 0.55f).coerceIn(0f, 1f)
                        (maxRadius * frac).coerceAtMost(maxRadius)
                    }
                }
                ts is TransitionState.Transition && isDualShadeOverlay(ts.fromContent) -> {
                    lastBlurTransitionRef[0] = ts
                    blurMidHideCaught[0] = false
                    val stillShown =
                        (ts as? TransitionState.Transition.ShowOrHideOverlay)?.isEffectivelyShown
                            ?: false
                    val p = ts.progress.coerceIn(0f, 1f)
                    val maxRadius =
                        if (cachedMaxRadius[0] > 1f) cachedMaxRadius[0] else rawBlur.radius
                    if (!ts.isUserInputOngoing) {
                        if (stillShown) maxRadius else viewModel.aodBlurRadius
                    } else if (p <= 0.02f) {
                        maxRadius
                    } else {
                        val frac = (1f - p / 0.65f).coerceIn(0f, 1f)
                        (maxRadius * frac).coerceAtMost(maxRadius)
                    }
                }
                else -> {
                    if (ts is TransitionState.Transition) {
                        lastBlurTransitionRef[0] = ts
                    }
                    blurMidHideCaught[0] = false
                    rawBlur.radius
                }
            }
        return Triple(dualShadeInvolved, targetRadius, instantCleared[0])
    }

    LaunchedEffect(viewModel, layoutState) {
        var rPos = chasingRadius.floatValue
        var rVel = 0f
        var lastNanos = 0L
        val kIn = 72f
        val cIn = 2f * 0.98f * sqrt(kIn)
        val kOut = 125f
        val cOut = 2f * 0.96f * sqrt(kOut)

        while (true) {
            val (qsInvolved, targetRadius, shouldSnapZero) = readQsBlurTarget()
            if (shouldSnapZero || (!qsInvolved && rPos <= 0.5f)) {
                isQsBlurChasing.value = false
                rPos = 0f
                rVel = 0f
                chasingRadius.floatValue = 0f
                lastNanos = 0L
                snapshotFlow { readQsBlurTarget().first }.first { it }
                continue
            } else {
                isQsBlurChasing.value = true
                val settled = abs(targetRadius - rPos) <= 0.25f && abs(rVel) <= 0.5f
                if (settled) {
                    if (!qsInvolved) {
                        isQsBlurChasing.value = false
                        rPos = 0f
                        rVel = 0f
                        chasingRadius.floatValue = 0f
                        lastNanos = 0L
                        snapshotFlow { readQsBlurTarget().first }.first { it }
                        continue
                    }
                    rPos = targetRadius
                    rVel = 0f
                    chasingRadius.floatValue = rPos
                    lastNanos = 0L
                    snapshotFlow { readQsBlurTarget() }.first { (nextQs, nextR, snap) ->
                        snap || !nextQs || abs(nextR - rPos) > 0.25f
                    }
                    continue
                }

                withFrameNanos { frameNanos ->
                    val (_, liveTargetR, liveSnap) = readQsBlurTarget()
                    if (liveSnap) {
                        isQsBlurChasing.value = false
                        rPos = 0f
                        rVel = 0f
                        chasingRadius.floatValue = 0f
                        lastNanos = 0L
                        return@withFrameNanos
                    }
                    val dt =
                        if (lastNanos == 0L) 1f / 120f
                        else ((frameNanos - lastNanos) * 1e-9f).coerceIn(0.001f, 0.032f)
                    lastNanos = frameNanos

                    val isClearing = liveTargetR < rPos
                    val k = if (isClearing) kOut else kIn
                    val c = if (isClearing) cOut else cIn
                    val subDt = dt * 0.5f
                    repeat(2) {
                        val rAcc = (liveTargetR - rPos) * k - rVel * c
                        rVel += rAcc * subDt
                        rPos += rVel * subDt
                    }
                    chasingRadius.floatValue = rPos.coerceAtLeast(0f)
                }
            }
        }
    }

    ObserveReads {
        val transitionState = layoutState.transitionState
        val dualShadeInvolved =
            transitionState.isTransitioningFromOrTo(Overlays.QuickSettingsShade) ||
                transitionState.isTransitioningFromOrTo(Overlays.NotificationsShade) ||
                Overlays.QuickSettingsShade in transitionState.currentOverlays ||
                Overlays.NotificationsShade in transitionState.currentOverlays

        // Synchronous guard: if Activity launch transition just dismissed the shade directly
        // from Idle(in shade) -> Idle(empty), hand off immediately to stock 0 blur on frame 0
        // without waiting for LaunchedEffect to tick!
        val instantDismiss =
            transitionState is TransitionState.Idle &&
                !dualShadeInvolved &&
                (prevWasIdleInDualShade[0] || instantCleared[0])

        val baseBlurEffect =
            if (!instantDismiss && (dualShadeInvolved || isQsBlurChasing.value)) {
                val r = chasingRadius.floatValue.coerceAtLeast(0f)
                BlurEffect(
                    radius = r,
                    scale = syncedScaleForRadius(r),
                )
            } else {
                viewModel.calculateBackgroundBlur(
                    transitionState = transitionState,
                    aodBlurRadius = viewModel.aodBlurRadius,
                ) ?: BlurEffect(0f, 1f)
            }

        val finalBlurRadius = baseBlurEffect.radius * brightnessMirrorBlurProgress
        val finalScale = 1f + (baseBlurEffect.scale - 1f) * brightnessMirrorBlurProgress

        viewModel.requestWindowBackgroundBlur(
            transitionState = transitionState,
            blurEffect = BlurEffect(finalBlurRadius, finalScale),
        )
    }
}

/**
 * Legacy blur path counterpart (when DepthControllerCleanupFlag is disabled).
 */
@Composable
internal fun AviumLegacyChasingWindowBlur(
    blurViewModel: SceneTransitionBlurViewModel,
    state: SceneTransitionLayoutState,
) {
    val chasingRadius = remember { mutableFloatStateOf(0f) }
    val chasingScale = remember { mutableFloatStateOf(1f) }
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
                val shapedFraction = if (p >= 0.26f) 1f else (p / 0.30f).coerceIn(0f, 0.85f)
                BlurEffect(
                    radius = (maxRadius * shapedFraction).coerceAtMost(maxRadius),
                    scale = rawBlur.scale,
                )
            } else {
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
        val k = 135f
        val c = 2f * 0.96f * sqrt(k)

        while (true) {
            val (qsInvolved, targetBlur) = readTarget()
            if (targetBlur == null) {
                lastNanos = 0L
                snapshotFlow { readTarget() }.first { it.second != null }
                continue
            }

            if (!qsInvolved && rPos <= 0.5f) {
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
                    abs(targetBlur.radius - rPos) <= 0.25f &&
                        abs(rVel) <= 0.5f &&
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
                    val dt =
                        if (lastNanos == 0L) 1f / 120f
                        else ((frameNanos - lastNanos) * 1e-9f).coerceIn(0.001f, 0.032f)
                    lastNanos = frameNanos

                    val subDt = dt * 0.5f
                    repeat(2) {
                        val rAcc = (tRadius - rPos) * k - rVel * c
                        rVel += rAcc * subDt
                        rPos += rVel * subDt

                        val sAcc = (tScale - sPos) * k - sVel * c
                        sVel += sAcc * subDt
                        sPos += sVel * subDt
                    }
                    chasingRadius.floatValue = rPos.coerceAtLeast(0f)
                    chasingScale.floatValue = sPos
                }
            }
        }
    }

    ObserveReads {
        val ts = state.transitionState
        val qsInvolved =
            ts.isTransitioningFromOrTo(Overlays.QuickSettingsShade) ||
                Overlays.QuickSettingsShade in ts.currentOverlays
        if (qsInvolved || isQsBlurChasing.value) {
            blurViewModel.requestWindowBackgroundBlur(
                transitionState = ts,
                blurEffect =
                    BlurEffect(
                        chasingRadius.floatValue.coerceAtLeast(0f),
                        chasingScale.floatValue,
                    ),
            )
        } else {
            blurViewModel.requestWindowBackgroundBlur(ts)
        }
    }
}
