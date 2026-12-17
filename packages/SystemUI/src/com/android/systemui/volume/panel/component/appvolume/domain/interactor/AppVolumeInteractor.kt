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

package com.android.systemui.volume.panel.component.appvolume.domain.interactor

import android.content.Context
import android.database.ContentObserver
import android.media.AppVolume
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import com.android.app.tracing.coroutines.launchTraced as launch
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.UiBackground
import com.android.systemui.volume.panel.dagger.scope.VolumePanelScope
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/** Interactor providing active per-app volume entries and volume updates for the Volume Panel. */
@VolumePanelScope
class AppVolumeInteractor
@Inject
constructor(
    @Application private val context: Context,
    @VolumePanelScope private val scope: CoroutineScope,
    @UiBackground private val uiBackgroundContext: CoroutineContext,
    private val audioManager: AudioManager,
) {
    private val isEnabled: StateFlow<Boolean> =
        callbackFlow {
                val handler = Handler(Looper.getMainLooper())
                val observer =
                    object : ContentObserver(handler) {
                        override fun onChange(selfChange: Boolean) {
                            trySend(readShowAppVolume())
                        }
                    }
                context.contentResolver.registerContentObserver(
                    Settings.System.getUriFor(Settings.System.SHOW_APP_VOLUME),
                    false,
                    observer,
                    UserHandle.USER_CURRENT,
                )
                trySend(readShowAppVolume())
                awaitClose { context.contentResolver.unregisterContentObserver(observer) }
            }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, readShowAppVolume())

    private val playbackTriggers: Flow<Unit> =
        callbackFlow {
                val handler = Handler(Looper.getMainLooper())
                val callback =
                    object : AudioManager.AudioPlaybackCallback() {
                        override fun onPlaybackConfigChanged(
                            configs: List<AudioPlaybackConfiguration>
                        ) {
                            trySend(Unit)
                        }
                    }
                audioManager.registerAudioPlaybackCallback(callback, handler)
                trySend(Unit)
                awaitClose { audioManager.unregisterAudioPlaybackCallback(callback) }
            }
            .conflate()

    val activeAppVolumes: StateFlow<List<AppVolume>> =
        isEnabled
            .flatMapLatest { enabled ->
                if (!enabled) {
                    flowOf(emptyList())
                } else {
                    playbackTriggers.mapLatest {
                        withContext(uiBackgroundContext) { queryActiveAppVolumes() }
                    }
                }
            }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun setAppVolume(packageName: String, volume: Float) {
        scope.launch(context = uiBackgroundContext) {
            audioManager.setAppVolume(packageName, volume.coerceIn(0f, 1f))
        }
    }

    private fun readShowAppVolume(): Boolean =
        Settings.System.getIntForUser(
            context.contentResolver,
            Settings.System.SHOW_APP_VOLUME,
            0,
            UserHandle.USER_CURRENT,
        ) == 1

    private fun queryActiveAppVolumes(): List<AppVolume> =
        audioManager
            .listAppVolumes()
            .filter { it.isActive }
            .distinctBy { it.packageName }
            .sortedBy { it.packageName }
}
