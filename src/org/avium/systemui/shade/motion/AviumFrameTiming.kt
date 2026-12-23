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

import android.view.View
import kotlin.math.ceil

/**
 * Display-refresh-rate-aware VSync frame timing and adaptive physics sub-stepping helpers.
 *
 * All spring and blur animations run directly on the host display's live Choreographer VSync
 * (60Hz / 90Hz / 120Hz / 144Hz / LTPO VRR). These helpers replace any hardcoded initial-frame
 * step (such as 1/120s) with the display's real refresh period and choose an adaptive sub-step
 * count so semi-implicit Euler integration has identical stability & feel at every refresh rate.
 */
internal object AviumFrameTiming {
    private const val MIN_HZ = 30f
    private const val MAX_HZ = 240f
    private const val FALLBACK_HZ = 60f
    private const val TARGET_SUBSTEP_SEC = 1f / 240f

    fun framePeriodSeconds(view: View?): Float {
        val hz = view?.display?.refreshRate ?: FALLBACK_HZ
        return 1f / hz.coerceIn(MIN_HZ, MAX_HZ)
    }

    fun frameDeltaSeconds(nowNanos: Long, lastNanos: Long, view: View?): Float {
        val period = framePeriodSeconds(view)
        return if (lastNanos == 0L) {
            period
        } else {
            val maxDt = maxOf(0.032f, period * 2.5f).coerceAtMost(0.050f)
            ((nowNanos - lastNanos) * 1e-9f).coerceIn(0.001f, maxDt)
        }
    }

    fun subSteps(dtSeconds: Float): Int =
        ceil(dtSeconds / TARGET_SUBSTEP_SEC).toInt().coerceIn(2, 8)
}
