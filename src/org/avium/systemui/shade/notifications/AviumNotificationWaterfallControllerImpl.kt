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

import android.graphics.RenderEffect
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import com.android.systemui.qs.panels.ui.compose.AviumEdgeFadeRenderPlan
import com.android.systemui.qs.panels.ui.compose.AviumNotificationWaterfallController
import com.android.systemui.qs.panels.ui.compose.AviumNotificationWaterfallTransform
import com.android.systemui.statusbar.NotificationShelf
import com.android.systemui.statusbar.notification.row.ExpandableNotificationRow
import com.android.systemui.statusbar.notification.row.ExpandableView
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import org.avium.systemui.shade.qs.AviumWaterfallPhysics
import org.avium.systemui.shade.motion.AviumFrameTiming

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
        LOCKSCREEN_RECEDING,
        LOCKSCREEN_BLOOMING,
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
    private var idleOpenProvider: (() -> Boolean)? = null
    private var exitSettledCallback: Runnable? = null
    private var lockscreenPreviewTargetProvider: (() -> Float)? = null
    private var lockscreenLayoutRestoreCallback: Runnable? = null
    private var baseRowIndex: Int = 1

    private var lsPos: Float = 1f
    private var lsVel: Float = 0f
    private var lsLayoutRestored: Boolean = false

    private var phase: Phase = Phase.CLOSED
    private var hasSeededInitialOpeningRows: Boolean = false
    private var openingStartNanos: Long = 0L
    private var wasBypassed: Boolean = false
    private var lastFrameNanos: Long = 0L
    private var lastSteppedFrameNanos: Long = 0L
    private var currentFrameRaw: Float = -1f
    private var currentFrameBypassed: Boolean = true
    private var currentFrameHunFade: Float = 1f

    private var edgeFadeStatusBarTopPx: Float = 0f
    private var edgeFadeHeaderBottomPx: Float = 0f
    private var edgeFadeNavBarBottomPx: Float = 0f
    private var cachedEdgeFadeViewportH: Float = 0f
    private var cachedEdgeFadeDensity: Float = 0f
    private var cachedEdgeFadeEffect: RenderEffect? = null
    private var cachedTopBandClearTopPx: Int = 0
    private var cachedTopBandDensity: Float = 0f
    private var cachedTopBandEffect: RenderEffect? = null
    private var cachedBottomBandClearBottomPx: Int = 0
    private var cachedBottomBandTopPx: Int = 0
    private var cachedBottomBandViewportH: Int = 0
    private var cachedBottomBandDensity: Float = 0f
    private var cachedBottomBandEffect: RenderEffect? = null
    private var currentFrameDensity: Float = 1f
    private var currentFrameNanos: Long = 0L
    private var anyRowAnimating: Boolean = false
    private var exitPendingCallback: Boolean = false
    private var frameRateAcquired: Boolean = false
    private val clearZoneBoundsScratch = FloatArray(2)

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

    // Pause frame pump & DVRR vote during temporary detach (e.g. SceneWindowRootViewBinder
    // reparenting SharedNotificationContainer at boot or custom lockscreen drawer swaps)
    // without severing the Compose-owned binding.
    private val attachStateListener =
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (boundStackRef?.get() === v) {
                    v.invalidate()
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                if (boundStackRef?.get() === v) {
                    stopFramePump()
                    if (v is ViewGroup) {
                        resetAllTransitionAlphas(v)
                    }
                }
            }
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
            prev?.removeOnAttachStateChangeListener(attachStateListener)
            stopFramePump()
            rowStates.clear()
            visualRowRanks.clear()
            recentlyPinnedViews.clear()
            activeChildrenScratch.clear()
            sortableScratch.clear()
            cachedEdgeFadeEffect = null
            phase = Phase.CLOSED
            lastFrameNanos = 0L
            lastSteppedFrameNanos = 0L
            stackView.addOnAttachStateChangeListener(attachStateListener)
        }
        boundStackRef = WeakReference(stackView)
        this.progressProvider = progressProvider
        this.bypassProvider = bypassProvider
        this.hunPreRevealFadeProvider = hunPreRevealFadeProvider
        this.baseRowIndex = baseRowIndex.coerceIn(0, AviumWaterfallPhysics.MAX_ROW_INDEX)
        val bypassed = bypassProvider()
        val raw = progressProvider()
        val isIdleOpen = idleOpenProvider?.invoke() == true
        wasBypassed = bypassed
        if (!bypassed && isIdleOpen && raw >= 0.5f && phase == Phase.CLOSED) {
            phase = Phase.OPEN_SETTLED
            hasSeededInitialOpeningRows = true
            dispatchExitSettledIfPending(stackView)
        } else if (bypassed || raw < -0.5f) {
            phase = Phase.CLOSED
            hasSeededInitialOpeningRows = false
            dispatchExitSettledIfPending(stackView)
        }
        stackView.invalidate()
    }

    override fun setIdleOpenProvider(stackView: ViewGroup, provider: () -> Boolean) {
        idleOpenProvider = provider
    }

    override fun setExitSettledCallback(stackView: ViewGroup, callback: Runnable?) {
        exitSettledCallback = callback
    }

    override fun setLockscreenPreviewTargetProvider(
        stackView: ViewGroup,
        provider: (() -> Float)?,
    ) {
        lockscreenPreviewTargetProvider = provider
    }

    override fun setLockscreenLayoutRestoreCallback(stackView: ViewGroup, callback: Runnable?) {
        lockscreenLayoutRestoreCallback = callback
    }

    override fun shouldFreezeStackLayout(stackView: ViewGroup): Boolean {
        if (boundStackRef?.get() !== stackView) return false
        val frozen =
            when {
                phase == Phase.LOCKSCREEN_RECEDING || phase == Phase.LOCKSCREEN_BLOOMING -> true
                phase == Phase.CLOSING -> {
                    val lsTarget = lockscreenPreviewTargetProvider?.invoke() ?: Float.NaN
                    !lsTarget.isNaN() || anyRowAnimating || rowStates.values.any { it.alpha > 0.01f }
                }
                else -> {
                    val lsTarget = lockscreenPreviewTargetProvider?.invoke() ?: Float.NaN
                    !lsTarget.isNaN() && phase == Phase.CLOSED && wasBypassed && lsTarget > 0.001f
                }
            }
        if (frozen) {
            exitPendingCallback = true
        }
        return frozen
    }

    override fun shouldKeepStackExpanded(stackView: ViewGroup): Boolean {
        if (boundStackRef?.get() !== stackView) return false
        val bypassed = bypassProvider?.invoke() ?: return false
        if (bypassed) return false
        val raw = progressProvider?.invoke() ?: return false
        if (phase == Phase.CLOSING) {
            val keep = anyRowAnimating || rowStates.values.any { it.alpha > 0.01f }
            if (keep) {
                exitPendingCallback = true
                return true
            }
            return false
        }
        if (raw < -0.5f) return false
        if ((phase == Phase.OPEN_SETTLED || phase == Phase.OPENING) && raw <= 0.001f) {
            // Overlay switch (NotificationsShade -> QuickSettingsShade) just started closing;
            // trigger a frame immediately so prepareFrameForDraw enters Phase.CLOSING.
            exitPendingCallback = true
            stackView.invalidate()
            return true
        }
        return false
    }

    override fun unbindStackView(stackView: ViewGroup) {
        if (boundStackRef?.get() !== stackView) return
        val cb = exitSettledCallback
        stackView.removeOnAttachStateChangeListener(attachStateListener)
        stopFramePump()
        boundStackRef = null
        progressProvider = null
        bypassProvider = null
        hunPreRevealFadeProvider = null
        idleOpenProvider = null
        exitSettledCallback = null
        lockscreenPreviewTargetProvider = null
        lockscreenLayoutRestoreCallback = null
        lsPos = 1f
        lsVel = 0f
        lsLayoutRestored = false
        rowStates.clear()
        visualRowRanks.clear()
        recentlyPinnedViews.clear()
        activeChildrenScratch.clear()
        sortableScratch.clear()
        cachedEdgeFadeEffect = null
        phase = Phase.CLOSED
        hasSeededInitialOpeningRows = false
        wasBypassed = false
        lastFrameNanos = 0L
        lastSteppedFrameNanos = 0L
        anyRowAnimating = false
        exitPendingCallback = false
        resetAllTransitionAlphas(stackView)
        cb?.run()
        stackView.invalidate()
    }

    override fun notifyProgressChanged(stackView: ViewGroup) {
        if (boundStackRef?.get() !== stackView) return
        if (!stackView.isAttachedToWindow) return
        stackView.invalidate()
        scheduleNextFrame()
    }

    override fun updateEdgeFadeMetrics(
        stackView: ViewGroup,
        statusBarTopPx: Float,
        headerBottomPx: Float,
        navBarBottomPx: Float,
    ) {
        if (boundStackRef?.get() !== stackView) return
        if (
            abs(edgeFadeStatusBarTopPx - statusBarTopPx) < 0.5f &&
                abs(edgeFadeHeaderBottomPx - headerBottomPx) < 0.5f &&
                abs(edgeFadeNavBarBottomPx - navBarBottomPx) < 0.5f
        ) {
            return
        }
        edgeFadeStatusBarTopPx = statusBarTopPx
        edgeFadeHeaderBottomPx = headerBottomPx
        edgeFadeNavBarBottomPx = navBarBottomPx
        cachedEdgeFadeEffect = null
        cachedTopBandEffect = null
        cachedBottomBandEffect = null
        stackView.invalidate()
    }

    override fun getEdgeFadeRenderEffect(stackView: ViewGroup): RenderEffect? {
        if (boundStackRef?.get() !== stackView) return null
        if (
            currentFrameBypassed ||
                phase == Phase.LOCKSCREEN_RECEDING ||
                phase == Phase.LOCKSCREEN_BLOOMING ||
                currentFrameRaw < -0.5f
        ) {
            return null
        }
        val h = stackView.height.toFloat()
        val d = stackView.resources.displayMetrics.density
        if (h <= 0f || edgeFadeHeaderBottomPx <= 1f) return null
        // Smart offscreen bypass: skip 2-pass 17-tap AGSL offscreen layer completely when
        // every visible non-pinned child sits cleanly inside the 100% sharp clear zone.
        if (
            AviumProgressiveEdgeFade.computeClearZoneBounds(
                headerBottomPx = edgeFadeHeaderBottomPx,
                navBarBottomPx = edgeFadeNavBarBottomPx,
                viewportHeightPx = h,
                density = d,
                outTopBottom = clearZoneBoundsScratch,
            )
        ) {
            val clearTopY = clearZoneBoundsScratch[0]
            val clearBottomY = clearZoneBoundsScratch[1]
            var needsEdgeFade = false
            val childCount = stackView.childCount
            for (i in 0 until childCount) {
                val child = stackView.getChildAt(i) ?: continue
                if (child.visibility != View.VISIBLE) continue
                if (child is NotificationShelf && child.alpha <= 0.01f) continue
                if (child is ExpandableView && (child.isPinned || child.isExpandAnimationRunning)) {
                    continue
                }
                val actualH = if (child is ExpandableView) child.actualHeight else child.height
                if (actualH <= 0) continue
                val wfY = (rowStates[child]?.yDp ?: 0f) * d
                val topY = child.top + child.translationY + wfY
                val bottomY = topY + actualH
                if (topY < clearTopY - 0.5f || bottomY > clearBottomY + 0.5f) {
                    needsEdgeFade = true
                    break
                }
            }
            if (!needsEdgeFade) return null
        }
        val cached = cachedEdgeFadeEffect
        if (cached != null && cachedEdgeFadeViewportH == h && cachedEdgeFadeDensity == d) {
            return cached
        }
        val created =
            AviumProgressiveEdgeFade.createRenderEffect(
                statusBarTopPx = edgeFadeStatusBarTopPx,
                headerBottomPx = edgeFadeHeaderBottomPx,
                navBarBottomPx = edgeFadeNavBarBottomPx,
                viewportHeightPx = h,
                density = d,
            )
        cachedEdgeFadeViewportH = h
        cachedEdgeFadeDensity = d
        cachedEdgeFadeEffect = created
        return created
    }

    override fun populateEdgeFadeRenderPlan(
        stackView: ViewGroup,
        outPlan: AviumEdgeFadeRenderPlan,
    ): Boolean {
        outPlan.reset()
        if (boundStackRef?.get() !== stackView) return false
        if (
            currentFrameBypassed ||
                phase == Phase.LOCKSCREEN_RECEDING ||
                phase == Phase.LOCKSCREEN_BLOOMING ||
                currentFrameRaw < -0.5f
        ) {
            return false
        }
        val hInt = stackView.height
        val d = stackView.resources.displayMetrics.density
        if (hInt <= 2 || edgeFadeHeaderBottomPx <= 1f || d <= 0f) return false

        if (
            !AviumProgressiveEdgeFade.computeClearZoneBounds(
                headerBottomPx = edgeFadeHeaderBottomPx,
                navBarBottomPx = edgeFadeNavBarBottomPx,
                viewportHeightPx = hInt.toFloat(),
                density = d,
                outTopBottom = clearZoneBoundsScratch,
            )
        ) {
            return false
        }

        val clearTopPx = clearZoneBoundsScratch[0].roundToInt().coerceIn(1, hInt - 1)
        val clearBottomPx = clearZoneBoundsScratch[1].roundToInt().coerceIn(clearTopPx + 1, hInt)

        var needsTop = false
        var needsBottom = false
        val childCount = stackView.childCount
        for (i in 0 until childCount) {
            val child = stackView.getChildAt(i) ?: continue
            if (child.visibility != View.VISIBLE) continue
            if (child is NotificationShelf && child.alpha <= 0.01f) continue
            if (child is ExpandableView && (child.isPinned || child.isExpandAnimationRunning)) {
                continue
            }
            val actualH = if (child is ExpandableView) child.actualHeight else child.height
            if (actualH <= 0) continue
            val wfY = (rowStates[child]?.yDp ?: 0f) * d
            val topY = child.top + child.translationY + wfY
            val bottomY = topY + actualH
            if (!needsTop && topY < clearTopPx - 0.5f) {
                needsTop = true
            }
            if (!needsBottom && bottomY > clearBottomPx + 0.5f) {
                needsBottom = true
            }
            if (needsTop && needsBottom) break
        }
        if (!needsTop && !needsBottom) {
            return false
        }

        outPlan.clearTopPx = clearTopPx
        outPlan.clearBottomPx = clearBottomPx
        outPlan.bandScale = AviumProgressiveEdgeFade.BAND_RENDER_SCALE

        if (needsTop) {
            val topPad = AviumProgressiveEdgeFade.topBandPadPx(d)
            val topBandH = (clearTopPx + topPad).coerceAtMost(hInt)
            var topEffect = cachedTopBandEffect
            if (
                topEffect == null ||
                    cachedTopBandClearTopPx != clearTopPx ||
                    cachedTopBandDensity != d
            ) {
                topEffect =
                    AviumProgressiveEdgeFade.createTopBandRenderEffect(
                        clearTopPx = clearTopPx,
                        headerBottomPx = edgeFadeHeaderBottomPx,
                        density = d,
                    )
                cachedTopBandClearTopPx = clearTopPx
                cachedTopBandDensity = d
                cachedTopBandEffect = topEffect
            }
            if (topEffect != null) {
                outPlan.topEffect = topEffect
                outPlan.topBandHeight = topBandH
            }
        }

        if (needsBottom) {
            val botPad = AviumProgressiveEdgeFade.bottomBandPadPx(d)
            val botBandTop = (clearBottomPx - botPad).coerceAtLeast(0)
            val botBandH = (hInt - botBandTop).coerceAtLeast(1)
            var botEffect = cachedBottomBandEffect
            if (
                botEffect == null ||
                    cachedBottomBandClearBottomPx != clearBottomPx ||
                    cachedBottomBandTopPx != botBandTop ||
                    cachedBottomBandViewportH != hInt ||
                    cachedBottomBandDensity != d
            ) {
                botEffect =
                    AviumProgressiveEdgeFade.createBottomBandRenderEffect(
                        clearBottomPx = clearBottomPx,
                        bottomBandTopPx = botBandTop,
                        navBarBottomPx = edgeFadeNavBarBottomPx,
                        viewportHeightPx = hInt,
                        density = d,
                    )
                cachedBottomBandClearBottomPx = clearBottomPx
                cachedBottomBandTopPx = botBandTop
                cachedBottomBandViewportH = hInt
                cachedBottomBandDensity = d
                cachedBottomBandEffect = botEffect
            }
            if (botEffect != null) {
                outPlan.bottomEffect = botEffect
                outPlan.bottomBandTop = botBandTop
                outPlan.bottomBandHeight = botBandH
            }
        }

        return outPlan.topEffect != null || outPlan.bottomEffect != null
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
        val lsTarget = lockscreenPreviewTargetProvider?.invoke() ?: Float.NaN

        // Finish blooming or receding Lockscreen preview cards cleanly across Idle(Lockscreen)
        // before handing back to bypassed so there is never a 1-frame snap at the end of close/cancel.
        if (
            bypassed &&
                (phase == Phase.LOCKSCREEN_BLOOMING || phase == Phase.LOCKSCREEN_RECEDING) &&
                (abs(1f - lsPos) > 0.003f || abs(lsVel) > 0.01f)
        ) {
            currentFrameBypassed = false
            wasBypassed = false
            stepLockscreenPreview(stackView, nowNanos, target = 1f, isBloom = true)
            if (abs(1f - lsPos) <= 0.003f && abs(lsVel) <= 0.01f) {
                lsPos = 1f
                lsVel = 0f
                phase = Phase.CLOSED
                lastFrameNanos = 0L
                lastSteppedFrameNanos = 0L
                anyRowAnimating = false
                stopFramePump()
                resetAllTransitionAlphas(stackView)
            } else {
                anyRowAnimating = true
                scheduleNextFrame()
            }
            return
        }

        currentFrameBypassed = bypassed

        if (bypassed) {
            wasBypassed = true
            if (rowStates.isNotEmpty()) {
                rowStates.clear()
                visualRowRanks.clear()
                recentlyPinnedViews.clear()
            }
            phase = Phase.CLOSED
            lsPos = 1f
            lsVel = 0f
            lsLayoutRestored = false
            lastFrameNanos = 0L
            lastSteppedFrameNanos = 0L
            anyRowAnimating = false
            stopFramePump()
            resetAllTransitionAlphas(stackView)
            dispatchExitSettledIfPending(stackView)
            return
        }

        // Handle Lockscreen <-> DualShade preview recession & bloom phases.
        // Check visible notification rows (alpha > 0.06f -> smoothStep > 0.01), ignoring
        // invisible yDp coasting or auxiliary footer/shelf tails so Lockscreen cards bloom
        // in exact frame lockstep with the Lockscreen clock.
        val shadeRowsStillVisible =
            (phase == Phase.CLOSING &&
                rowStates.entries.any { (v, st) ->
                    v is ExpandableNotificationRow && st.alpha > 0.06f
                }) ||
                ((phase == Phase.OPENING || phase == Phase.OPEN_SETTLED) &&
                    rowStates.entries.any { (v, st) ->
                        v is ExpandableNotificationRow && st.alpha > 0.04f
                    })
        if (!lsTarget.isNaN() && !shadeRowsStillVisible) {
            val enteringFromLockscreen = wasBypassed
            wasBypassed = false
            if (phase == Phase.CLOSING || phase == Phase.OPEN_SETTLED || phase == Phase.OPENING) {
                // Shade finished fading to alpha==0 -> invisibly switch to Lockscreen layout and bloom in.
                if (rowStates.isNotEmpty()) rowStates.clear()
                resetAllTransitionAlphas(stackView)
                phase = Phase.LOCKSCREEN_BLOOMING
                lsPos = 0f
                lsVel = 0f
                lsLayoutRestored = false
                lastFrameNanos = 0L
            } else if (phase == Phase.CLOSED) {
                if (enteringFromLockscreen && lsTarget > 0.01f) {
                    phase = Phase.LOCKSCREEN_RECEDING
                    lsPos = 1f
                } else {
                    phase = Phase.LOCKSCREEN_BLOOMING
                    lsPos = 0f
                }
                lsVel = 0f
                lsLayoutRestored = false
                lastFrameNanos = 0L
            }
            if (phase == Phase.LOCKSCREEN_BLOOMING && !lsLayoutRestored && lsPos <= 0.01f) {
                lsLayoutRestored = true
                lockscreenLayoutRestoreCallback?.run()
            }
            val targetClamped = lsTarget.coerceIn(0f, 1f)
            val isBloom = targetClamped >= lsPos
            stepLockscreenPreview(stackView, nowNanos, target = targetClamped, isBloom = isBloom)
            val settled = abs(targetClamped - lsPos) <= 0.002f && abs(lsVel) <= 0.01f
            if (settled) {
                lsPos = targetClamped
                lsVel = 0f
                lastFrameNanos = 0L
                anyRowAnimating = false
                stopFramePump()
            } else {
                anyRowAnimating = true
                scheduleNextFrame()
            }
            return
        }

        // Handoff from LOCKSCREEN_RECEDING to Shade Waterfall once reveal crosses 0.24:
        // finish the last frames down to alpha==0 while frozen at Lockscreen_Y, then flush
        // Shade_Y invisibly and launch Phase.OPENING without a multi-frame blank gap.
        if (phase == Phase.LOCKSCREEN_RECEDING && lsTarget.isNaN()) {
            if (lsPos > 0.12f) {
                stepLockscreenPreview(stackView, nowNanos, target = 0f, isBloom = false, fastFlush = true)
                anyRowAnimating = true
                scheduleNextFrame()
                return
            }
            lsPos = 0f
            lsVel = 0f
            phase = Phase.CLOSED
            hasSeededInitialOpeningRows = false
            rowStates.clear()
            resetAllTransitionAlphas(stackView)
            lastFrameNanos = 0L
            exitSettledCallback?.run()
        } else if (phase == Phase.LOCKSCREEN_BLOOMING && lsTarget.isNaN()) {
            // User switched away from Lockscreen bloom (e.g. re-entered Shade waterfall)
            lsPos = 0f
            lsVel = 0f
            phase = Phase.CLOSED
            hasSeededInitialOpeningRows = false
            rowStates.clear()
            resetAllTransitionAlphas(stackView)
            lastFrameNanos = 0L
            exitSettledCallback?.run()
        }

        val rawInput = progProvider()
        currentFrameHunFade = hunPreRevealFadeProvider?.invoke()?.coerceIn(0f, 1f) ?: 1f

        if (wasBypassed) {
            wasBypassed = false
            rowStates.clear()
            recentlyPinnedViews.clear()
            lastFrameNanos = 0L
            val isIdleOpen = idleOpenProvider?.invoke() == true
            phase =
                when {
                    rawInput < -0.5f -> Phase.CLOSED
                    rawInput >= 0.5f && isIdleOpen -> Phase.OPEN_SETTLED
                    rawInput >= 0.5f -> Phase.CLOSED
                    else -> Phase.CLOSING
                }
            hasSeededInitialOpeningRows = (phase == Phase.OPEN_SETTLED)
        }

        val activelyClosing =
            (phase == Phase.CLOSING &&
                (if (!lsTarget.isNaN()) shadeRowsStillVisible
                else (anyRowAnimating || rowStates.values.any { it.alpha > 0.01f }))) ||
                (!lsTarget.isNaN() && shadeRowsStillVisible)
        if (rawInput < -0.5f && !activelyClosing) {
            currentFrameRaw = rawInput
            phase = Phase.CLOSED
            hasSeededInitialOpeningRows = false
            if (rowStates.isNotEmpty()) rowStates.clear()
            if (visualRowRanks.isNotEmpty()) visualRowRanks.clear()
            if (recentlyPinnedViews.isNotEmpty()) recentlyPinnedViews.clear()
            lastFrameNanos = 0L
            lastSteppedFrameNanos = 0L
            anyRowAnimating = false
            stopFramePump()
            resetAllTransitionAlphas(stackView)
            dispatchExitSettledIfPending(stackView)
            return
        }
        val raw = if (rawInput < -0.5f) 0f else rawInput
        currentFrameRaw = raw

        // Fast path: when fully open and settled with no over-pull, avoid O(N log N) sorting
        // and rank map rebuilding on every scroll/progress draw tick.
        if (
            phase == Phase.OPEN_SETTLED &&
                !anyRowAnimating &&
                raw > 0.999f &&
                raw <= 1.001f
        ) {
            lastFrameNanos = 0L
            lastSteppedFrameNanos = 0L
            stopFramePump()
            dispatchExitSettledIfPending(stackView)
            return
        }

        // Compute current visible top-to-bottom visual ranks for stack children and prune removed views.
        val targetVisible = raw > 0.001f
        activeChildrenScratch.clear()
        sortableScratch.clear()
        try {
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

            when (phase) {
                Phase.CLOSED,
                Phase.LOCKSCREEN_RECEDING,
                Phase.LOCKSCREEN_BLOOMING -> {
                    if (targetVisible) {
                        phase = Phase.OPENING
                        hasSeededInitialOpeningRows = false
                        openingStartNanos = nowNanos
                    } else {
                        phase = Phase.CLOSING
                    }
                }
                Phase.OPENING,
                Phase.OPEN_SETTLED -> {
                    if (!targetVisible) {
                        phase = Phase.CLOSING
                        // Ensure all currently visible children exist in rowStates before
                        // collapsing so every row fades & glides out cleanly on overlay switch.
                        for (child in sortableScratch) {
                            val freshRank = visualRowRanks[child] ?: baseRowIndex
                            val existing = rowStates[child]
                            if (existing != null) {
                                existing.rowIndex = freshRank
                            } else {
                                rowStates[child] =
                                    RowSpringState(
                                        rowIndex = freshRank,
                                        yDp = 0f,
                                        yVel = 0f,
                                        scale = 1f,
                                        scaleVel = 0f,
                                        alpha = 1f,
                                        alphaVel = 0f,
                                        prevVisible = true,
                                        launchAfterNanos = 0L,
                                    )
                            }
                        }
                    }
                }
                Phase.CLOSING -> {
                    if (targetVisible) {
                        phase = Phase.OPENING
                        openingStartNanos = nowNanos
                        dispatchExitSettledIfPending(stackView)
                    }
                }
            }

            // Seed initial visible children at hidden origin on the first non-empty frame of
            // Phase.OPENING (covers QuickSettingsShade -> NotificationsShade where NSSL may
            // still have 0 visible children on Frame 0 before expandFraction becomes > 0).
            if (phase == Phase.OPENING && !hasSeededInitialOpeningRows && sortableScratch.isNotEmpty()) {
                hasSeededInitialOpeningRows = true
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
            }
        } finally {
            activeChildrenScratch.clear()
            sortableScratch.clear()
        }

        // Keep every tracked row's stagger rank aligned with its current top-to-bottom visual position.
        for ((child, st) in rowStates) {
            visualRowRanks[child]?.let { freshRank ->
                st.rowIndex = freshRank
            }
        }

        // Guard against multiple dispatchDraw passes within the same frame double-stepping springs.
        val dt =
            if (lastSteppedFrameNanos == nowNanos) {
                0f
            } else {
                val computed =
                    AviumFrameTiming.frameDeltaSeconds(nowNanos, lastFrameNanos, stackView)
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

        val isIdleOpen = idleOpenProvider?.invoke() == true
        val withinOpeningGrace =
            openingStartNanos > 0L && (nowNanos - openingStartNanos) < OPENING_SEED_GRACE_NANOS
        if (
            allSettled &&
                targetVisible &&
                raw <= 1.001f &&
                phase == Phase.OPENING &&
                (hasSeededInitialOpeningRows || (isIdleOpen && !withinOpeningGrace))
        ) {
            phase = Phase.OPEN_SETTLED
        }

        val waitingForOpeningRows =
            phase == Phase.OPENING &&
                !hasSeededInitialOpeningRows &&
                withinOpeningGrace
        if (phase == Phase.CLOSING && !targetVisible) {
            exitPendingCallback = true
        }
        anyRowAnimating = !allSettled || waitingForOpeningRows
        if (anyRowAnimating) {
            scheduleNextFrame()
        } else {
            lastFrameNanos = 0L
            stopFramePump()
            if (phase == Phase.CLOSING && !targetVisible) {
                val postCloseLsTarget = lockscreenPreviewTargetProvider?.invoke() ?: Float.NaN
                if (!postCloseLsTarget.isNaN()) {
                    // Transition directly into invisible Lockscreen handoff & bloom!
                    phase = Phase.LOCKSCREEN_BLOOMING
                    lsPos = 0f
                    lsVel = 0f
                    lsLayoutRestored = true
                    hasSeededInitialOpeningRows = false
                    if (rowStates.isNotEmpty()) rowStates.clear()
                    resetAllTransitionAlphas(stackView)
                    lockscreenLayoutRestoreCallback?.run()
                    anyRowAnimating = true
                    scheduleNextFrame()
                } else {
                    phase = Phase.CLOSED
                    currentFrameRaw = -1f
                    hasSeededInitialOpeningRows = false
                    if (rowStates.isNotEmpty()) rowStates.clear()
                    resetAllTransitionAlphas(stackView)
                    dispatchExitSettledIfPending(stackView)
                }
            }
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
        if (phase == Phase.LOCKSCREEN_RECEDING || phase == Phase.LOCKSCREEN_BLOOMING) {
            val smooth = AviumWaterfallPhysics.smoothStepAlpha(lsPos)
            if (smooth <= 0.001f) {
                outTransform.translationYPx = -LOCKSCREEN_RECEDE_TRAVEL_DP * currentFrameDensity
                outTransform.scale = LOCKSCREEN_RECEDE_MIN_SCALE
                outTransform.alpha = 0f
                outTransform.skipDraw = true
                return true
            }
            outTransform.translationYPx = -(1f - smooth) * LOCKSCREEN_RECEDE_TRAVEL_DP * currentFrameDensity
            outTransform.scale = LOCKSCREEN_RECEDE_MIN_SCALE + (1f - LOCKSCREEN_RECEDE_MIN_SCALE) * smooth
            outTransform.alpha = smooth
            outTransform.skipDraw = false
            return true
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
                    // Case 3: New card appeared during OPENING without its own ADD animation -> join
                    // the active opening wave at its exact scheduled row timestamp so it never jumps ahead.
                    else -> {
                        val scheduledStart =
                            if (phase == Phase.OPENING && openingStartNanos > 0L) {
                                val targetStart = openingStartNanos + AviumWaterfallPhysics.enterDelayFor(r)
                                if (targetStart > currentFrameNanos) targetStart else 0L
                            } else {
                                0L
                            }
                        RowSpringState(
                            rowIndex = r,
                            yDp = -AviumWaterfallPhysics.entryTravelFor(r),
                            yVel = 0f,
                            scale = MIN_SCALE,
                            scaleVel = 0f,
                            alpha = 0f,
                            alphaVel = 0f,
                            prevVisible = true,
                            launchAfterNanos = scheduledStart,
                        )
                    }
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
            val baseDelayNs =
                if (nowVisible) {
                    AviumWaterfallPhysics.enterDelayFor(r)
                } else {
                    AviumWaterfallPhysics.exitDelayFor(r)
                }
            val progressFactor =
                if (nowVisible) (1f - st.alpha).coerceIn(0f, 1f)
                else st.alpha.coerceIn(0f, 1f)
            val delayNs =
                if (progressFactor < 0.30f) 0L
                else (baseDelayNs * progressFactor).toLong()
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
        val closingToLockscreen =
            isDismissing && !(lockscreenPreviewTargetProvider?.invoke() ?: Float.NaN).isNaN()
        val alphaOutStiffness =
            if (closingToLockscreen) {
                (400f - r * 12f).coerceAtLeast(310f)
            } else {
                (285f - r * 10f).coerceAtLeast(215f)
            }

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

        val subSteps = AviumFrameTiming.subSteps(dt)
        val subDt = dt / subSteps
        repeat(subSteps) {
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

    private fun stepLockscreenPreview(
        stackView: ViewGroup,
        nowNanos: Long,
        target: Float,
        isBloom: Boolean,
        fastFlush: Boolean = false,
    ) {
        val dt =
            if (lastSteppedFrameNanos == nowNanos) {
                0f
            } else {
                val computed =
                    AviumFrameTiming.frameDeltaSeconds(nowNanos, lastFrameNanos, stackView)
                lastFrameNanos = nowNanos
                lastSteppedFrameNanos = nowNanos
                computed
            }
        if (dt <= 0f) return
        val k =
            when {
                fastFlush -> 860f
                isBloom -> 440f
                else -> 680f
            }
        val zeta = if (isBloom) 0.96f else 0.98f
        val c = 2f * zeta * sqrt(k)
        val subSteps = AviumFrameTiming.subSteps(dt)
        val subDt = dt / subSteps
        repeat(subSteps) {
            val acc = (target - lsPos) * k - lsVel * c
            lsVel += acc * subDt
            lsPos += lsVel * subDt
        }
        lsPos = lsPos.coerceIn(0f, 1f)
    }

    private fun dispatchExitSettledIfPending(stackView: ViewGroup) {
        if (!exitPendingCallback) return
        exitPendingCallback = false
        val cb = exitSettledCallback
        if (cb != null) {
            stackView.post(cb)
        }
    }

    private fun resetAllTransitionAlphas(stackView: ViewGroup) {
        val count = stackView.childCount
        for (i in 0 until count) {
            val child = stackView.getChildAt(i) ?: continue
            if (child.transitionAlpha != 1f) {
                child.transitionAlpha = 1f
            }
        }
    }

    private fun scheduleNextFrame() {
        if (frameCallbackPosted) return
        val stack = boundStackRef?.get() ?: return
        if (!stack.isAttachedToWindow) return
        if (!frameRateAcquired) {
            AviumFrameTiming.acquireActiveFrameRate(stack)
            frameRateAcquired = true
        }
        frameCallbackPosted = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopFramePump() {
        if (frameCallbackPosted) {
            frameCallbackPosted = false
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
        if (frameRateAcquired) {
            frameRateAcquired = false
            AviumFrameTiming.releaseActiveFrameRate(boundStackRef?.get())
        }
    }

    private companion object {
        const val MIN_SCALE = 0.80f
        const val OPENING_SEED_GRACE_NANOS = 250_000_000L
        const val LOCKSCREEN_RECEDE_MIN_SCALE = 0.94f
        const val LOCKSCREEN_RECEDE_TRAVEL_DP = 22f
    }
}
