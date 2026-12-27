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
import android.graphics.RuntimeShader
import android.view.Display
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import kotlin.math.roundToInt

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
 * GPU-accelerated 2-pass separable 17-tap Gaussian progressive blur + long-distance alpha fade-out
 * RenderEffect for the full-bleed Notification Shade scroll viewport.
 *
 * Used identically by both:
 * - `NotificationStackScrollLayout` (via a reused hardware `RenderNode`)
 * - `NotificationsShadeOverlay` Compose scroll content (Media / EmptyShade via `graphicsLayer`)
 *
 * Top zone:
 * - Resting content begins at `headerBottomPx + 8dp` and remains 100% sharp & opaque.
 * - Scrolling upward underneath the carrier row, status icons, clock, and date progressively
 *   blurs (`0dp -> 32dp`) and fades (`1.0 -> 0.0`) all the way to the top edge of the screen (`y = 0`).
 *
 * Bottom zone:
 * - Begins just ABOVE the floating circular Clear-All 'X' button (`navBar + 86dp` blur,
 *   `navBar + 82dp` fade, while the 52dp button sits at `navBar + 18dp..70dp`) so overflowing cards
 *   start blurring & dissolving just before reaching the button and fade smoothly (`0dp -> 24dp`,
 *   `1.0 -> 0.0`) all the way to the bottom edge of the screen (`y = viewportHeightPx`).
 * - Paired with `navBar + 94dp` bottom scroll clearance in `NotificationsShadeOverlay` so the last
 *   notification rests cleanly above `bottomBlurStartY` with zero blur when scrolled to the bottom.
 */
internal object AviumProgressiveEdgeFade {
    private const val TOP_BLUR_BELOW_HEADER_DP = 7.5f
    private const val TOP_ALPHA_START_BELOW_HEADER_DP = 5f
    private const val TOP_MAX_BLUR_DP = 32f

    private const val BOTTOM_BLUR_START_ABOVE_NAV_DP = 86f
    private const val BOTTOM_ALPHA_START_ABOVE_NAV_DP = 82f
    private const val BOTTOM_MAX_BLUR_DP = 24f

    private const val HORIZONTAL_BLUR_AGSL =
        """
        uniform shader inputShader;
        uniform float uTopBlurStartY;
        uniform float uTopBlurEndY;
        uniform float uTopMaxRadius;
        uniform float uBottomBlurStartY;
        uniform float uBottomBlurEndY;
        uniform float uBottomMaxRadius;

        half4 main(float2 coord) {
            float tTop = clamp((uTopBlurStartY - coord.y) / max(uTopBlurStartY - uTopBlurEndY, 1.0), 0.0, 1.0);
            float tBot = clamp((coord.y - uBottomBlurStartY) / max(uBottomBlurEndY - uBottomBlurStartY, 1.0), 0.0, 1.0);
            float rTop = pow(tTop, 1.15) * uTopMaxRadius;
            float rBot = pow(tBot, 1.15) * uBottomMaxRadius;
            float radius = max(rTop, rBot);
            if (radius < 0.35) {
                return inputShader.eval(coord);
            }
            float stepPx = radius / 8.0;
            half4 sum = inputShader.eval(coord) * 0.12563;
            sum += (inputShader.eval(coord + float2(stepPx * 1.0, 0.0)) + inputShader.eval(coord - float2(stepPx * 1.0, 0.0))) * 0.11964;
            sum += (inputShader.eval(coord + float2(stepPx * 2.0, 0.0)) + inputShader.eval(coord - float2(stepPx * 2.0, 0.0))) * 0.10334;
            sum += (inputShader.eval(coord + float2(stepPx * 3.0, 0.0)) + inputShader.eval(coord - float2(stepPx * 3.0, 0.0))) * 0.08095;
            sum += (inputShader.eval(coord + float2(stepPx * 4.0, 0.0)) + inputShader.eval(coord - float2(stepPx * 4.0, 0.0))) * 0.05752;
            sum += (inputShader.eval(coord + float2(stepPx * 5.0, 0.0)) + inputShader.eval(coord - float2(stepPx * 5.0, 0.0))) * 0.03706;
            sum += (inputShader.eval(coord + float2(stepPx * 6.0, 0.0)) + inputShader.eval(coord - float2(stepPx * 6.0, 0.0))) * 0.02166;
            sum += (inputShader.eval(coord + float2(stepPx * 7.0, 0.0)) + inputShader.eval(coord - float2(stepPx * 7.0, 0.0))) * 0.01148;
            sum += (inputShader.eval(coord + float2(stepPx * 8.0, 0.0)) + inputShader.eval(coord - float2(stepPx * 8.0, 0.0))) * 0.00552;
            return sum;
        }
        """

    private const val VERTICAL_BLUR_FADE_AGSL =
        """
        uniform shader inputShader;
        uniform float uTopBlurStartY;
        uniform float uTopBlurEndY;
        uniform float uTopMaxRadius;
        uniform float uTopAlphaStartY;
        uniform float uTopAlphaEndY;
        uniform float uBottomBlurStartY;
        uniform float uBottomBlurEndY;
        uniform float uBottomMaxRadius;
        uniform float uBottomAlphaStartY;
        uniform float uBottomAlphaEndY;

        half4 main(float2 coord) {
            if (coord.y <= uTopAlphaEndY || coord.y >= uBottomAlphaEndY) {
                return half4(0.0);
            }
            float tTop = clamp((uTopBlurStartY - coord.y) / max(uTopBlurStartY - uTopBlurEndY, 1.0), 0.0, 1.0);
            float tBot = clamp((coord.y - uBottomBlurStartY) / max(uBottomBlurEndY - uBottomBlurStartY, 1.0), 0.0, 1.0);
            float rTop = pow(tTop, 1.15) * uTopMaxRadius;
            float rBot = pow(tBot, 1.15) * uBottomMaxRadius;
            float radius = max(rTop, rBot);

            half4 color;
            if (radius < 0.35) {
                color = inputShader.eval(coord);
            } else {
                float stepPx = radius / 8.0;
                color = inputShader.eval(coord) * 0.12563;
                color += (inputShader.eval(coord + float2(0.0, stepPx * 1.0)) + inputShader.eval(coord - float2(0.0, stepPx * 1.0))) * 0.11964;
                color += (inputShader.eval(coord + float2(0.0, stepPx * 2.0)) + inputShader.eval(coord - float2(0.0, stepPx * 2.0))) * 0.10334;
                color += (inputShader.eval(coord + float2(0.0, stepPx * 3.0)) + inputShader.eval(coord - float2(0.0, stepPx * 3.0))) * 0.08095;
                color += (inputShader.eval(coord + float2(0.0, stepPx * 4.0)) + inputShader.eval(coord - float2(0.0, stepPx * 4.0))) * 0.05752;
                color += (inputShader.eval(coord + float2(0.0, stepPx * 5.0)) + inputShader.eval(coord - float2(0.0, stepPx * 5.0))) * 0.03706;
                color += (inputShader.eval(coord + float2(0.0, stepPx * 6.0)) + inputShader.eval(coord - float2(0.0, stepPx * 6.0))) * 0.02166;
                color += (inputShader.eval(coord + float2(0.0, stepPx * 7.0)) + inputShader.eval(coord - float2(0.0, stepPx * 7.0))) * 0.01148;
                color += (inputShader.eval(coord + float2(0.0, stepPx * 8.0)) + inputShader.eval(coord - float2(0.0, stepPx * 8.0))) * 0.00552;
            }

            float aTopLin = clamp((coord.y - uTopAlphaEndY) / max(uTopAlphaStartY - uTopAlphaEndY, 1.0), 0.0, 1.0);
            float aTop = pow(aTopLin, 1.35);

            float aBotLin = clamp((uBottomAlphaEndY - coord.y) / max(uBottomAlphaEndY - uBottomAlphaStartY, 1.0), 0.0, 1.0);
            float aBot = pow(aBotLin, 1.40);

            return color * half(aTop * aBot);
        }
        """

    private data class EdgeFadeCacheKey(
        val topBlurStartPx: Int,
        val bottomBlurStartPx: Int,
        val viewportHeightPx: Int,
        val densityMilli: Int,
    )

    private val effectCache = LinkedHashMap<EdgeFadeCacheKey, RenderEffect>(4, 0.75f, true)
    private const val MAX_CACHE_SIZE = 4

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
        val topBlurEndY = 0f
        val topAlphaStartY = (headerBottomPx + TOP_ALPHA_START_BELOW_HEADER_DP * density)
            .coerceAtLeast(16f * density)
        val topAlphaEndY = 0f
        val topMaxRadius = TOP_MAX_BLUR_DP * density

        val bottomBlurEndY = viewportHeightPx
        val bottomBlurStartY = (viewportHeightPx - navBarBottomPx - BOTTOM_BLUR_START_ABOVE_NAV_DP * density)
            .coerceAtLeast(topBlurStartY + 32f * density)
        val bottomAlphaStartY = (viewportHeightPx - navBarBottomPx - BOTTOM_ALPHA_START_ABOVE_NAV_DP * density)
            .coerceAtLeast(bottomBlurStartY)
        val bottomAlphaEndY = viewportHeightPx
        val bottomMaxRadius = BOTTOM_MAX_BLUR_DP * density

        val cacheKey =
            EdgeFadeCacheKey(
                topBlurStartPx = topBlurStartY.roundToInt(),
                bottomBlurStartPx = bottomBlurStartY.roundToInt(),
                viewportHeightPx = viewportHeightPx.roundToInt(),
                densityMilli = (density * 1000f).roundToInt(),
            )
        synchronized(effectCache) {
            effectCache[cacheKey]?.let { return it }
        }

        val created =
            runCatching {
                val hShader =
                    RuntimeShader(HORIZONTAL_BLUR_AGSL).apply {
                        setFloatUniform("uTopBlurStartY", topBlurStartY)
                        setFloatUniform("uTopBlurEndY", topBlurEndY)
                        setFloatUniform("uTopMaxRadius", topMaxRadius)
                        setFloatUniform("uBottomBlurStartY", bottomBlurStartY)
                        setFloatUniform("uBottomBlurEndY", bottomBlurEndY)
                        setFloatUniform("uBottomMaxRadius", bottomMaxRadius)
                    }
                val vShader =
                    RuntimeShader(VERTICAL_BLUR_FADE_AGSL).apply {
                        setFloatUniform("uTopBlurStartY", topBlurStartY)
                        setFloatUniform("uTopBlurEndY", topBlurEndY)
                        setFloatUniform("uTopMaxRadius", topMaxRadius)
                        setFloatUniform("uTopAlphaStartY", topAlphaStartY)
                        setFloatUniform("uTopAlphaEndY", topAlphaEndY)
                        setFloatUniform("uBottomBlurStartY", bottomBlurStartY)
                        setFloatUniform("uBottomBlurEndY", bottomBlurEndY)
                        setFloatUniform("uBottomMaxRadius", bottomMaxRadius)
                        setFloatUniform("uBottomAlphaStartY", bottomAlphaStartY)
                        setFloatUniform("uBottomAlphaEndY", bottomAlphaEndY)
                    }
                val hEffect = RenderEffect.createRuntimeShaderEffect(hShader, "inputShader")
                val vEffect = RenderEffect.createRuntimeShaderEffect(vShader, "inputShader")
                RenderEffect.createChainEffect(vEffect, hEffect)
            }.getOrNull() ?: return null

        synchronized(effectCache) {
            effectCache[cacheKey] = created
            if (effectCache.size > MAX_CACHE_SIZE) {
                val oldest = effectCache.entries.iterator().next().key
                effectCache.remove(oldest)
            }
        }
        return created
    }
}
