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

package com.android.systemui.volume.panel.component.appvolume.ui.composable

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.PlatformSliderDefaults
import com.android.systemui.Flags
import com.android.systemui.volume.panel.component.appvolume.ui.viewmodel.AppVolumeComponentViewModel
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.SliderViewModel
import com.android.systemui.volume.panel.component.volume.ui.composable.GridVolumeSliders
import com.android.systemui.volume.panel.component.volume.ui.composable.VolumeSlider
import com.android.systemui.volume.panel.ui.composable.ComposeVolumePanelUiComponent
import com.android.systemui.volume.panel.ui.composable.VolumePanelComposeScope
import javax.inject.Inject

/** Renders per-app volume sliders directly below the system volume sliders in the Volume Panel. */
class AppVolumeComponent
@Inject
constructor(
    private val viewModel: AppVolumeComponentViewModel,
) : ComposeVolumePanelUiComponent {

    @Composable
    override fun VolumePanelComposeScope.Content(modifier: Modifier) {
        val sliderViewModels: List<SliderViewModel> by
            viewModel.sliderViewModels.collectAsStateWithLifecycle()
        if (sliderViewModels.isEmpty()) {
            return
        }
        val sliderColors = PlatformSliderDefaults.defaultPlatformSliderColors()
        if (isLargeScreen) {
            GridVolumeSliders(
                viewModels = sliderViewModels,
                sliderColors = sliderColors,
                modifier = modifier.fillMaxWidth(),
            )
        } else {
            Column(modifier = modifier.fillMaxWidth()) {
                sliderViewModels.forEachIndexed { index, sliderViewModel ->
                    val sliderState by sliderViewModel.slider.collectAsStateWithLifecycle()
                    VolumeSlider(
                        modifier =
                            Modifier.fillMaxWidth()
                                .padding(
                                    top =
                                        if (index == 0) 0.dp
                                        else if (Flags.volumeRedesign()) 4.dp else 16.dp
                                ),
                        state = sliderState,
                        onValueChange = { newValue: Float ->
                            sliderViewModel.onValueChanged(sliderState, newValue)
                        },
                        onValueChangeFinished = { sliderViewModel.onValueChangeFinished() },
                        onIconTapped = { sliderViewModel.toggleMuted(sliderState) },
                        sliderColors = sliderColors,
                        hapticsViewModelFactory =
                            sliderViewModel.getSliderHapticsViewModelFactory(),
                    )
                }
            }
        }
    }
}
