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

package com.android.systemui.smartspace

import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.smartspace.data.GoogleSmartspaceWidgetReader
import com.android.systemui.util.InitializationChecker
import javax.inject.Inject

@SysUISingleton
class ExtraSmartspaceStartable
@Inject
constructor(
    private val zenAlarmController: SmartspaceZenAlarmController,
    private val widgetReader: GoogleSmartspaceWidgetReader,
    private val initializationChecker: InitializationChecker,
) : CoreStartable {

    override fun start() {
        if (!initializationChecker.initializeComponents()) return
        zenAlarmController.init()
        widgetReader.init()
    }
}
