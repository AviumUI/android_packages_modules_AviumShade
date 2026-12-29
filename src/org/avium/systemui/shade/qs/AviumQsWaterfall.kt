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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalView
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first
import org.avium.systemui.shade.motion.AviumFrameTiming

/**
 * Shared 120Hz ColorOS-inspired per-row waterfall spring parameters & equations used identically
 * by both Control Center (Compose rows) and Notification Shade (Compose chrome + NSSL cards).
 */
internal object AviumWaterfallPhysics {
    const val MAX_ROW_INDEX = 8

    fun entryTravelFor(r: Int): Float = if (r == 0) 48f else 110f

    fun stretchFor(r: Int): Float = 26f + r * 18f + r * r * 1.4f

    fun enterDelayFor(r: Int): Long = r.coerceIn(0, MAX_ROW_INDEX) * 14_000_000L

    fun exitDelayFor(r: Int): Long = r.coerceIn(0, MAX_ROW_INDEX) * 8_000_000L

    fun recoilStiffnessFor(r: Int): Float =
        when (r) {
            0 -> 215f
            1 -> 185f
            2 -> 158f
            3 -> 135f
            4 -> 115f
            5 -> 98f
            6 -> 84f
            7 -> 74f
            else -> 66f
        }

    fun targetY(raw: Float, r: Int): Float {
        val travel = entryTravelFor(r)
        if (raw <= 0.001f) {
            return -travel
        }
        if (raw >= 1f) {
            val over = raw - 1f
            val resistanceScale = 1.35f
            val damped = resistanceScale * (1f - exp(-over / resistanceScale))
            return damped * stretchFor(r)
        }
        val liftFraction = (1f - raw).coerceIn(0f, 1f)
        return -liftFraction * (travel + r * 14f)
    }

    fun targetAlpha(raw: Float): Float = if (raw <= 0.001f) 0f else 1f

    fun smoothStepAlpha(rawAlpha: Float): Float {
        val a = ((rawAlpha - 0.05f) / 0.95f).coerceIn(0f, 1f)
        return a * a * (3f - 2f * a)
    }

    fun isSettled(
        y: Float,
        yVel: Float,
        targetY: Float,
        a: Float,
        aVel: Float,
        targetA: Float,
        s: Float,
        sVel: Float,
        targetS: Float,
    ): Boolean {
        val ySettled = abs(targetY - y) <= 0.08f && abs(yVel) <= 0.25f
        val aSettled = abs(targetA - a) <= 0.001f && abs(aVel) <= 0.005f
        val sSettled = abs(targetS - s) <= 0.0008f && abs(sVel) <= 0.004f
        return ySettled && aSettled && sSettled
    }
}

/**
 * ColorOS 17-inspired independent per-row real-time spring physics:
 * Uses a continuous `withFrameNanos` damped harmonic oscillator (never cancelled by high-frequency
 * touch updates!) that parks at 0% CPU via `snapshotFlow.first` once settled.
 */
internal class AviumWaterfallRowState(
    val yDpPos: androidx.compose.runtime.MutableFloatState,
    val alphaPos: androidx.compose.runtime.MutableFloatState,
    val scalePos: androidx.compose.runtime.MutableFloatState,
    val progressProvider: () -> Float,
    val rowIndexProvider: () -> Int,
    val minScaleProvider: () -> Float,
)

@Composable
internal fun rememberAviumWaterfallRowState(
    rowIndex: Int,
    progressProvider: () -> Float,
    minScale: Float = 0.80f,
    isActiveProvider: () -> Boolean = { true },
): AviumWaterfallRowState {
    val currentRowIndex by rememberUpdatedState(rowIndex.coerceIn(0, AviumWaterfallPhysics.MAX_ROW_INDEX))
    val currentMinScale by rememberUpdatedState(minScale)
    val currentIsActive by rememberUpdatedState(isActiveProvider)

    val initialRow = rowIndex.coerceIn(0, AviumWaterfallPhysics.MAX_ROW_INDEX)
    val initialRaw = remember { progressProvider() }
    val initialY = remember { AviumWaterfallPhysics.targetY(initialRaw, initialRow) }
    val initialA = remember { AviumWaterfallPhysics.targetAlpha(initialRaw) }
    val hostView = LocalView.current
    val yDpPos = remember { mutableFloatStateOf(initialY) }
    val alphaPos = remember { mutableFloatStateOf(initialA) }
    val scalePos = remember { mutableFloatStateOf(if (initialA > 0.5f) 1f else minScale) }

    LaunchedEffect(progressProvider) {
        var y = yDpPos.floatValue
        var yVel = 0f
        var a = alphaPos.floatValue
        var aVel = 0f
        var s = scalePos.floatValue
        var sVel = 0f
        var lastNanos = 0L
        var prevVisible = a > 0.5f
        var launchAfterNanos = 0L
        var frameRateAcquired = false

        fun setFrameRateActive(active: Boolean) {
            if (active == frameRateAcquired) return
            frameRateAcquired = active
            if (active) AviumFrameTiming.acquireActiveFrameRate(hostView)
            else AviumFrameTiming.releaseActiveFrameRate(hostView)
        }

        try {
            while (true) {
                if (!currentIsActive()) {
                    setFrameRateActive(false)
                    val curRaw = progressProvider()
                    val rOff = currentRowIndex
                    val msOff = currentMinScale
                    val offY = AviumWaterfallPhysics.targetY(curRaw, rOff)
                    val offA = AviumWaterfallPhysics.targetAlpha(curRaw)
                    val offS = if (offA > 0.5f) 1f else msOff
                    y = offY
                    yVel = 0f
                    a = offA
                    aVel = 0f
                    s = offS
                    sVel = 0f
                    prevVisible = offA > 0.5f
                    launchAfterNanos = 0L
                    lastNanos = 0L
                    if (yDpPos.floatValue != offY) yDpPos.floatValue = offY
                    if (alphaPos.floatValue != offA) alphaPos.floatValue = offA
                    if (scalePos.floatValue != offS) scalePos.floatValue = offS
                    snapshotFlow {
                        if (currentIsActive()) {
                            true
                        } else {
                            val pNow = progressProvider()
                            val nowVis = AviumWaterfallPhysics.targetAlpha(pNow) > 0.5f
                            nowVis != prevVisible
                        }
                    }.first { it }
                    if (currentIsActive()) {
                        val wakeRaw = progressProvider()
                        val rWake = currentRowIndex
                        val msWake = currentMinScale
                        val wakeY = AviumWaterfallPhysics.targetY(wakeRaw, rWake)
                        val wakeA = AviumWaterfallPhysics.targetAlpha(wakeRaw)
                        val wakeS = if (wakeA > 0.5f) 1f else msWake
                        y = wakeY
                        yVel = 0f
                        a = wakeA
                        aVel = 0f
                        s = wakeS
                        sVel = 0f
                        prevVisible = wakeA > 0.5f
                        launchAfterNanos = 0L
                        lastNanos = 0L
                        if (yDpPos.floatValue != wakeY) yDpPos.floatValue = wakeY
                        if (alphaPos.floatValue != wakeA) alphaPos.floatValue = wakeA
                        if (scalePos.floatValue != wakeS) scalePos.floatValue = wakeS
                    }
                    continue
                }
                val r = currentRowIndex
                val ms = currentMinScale
                val entryTravelDp = AviumWaterfallPhysics.entryTravelFor(r)
                val rawTarget = progressProvider()
                if (rawTarget < -0.5f) {
                    setFrameRateActive(false)
                    y = -entryTravelDp
                    yVel = 0f
                    a = 0f
                    aVel = 0f
                    s = ms
                    sVel = 0f
                    prevVisible = false
                    launchAfterNanos = 0L
                    if (yDpPos.floatValue != y) yDpPos.floatValue = y
                    if (alphaPos.floatValue != 0f) alphaPos.floatValue = 0f
                    if (scalePos.floatValue != ms) scalePos.floatValue = ms
                    lastNanos = 0L
                    snapshotFlow { !currentIsActive() || progressProvider() >= -0.5f }.first { it }
                    val freshR = currentRowIndex
                    val freshMs = currentMinScale
                    y = -AviumWaterfallPhysics.entryTravelFor(freshR)
                    s = freshMs
                    yDpPos.floatValue = y
                    scalePos.floatValue = s
                    continue
                }

                val tY = AviumWaterfallPhysics.targetY(rawTarget, r)
                val tA = AviumWaterfallPhysics.targetAlpha(rawTarget)
                val tS = if (tA > 0.5f) 1f else ms
                if (
                    AviumWaterfallPhysics.isSettled(y, yVel, tY, a, aVel, tA, s, sVel, tS) &&
                        launchAfterNanos == 0L
                ) {
                    setFrameRateActive(false)
                    if (y != tY) {
                        y = tY
                        yDpPos.floatValue = y
                    }
                    if (a != tA) {
                        a = tA
                        alphaPos.floatValue = a
                    }
                    if (s != tS) {
                        s = tS
                        scalePos.floatValue = s
                    }
                    yVel = 0f
                    aVel = 0f
                    sVel = 0f
                    prevVisible = tA > 0.5f
                    lastNanos = 0L
                    snapshotFlow {
                        if (!currentIsActive()) {
                            true
                        } else {
                            val nextRaw = progressProvider()
                            if (nextRaw < -0.5f) {
                                true
                            } else {
                                val nr = currentRowIndex
                                val nY = AviumWaterfallPhysics.targetY(nextRaw, nr)
                                val nA = AviumWaterfallPhysics.targetAlpha(nextRaw)
                                val nS = if (nA > 0.5f) 1f else currentMinScale
                                abs(nY - y) > 0.08f || abs(nA - a) > 0.001f || abs(nS - s) > 0.0008f
                            }
                        }
                    }.first { it }
                    continue
                }

                setFrameRateActive(true)
                withFrameNanos { frameNanos ->
                val liveR = currentRowIndex
                val liveMs = currentMinScale
                val liveTravel = AviumWaterfallPhysics.entryTravelFor(liveR)
                val frameRaw = progressProvider()
                if (frameRaw < -0.5f) {
                    y = -liveTravel
                    yVel = 0f
                    a = 0f
                    aVel = 0f
                    s = liveMs
                    sVel = 0f
                    prevVisible = false
                    launchAfterNanos = 0L
                    yDpPos.floatValue = y
                    alphaPos.floatValue = 0f
                    scalePos.floatValue = liveMs
                    lastNanos = 0L
                    return@withFrameNanos
                }

                val liveY = AviumWaterfallPhysics.targetY(frameRaw, liveR)
                val liveA = AviumWaterfallPhysics.targetAlpha(frameRaw)
                val nowVisible = liveA > 0.5f
                if (nowVisible != prevVisible) {
                    prevVisible = nowVisible
                    val baseDelayNs =
                        if (nowVisible) AviumWaterfallPhysics.enterDelayFor(liveR)
                        else AviumWaterfallPhysics.exitDelayFor(liveR)
                    // Scale stagger proportionally during mid-air reversals so trailing rows still
                    // near 0.95 (on close) or 0.05 (on re-open) never jump to 0ms and overtake upper rows.
                    val progressFactor = if (nowVisible) (1f - a).coerceIn(0f, 1f) else a.coerceIn(0f, 1f)
                    val delayNs =
                        if (progressFactor < 0.30f) 0L
                        else (baseDelayNs * progressFactor).toLong()
                    launchAfterNanos = if (delayNs > 0L) frameNanos + delayNs else 0L
                }

                val dt = AviumFrameTiming.frameDeltaSeconds(frameNanos, lastNanos, hostView)
                lastNanos = frameNanos

                if (launchAfterNanos > 0L) {
                    if (frameNanos < launchAfterNanos) {
                        return@withFrameNanos
                    } else {
                        launchAfterNanos = 0L
                    }
                }

                val liveS = if (nowVisible) 1f else liveMs
                val isDismissing = !nowVisible
                val isMovingUp = liveY < y
                val whipDownStiffness = (310f - liveR * 8f).coerceAtLeast(250f)
                val recoilStiffness = AviumWaterfallPhysics.recoilStiffnessFor(liveR)
                val dismissYStiffness = (230f - liveR * 10f).coerceAtLeast(165f)
                val scaleInStiffness = (300f - liveR * 8f).coerceAtLeast(240f)
                val scaleOutStiffness = (245f - liveR * 8f).coerceAtLeast(185f)
                val alphaInStiffness = (320f - liveR * 10f).coerceAtLeast(240f)
                val alphaOutStiffness = (285f - liveR * 10f).coerceAtLeast(215f)

                val ky =
                    when {
                        isDismissing -> dismissYStiffness
                        isMovingUp -> recoilStiffness
                        else -> whipDownStiffness
                    }
                val zetaY =
                    when {
                        isDismissing -> 0.92f
                        isMovingUp -> 0.85f
                        else -> 0.69f
                    }
                val cy = 2f * zetaY * sqrt(ky)

                val ks = if (isDismissing) scaleOutStiffness else scaleInStiffness
                val zetaS = if (isDismissing) 0.94f else 0.76f
                val cs = 2f * zetaS * sqrt(ks)

                val ka = if (liveA < a) alphaOutStiffness else alphaInStiffness
                val ca = 2f * 0.98f * sqrt(ka)

                val subSteps = AviumFrameTiming.subSteps(dt)
                val subDt = dt / subSteps
                repeat(subSteps) {
                    val yAcc = (liveY - y) * ky - yVel * cy
                    yVel += yAcc * subDt
                    y += yVel * subDt

                    val sAcc = (liveS - s) * ks - sVel * cs
                    sVel += sAcc * subDt
                    s += sVel * subDt

                    val aAcc = (liveA - a) * ka - aVel * ca
                    aVel += aAcc * subDt
                    a += aVel * subDt
                }
                    yDpPos.floatValue = y
                    scalePos.floatValue = s.coerceIn(liveMs * 0.92f, 1.04f)
                    alphaPos.floatValue = a.coerceIn(0f, 1f)
                }
            }
        } finally {
            setFrameRateActive(false)
        }
    }

    return remember(progressProvider) {
        AviumWaterfallRowState(
            yDpPos = yDpPos,
            alphaPos = alphaPos,
            scalePos = scalePos,
            progressProvider = progressProvider,
            rowIndexProvider = { currentRowIndex },
            minScaleProvider = { currentMinScale },
        )
    }
}

internal fun Modifier.applyAviumWaterfallState(state: AviumWaterfallRowState): Modifier =
    this.graphicsLayer {
        compositingStrategy = CompositingStrategy.ModulateAlpha
        transformOrigin = TransformOrigin.Center
        val rawNow = state.progressProvider()
        if (rawNow < -0.5f) {
            val ms = state.minScaleProvider()
            scaleX = ms
            scaleY = ms
            translationY = -AviumWaterfallPhysics.entryTravelFor(state.rowIndexProvider()).dp.toPx()
            alpha = 0f
        } else {
            val sc = state.scalePos.floatValue
            scaleX = sc
            scaleY = sc
            translationY = state.yDpPos.floatValue.dp.toPx()
            alpha = AviumWaterfallPhysics.smoothStepAlpha(state.alphaPos.floatValue)
        }
    }

@Composable
internal fun Modifier.aviumQsWaterfallRow(
    rowIndex: Int,
    progressProvider: (() -> Float)?,
    minScale: Float = 0.80f,
): Modifier {
    if (progressProvider == null) return this
    val state = rememberAviumWaterfallRowState(rowIndex, progressProvider, minScale)
    return this.applyAviumWaterfallState(state)
}

/**
 * Stationary gentle scale + fade motion for the bottom Notification Shade Clear-All 'X'
 * button: scales 0.86 -> 1.0 with fade-in on reveal, 1.0 -> 0.86 with fade-out on hide,
 * and stays completely anchored (zero translationY, zero over-pull bounce) during finger
 * drags and rubber-band over-pull.
 */
@Composable
internal fun Modifier.aviumClearAllFadeScale(
    progressProvider: (() -> Float)?,
): Modifier {
    if (progressProvider == null) return this
    val minScale = 0.86f
    val initialRaw = remember { progressProvider() }
    val initialVisible = initialRaw > 0.001f
    val hostView = LocalView.current
    val alphaPos = remember { mutableFloatStateOf(if (initialVisible) 1f else 0f) }
    val scalePos = remember { mutableFloatStateOf(if (initialVisible) 1f else minScale) }

    LaunchedEffect(progressProvider) {
        var a = alphaPos.floatValue
        var aVel = 0f
        var s = scalePos.floatValue
        var sVel = 0f
        var lastNanos = 0L

        var frameRateAcquired = false
        fun setFrameRateActive(active: Boolean) {
            if (active == frameRateAcquired) return
            frameRateAcquired = active
            if (active) AviumFrameTiming.acquireActiveFrameRate(hostView)
            else AviumFrameTiming.releaseActiveFrameRate(hostView)
        }

        try {
            while (true) {
                val rawTarget = progressProvider()
                if (rawTarget < -0.5f) {
                    setFrameRateActive(false)
                    a = 0f
                    aVel = 0f
                    s = minScale
                    sVel = 0f
                    if (alphaPos.floatValue != 0f) alphaPos.floatValue = 0f
                    if (scalePos.floatValue != minScale) scalePos.floatValue = minScale
                    lastNanos = 0L
                    snapshotFlow { progressProvider() }.first { it >= -0.5f }
                    continue
                }

                val visible = rawTarget > 0.001f
                val tA = if (visible) 1f else 0f
                val tS = if (visible) 1f else minScale
                val settled =
                    abs(tA - a) <= 0.001f &&
                        abs(aVel) <= 0.005f &&
                        abs(tS - s) <= 0.0008f &&
                        abs(sVel) <= 0.004f
                if (settled) {
                    setFrameRateActive(false)
                    if (a != tA || s != tS) {
                        a = tA
                        s = tS
                        alphaPos.floatValue = a
                        scalePos.floatValue = s
                    }
                    aVel = 0f
                    sVel = 0f
                    lastNanos = 0L
                    snapshotFlow {
                        val r = progressProvider()
                        when {
                            r < -0.5f -> -1
                            r > 0.001f -> 1
                            else -> 0
                        }
                    }.first { state -> state != (if (visible) 1 else 0) }
                    continue
                }

                setFrameRateActive(true)
                withFrameNanos { frameNanos ->
                val dt = AviumFrameTiming.frameDeltaSeconds(frameNanos, lastNanos, hostView)
                lastNanos = frameNanos

                val rNow = progressProvider()
                if (rNow < -0.5f) {
                    a = 0f
                    aVel = 0f
                    s = minScale
                    sVel = 0f
                    alphaPos.floatValue = 0f
                    scalePos.floatValue = minScale
                    return@withFrameNanos
                }
                val nowVisible = rNow > 0.001f
                val targetA = if (nowVisible) 1f else 0f
                val targetS = if (nowVisible) 1f else minScale
                val kA = if (nowVisible) 230f else 420f
                val cA = 2f * 0.98f * sqrt(kA)
                val kS = if (nowVisible) 240f else 380f
                val cS = 2f * 0.96f * sqrt(kS)
                val subSteps = AviumFrameTiming.subSteps(dt)
                val subDt = dt / subSteps
                repeat(subSteps) {
                    val accA = (targetA - a) * kA - aVel * cA
                    aVel += accA * subDt
                    a = (a + aVel * subDt).coerceIn(0f, 1f)

                    val accS = (targetS - s) * kS - sVel * cS
                    sVel += accS * subDt
                    s = (s + sVel * subDt).coerceIn(0.75f, 1.05f)
                }
                    alphaPos.floatValue = a
                    scalePos.floatValue = s
                }
            }
        } finally {
            setFrameRateActive(false)
        }
    }

    return this.graphicsLayer {
        compositingStrategy = CompositingStrategy.ModulateAlpha
        val a = AviumWaterfallPhysics.smoothStepAlpha(alphaPos.floatValue)
        val sc = scalePos.floatValue
        scaleX = sc
        scaleY = sc
        transformOrigin = TransformOrigin(0.5f, 0.5f)
        alpha = if (a <= 0.001f) 0f else a
    }
}

