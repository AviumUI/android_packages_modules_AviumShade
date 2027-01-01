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

import android.view.animation.PathInterpolator
import com.android.systemui.qs.panels.ui.compose.AviumNotificationAppearState
import com.android.systemui.qs.panels.ui.compose.AviumNotificationPolicy
import kotlin.math.min

/**
 * Standalone notification card appearance & motion policy inside `packages/modules/AviumShade`.
 *
 * Keeps all notification translucent rules and appear-animation choreography (curves, delays,
 * durations, scaling, vertical glide, and opacity fade) decoupled from `SystemUI-core` so future
 * UX tuning only recompiles `AviumShade`.
 */
class AviumNotificationPolicyImpl : AviumNotificationPolicy {
    // Material 3 Emphasized Decelerate curve for smooth, organic card bloom.
    private val appearInterpolator = PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f)

    override fun shouldForceOpaqueBackground(
        isPinned: Boolean,
        mustStayOnScreen: Boolean,
        isDozing: Boolean,
    ): Boolean {
        // Keep floating pinned HUN banners (over apps/launcher) and dozing HUNs opaque for
        // legibility, while unpinned new messages inside the expanded blurred shade match the
        // exact translucent glass style of all sibling notification cards.
        return isPinned || (mustStayOnScreen && isDozing)
    }

    override fun shouldUseInShadeAddForHeadsUp(
        isShadeExpanded: Boolean,
        isPinnedAndClosed: Boolean,
        isRowPinned: Boolean,
    ): Boolean {
        return isShadeExpanded && !isPinnedAndClosed && !isRowPinned
    }

    override fun shouldUseSmoothAddAppearAnimation(
        isHeadsUpAppear: Boolean,
        isHeadsUpCycling: Boolean,
        usingAnimatedBackground: Boolean,
    ): Boolean {
        return !isHeadsUpAppear && !isHeadsUpCycling && !usingAnimatedBackground
    }

    override fun computeAppearDelayMs(baseDelayMs: Long): Long =
        baseDelayMs + APPEAR_LEAD_IN_DELAY_MS

    override fun computeAppearDurationMs(baseDurationMs: Long): Long =
        maxOf(baseDurationMs, MIN_APPEAR_DURATION_MS)

    override fun computeAppearTravelPx(actualHeightPx: Int, density: Float): Float {
        val maxTravelPx = MAX_TRAVEL_DP * density
        return -min(actualHeightPx * MAX_TRAVEL_HEIGHT_FRACTION, maxTravelPx)
    }

    override fun evaluateAppearFrame(
        rawFraction: Float,
        travelPx: Float,
        outState: AviumNotificationAppearState,
    ) {
        val raw = rawFraction.coerceIn(0f, 1f)
        val eased = appearInterpolator.getInterpolation(raw)
        outState.translationY = (1f - eased) * travelPx
        outState.scale = START_SCALE + (1f - START_SCALE) * eased
        outState.pivotYFraction = SCALE_PIVOT_Y_FRACTION

        val t = ((raw - ALPHA_START_FRACTION) / ALPHA_SPAN_FRACTION).coerceIn(0f, 1f)
        val smoothAlpha = t * t * (3f - 2f * t)
        outState.backgroundAlpha = smoothAlpha
        outState.contentAlpha = smoothAlpha
    }

    override fun shouldSkipSiblingOverlapClippingWhileAppearing(): Boolean = true

    override fun shouldDisableNotificationShelf(
        isShadeExpanded: Boolean,
        isOnKeyguardOrLockscreen: Boolean,
        isDozing: Boolean,
        isPulsing: Boolean,
    ): Boolean {
        // Keep unlocked expanded Notification Shade flowing continuously downward with full
        // vertical scrolling instead of collapsing overflow notifications into the shelf pill,
        // while preserving stock NotificationShelf behavior on Lockscreen / AOD / pulsing.
        return isShadeExpanded && !isOnKeyguardOrLockscreen && !isDozing && !isPulsing
    }

    override fun shouldSuppressHeadsUpInQuickSettings(): Boolean = true

    override fun isLockscreenCompactModeSupported(): Boolean = true

    override fun shouldUseLockscreenBloomMotion(
        isOnLockscreen: Boolean,
        isCompactDeckExpanded: Boolean,
    ): Boolean {
        // Plan A (full ConstrainedNotificationStack on Lockscreen) uses smooth critically-damped
        // lockscreen bloom/recede motion during Lockscreen <-> Shade transitions. When Plan B
        // expands from its compact stacked deck, AviumLockscreenHost owns the spring enter/exit
        // choreography, so suppress redundant bloom to prevent double-alpha/double-scale artifacts.
        return isOnLockscreen && !isCompactDeckExpanded
    }

    private companion object {
        const val APPEAR_LEAD_IN_DELAY_MS = 30L
        const val MIN_APPEAR_DURATION_MS = 420L
        const val MAX_TRAVEL_DP = 22f
        const val MAX_TRAVEL_HEIGHT_FRACTION = 0.28f
        const val START_SCALE = 0.90f
        const val SCALE_PIVOT_Y_FRACTION = 0.35f
        const val ALPHA_START_FRACTION = 0.05f
        const val ALPHA_SPAN_FRACTION = 0.52f
    }
}
