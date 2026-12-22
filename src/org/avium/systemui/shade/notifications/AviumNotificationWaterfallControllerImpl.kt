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

package org.avium.systemui.shade.notifications

import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import com.android.systemui.qs.panels.ui.compose.AviumNotificationWaterfallController
import com.android.systemui.qs.panels.ui.compose.AviumNotificationWaterfallTransform
import com.android.systemui.statusbar.NotificationShelf
import com.android.systemui.statusbar.notification.row.ExpandableView
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.sqrt
import org.avium.systemui.shade.qs.AviumWaterfallPhysics

/**
 * 120Hz per-card waterfall spring engine for the Notification Shade (`NotificationStackScrollLayout`),
 * sharing identical physics curves, stagger delays, and elastic over-pull with Control Center.
 *
 * Key invariants for mid-open / mid-close notification arrivals:
 * 1. Spring state is keyed by child `View` identity (never by list index), so inserting a new
 *    notification at the top during shade opening never causes sibling rows below to regress or
 *    jump backward in animation progress.
 * 2. A newly arrived card that already runs its own `ANIMATION_TYPE_ADD` appear animation
 *    (`isDrawingAppearAnimation == true`) is registered at the waterfall resting/over-pull target
 *    so appear motion and waterfall never double-scale/double-translate, while immediately joining
 *    any subsequent over-pull or collapse seamlessly.
 * 3. A newly arrived card during `OPENING` that did NOT trigger `ANIMATION_TYPE_ADD` starts from
 *    the waterfall hidden origin with zero launch delay so it glides in smoothly rather than
 *    popping harshly onto screen.
 * 4. Once settled (`OPEN_SETTLED`), scrolling old cards into view or expanding groups starts at
 *    rest `(0, 1, 1)` with zero spurious scale/fade animations.
 * 5. Any newly arrived card during `CLOSING` stays hidden `(0 alpha)` until re-opened, and
 *    pinned/tracked HUN banners, launching rows, and Lockscreen notifications are always bypassed.
 */
internal class AviumNotificationWaterfallControllerImpl : AviumNotificationWaterfallController {
    private enum class Phase {
        CLOSED,
        OPENING,
        OPEN_SETTLED,
        CLOSING,
    }

    private class RowSpringState(
        var rowIndex: Int,
        var yDp: Float,
        var yVel: Float,
        var scale: Float,
        var scaleVel: Float,
        var alpha: Float,
        var alphaVel: Float,
        var prevVisible: Boolean,
        var launchAfterNanos: Long,
    )

    private var boundStackRef: WeakReference<ViewGroup>? = null
    private var progressProvider: (() -> Float)? = null
    private var bypassProvider: (() -> Boolean)? = null
    private var hunPreRevealFadeProvider: (() -> Float)? = null
    private var baseRowIndex: Int = 1

    private var phase: Phase = Phase.CLOSED
    private var wasBypassed: Boolean = false
    private var lastFrameNanos: Long = 0L
    private var lastSteppedFrameNanos: Long = 0L
    private var currentFrameRaw: Float = -1f
    private var currentFrameBypassed: Boolean = true
    private var currentFrameHunFade: Float = 1f
    private var currentFrameDensity: Float = 1f
    private var currentFrameNanos: Long = 0L
    private var anyRowAnimating: Boolean = false

    private val rowStates = IdentityHashMap<View, RowSpringState>()
    private val visualRowRanks = IdentityHashMap<View, Int>()
    private val recentlyPinnedViews: MutableSet<View> =
        Collections.newSetFromMap(IdentityHashMap())
    private val activeChildrenScratch = Collections.newSetFromMap(IdentityHashMap<View, Boolean>())
    private val sortableScratch = ArrayList<View>(16)

    private var frameCallbackPosted = false
    private val frameCallback =
        Choreographer.FrameCallback {
            frameCallbackPosted = false
            val stack = boundStackRef?.get() ?: return@FrameCallback
            if (!stack.isAttachedToWindow) return@FrameCallback
            stack.invalidate()
        }

    override fun bindStackView(
        stackView: ViewGroup,
        progressProvider: () -> Float,
        bypassProvider: () -> Boolean,
        hunPreRevealFadeProvider: () -> Float,
        baseRowIndex: Int,
    ) {
        val prev = boundStackRef?.get()
        if (prev !== stackView) {
            stopFramePump()
            rowStates.clear()
            visualRowRanks.clear()
            recentlyPinnedViews.clear()
            phase = Phase.CLOSED
            lastFrameNanos = 0L
            lastSteppedFrameNanos = 0L
        }
        boundStackRef = WeakReference(stackView)
        this.progressProvider = progressProvider
        this.bypassProvider = bypassProvider
        this.hunPreRevealFadeProvider = hunPreRevealFadeProvider
        this.baseRowIndex = baseRowIndex.coerceIn(0, AviumWaterfallPhysics.MAX_ROW_INDEX)
        val bypassed = bypassProvider()
        val raw = progressProvider()
        wasBypassed = bypassed
        if (!bypassed && raw >= 0.5f && phase == Phase.CLOSED) {
            phase = Phase.OPEN_SETTLED
        } else if (bypassed || raw < -0.5f) {
            phase = Phase.CLOSED
        }
        stackView.invalidate()
    }

    override fun unbindStackView(stackView: ViewGroup) {
        if (boundStackRef?.get() !== stackView) return
        stopFramePump()
        boundStackRef = null
        progressProvider = null
        bypassProvider = null
        hunPreRevealFadeProvider = null
        rowStates.clear()
        visualRowRanks.clear()
        recentlyPinnedViews.clear()
        phase = Phase.CLOSED
        wasBypassed = false
        lastFrameNanos = 0L
        lastSteppedFrameNanos = 0L
        stackView.invalidate()
    }

    override fun notifyProgressChanged(stackView: ViewGroup) {
        if (boundStackRef?.get() !== stackView) return
        if (!stackView.isAttachedToWindow) return
        stackView.invalidate()
        scheduleNextFrame()
    }

    override fun prepareFrameForDraw(stackView: ViewGroup) {
        if (boundStackRef?.get() !== stackView) {
            currentFrameBypassed = true
            return
        }
        val progProvider = progressProvider
        val bypProvider = bypassProvider
        if (progProvider == null || bypProvider == null) {
            currentFrameBypassed = true
            return
        }

        val nowNanos = System.nanoTime()
        currentFrameNanos = nowNanos
        currentFrameDensity = stackView.resources.displayMetrics.density
        val bypassed = bypProvider()
        currentFrameBypassed = bypassed

        if (bypassed) {
            wasBypassed = true
            if (rowStates.isNotEmpty()) {
                rowStates.clear()
                visualRowRanks.clear()
                recentlyPinnedViews.clear()
            }
            phase = Phase.CLOSED
            lastFrameNanos = 0L
            lastSteppedFrameNanos = 0L
            anyRowAnimating = false
            stopFramePump()
            return
        }

        val raw = progProvider()
        currentFrameRaw = raw
        currentFrameHunFade = hunPreRevealFadeProvider?.invoke()?.coerceIn(0f, 1f) ?: 1f

        if (wasBypassed) {
            wasBypassed = false
            rowStates.clear()
            recentlyPinnedViews.clear()
            lastFrameNanos = 0L
            phase =
                when {
                    raw < -0.5f -> Phase.CLOSED
                    raw >= 0.5f -> Phase.OPEN_SETTLED
                    else -> Phase.CLOSING
                }
        }

        if (raw < -0.5f) {
            phase = Phase.CLOSED
            if (rowStates.isNotEmpty()) rowStates.clear()
            if (visualRowRanks.isNotEmpty()) visualRowRanks.clear()
            if (recentlyPinnedViews.isNotEmpty()) recentlyPinnedViews.clear()
            lastFrameNanos = 0L
            lastSteppedFrameNanos = 0L
            anyRowAnimating = false
            stopFramePump()
            return
        }

        // Compute current visible top-to-bottom visual ranks for stack children and prune removed views.
        activeChildrenScratch.clear()
        sortableScratch.clear()
        val childCount = stackView.childCount
        for (i in 0 until childCount) {
            val child = stackView.getChildAt(i) ?: continue
            activeChildrenScratch.add(child)
            if (child.visibility != View.VISIBLE) continue
            if (child is NotificationShelf && child.alpha <= 0.01f) continue
            val actualH = if (child is ExpandableView) child.actualHeight else child.height
            if (actualH <= 0) continue
            sortableScratch.add(child)
        }
        sortableScratch.sortWith { a, b ->
            val ay = a.top + a.translationY
            val by = b.top + b.translationY
            ay.compareTo(by)
        }
        visualRowRanks.clear()
        for (idx in sortableScratch.indices) {
            val rank = (baseRowIndex + idx).coerceIn(0, AviumWaterfallPhysics.MAX_ROW_INDEX)
            visualRowRanks[sortableScratch[idx]] = rank
        }
        if (rowStates.isNotEmpty()) {
            val it = rowStates.entries.iterator()
            while (it.hasNext()) {
                if (!activeChildrenScratch.contains(it.next().key)) {
                    it.remove()
                }
            }
        }
        if (recentlyPinnedViews.isNotEmpty()) {
            val it = recentlyPinnedViews.iterator()
            while (it.hasNext()) {
                if (!activeChildrenScratch.contains(it.next())) {
                    it.remove()
                }
            }
        }

        val targetVisible = raw > 0.001f
        when (phase) {
            Phase.CLOSED -> {
                if (targetVisible) {
                    phase = Phase.OPENING
                    // Pre-seed currently visible children at hidden origin so every card receives
                    // its exact staggered enterDelayFor(r) on the very first opening frame.
                    for (child in sortableScratch) {
                        if (!rowStates.containsKey(child)) {
                            val r = visualRowRanks[child] ?: baseRowIndex
                            rowStates[child] =
                                RowSpringState(
                                    rowIndex = r,
                                    yDp = -AviumWaterfallPhysics.entryTravelFor(r),
                                    yVel = 0f,
                                    scale = MIN_SCALE,
                                    scaleVel = 0f,
                                    alpha = 0f,
                                    alphaVel = 0f,
                                    prevVisible = false,
                                    launchAfterNanos = 0L,
                                )
                        }
                    }
                } else {
                    phase = Phase.CLOSING
                }
            }
            Phase.OPENING,
            Phase.OPEN_SETTLED -> {
                if (!targetVisible) {
                    phase = Phase.CLOSING
                    // Refresh exit order to current visual top-to-bottom order so even cards
                    // that arrived mid-open collapse smoothly in clean visual order.
                    for ((view, st) in rowStates) {
                        val freshRank = visualRowRanks[view]
                        if (freshRank != null) {
                            st.rowIndex = freshRank
                        }
                    }
                }
            }
            Phase.CLOSING -> {
                if (targetVisible) {
                    phase = Phase.OPENING
                }
            }
        }

        // Guard against multiple dispatchDraw passes within the same frame double-stepping springs.
        val dt =
            if (lastSteppedFrameNanos == nowNanos) {
                0f
            } else {
                val computed =
                    if (lastFrameNanos == 0L) {
                        1f / 120f
                    } else {
                        ((nowNanos - lastFrameNanos) * 1e-9f).coerceIn(0.001f, 0.032f)
                    }
                lastFrameNanos = nowNanos
                lastSteppedFrameNanos = nowNanos
                computed
            }

        var allSettled = true
        for ((_, st) in rowStates) {
            if (!stepRow(st, raw, nowNanos, dt)) {
                allSettled = false
            }
        }

        if (allSettled && targetVisible && raw <= 1.001f && phase == Phase.OPENING) {
            phase = Phase.OPEN_SETTLED
        }

        anyRowAnimating = !allSettled
        if (anyRowAnimating) {
            scheduleNextFrame()
        } else {
            lastFrameNanos = 0L
            stopFramePump()
        }
    }

    override fun getChildTransform(
        stackView: ViewGroup,
        child: View,
        isPinnedOrTrackedHun: Boolean,
        isDrawingAppearAnimation: Boolean,
        isLaunching: Boolean,
        childActualHeight: Int,
        outTransform: AviumNotificationWaterfallTransform,
    ): Boolean {
        if (currentFrameBypassed || boundStackRef?.get() !== stackView) {
            return false
        }
        if (isLaunching) {
            return false
        }
        if (isPinnedOrTrackedHun) {
            rowStates.remove(child)
            val hunFade = currentFrameHunFade
            if (hunFade >= 0.999f) {
                recentlyPinnedViews.add(child)
                return false
            }
            // Gently fade & lift the floating HUN banner during initial pull-down (0 -> 0.20)
            // before the 0.24 reveal latch unpins it cleanly into row 1 of the shade waterfall.
            recentlyPinnedViews.remove(child)
            if (hunFade <= 0.001f) {
                outTransform.translationYPx = 0f
                outTransform.scale = 0.92f
                outTransform.alpha = 0f
                outTransform.skipDraw = true
                return true
            }
            val smooth = hunFade * hunFade * (3f - 2f * hunFade)
            outTransform.translationYPx = -(1f - smooth) * 18f * currentFrameDensity
            outTransform.scale = 0.92f + 0.08f * smooth
            outTransform.alpha = smooth
            outTransform.skipDraw = false
            return true
        }

        val raw = currentFrameRaw
        if (raw < -0.5f) {
            outTransform.translationYPx = 0f
            outTransform.scale = MIN_SCALE
            outTransform.alpha = 0f
            outTransform.skipDraw = true
            return true
        }

        var st = rowStates[child]
        if (st == null) {
            val r = visualRowRanks[child] ?: baseRowIndex
            val wasRecentlyPinned = recentlyPinnedViews.remove(child)
            val targetVisible = raw > 0.001f
            val tY = AviumWaterfallPhysics.targetY(raw, r)

            st =
                when {
                    // Case 1: Card arrived while shade is actively collapsing -> keep hidden.
                    !targetVisible ->
                        RowSpringState(
                            rowIndex = r,
                            yDp = -AviumWaterfallPhysics.entryTravelFor(r),
                            yVel = 0f,
                            scale = MIN_SCALE,
                            scaleVel = 0f,
                            alpha = 0f,
                            alphaVel = 0f,
                            prevVisible = false,
                            launchAfterNanos = 0L,
                        )
                    // Case 2: Card was just a floating pinned/tracked HUN entering the shade, OR
                    // already runs its own smooth ANIMATION_TYPE_ADD appear choreography, OR
                    // scrolled into view after the shade has already settled open.
                    wasRecentlyPinned || isDrawingAppearAnimation || phase == Phase.OPEN_SETTLED ->
                        RowSpringState(
                            rowIndex = r,
                            yDp = tY,
                            yVel = 0f,
                            scale = 1f,
                            scaleVel = 0f,
                            alpha = 1f,
                            alphaVel = 0f,
                            prevVisible = true,
                            launchAfterNanos = 0L,
                        )
                    // Case 3: New card appeared mid-open without its own ADD animation -> spring in
                    // seamlessly with zero launch delay so it never pops harshly onto screen.
                    else ->
                        RowSpringState(
                            rowIndex = r,
                            yDp = -AviumWaterfallPhysics.entryTravelFor(r),
                            yVel = 0f,
                            scale = MIN_SCALE,
                            scaleVel = 0f,
                            alpha = 0f,
                            alphaVel = 0f,
                            prevVisible = true,
                            launchAfterNanos = 0L,
                        )
                }
            rowStates[child] = st
            val targetA = AviumWaterfallPhysics.targetAlpha(raw)
            val targetS = if (targetA > 0.5f) 1f else MIN_SCALE
            if (
                !AviumWaterfallPhysics.isSettled(
                    st.yDp,
                    st.yVel,
                    tY,
                    st.alpha,
                    st.alphaVel,
                    targetA,
                    st.scale,
                    st.scaleVel,
                    targetS,
                )
            ) {
                anyRowAnimating = true
                scheduleNextFrame()
            }
        }

        val smoothedAlpha = AviumWaterfallPhysics.smoothStepAlpha(st.alpha)
        outTransform.translationYPx = st.yDp * currentFrameDensity
        outTransform.scale = st.scale
        outTransform.alpha = smoothedAlpha
        outTransform.skipDraw = smoothedAlpha <= 0.001f
        return true
    }

    /**
     * Advances a single row's damped spring state by `dt` seconds.
     * Returns `true` when the row is completely settled at its target.
     */
    private fun stepRow(
        st: RowSpringState,
        frameRaw: Float,
        frameNanos: Long,
        dt: Float,
    ): Boolean {
        val r = st.rowIndex.coerceIn(0, AviumWaterfallPhysics.MAX_ROW_INDEX)
        val liveY = AviumWaterfallPhysics.targetY(frameRaw, r)
        val liveA = AviumWaterfallPhysics.targetAlpha(frameRaw)
        val nowVisible = liveA > 0.5f
        val liveS = if (nowVisible) 1f else MIN_SCALE

        if (nowVisible != st.prevVisible) {
            st.prevVisible = nowVisible
            val isMidAirInterrupt =
                (nowVisible && st.alpha > 0.02f) || (!nowVisible && st.alpha < 0.98f)
            val delayNs =
                if (isMidAirInterrupt) {
                    0L
                } else if (nowVisible) {
                    AviumWaterfallPhysics.enterDelayFor(r)
                } else {
                    AviumWaterfallPhysics.exitDelayFor(r)
                }
            st.launchAfterNanos = if (delayNs > 0L) frameNanos + delayNs else 0L
        }

        if (st.launchAfterNanos > 0L) {
            if (frameNanos < st.launchAfterNanos) {
                return false
            } else {
                st.launchAfterNanos = 0L
            }
        }

        if (
            AviumWaterfallPhysics.isSettled(
                st.yDp,
                st.yVel,
                liveY,
                st.alpha,
                st.alphaVel,
                liveA,
                st.scale,
                st.scaleVel,
                liveS,
            )
        ) {
            st.yDp = liveY
            st.yVel = 0f
            st.alpha = liveA
            st.alphaVel = 0f
            st.scale = liveS
            st.scaleVel = 0f
            return true
        }

        if (dt <= 0f) {
            return false
        }

        val isDismissing = !nowVisible
        val isMovingUp = liveY < st.yDp
        val whipDownStiffness = (310f - r * 8f).coerceAtLeast(250f)
        val recoilStiffness = AviumWaterfallPhysics.recoilStiffnessFor(r)
        val dismissYStiffness = (230f - r * 10f).coerceAtLeast(165f)
        val scaleInStiffness = (300f - r * 8f).coerceAtLeast(240f)
        val scaleOutStiffness = (245f - r * 8f).coerceAtLeast(185f)
        val alphaInStiffness = (320f - r * 10f).coerceAtLeast(240f)
        val alphaOutStiffness = (285f - r * 10f).coerceAtLeast(215f)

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

        val ka = if (liveA < st.alpha) alphaOutStiffness else alphaInStiffness
        val ca = 2f * 0.98f * sqrt(ka)

        val subDt = dt * 0.5f
        repeat(2) {
            val yAcc = (liveY - st.yDp) * ky - st.yVel * cy
            st.yVel += yAcc * subDt
            st.yDp += st.yVel * subDt

            val sAcc = (liveS - st.scale) * ks - st.scaleVel * cs
            st.scaleVel += sAcc * subDt
            st.scale += st.scaleVel * subDt

            val aAcc = (liveA - st.alpha) * ka - st.alphaVel * ca
            st.alphaVel += aAcc * subDt
            st.alpha += st.alphaVel * subDt
        }
        st.scale = st.scale.coerceIn(MIN_SCALE * 0.92f, 1.04f)
        st.alpha = st.alpha.coerceIn(0f, 1f)

        return AviumWaterfallPhysics.isSettled(
            st.yDp,
            st.yVel,
            liveY,
            st.alpha,
            st.alphaVel,
            liveA,
            st.scale,
            st.scaleVel,
            liveS,
        )
    }

    private fun scheduleNextFrame() {
        if (frameCallbackPosted) return
        val stack = boundStackRef?.get() ?: return
        if (!stack.isAttachedToWindow) return
        frameCallbackPosted = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopFramePump() {
        if (!frameCallbackPosted) return
        frameCallbackPosted = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    private companion object {
        const val MIN_SCALE = 0.80f
    }
}
