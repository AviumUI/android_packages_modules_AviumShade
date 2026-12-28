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
import android.view.Display
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import org.avium.motion.blur.AviumProgressiveBlur

/**
 * Hosts the Notification Shade foreground chrome (Editorial Header + bottom M3 Clear-All button)
 * inside `SceneWindowRootView` directly above `SharedNotificationContainer` (`NSSL`) so scrolling
 * notification cards and media physically pass underneath the carrier, status icons, clock, and
 * action buttons without ever overlapping or intercepting header/button clicks.
 *
 * Scoped per `displayId` so multi-display setups never overwrite each other.
 */
internal object AviumNotificationForegroundHost {
    private val contentByDisplay = mutableStateMapOf<Int, (@Composable BoxScope.() -> Unit)?>()

    fun setContent(displayId: Int = Display.DEFAULT_DISPLAY, value: (@Composable BoxScope.() -> Unit)?) {
        if (value == null) {
            contentByDisplay.remove(displayId)
        } else {
            contentByDisplay[displayId] = value
        }
    }

    @Composable
    fun Render(
        onHasContentChanged: (Boolean) -> Unit,
        modifier: Modifier = Modifier,
    ) {
        val displayId = LocalView.current.display?.displayId ?: Display.DEFAULT_DISPLAY
        val current = contentByDisplay[displayId]
        val hasContent = current != null
        LaunchedEffect(hasContent) { onHasContentChanged(hasContent) }
        if (current != null) {
            Box(modifier = modifier.fillMaxSize()) {
                current()
            }
        }
    }
}

/**
 * Notification Shade wrapper around the system-wide [AviumProgressiveBlur] multi-level continuous
 * Gaussian progressive edge blur + long-distance alpha fade-out RenderEffect.
 *
 * Used identically by both:
 * - `NotificationStackScrollLayout` (via a reused hardware `RenderNode`)
 * - `NotificationsShadeOverlay` Compose scroll content (Media / EmptyShade via `graphicsLayer`)
 */
internal object AviumProgressiveEdgeFade {
    // Keep clearTop strictly above both Media (headerBottom + 8dp) and the resting first
    // notification row (~headerBottom + 14dp) so scrolled-to-top cards remain 100% sharp with
    // zero top-band GPU work, while still leaving a smooth melt zone below the carrier row.
    private const val TOP_BLUR_BELOW_HEADER_DP = 6f
    private const val TOP_ALPHA_START_BELOW_HEADER_DP = 4f
    private const val TOP_BLUR_RAMP_ABOVE_HEADER_DP = 44f
    private const val TOP_ALPHA_END_ABOVE_HEADER_DP = 14f
    private const val TOP_MAX_BLUR_DP = 28f

    // Keep clearBottom strictly below the resting last notification row (bottom spacer is
    // navBarBottom + 94dp, NSSL bottom inset is ~16dp -> >= 8dp sharp clearance above blur start)
    // and cleanly above the floating Clear-All button so scrolled-to-bottom cards stay 100% sharp.
    private const val BOTTOM_BLUR_START_ABOVE_NAV_DP = 70f
    private const val BOTTOM_ALPHA_START_ABOVE_NAV_DP = 66f
    private const val BOTTOM_MAX_BLUR_DP = 24f

    /** Native 1.0x localized edge bands eliminate mosaic, layer-desync jitter, and scaled mask re-uploads. */
    const val BAND_RENDER_SCALE = 1.0f

    fun computeClearZoneBounds(
        headerBottomPx: Float,
        navBarBottomPx: Float,
        viewportHeightPx: Float,
        density: Float,
        outTopBottom: FloatArray,
    ): Boolean {
        if (headerBottomPx <= 1f || viewportHeightPx <= headerBottomPx || density <= 0f) {
            return false
        }
        val topBlurStartY = headerBottomPx + TOP_BLUR_BELOW_HEADER_DP * density
        val bottomBlurStartY =
            (viewportHeightPx - navBarBottomPx - BOTTOM_BLUR_START_ABOVE_NAV_DP * density)
                .coerceAtLeast(topBlurStartY + 32f * density)
        outTopBottom[0] = topBlurStartY
        outTopBottom[1] = bottomBlurStartY
        return true
    }

    fun topBandPadPx(density: Float): Int =
        AviumProgressiveBlur.computeEdgeBandPadPx(TOP_MAX_BLUR_DP * density)

    fun bottomBandPadPx(density: Float): Int =
        AviumProgressiveBlur.computeEdgeBandPadPx(BOTTOM_MAX_BLUR_DP * density)

    fun createTopBandRenderEffect(
        clearTopPx: Int,
        headerBottomPx: Float,
        density: Float,
    ): RenderEffect? {
        if (clearTopPx <= 1 || headerBottomPx <= 1f || density <= 0f) {
            return null
        }
        val s = BAND_RENDER_SCALE
        val topBlurStartY = clearTopPx.toFloat() * s
        val topAlphaStartY =
            (headerBottomPx + TOP_ALPHA_START_BELOW_HEADER_DP * density)
                .coerceIn(16f * density, clearTopPx.toFloat()) * s
        val topBlurEndY =
            (headerBottomPx - TOP_BLUR_RAMP_ABOVE_HEADER_DP * density).coerceAtLeast(0f) * s
        val topAlphaEndY =
            (headerBottomPx - TOP_ALPHA_END_ABOVE_HEADER_DP * density)
                .coerceAtLeast(headerBottomPx * 0.85f) * s
        return AviumProgressiveBlur.createRenderEffect(
            AviumProgressiveBlur.Config(
                topBlurStartY = topBlurStartY,
                topBlurEndY = topBlurEndY,
                topMaxBlurPx = TOP_MAX_BLUR_DP * density * s,
                topAlphaStartY = topAlphaStartY,
                topAlphaEndY = topAlphaEndY,
                topAlphaPower = 1.55f,
                fadeTopAlpha = true,
                blurCurvePower = 1.25f,
                blurEnabled = true,
            )
        )
    }

    fun createBottomBandRenderEffect(
        clearBottomPx: Int,
        bottomBandTopPx: Int,
        navBarBottomPx: Float,
        viewportHeightPx: Int,
        density: Float,
    ): RenderEffect? {
        if (viewportHeightPx <= clearBottomPx + 1 || density <= 0f) {
            return null
        }
        val s = BAND_RENDER_SCALE
        val localOffset = bottomBandTopPx.toFloat()
        val bottomBlurStartLocal = (clearBottomPx - bottomBandTopPx).toFloat().coerceAtLeast(0f) * s
        val bottomBlurEndLocal = (viewportHeightPx - bottomBandTopPx).toFloat() * s
        val rawBottomAlphaStart =
            (viewportHeightPx - navBarBottomPx - BOTTOM_ALPHA_START_ABOVE_NAV_DP * density)
                .coerceAtLeast(clearBottomPx.toFloat())
        val bottomAlphaStartLocal =
            ((rawBottomAlphaStart - localOffset) * s).coerceAtLeast(bottomBlurStartLocal)
        return AviumProgressiveBlur.createRenderEffect(
            AviumProgressiveBlur.Config(
                bottomBlurStartY = bottomBlurStartLocal,
                bottomBlurEndY = bottomBlurEndLocal,
                bottomMaxBlurPx = BOTTOM_MAX_BLUR_DP * density * s,
                bottomAlphaStartY = bottomAlphaStartLocal,
                bottomAlphaEndY = bottomBlurEndLocal,
                bottomAlphaPower = 1.45f,
                fadeBottomAlpha = true,
                blurCurvePower = 1.45f,
                blurEnabled = true,
            )
        )
    }

    fun createRenderEffect(
        statusBarTopPx: Float,
        headerBottomPx: Float,
        navBarBottomPx: Float,
        viewportHeightPx: Float,
        density: Float,
    ): RenderEffect? {
        if (headerBottomPx <= 1f || viewportHeightPx <= headerBottomPx || density <= 0f) {
            return null
        }
        val topBlurStartY = headerBottomPx + TOP_BLUR_BELOW_HEADER_DP * density
        val topAlphaStartY = (headerBottomPx + TOP_ALPHA_START_BELOW_HEADER_DP * density)
            .coerceAtLeast(16f * density)
        val bottomBlurStartY = (viewportHeightPx - navBarBottomPx - BOTTOM_BLUR_START_ABOVE_NAV_DP * density)
            .coerceAtLeast(topBlurStartY + 32f * density)
        val bottomAlphaStartY = (viewportHeightPx - navBarBottomPx - BOTTOM_ALPHA_START_ABOVE_NAV_DP * density)
            .coerceAtLeast(bottomBlurStartY)

        val topBlurEndY =
            (headerBottomPx - TOP_BLUR_RAMP_ABOVE_HEADER_DP * density).coerceAtLeast(0f)
        val topAlphaEndY =
            (headerBottomPx - TOP_ALPHA_END_ABOVE_HEADER_DP * density)
                .coerceAtLeast(headerBottomPx * 0.85f)
        return AviumProgressiveBlur.createRenderEffect(
            AviumProgressiveBlur.Config(
                topBlurStartY = topBlurStartY,
                topBlurEndY = topBlurEndY,
                topMaxBlurPx = TOP_MAX_BLUR_DP * density,
                topAlphaStartY = topAlphaStartY,
                topAlphaEndY = topAlphaEndY,
                topAlphaPower = 1.55f,
                fadeTopAlpha = true,
                bottomBlurStartY = bottomBlurStartY,
                bottomBlurEndY = viewportHeightPx,
                bottomMaxBlurPx = BOTTOM_MAX_BLUR_DP * density,
                bottomAlphaStartY = bottomAlphaStartY,
                bottomAlphaEndY = viewportHeightPx,
                bottomAlphaPower = 1.45f,
                fadeBottomAlpha = true,
                blurCurvePower = 1.25f,
                blurEnabled = true,
            )
        )
    }
}
