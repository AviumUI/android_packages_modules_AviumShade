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

package org.avium.systemui.shade.dagger

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.android.internal.jank.InteractionJankMonitor
import com.android.systemui.CoreStartable
import com.android.systemui.animation.DialogTransitionAnimator
import com.android.systemui.animation.Expandable
import com.android.systemui.classifier.domain.interactor.FalsingInteractor
import com.android.systemui.classifier.domain.interactor.runIfNotFalseTap
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.media.dialog.MediaOutputDialogManager
import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.res.R
import com.android.systemui.statusbar.notification.domain.interactor.ActiveNotificationsInteractor
import com.android.systemui.statusbar.phone.SystemUIDialogFactory
import com.android.systemui.statusbar.policy.DeviceProvisionedController
import com.android.systemui.volume.VolumeDialogControllerImpl
import dagger.Binds
import dagger.Module
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** Holds SystemUI singletons & live tile visibility state shared inside AviumShade. */
internal object AviumShadeDialogServices {
    @Volatile var systemUIDialogFactory: SystemUIDialogFactory? = null
    @Volatile var dialogTransitionAnimator: DialogTransitionAnimator? = null
    @Volatile var mediaViewModelFactory: MediaViewModel.Factory? = null
    @Volatile var mediaOutputDialogManager: MediaOutputDialogManager? = null
    @Volatile var activityStarter: ActivityStarter? = null
    @Volatile var deviceProvisionedController: DeviceProvisionedController? = null
    @Volatile var falsingInteractor: FalsingInteractor? = null
    @Volatile var activeNotificationsInteractor: ActiveNotificationsInteractor? = null

    val hasClearableNotificationsFlow: Flow<Boolean>
        get() = activeNotificationsInteractor?.hasClearableNotifications ?: flowOf(false)

    val hasNonClearableSilentNotificationsFlow: Flow<Boolean>
        get() = activeNotificationsInteractor?.hasNonClearableSilentNotifications ?: flowOf(false)

    private val visibleVolumeTileCount = AtomicInteger(0)
    val volumeTileVisibleFlow = MutableStateFlow(false)

    fun onVolumeTileVisibilityChanged(visible: Boolean) {
        val next =
            if (visible) {
                visibleVolumeTileCount.incrementAndGet()
            } else {
                visibleVolumeTileCount.updateAndGet { cur -> (cur - 1).coerceAtLeast(0) }
            }
        volumeTileVisibleFlow.value = next > 0
    }

    private fun launchSettingsAction(
        action: String,
        expandable: Expandable,
        cujType: Int,
    ) {
        val launch: () -> Unit = {
            val starter = activityStarter
            val provisioned = deviceProvisionedController?.isCurrentUserSetup ?: true
            if (starter != null) {
                if (!provisioned) {
                    starter.postQSRunnableDismissingKeyguard {}
                } else {
                    starter.startActivity(
                        Intent(action).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        /* dismissShade= */ true,
                        expandable.activityTransitionController(cujType),
                    )
                }
            }
        }
        val falsing = falsingInteractor
        if (falsing != null) {
            falsing.runIfNotFalseTap(action = launch)
        } else {
            launch()
        }
    }

    fun startShadeSettings(expandable: Expandable) {
        launchSettingsAction(
            action = "com.android.settings.SHADE_SETTINGS",
            expandable = expandable,
            cujType = InteractionJankMonitor.CUJ_SHADE_APP_LAUNCH_FROM_SETTINGS_BUTTON,
        )
    }

    fun startNotificationSettings(expandable: Expandable) {
        launchSettingsAction(
            action = Settings.ACTION_NOTIFICATION_SETTINGS,
            expandable = expandable,
            cujType = InteractionJankMonitor.CUJ_SHADE_APP_LAUNCH_FROM_HISTORY_BUTTON,
        )
    }

    fun startNotificationHistory(expandable: Expandable) {
        launchSettingsAction(
            action = Settings.ACTION_NOTIFICATION_HISTORY,
            expandable = expandable,
            cujType = InteractionJankMonitor.CUJ_SHADE_APP_LAUNCH_FROM_HISTORY_BUTTON,
        )
    }
}

@SysUISingleton
class AviumShadeCoreStartable
@Inject
constructor(
    @Application private val context: Context,
    private val systemUIDialogFactory: SystemUIDialogFactory,
    private val dialogTransitionAnimator: DialogTransitionAnimator,
    private val volumeDialogController: VolumeDialogControllerImpl,
    private val mediaViewModelFactory: MediaViewModel.Factory,
    private val mediaOutputDialogManager: MediaOutputDialogManager,
    private val activityStarter: ActivityStarter,
    private val deviceProvisionedController: DeviceProvisionedController,
    private val falsingInteractor: FalsingInteractor,
    private val activeNotificationsInteractor: ActiveNotificationsInteractor,
) : CoreStartable {
    init {
        publishServices()
    }

    private fun publishServices() {
        AviumShadeDialogServices.systemUIDialogFactory = systemUIDialogFactory
        AviumShadeDialogServices.dialogTransitionAnimator = dialogTransitionAnimator
        AviumShadeDialogServices.mediaViewModelFactory = mediaViewModelFactory
        AviumShadeDialogServices.mediaOutputDialogManager = mediaOutputDialogManager
        AviumShadeDialogServices.activityStarter = activityStarter
        AviumShadeDialogServices.deviceProvisionedController = deviceProvisionedController
        AviumShadeDialogServices.falsingInteractor = falsingInteractor
        AviumShadeDialogServices.activeNotificationsInteractor = activeNotificationsInteractor
    }

    override fun start() {
        publishServices()

        // Ensure system volume dialog remains enabled even when Control Center is open,
        // so hardware volume keys always adjust and display the active stream (media/ring/call).
        val defaultEnableVolumeUi = context.resources.getBoolean(R.bool.enable_volume_ui)
        val defaultEnableSafetyWarning = context.resources.getBoolean(R.bool.enable_safety_warning)
        volumeDialogController.setEnableDialogs(
            /* volumeUi = */ defaultEnableVolumeUi,
            /* safetyWarning = */ defaultEnableSafetyWarning,
        )
    }
}

@Module
interface AviumShadeModule {
    @Binds
    @IntoMap
    @ClassKey(AviumShadeCoreStartable::class)
    fun bindAviumShadeCoreStartable(startable: AviumShadeCoreStartable): CoreStartable
}
