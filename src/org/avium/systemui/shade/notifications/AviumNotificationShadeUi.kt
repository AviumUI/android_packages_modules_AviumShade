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

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.avium.systemui.shade.notifications

import android.content.Context
import android.text.format.DateFormat
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import org.avium.systemui.plugin.shade.ShadeClearabilityListener
import org.avium.systemui.shade.ui.AviumHostSlotView
import org.avium.systemui.shade.ui.AviumTooltip
import org.avium.systemui.shade.ui.LocalAviumHostContext
import org.avium.systemui.shade.ui.LocalAviumShadeHost
import org.avium.systemui.shade.ui.LocalAviumSurfaceColors

/**
 * Editorial full-bleed portrait Notification Shade header:
 * - Upper row: Left = Date + Large Clock (clickable to launch Clock);
 *              Right = Circular Notification History & Notification Settings buttons
 * - Lower row: Left = Carrier name(s), Right = StatusIcons + Battery.
 */
@Composable
internal fun AviumNotificationShadeHeader(
    carrierSlot: View?,
    statusIconsSlot: View?,
    onClockClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val host = LocalAviumShadeHost.current
    val hostContext = LocalAviumHostContext.current
    val anchorView = LocalView.current
    val configuration = LocalConfiguration.current
    val nowMillis = rememberCurrentTimeTickMillis()
    val dateText = remember(nowMillis, configuration) { formatNotificationDate(nowMillis) }
    val timeText =
        remember(nowMillis, hostContext, configuration) {
            formatNotificationTime(hostContext, nowMillis)
        }

    val historyDesc =
        remember(host, configuration) {
            host.getHostString("manage_notifications_history_text", "Notification history")
        }
    val settingsDesc =
        remember(host, configuration) {
            host.getHostString("manage_notifications_text", "Notification settings")
        }

    val onSurface = MaterialTheme.colorScheme.onSurface
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    val buttonSize = 40.dp
    val iconSize = 20.dp

    Column(
        modifier = modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Row 1: Left = Date & Large Time, Right = History + Notification Settings buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier =
                    Modifier.weight(1f, fill = false)
                        .padding(end = 12.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = onClockClicked,
                        ),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                Text(
                    text = dateText,
                    color = onSurface.copy(alpha = 0.88f),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                )
                Text(
                    text = timeText,
                    color = onSurface,
                    style =
                        MaterialTheme.typography.displayMediumEmphasized.copy(
                            fontSize = 40.sp,
                            lineHeight = 44.sp,
                            letterSpacing = (-0.5).sp,
                            fontFeatureSettings = "tnum",
                        ),
                    maxLines = 1,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AviumNotificationHeaderCircleButton(
                    icon = AviumNotifHistoryIcon,
                    contentDescription = historyDesc,
                    buttonSize = buttonSize,
                    iconSize = iconSize,
                    borderColor = borderColor,
                    onClick = { host.startNotificationHistory(anchorView) },
                )
                AviumNotificationHeaderCircleButton(
                    icon = AviumNotifBellSettingsIcon,
                    contentDescription = settingsDesc,
                    buttonSize = buttonSize,
                    iconSize = iconSize,
                    borderColor = borderColor,
                    onClick = { host.startNotificationSettings(anchorView) },
                )
            }
        }

        // Row 2: Left = Carrier, Right = StatusIcons + Battery
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f, fill = false).padding(end = 12.dp)) {
                AviumHostSlotView(slotView = carrierSlot)
            }
            AviumHostSlotView(slotView = statusIconsSlot)
        }
    }
}

/**
 * Bottom centered Material 3 circular clear-all button with a clean centered close ('X') icon.
 * Appears smoothly only when there are clearable notifications.
 */
@Composable
internal fun AviumNotificationShadeClearAllButton(
    onClearAll: (hideSilentSection: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val host = LocalAviumShadeHost.current
    val configuration = LocalConfiguration.current
    var hasClearable by remember(host) { mutableStateOf(host.hasClearableNotifications()) }
    var hasNonClearableSilent by
        remember(host) { mutableStateOf(host.hasNonClearableSilentNotifications()) }

    DisposableEffect(host) {
        hasClearable = host.hasClearableNotifications()
        hasNonClearableSilent = host.hasNonClearableSilentNotifications()
        val listener =
            ShadeClearabilityListener { clearable, nonClearableSilent ->
                hasClearable = clearable
                hasNonClearableSilent = nonClearableSilent
            }
        host.addClearabilityListener(listener)
        onDispose { host.removeClearabilityListener(listener) }
    }

    val haptic = LocalHapticFeedback.current
    val clearAllLabel =
        remember(host, configuration) {
            host.getHostString("clear_all_notifications_text", "Clear all")
        }
    val clearAllDesc =
        remember(host, configuration) {
            host.getHostString("accessibility_clear_all", "Clear all notifications")
        }
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
    val containerColor = LocalAviumSurfaceColors.current.surfaceEffect1

    AnimatedVisibility(
        visible = hasClearable,
        modifier = modifier,
        enter =
            fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) +
                scaleIn(
                    initialScale = 0.78f,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                ),
        exit =
            fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                scaleOut(
                    targetScale = 0.80f,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                ),
    ) {
        AviumTooltip(text = clearAllLabel) { tooltipMod ->
            FilledTonalIconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClearAll(!hasNonClearableSilent)
                },
                shape = CircleShape,
                colors =
                    IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = containerColor,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                modifier =
                    tooltipMod
                        .size(52.dp)
                        .border(width = 1.dp, color = borderColor, shape = CircleShape)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .semantics {
                            role = Role.Button
                            contentDescription = clearAllDesc
                        },
            ) {
                Icon(
                    imageVector = AviumNotifClearCloseIcon,
                    contentDescription = clearAllDesc,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun AviumNotificationHeaderCircleButton(
    icon: ImageVector,
    contentDescription: String,
    buttonSize: Dp,
    iconSize: Dp,
    borderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor = LocalAviumSurfaceColors.current.surfaceEffect1
    val iconColor = MaterialTheme.colorScheme.onSurface

    AviumTooltip(text = contentDescription) { tooltipMod ->
        Box(
            modifier =
                modifier
                    .then(tooltipMod)
                    .size(buttonSize)
                    .clip(CircleShape)
                    .background(bgColor, CircleShape)
                    .border(width = 1.dp, color = borderColor, shape = CircleShape)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .indication(
                        interactionSource,
                        ripple(focusRingShape = CircleShape, radius = buttonSize / 2),
                    )
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = contentDescription,
                        onClick = onClick,
                    )
                    .semantics {
                        role = Role.Button
                        this.contentDescription = contentDescription
                    },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize),
                tint = iconColor,
            )
        }
    }
}

@Composable
private fun rememberCurrentTimeTickMillis(): Long {
    val configuration = LocalConfiguration.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(configuration) {
        while (true) {
            val now = System.currentTimeMillis()
            nowMillis = now
            val delayToNextMinuteMs = (60_000L - (now % 60_000L)).coerceIn(250L, 60_000L) + 50L
            delay(delayToNextMinuteMs)
        }
    }
    return nowMillis
}

private fun formatNotificationDate(millis: Long): String {
    val locale = Locale.getDefault()
    val date = Date(millis)
    return if (locale.language == "zh") {
        SimpleDateFormat("M月d日 EEE", locale).format(date)
    } else {
        val pattern = DateFormat.getBestDateTimePattern(locale, "EEEMMMd")
        SimpleDateFormat(pattern, locale).format(date)
    }
}

private fun formatNotificationTime(context: Context, millis: Long): String {
    val locale = Locale.getDefault()
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
    return SimpleDateFormat(pattern, locale).format(Date(millis))
}

/** Material rounded History clock icon (counter-clockwise arc + arrow + hands). */
private val AviumNotifHistoryIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "AviumNotifHistory",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(3.5f, 12f)
            arcTo(8.5f, 8.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 6.2f, 18.2f)
        }
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(3.5f, 7.5f)
            verticalLineTo(12f)
            horizontalLineTo(8f)
        }
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12f, 7.5f)
            verticalLineTo(12f)
            lineTo(15.2f, 14f)
        }
    }.build()
}

/** Notification bell with a small gear badge at the upper-right, matching the reference icon. */
private val AviumNotifBellSettingsIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "AviumNotifBellSettings",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(11f, 3.2f)
            curveTo(10.35f, 3.2f, 9.8f, 3.72f, 9.8f, 4.38f)
            verticalLineTo(4.78f)
            curveTo(7.15f, 5.36f, 5.2f, 7.72f, 5.2f, 10.6f)
            verticalLineTo(15.0f)
            lineTo(3.6f, 16.8f)
            curveTo(3.25f, 17.2f, 3.54f, 17.85f, 4.08f, 17.85f)
            horizontalLineTo(17.92f)
            curveTo(18.46f, 17.85f, 18.75f, 17.2f, 18.4f, 16.8f)
            lineTo(16.8f, 15.0f)
            verticalLineTo(12.2f)
            curveTo(16.0f, 12.45f, 15.1f, 12.35f, 14.35f, 11.9f)
            curveTo(12.8f, 11.0f, 12.25f, 9.0f, 13.15f, 7.45f)
            curveTo(13.55f, 6.75f, 14.15f, 6.25f, 14.85f, 5.98f)
            curveTo(14.1f, 5.36f, 13.2f, 4.94f, 12.2f, 4.78f)
            verticalLineTo(4.38f)
            curveTo(12.2f, 3.72f, 11.65f, 3.2f, 11f, 3.2f)
            close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(9.1f, 19.0f)
            arcTo(2.0f, 2.0f, 0f, isMoreThanHalf = false, isPositiveArc = false, 12.9f, 19.0f)
            close()
        }
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.65f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(19.3f, 7.8f)
            arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 15.7f, 7.8f)
            arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 19.3f, 7.8f)
            moveTo(17.5f, 4.7f); verticalLineTo(5.7f)
            moveTo(17.5f, 9.9f); verticalLineTo(10.9f)
            moveTo(14.8f, 6.25f); lineTo(15.65f, 6.75f)
            moveTo(19.35f, 8.85f); lineTo(20.2f, 9.35f)
            moveTo(20.2f, 6.25f); lineTo(19.35f, 6.75f)
            moveTo(15.65f, 8.85f); lineTo(14.8f, 9.35f)
        }
    }.build()
}

/** Clean rounded Material 3 'X' icon for the bottom circular Clear All button. */
private val AviumNotifClearCloseIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "AviumNotifClearClose",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(6.5f, 6.5f)
            lineTo(17.5f, 17.5f)
            moveTo(17.5f, 6.5f)
            lineTo(6.5f, 17.5f)
        }
    }.build()
}
