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
import com.android.systemui.CoreStartable
import com.android.systemui.animation.DialogTransitionAnimator
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.media.dialog.MediaOutputDialogManager
import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel
import com.android.systemui.res.R
import com.android.systemui.shade.domain.interactor.ShadeInteractor
import com.android.systemui.statusbar.phone.SystemUIDialogFactory
import com.android.systemui.volume.VolumeDialogControllerImpl
import dagger.Binds
import dagger.Module
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Holds SystemUI singletons & live tile visibility state shared inside AviumShade. */
internal object AviumShadeDialogServices {
    @Volatile var systemUIDialogFactory: SystemUIDialogFactory? = null
    @Volatile var dialogTransitionAnimator: DialogTransitionAnimator? = null
    @Volatile var mediaViewModelFactory: MediaViewModel.Factory? = null
    @Volatile var mediaOutputDialogManager: MediaOutputDialogManager? = null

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
}

@SysUISingleton
class AviumShadeCoreStartable
@Inject
constructor(
    @Application private val context: Context,
    @Application private val applicationScope: CoroutineScope,
    private val systemUIDialogFactory: SystemUIDialogFactory,
    private val dialogTransitionAnimator: DialogTransitionAnimator,
    private val shadeInteractor: ShadeInteractor,
    private val volumeDialogController: VolumeDialogControllerImpl,
    private val mediaViewModelFactory: MediaViewModel.Factory,
    private val mediaOutputDialogManager: MediaOutputDialogManager,
) : CoreStartable {
    init {
        AviumShadeDialogServices.systemUIDialogFactory = systemUIDialogFactory
        AviumShadeDialogServices.dialogTransitionAnimator = dialogTransitionAnimator
        AviumShadeDialogServices.mediaViewModelFactory = mediaViewModelFactory
        AviumShadeDialogServices.mediaOutputDialogManager = mediaOutputDialogManager
    }

    override fun start() {
        AviumShadeDialogServices.systemUIDialogFactory = systemUIDialogFactory
        AviumShadeDialogServices.dialogTransitionAnimator = dialogTransitionAnimator
        AviumShadeDialogServices.mediaViewModelFactory = mediaViewModelFactory
        AviumShadeDialogServices.mediaOutputDialogManager = mediaOutputDialogManager

        val defaultEnableVolumeUi = context.resources.getBoolean(R.bool.enable_volume_ui)
        val defaultEnableSafetyWarning = context.resources.getBoolean(R.bool.enable_safety_warning)
        if (defaultEnableVolumeUi) {
            applicationScope.launch {
                combine(
                        shadeInteractor.isQsExpanded,
                        AviumShadeDialogServices.volumeTileVisibleFlow,
                    ) { isQsExpanded, isVolumeTileVisible ->
                        isQsExpanded && isVolumeTileVisible
                    }
                    .distinctUntilChanged()
                    .collect { suppressSystemVolumeDialog ->
                        if (suppressSystemVolumeDialog) {
                            volumeDialogController.setEnableDialogs(
                                /* volumeUi = */ false,
                                /* safetyWarning = */ defaultEnableSafetyWarning,
                            )
                            volumeDialogController.dismiss()
                        } else {
                            volumeDialogController.setEnableDialogs(
                                /* volumeUi = */ true,
                                /* safetyWarning = */ defaultEnableSafetyWarning,
                            )
                        }
                    }
            }
        }
    }
}

@Module
interface AviumShadeModule {
    @Binds
    @IntoMap
    @ClassKey(AviumShadeCoreStartable::class)
    fun bindAviumShadeCoreStartable(startable: AviumShadeCoreStartable): CoreStartable
}
