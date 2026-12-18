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

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.android.compose.animation.Expandable
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.systemui.animation.Expandable as SysUiExpandable
import com.android.systemui.common.shared.model.Icon as SysUiIcon
import com.android.systemui.common.ui.compose.load
import com.android.systemui.common.ui.icons.Dashboard2Edit
import com.android.systemui.common.ui.icons.Dashboard2Gear
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.qs.footer.ui.viewmodel.FooterActionsButtonViewModel
import com.android.systemui.qs.panels.ui.compose.Tooltip
import com.android.systemui.qs.panels.ui.compose.toolbar.IconButtonDimensions
import com.android.systemui.qs.panels.ui.compose.toolbar.PowerMenu
import com.android.systemui.qs.panels.ui.viewmodel.toolbar.ToolbarViewModel
import com.android.systemui.res.R
import com.android.systemui.scene.shared.flag.SceneContainerFlag
import com.android.systemui.shade.shared.flag.DualShadeFlag
import org.avium.systemui.shade.R as ShadeR
import org.avium.systemui.shade.dagger.AviumShadeDialogServices

/**
 * Clean 2-row full-bleed Control Center header (no date/clock):
 * Row 1: Left = Edit button, Right = Shade Settings + Settings + neutral Power buttons
 * Row 2: Left = Carrier name(s) ("SIM1 | SIM2"), Right = StatusIcons + Battery.
 */
@Composable
internal fun AviumQuickSettingsHeader(
    actions: @Composable () -> Unit,
    statusRow: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        actions()
        statusRow()
    }
}

@Composable
internal fun AviumCompactHeaderToolbar(
    viewModel: ToolbarViewModel,
    isFullyVisible: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    val buttonSize = 38.dp
    val iconSize = 19.dp

    Row(
        modifier = modifier.fillMaxWidth().height(buttonSize),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: Circular neutral Edit button
        val editModeButtonViewModel =
            rememberViewModel("AviumToolbar.Compact") {
                viewModel.editModeButtonViewModelFactory.create()
            }
        if (editModeButtonViewModel.isEditButtonVisible) {
            val editInteractionSource = remember { MutableInteractionSource() }
            val editLabel = stringResource(id = R.string.accessibility_quick_settings_edit)
            Tooltip(text = editLabel) { tooltipMod ->
                IconButton(
                    onClick = editModeButtonViewModel::onButtonClick,
                    interactionSource = editInteractionSource,
                    shape = CircleShape,
                    colors =
                        IconButtonDefaults.iconButtonColors(
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    modifier =
                        tooltipMod
                            .sysuiResTag("qs_edit_mode_button")
                            .size(buttonSize)
                            .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Box(
                        modifier =
                            Modifier.size(buttonSize)
                                .background(
                                    color = LocalAndroidColorScheme.current.surfaceEffect1,
                                    shape = CircleShape,
                                )
                                .border(width = 1.dp, color = borderColor, shape = CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Dashboard2Edit,
                            contentDescription = editLabel,
                            modifier = Modifier.size(iconSize),
                        )
                    }
                }
            }
        } else {
            Box(Modifier.size(buttonSize))
        }

        // Right: UserSwitcher (if multi-user) + ShadeSettings + Settings + neutral Power
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AviumToolbarModelButton(
                model = viewModel.userSwitcherViewModel,
                modifier = Modifier.sysuiResTag("multi_user_switch"),
                iconColor = Color.Unspecified,
                useIconColorProtection = true,
                buttonSize = buttonSize,
                iconSize = iconSize,
                borderColor = borderColor,
            )

            AviumShadeSettingsButton(
                useIconColorProtection = true,
                buttonSize = buttonSize,
                iconSize = iconSize,
                borderColor = borderColor,
            )

            AviumToolbarModelButton(
                model = viewModel.settingsButtonViewModel,
                modifier = Modifier.sysuiResTag("settings_button_container"),
                useIconColorProtection = true,
                buttonSize = buttonSize,
                iconSize = iconSize,
                borderColor = borderColor,
            )

            if (viewModel.useInlinePowerMenu) {
                val powerState = viewModel.powerMenuToggleButtonUiState
                val powerLabel = stringResource(id = R.string.accessibility_quick_settings_power_menu)
                Box {
                    Tooltip(text = powerLabel) { tooltipMod ->
                    IconButton(
                        onClick = powerState.onClick,
                        shape = CircleShape,
                        colors =
                            IconButtonDefaults.iconButtonColors(
                                containerColor = Color.Transparent,
                                contentColor =
                                    if (powerState.isSelected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                            ),
                        modifier =
                            tooltipMod
                                .sysuiResTag("pm_lite")
                                .size(buttonSize)
                                .pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        Box(
                            modifier =
                                Modifier.size(buttonSize)
                                    .background(
                                        color =
                                            if (powerState.isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                LocalAndroidColorScheme.current.surfaceEffect1
                                            },
                                        shape = CircleShape,
                                    )
                                    .border(width = 1.dp, color = borderColor, shape = CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(android.R.drawable.ic_lock_power_off),
                                contentDescription =
                                    stringResource(R.string.accessibility_quick_settings_power_menu),
                                modifier = Modifier.size(iconSize),
                            )
                        }
                    }
                    }
                    if (viewModel.isInlinePowerMenuVisible) {
                        PowerMenu(
                            viewModelFactory = viewModel.powerMenuViewModelFactory,
                            onDismiss = viewModel::onPowerMenuDismissed,
                        )
                    }
                }
            } else {
                AviumToolbarModelButton(
                    model = viewModel.powerButtonViewModel,
                    modifier = Modifier.sysuiResTag("pm_lite"),
                    useIconColorProtection = true,
                    buttonSize = buttonSize,
                    iconSize = iconSize,
                    borderColor = borderColor,
                )
            }
        }
    }
}

@Composable
internal fun AviumShadeSettingsButton(
    useIconColorProtection: Boolean = false,
    buttonSize: Dp? = null,
    iconSize: Dp? = null,
    borderColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    val showShadeSettings =
        SceneContainerFlag.isEnabled &&
            DualShadeFlag.isEnabled &&
            LocalResources.current.getBoolean(
                com.android.settingslib.R.bool.config_useDualShadeSetting
            )
    if (!showShadeSettings) return

    AviumToolbarVectorButton(
        imageVector = Dashboard2Gear,
        contentDescription = stringResource(ShadeR.string.avium_qs_shade_settings),
        onClick = { expandable -> AviumShadeDialogServices.startShadeSettings(expandable) },
        modifier = modifier.sysuiResTag("shade_settings_button_container"),
        useIconColorProtection = useIconColorProtection,
        buttonSize = buttonSize,
        iconSize = iconSize,
        borderColor = borderColor,
    )
}

@Composable
private fun AviumToolbarModelButton(
    model: FooterActionsButtonViewModel?,
    modifier: Modifier = Modifier,
    iconColor: Color = MaterialTheme.colorScheme.onSurface,
    useIconColorProtection: Boolean = false,
    buttonSize: Dp? = null,
    iconSize: Dp? = null,
    borderColor: Color? = null,
) {
    if (model == null) return
    val interactionSource = remember { MutableInteractionSource() }
    val minSize = buttonSize ?: IconButtonDimensions.MinimumSize
    val bgSize = buttonSize ?: IconButtonDimensions.ColoredBackgroundSize
    val resolvedIconSize = iconSize ?: IconButtonDimensions.IconSize

    val protectionColor =
        if (useIconColorProtection) LocalAndroidColorScheme.current.surfaceEffect1
        else Color.Transparent
    val icon = model.icon
    val cd = icon.contentDescription?.load()

    Tooltip(text = cd.orEmpty(), enabled = !cd.isNullOrBlank()) { tooltipMod ->
        Expandable(
            color = protectionColor,
            shape = CircleShape,
            onClick = model.onClick,
            modifier =
                modifier
                    .then(tooltipMod)
                    .then(
                        if (buttonSize != null) {
                            Modifier.size(buttonSize)
                        } else {
                            Modifier.sizeIn(minHeight = minSize, minWidth = minSize)
                                .aspectRatio(1.0F)
                                .wrapContentSize()
                        }
                    )
                    .pointerHoverIcon(PointerIcon.Hand)
                    .semantics { role = Role.Button }
                    .clip(CircleShape),
            useModifierBasedImplementation = true,
            interactionSource = interactionSource,
        ) {
            Box(
                modifier =
                    Modifier.size(bgSize)
                        .then(
                            if (borderColor != null) {
                                Modifier.border(width = 1.dp, color = borderColor, shape = CircleShape)
                            } else {
                                Modifier
                            }
                        )
                        .indication(
                            interactionSource,
                            ripple(focusRingShape = CircleShape, radius = bgSize / 2),
                        ),
                contentAlignment = Alignment.Center,
            ) {
                when (icon) {
                    is SysUiIcon.Loaded ->
                        Icon(
                            bitmap = icon.drawable.toBitmap().asImageBitmap(),
                            contentDescription = cd,
                            modifier = Modifier.size(resolvedIconSize),
                            tint = iconColor,
                        )
                    is SysUiIcon.Resource ->
                        Icon(
                            painter = painterResource(icon.resId),
                            contentDescription = cd,
                            modifier = Modifier.size(resolvedIconSize),
                            tint = iconColor,
                        )
                }
            }
        }
    }
}

@Composable
private fun AviumToolbarVectorButton(
    imageVector: ImageVector,
    contentDescription: String?,
    onClick: (SysUiExpandable) -> Unit,
    modifier: Modifier = Modifier,
    iconColor: Color = MaterialTheme.colorScheme.onSurface,
    useIconColorProtection: Boolean = false,
    buttonSize: Dp? = null,
    iconSize: Dp? = null,
    borderColor: Color? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val minSize = buttonSize ?: IconButtonDimensions.MinimumSize
    val bgSize = buttonSize ?: IconButtonDimensions.ColoredBackgroundSize
    val resolvedIconSize = iconSize ?: IconButtonDimensions.IconSize

    val protectionColor =
        if (useIconColorProtection) LocalAndroidColorScheme.current.surfaceEffect1
        else Color.Transparent

    Tooltip(
        text = contentDescription.orEmpty(),
        enabled = !contentDescription.isNullOrBlank(),
    ) { tooltipMod ->
        Expandable(
            color = protectionColor,
            shape = CircleShape,
            onClick = onClick,
            modifier =
                modifier
                    .then(tooltipMod)
                    .then(
                        if (buttonSize != null) {
                            Modifier.size(buttonSize)
                        } else {
                            Modifier.sizeIn(minHeight = minSize, minWidth = minSize)
                                .aspectRatio(1.0F)
                                .wrapContentSize()
                        }
                    )
                    .pointerHoverIcon(PointerIcon.Hand)
                    .semantics { role = Role.Button }
                    .clip(CircleShape),
            useModifierBasedImplementation = true,
            interactionSource = interactionSource,
        ) {
            Box(
                modifier =
                    Modifier.size(bgSize)
                        .then(
                            if (borderColor != null) {
                                Modifier.border(width = 1.dp, color = borderColor, shape = CircleShape)
                            } else {
                                Modifier
                            }
                        )
                        .indication(
                            interactionSource,
                            ripple(focusRingShape = CircleShape, radius = bgSize / 2),
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = imageVector,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(resolvedIconSize),
                    tint = iconColor,
                )
            }
        }
    }
}
