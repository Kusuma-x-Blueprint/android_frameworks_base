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

package com.android.systemui.smartspace.data

import android.app.smartspace.SmartspaceTarget
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import com.android.systemui.plugins.BcSmartspaceConfigPlugin
import com.android.systemui.plugins.BcSmartspaceDataPlugin
import com.android.systemui.res.R
import com.android.systemui.shared.R as sharedR
import java.util.concurrent.CopyOnWriteArraySet

class WeatherSmartspaceDataProvider : BcSmartspaceDataPlugin {

    private val listeners = CopyOnWriteArraySet<BcSmartspaceDataPlugin.SmartspaceTargetListener>()
    private val attachTracker = SmartspaceAttachStateTracker()
    internal val notifier = SmartspaceEventNotifier()

    private var widgetTargets: List<SmartspaceTarget> = emptyList()

    override fun getEventNotifier(): BcSmartspaceDataPlugin.SmartspaceEventNotifier = notifier

    override fun setEventDispatcher(dispatcher: BcSmartspaceDataPlugin.SmartspaceEventDispatcher?) {
        notifier.eventDispatcher = dispatcher
    }

    override fun setIntentStarter(intentStarter: BcSmartspaceDataPlugin.IntentStarter?) {
        notifier.intentStarter = intentStarter
    }

    override fun registerConfigProvider(configProvider: BcSmartspaceConfigPlugin) {}

    override fun getView(context: Context): BcSmartspaceDataPlugin.SmartspaceView {
        val view =
            LayoutInflater.from(context).inflate(R.layout.smartspace_weather, null, false)
        view.id = sharedR.id.weather_smartspace_view
        view.addOnAttachStateChangeListener(attachTracker)
        return view as BcSmartspaceDataPlugin.SmartspaceView
    }

    override fun getLargeClockView(context: Context): BcSmartspaceDataPlugin.SmartspaceView {
        val view =
            LayoutInflater.from(context).inflate(R.layout.smartspace_weather, null, false)
        view.id = sharedR.id.weather_smartspace_view_large
        view.addOnAttachStateChangeListener(attachTracker)
        return view as BcSmartspaceDataPlugin.SmartspaceView
    }

    override fun addOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) {
        attachTracker.addListener(listener)
    }

    override fun onTargetsAvailable(targets: List<SmartspaceTarget>) {}

    fun onWidgetTargetsAvailable(targets: List<SmartspaceTarget>) {
        widgetTargets = targets.filter { it.featureType == SmartspaceTarget.FEATURE_WEATHER }
        notifyListeners()
    }

    override fun registerListener(listener: BcSmartspaceDataPlugin.SmartspaceTargetListener) {
        listeners.add(listener)
        listener.onSmartspaceTargetsUpdated(widgetTargets)
    }

    override fun unregisterListener(listener: BcSmartspaceDataPlugin.SmartspaceTargetListener) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        val current = widgetTargets
        listeners.forEach { it.onSmartspaceTargetsUpdated(current) }
    }
}
