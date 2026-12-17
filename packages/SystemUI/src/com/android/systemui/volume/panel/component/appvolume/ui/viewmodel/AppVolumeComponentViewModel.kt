/*
 * Copyright (C) 2026 Pelita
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

package com.android.systemui.volume.panel.component.appvolume.ui.viewmodel

import com.android.systemui.volume.panel.component.appvolume.domain.interactor.AppVolumeInteractor
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AppVolumeSliderViewModel
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.SliderViewModel
import com.android.systemui.volume.panel.dagger.scope.VolumePanelScope
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Controls the list of per-app volume sliders shown in the Compose Volume Panel. */
@VolumePanelScope
class AppVolumeComponentViewModel
@Inject
constructor(
    @VolumePanelScope private val scope: CoroutineScope,
    appVolumeInteractor: AppVolumeInteractor,
    private val sliderViewModelFactory: AppVolumeSliderViewModel.Factory,
) {
    private val sliderEntries =
        mutableMapOf<String, Pair<AppVolumeSliderViewModel, CoroutineScope>>()

    val sliderViewModels: StateFlow<List<SliderViewModel>> =
        appVolumeInteractor.activeAppVolumes
            .map { appVolumes ->
                val activePackages = appVolumes.mapTo(mutableSetOf()) { it.packageName }

                // Cancel and remove ViewModels for packages that are no longer active
                val iterator = sliderEntries.entries.iterator()
                while (iterator.hasNext()) {
                    val (pkg, pair) = iterator.next()
                    if (pkg !in activePackages) {
                        pair.second.cancel()
                        iterator.remove()
                    }
                }

                // Reuse existing ViewModels so active drags are never interrupted
                appVolumes.map { appVolume ->
                    val existing = sliderEntries[appVolume.packageName]
                    if (existing != null) {
                        existing.first.updateVolumeFromSystem(appVolume.volume)
                        existing.first
                    } else {
                        val childScope =
                            CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[kotlinx.coroutines.Job]))
                        val vm =
                            sliderViewModelFactory.create(
                                packageName = appVolume.packageName,
                                initialVolume = appVolume.volume,
                                coroutineScope = childScope,
                            )
                        sliderEntries[appVolume.packageName] = vm to childScope
                        vm
                    }
                }
            }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())
}
