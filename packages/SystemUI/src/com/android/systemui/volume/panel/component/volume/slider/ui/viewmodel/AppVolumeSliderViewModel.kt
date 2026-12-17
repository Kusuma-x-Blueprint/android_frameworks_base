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

package com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.InsetDrawable
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.UiBackground
import com.android.systemui.haptics.slider.SliderHapticFeedbackFilter
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import com.android.systemui.volume.panel.component.appvolume.domain.interactor.AppVolumeInteractor
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlin.coroutines.CoroutineContext
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/** Models a single per-app volume slider in the Compose Volume Panel. */
class AppVolumeSliderViewModel
@AssistedInject
constructor(
    @Assisted private val packageName: String,
    @Assisted initialVolume: Float,
    @Assisted private val coroutineScope: CoroutineScope,
    @Application private val context: Context,
    @UiBackground private val uiBackgroundContext: CoroutineContext,
    private val appVolumeInteractor: AppVolumeInteractor,
    private val hapticsViewModelFactory: SliderHapticsViewModel.Factory,
) : SliderViewModel {

    private val volumePercent =
        MutableStateFlow((initialVolume * MAX_VOLUME_PERCENT).roundToInt().toFloat().coerceIn(0f, MAX_VOLUME_PERCENT))

    @Volatile private var isUserDragging = false

    private val appMetadata: StateFlow<AppMetadata> =
        flow { emit(withContext(uiBackgroundContext) { loadAppMetadata() }) }
            .stateIn(
                coroutineScope,
                SharingStarted.Eagerly,
                AppMetadata(label = packageName, icon = null, tintIcon = true),
            )

    override val slider: StateFlow<SliderState> =
        combine(volumePercent, appMetadata) { value, metadata ->
                State(
                    value = value,
                    icon = metadata.icon,
                    tintIcon = metadata.tintIcon,
                    label = metadata.label,
                )
            }
            .stateIn(coroutineScope, SharingStarted.Eagerly, SliderState.Empty)

    fun updateVolumeFromSystem(volume: Float) {
        if (!isUserDragging) {
            volumePercent.value =
                (volume * MAX_VOLUME_PERCENT).roundToInt().toFloat().coerceIn(0f, MAX_VOLUME_PERCENT)
        }
    }

    override fun onValueChanged(state: SliderState, newValue: Float) {
        isUserDragging = true
        val clamped = newValue.coerceIn(0f, MAX_VOLUME_PERCENT)
        volumePercent.value = clamped
        appVolumeInteractor.setAppVolume(packageName, clamped / MAX_VOLUME_PERCENT)
    }

    override fun onValueChangeFinished() {
        isUserDragging = false
    }

    override fun toggleMuted(state: SliderState) {
        // Dragging the slider to 0 is sufficient; no separate mute toggle is needed.
    }

    override fun getSliderHapticsViewModelFactory(): SliderHapticsViewModel.Factory =
        hapticsViewModelFactory

    private fun loadAppMetadata(): AppMetadata {
        val pm = context.packageManager
        return try {
            val appInfo = pm.getApplicationInfo(packageName, PackageManager.MATCH_ANY_USER)
            val label = pm.getApplicationLabel(appInfo).toString().ifEmpty { packageName }
            val rawIcon = pm.getApplicationIcon(appInfo)
            val monochrome = (rawIcon as? AdaptiveIconDrawable)?.monochrome
            if (monochrome != null) {
                val inset = -AdaptiveIconDrawable.getExtraInsetFraction()
                val scaledMonochrome = InsetDrawable(monochrome.mutate(), inset)
                AppMetadata(
                    label = label,
                    icon =
                        Icon.Loaded(
                            drawable = scaledMonochrome,
                            contentDescription = null,
                            packageName = packageName,
                        ),
                    tintIcon = true,
                )
            } else {
                AppMetadata(
                    label = label,
                    icon =
                        Icon.Loaded(
                            drawable = rawIcon,
                            contentDescription = null,
                            packageName = packageName,
                        ),
                    tintIcon = false,
                )
            }
        } catch (e: PackageManager.NameNotFoundException) {
            AppMetadata(label = packageName, icon = null, tintIcon = true)
        }
    }

    private data class AppMetadata(
        val label: String,
        val icon: Icon.Loaded?,
        val tintIcon: Boolean,
    )

    private data class State(
        override val value: Float,
        override val icon: Icon.Loaded?,
        override val tintIcon: Boolean,
        override val label: String,
    ) : SliderState {
        override val valueRange: ClosedFloatingPointRange<Float> = 0f..MAX_VOLUME_PERCENT
        override val step: Float = 1f
        override val hapticFilter: SliderHapticFeedbackFilter = SliderHapticFeedbackFilter()
        override val isEnabled: Boolean = true
        override val a11yClickDescription: String? = null
        override val a11yStateDescription: String = "${value.roundToInt()}%"
        override val a11yContentDescription: String = label
        override val disabledMessage: String? = null
        override val isMutable: Boolean = false
    }

    @AssistedFactory
    interface Factory {
        fun create(
            packageName: String,
            initialVolume: Float,
            coroutineScope: CoroutineScope,
        ): AppVolumeSliderViewModel
    }

    private companion object {
        const val MAX_VOLUME_PERCENT = 100f
    }
}
