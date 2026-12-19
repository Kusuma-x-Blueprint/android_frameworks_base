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

package com.android.systemui.smartspace.dagger

import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.flags.FeatureFlags
import com.android.systemui.plugins.BcSmartspaceConfigPlugin
import com.android.systemui.plugins.BcSmartspaceDataPlugin
import com.android.systemui.smartspace.ExtraSmartspaceStartable
import com.android.systemui.smartspace.config.BcSmartspaceConfigProvider
import com.android.systemui.smartspace.data.CardSmartspaceDataProvider
import com.android.systemui.smartspace.data.DateSmartspaceDataProvider
import com.android.systemui.smartspace.data.WeatherSmartspaceDataProvider
import com.android.systemui.smartspace.dagger.SmartspaceModule.Companion.DATE_SMARTSPACE_DATA_PLUGIN
import com.android.systemui.smartspace.dagger.SmartspaceModule.Companion.DREAM_SMARTSPACE_DATA_PLUGIN
import com.android.systemui.smartspace.dagger.SmartspaceModule.Companion.DREAM_WEATHER_SMARTSPACE_DATA_PLUGIN
import com.android.systemui.smartspace.dagger.SmartspaceModule.Companion.GLANCEABLE_HUB_SMARTSPACE_DATA_PLUGIN
import com.android.systemui.smartspace.dagger.SmartspaceModule.Companion.WEATHER_SMARTSPACE_DATA_PLUGIN
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap
import javax.inject.Named

@Module
abstract class ExtraSmartspaceModule {

    @Binds
    @IntoMap
    @ClassKey(ExtraSmartspaceStartable::class)
    abstract fun bindExtraSmartspaceStartable(impl: ExtraSmartspaceStartable): CoreStartable

    companion object {
        @Provides
        @SysUISingleton
        fun provideBcSmartspaceDataPlugin(): BcSmartspaceDataPlugin = CardSmartspaceDataProvider()

        @Provides
        @SysUISingleton
        @Named(DATE_SMARTSPACE_DATA_PLUGIN)
        fun provideDateSmartspaceDataPlugin(): BcSmartspaceDataPlugin = DateSmartspaceDataProvider()

        @Provides
        @SysUISingleton
        @Named(WEATHER_SMARTSPACE_DATA_PLUGIN)
        fun provideWeatherSmartspaceDataPlugin(): BcSmartspaceDataPlugin =
            WeatherSmartspaceDataProvider()

        @Provides
        @SysUISingleton
        @Named(DREAM_SMARTSPACE_DATA_PLUGIN)
        fun provideDreamSmartspaceDataPlugin(): BcSmartspaceDataPlugin =
            CardSmartspaceDataProvider()

        @Provides
        @SysUISingleton
        @Named(DREAM_WEATHER_SMARTSPACE_DATA_PLUGIN)
        fun provideDreamWeatherSmartspaceDataPlugin(): BcSmartspaceDataPlugin =
            WeatherSmartspaceDataProvider()

        @Provides
        @SysUISingleton
        @Named(GLANCEABLE_HUB_SMARTSPACE_DATA_PLUGIN)
        fun provideGlanceableHubSmartspaceDataPlugin(): BcSmartspaceDataPlugin =
            CardSmartspaceDataProvider()

        @Provides
        @SysUISingleton
        fun provideBcSmartspaceConfigPlugin(featureFlags: FeatureFlags): BcSmartspaceConfigPlugin =
            BcSmartspaceConfigProvider(featureFlags)
    }
}
