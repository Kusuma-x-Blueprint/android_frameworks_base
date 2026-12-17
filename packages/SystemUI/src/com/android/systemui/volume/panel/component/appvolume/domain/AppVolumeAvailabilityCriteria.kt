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

package com.android.systemui.volume.panel.component.appvolume.domain

import com.android.systemui.volume.panel.component.appvolume.domain.interactor.AppVolumeInteractor
import com.android.systemui.volume.panel.dagger.scope.VolumePanelScope
import com.android.systemui.volume.panel.domain.ComponentAvailabilityCriteria
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Controls availability of the Per-App Volume component in the Compose Volume Panel. */
@VolumePanelScope
class AppVolumeAvailabilityCriteria
@Inject
constructor(
    appVolumeInteractor: AppVolumeInteractor,
    @VolumePanelScope scope: CoroutineScope,
) : ComponentAvailabilityCriteria {

    private val availability: Flow<Boolean> =
        appVolumeInteractor.activeAppVolumes
            .map { it.isNotEmpty() }
            .stateIn(scope, SharingStarted.WhileSubscribed(), false)

    override fun isAvailable(): Flow<Boolean> = availability
}
