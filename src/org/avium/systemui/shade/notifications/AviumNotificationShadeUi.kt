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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compose.animation.Expandable
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.systemui.animation.Expandable as SysUiExpandable
import com.android.systemui.qs.panels.ui.compose.Tooltip
import com.android.systemui.res.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.avium.systemui.shade.dagger.AviumShadeDialogServices

/**
 * Editorial full-bleed portrait Notification Shade header:
 * - Upper row: Left = Date + Large Clock (clickable to launch Clock);
 *              Right = Circular Notification History & Notification Settings buttons
 * - Lower row: Left = Carrier name(s), Right = StatusIcons + Battery.
 */
@Composable
internal fun AviumNotificationShadeHeader(
    carrier: @Composable () -> Unit,
    statusIcons: @Composable () -> Unit,
    onClockClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val nowMillis = rememberCurrentTimeTickMillis(context)
    val dateText = remember(nowMillis, context) { formatNotificationDate(nowMillis) }
    val timeText = remember(nowMillis, context) { formatNotificationTime(context, nowMillis) }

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
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                Text(
                    text = timeText,
                    color = onSurface,
                    fontSize = 40.sp,
                    lineHeight = 44.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.5).sp,
                    style =
                        MaterialTheme.typography.displaySmall.copy(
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
                    contentDescription = stringResource(R.string.manage_notifications_history_text),
                    buttonSize = buttonSize,
                    iconSize = iconSize,
                    borderColor = borderColor,
                    onClick = { expandable ->
                        AviumShadeDialogServices.startNotificationHistory(expandable)
                    },
                )
                AviumNotificationHeaderCircleButton(
                    icon = AviumNotifBellSettingsIcon,
                    contentDescription = stringResource(R.string.manage_notifications_text),
                    buttonSize = buttonSize,
                    iconSize = iconSize,
                    borderColor = borderColor,
                    onClick = { expandable ->
                        AviumShadeDialogServices.startNotificationSettings(expandable)
                    },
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
                carrier()
            }
            statusIcons()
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
    val hasClearable by
        AviumShadeDialogServices.hasClearableNotificationsFlow.collectAsState(initial = false)
    val hasNonClearableSilent by
        AviumShadeDialogServices.hasNonClearableSilentNotificationsFlow.collectAsState(
            initial = false
        )
    val haptic = LocalHapticFeedback.current
    val clearAllLabel = stringResource(R.string.clear_all_notifications_text)
    val clearAllDesc = stringResource(R.string.accessibility_clear_all)
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
    val containerColor = LocalAndroidColorScheme.current.surfaceEffect1

    AnimatedVisibility(
        visible = hasClearable,
        modifier = modifier,
        enter =
            fadeIn(tween(180)) +
                scaleIn(
                    initialScale = 0.78f,
                    animationSpec =
                        spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                ),
        exit =
            fadeOut(tween(150)) +
                scaleOut(
                    targetScale = 0.80f,
                    animationSpec = tween(150),
                ),
    ) {
        Tooltip(text = clearAllLabel) { tooltipMod ->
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
    onClick: (SysUiExpandable) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor = LocalAndroidColorScheme.current.surfaceEffect1
    val iconColor = MaterialTheme.colorScheme.onSurface

    Tooltip(text = contentDescription) { tooltipMod ->
        Expandable(
            color = bgColor,
            shape = CircleShape,
            onClick = onClick,
            modifier =
                modifier
                    .then(tooltipMod)
                    .size(buttonSize)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .semantics { role = Role.Button }
                    .clip(CircleShape),
            useModifierBasedImplementation = true,
            interactionSource = interactionSource,
        ) {
            Box(
                modifier =
                    Modifier.size(buttonSize)
                        .border(width = 1.dp, color = borderColor, shape = CircleShape)
                        .indication(
                            interactionSource,
                            ripple(focusRingShape = CircleShape, radius = buttonSize / 2),
                        ),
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
}

@Composable
private fun rememberCurrentTimeTickMillis(context: Context): Long {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    DisposableEffect(context) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    nowMillis = System.currentTimeMillis()
                }
            }
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_LOCALE_CHANGED)
            }
        context.registerReceiver(receiver, filter)
        nowMillis = System.currentTimeMillis()
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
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
            // Outer circular arc (~310 deg)
            moveTo(3.5f, 12f)
            arcTo(8.5f, 8.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 6.2f, 18.2f)
        }
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            // Arrow head on top-left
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
            // Clock hands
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
        // Bell body (filled with soft upper-right cutout clearance for gear)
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
        // Bell clapper
        path(fill = SolidColor(Color.Black)) {
            moveTo(9.1f, 19.0f)
            arcTo(2.0f, 2.0f, 0f, isMoreThanHalf = false, isPositiveArc = false, 12.9f, 19.0f)
            close()
        }
        // Compact settings gear at upper-right (center ~17.5, 7.8)
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.65f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            // Gear center ring
            moveTo(19.3f, 7.8f)
            arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 15.7f, 7.8f)
            arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 19.3f, 7.8f)
            // 6 short gear teeth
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
