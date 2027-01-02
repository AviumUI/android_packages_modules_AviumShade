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

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.avium.systemui.shade.R as ShadeR
import org.avium.systemui.shade.ui.AviumDashboard2GearIcon
import org.avium.systemui.shade.ui.AviumHostSlotView
import org.avium.systemui.shade.ui.AviumTileDefaults
import org.avium.systemui.shade.ui.AviumTooltip
import org.avium.systemui.shade.ui.LocalAviumShadeHost
import org.avium.systemui.shade.ui.LocalAviumSurfaceColors

internal fun isAviumCompactPhoneLandscape(screenWidthDp: Int, screenHeightDp: Int): Boolean =
    screenWidthDp > screenHeightDp && screenHeightDp < 500

@Composable
internal fun isAviumPhoneLandscape(): Boolean {
    val cfg = LocalConfiguration.current
    return isAviumCompactPhoneLandscape(cfg.screenWidthDp, cfg.screenHeightDp)
}

/**
 * Full-bleed Control Center header (no date/clock):
 * - Portrait: 2 rows (Row 1: Edit left, Shade Settings + Settings + Power right;
 *   Row 2: Carrier name(s) left, StatusIcons + Battery right).
 * - Compact phone landscape: 1 fused 38dp row (Carrier left; StatusIcons + divider + action
 *   buttons right; Edit button hidden since landscape editing is disabled).
 */
@Composable
internal fun AviumQuickSettingsHeader(
    actionsSlot: View?,
    statusRowSlot: View?,
    carrierSlot: View? = null,
    statusIconsSlot: View? = null,
    modifier: Modifier = Modifier,
) {
    if (carrierSlot == null || statusIconsSlot == null) {
        Column(
            modifier = modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AviumHostSlotView(slotView = actionsSlot, fillWidth = true)
            AviumHostSlotView(slotView = statusRowSlot, fillWidth = true)
        }
        return
    }

    val isPhoneLandscape = isAviumPhoneLandscape()
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)

    Layout(
        content = {
            Box(contentAlignment = Alignment.CenterStart) {
                AviumHostSlotView(slotView = actionsSlot, fillWidth = !isPhoneLandscape)
            }
            Box(contentAlignment = Alignment.CenterStart) {
                AviumHostSlotView(slotView = carrierSlot)
            }
            Box(contentAlignment = Alignment.CenterEnd) {
                AviumHostSlotView(slotView = statusIconsSlot)
            }
            Box(Modifier.width(1.dp).height(14.dp).background(dividerColor))
        },
        modifier = modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val maxW = constraints.maxWidth
        val loose = Constraints(minWidth = 0, maxWidth = maxW, minHeight = 0, maxHeight = Constraints.Infinity)

        if (isPhoneLandscape) {
            val rowH = 38.dp.roundToPx()
            val gapPx = 10.dp.roundToPx()
            val carrierEndGapPx = 12.dp.roundToPx()

            val actionsPlaceable = measurables[0].measure(loose)
            val statusPlaceable = measurables[2].measure(loose)
            val dividerPlaceable = measurables[3].measure(loose)

            val rightClusterW =
                statusPlaceable.width + gapPx + dividerPlaceable.width + gapPx + actionsPlaceable.width
            val carrierMaxW = (maxW - rightClusterW - carrierEndGapPx).coerceAtLeast(0)
            val carrierPlaceable =
                measurables[1].measure(
                    Constraints(minWidth = 0, maxWidth = carrierMaxW, minHeight = 0, maxHeight = rowH)
                )

            val totalH = maxOf(rowH, actionsPlaceable.height, statusPlaceable.height, carrierPlaceable.height)
            layout(maxW, totalH) {
                carrierPlaceable.placeRelative(0, (totalH - carrierPlaceable.height) / 2)
                val actionsX = (maxW - actionsPlaceable.width).coerceAtLeast(0)
                val dividerX = (actionsX - gapPx - dividerPlaceable.width).coerceAtLeast(0)
                val statusX = (dividerX - gapPx - statusPlaceable.width).coerceAtLeast(0)
                statusPlaceable.placeRelative(statusX, (totalH - statusPlaceable.height) / 2)
                dividerPlaceable.placeRelative(dividerX, (totalH - dividerPlaceable.height) / 2)
                actionsPlaceable.placeRelative(actionsX, (totalH - actionsPlaceable.height) / 2)
            }
        } else {
            val topPadPx = 8.dp.roundToPx()
            val bottomPadPx = 6.dp.roundToPx()
            val rowGapPx = 12.dp.roundToPx()
            val carrierEndGapPx = 12.dp.roundToPx()

            val actionsPlaceable =
                measurables[0].measure(
                    Constraints(minWidth = maxW, maxWidth = maxW, minHeight = 0, maxHeight = Constraints.Infinity)
                )
            val statusPlaceable = measurables[2].measure(loose)
            val carrierMaxW = (maxW - statusPlaceable.width - carrierEndGapPx).coerceAtLeast(0)
            val carrierPlaceable =
                measurables[1].measure(
                    Constraints(minWidth = 0, maxWidth = carrierMaxW, minHeight = 0, maxHeight = Constraints.Infinity)
                )

            val row2H = maxOf(carrierPlaceable.height, statusPlaceable.height)
            val row2Top = topPadPx + actionsPlaceable.height + rowGapPx
            val totalH = row2Top + row2H + bottomPadPx
            layout(maxW, totalH) {
                actionsPlaceable.placeRelative(0, topPadPx)
                carrierPlaceable.placeRelative(0, row2Top + (row2H - carrierPlaceable.height) / 2)
                statusPlaceable.placeRelative(
                    (maxW - statusPlaceable.width).coerceAtLeast(0),
                    row2Top + (row2H - statusPlaceable.height) / 2,
                )
            }
        }
    }
}

@Composable
internal fun AviumShadeSettingsButton(
    onClicked: (View) -> Unit,
    useIconColorProtection: Boolean = true,
    buttonSize: Dp? = null,
    iconSize: Dp? = null,
    borderColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    val host = LocalAviumShadeHost.current
    if (!host.isDualShadeSettingsEnabled()) return

    val anchorView = LocalView.current
    val isPhoneLandscape = isAviumPhoneLandscape()
    val resolvedButtonSize = buttonSize ?: if (isPhoneLandscape) 34.dp else 38.dp
    val resolvedIconSize = iconSize ?: if (isPhoneLandscape) 17.dp else 19.dp
    val resolvedBorderColor =
        borderColor ?: MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    val contentDesc = stringResource(ShadeR.string.avium_qs_shade_settings)
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor =
        if (useIconColorProtection) LocalAviumSurfaceColors.current.surfaceEffect1
        else Color.Transparent
    val iconColor = MaterialTheme.colorScheme.onSurface

    AviumTooltip(text = contentDesc) { tooltipMod ->
        Box(
            modifier =
                modifier
                    .then(tooltipMod)
                    .size(resolvedButtonSize)
                    .clip(CircleShape)
                    .background(bgColor, CircleShape)
                    .border(width = 1.dp, color = resolvedBorderColor, shape = CircleShape)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .indication(
                        interactionSource,
                        ripple(focusRingShape = CircleShape, radius = resolvedButtonSize / 2),
                    )
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = contentDesc,
                        onClick = { onClicked(anchorView) },
                    )
                    .semantics {
                        role = Role.Button
                        contentDescription = contentDesc
                    },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = AviumDashboard2GearIcon,
                contentDescription = contentDesc,
                modifier = Modifier.size(resolvedIconSize),
                tint = iconColor,
            )
        }
    }
}
