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

import android.app.smartspace.SmartspaceAction
import android.app.smartspace.SmartspaceTargetEvent
import android.app.smartspace.uitemplatedata.TapAction
import android.view.View
import com.android.systemui.plugins.BcSmartspaceDataPlugin
import java.util.concurrent.CopyOnWriteArraySet

internal class SmartspaceEventNotifier : BcSmartspaceDataPlugin.SmartspaceEventNotifier {
    var eventDispatcher: BcSmartspaceDataPlugin.SmartspaceEventDispatcher? = null
    @JvmField
    var intentStarter: BcSmartspaceDataPlugin.IntentStarter? = null

    override fun getIntentStarter(): BcSmartspaceDataPlugin.IntentStarter? = intentStarter

    override fun notifySmartspaceEvent(event: SmartspaceTargetEvent) {
        eventDispatcher?.notifySmartspaceEvent(event)
    }

    fun startFromAction(action: SmartspaceAction, view: View, showOnLockscreen: Boolean = false) {
        intentStarter?.startFromAction(action, view, showOnLockscreen)
    }

    fun startFromAction(action: TapAction, view: View, showOnLockscreen: Boolean = false) {
        intentStarter?.startFromAction(action, view, showOnLockscreen)
    }
}

internal class SmartspaceAttachStateTracker : View.OnAttachStateChangeListener {
    private val listeners = CopyOnWriteArraySet<View.OnAttachStateChangeListener>()
    private val attachedViews = CopyOnWriteArraySet<View>()

    fun addListener(listener: View.OnAttachStateChangeListener) {
        listeners.add(listener)
        attachedViews.forEach { listener.onViewAttachedToWindow(it) }
    }

    override fun onViewAttachedToWindow(v: View) {
        attachedViews.add(v)
        listeners.forEach { it.onViewAttachedToWindow(v) }
    }

    override fun onViewDetachedFromWindow(v: View) {
        attachedViews.remove(v)
        listeners.forEach { it.onViewDetachedFromWindow(v) }
    }
}
