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

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.smartspace.SmartspaceAction
import android.app.smartspace.SmartspaceTarget
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.os.UserHandle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.plugins.BcSmartspaceDataPlugin
import com.android.systemui.settings.UserTracker
import com.android.systemui.smartspace.dagger.SmartspaceModule.Companion.WEATHER_SMARTSPACE_DATA_PLUGIN
import java.util.concurrent.Executor
import javax.inject.Inject
import javax.inject.Named

/**
 * Headlessly binds the Google App's At a Glance widget (when installed) and extracts
 * weather + single-card Smartspace targets into the extra Smartspace providers.
 */
@SysUISingleton
class GoogleSmartspaceWidgetReader
@Inject
constructor(
    private val context: Context,
    private val userTracker: UserTracker,
    @Main private val uiExecutor: Executor,
    private val cardPlugin: BcSmartspaceDataPlugin,
    @Named(WEATHER_SMARTSPACE_DATA_PLUGIN) private val weatherPlugin: BcSmartspaceDataPlugin,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val appWidgetManager: AppWidgetManager? = AppWidgetManager.getInstance(context)
    private val host = HeadlessAppWidgetHost(context)

    private var hostView: HeadlessAppWidgetHostView? = null
    private var widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var listening = false

    private val packageReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val pkg = intent.data?.schemeSpecificPart ?: return
                if (pkg == GSA_PACKAGE) {
                    uiExecutor.execute { refreshBinding() }
                }
            }
        }

    fun init() {
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
        context.registerReceiver(packageReceiver, filter, Context.RECEIVER_EXPORTED)
        uiExecutor.execute { refreshBinding() }
    }

    private fun refreshBinding() {
        val manager = appWidgetManager ?: return
        val provider =
            try {
                manager.getInstalledProvidersForPackage(GSA_PACKAGE, null)?.firstOrNull {
                    it.provider.className == WIDGET_CLASS_NAME
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to query Google Smartspace widget provider", e)
                null
            }

        if (provider == null) {
            clearBinding()
            dispatchTargets(weather = null, card = null)
            return
        }

        if (
            hostView != null &&
                widgetId != AppWidgetManager.INVALID_APPWIDGET_ID &&
                manager.getAppWidgetInfo(widgetId)?.provider == provider.provider
        ) {
            return
        }

        clearBinding()

        var id = prefs.getInt(PREF_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val alreadyBound =
            id != AppWidgetManager.INVALID_APPWIDGET_ID &&
                manager.getAppWidgetInfo(id)?.provider == provider.provider

        if (!alreadyBound) {
            if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                host.deleteAppWidgetId(id)
            }
            id = host.allocateAppWidgetId()
            val bound =
                manager.bindAppWidgetIdIfAllowed(id, provider.profile, provider.provider, null)
            if (!bound) {
                Log.w(TAG, "Unable to bind Google Smartspace widget")
                host.deleteAppWidgetId(id)
                prefs.edit().remove(PREF_WIDGET_ID).apply()
                dispatchTargets(weather = null, card = null)
                return
            }
            prefs.edit().putInt(PREF_WIDGET_ID, id).apply()
        }

        widgetId = id
        if (!listening) {
            host.startListening()
            listening = true
        }

        val view = host.createView(context, widgetId, provider) as HeadlessAppWidgetHostView
        view.updateCallback = { updatedView -> extractAndDispatch(updatedView) }
        hostView = view
        extractAndDispatch(view)
    }

    private fun clearBinding() {
        hostView?.updateCallback = null
        hostView = null
        if (listening) {
            host.stopListening()
            listening = false
        }
        widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    }

    private fun extractAndDispatch(appWidgetHostView: ViewGroup) {
        val texts = mutableListOf<TextView>()
        val images = mutableListOf<ImageView>()
        collectViews(appWidgetHostView, texts, images)

        if (texts.isEmpty()) {
            dispatchTargets(weather = null, card = null)
            return
        }

        var weatherIconView: ImageView? = null
        var temperatureText: TextView? = null
        var cardIconView: ImageView? = null
        var titleView: TextView? = null
        var subtitleView: TextView? = null
        var subtitle2View: TextView? = null

        if (images.isNotEmpty()) {
            weatherIconView = images.last()
            temperatureText = texts.last()
        }
        if (images.size > 1 && texts.size > 2) {
            cardIconView = images.first()
            titleView = texts[0]
            subtitleView = texts[1]
            if (texts.size > 3) {
                subtitle2View = texts[2]
            }
        }

        val userHandle = UserHandle.of(userTracker.userId)
        val weatherTarget = buildWeatherTarget(weatherIconView, temperatureText, userHandle)
        val cardTarget =
            buildCardTarget(cardIconView, titleView, subtitleView, subtitle2View, userHandle)
        dispatchTargets(weather = weatherTarget, card = cardTarget)
    }

    private fun buildWeatherTarget(
        weatherIconView: ImageView?,
        temperatureView: TextView?,
        userHandle: UserHandle,
    ): SmartspaceTarget? {
        val bitmap = extractBitmap(weatherIconView) ?: return null
        val temperature = temperatureView?.text?.toString()?.trim()
        if (temperature.isNullOrEmpty() || !looksLikeTemperature(temperature)) {
            return null
        }

        val pendingIntent = extractPendingIntent(temperatureView.parent as? View)
        val fallbackIntent = Intent().setComponent(WEATHER_COMPONENT)
        val action =
            SmartspaceAction.Builder("googleWidgetWeatherAction", temperature)
                .setIcon(Icon.createWithBitmap(bitmap))
                .setPendingIntent(pendingIntent)
                .setIntent(fallbackIntent)
                .build()

        return SmartspaceTarget.Builder("googleWidgetWeather", WIDGET_COMPONENT, userHandle)
            .setFeatureType(SmartspaceTarget.FEATURE_WEATHER)
            .setHeaderAction(action)
            .build()
    }

    private fun buildCardTarget(
        cardIconView: ImageView?,
        titleView: TextView?,
        subtitleView: TextView?,
        subtitle2View: TextView?,
        userHandle: UserHandle,
    ): SmartspaceTarget? {
        val bitmap = extractBitmap(cardIconView) ?: return null
        if (titleView == null || subtitleView == null) return null

        val title =
            titleView.text.toString() +
                if (subtitle2View != null) " ${subtitleView.text}" else ""
        val subtitle = (subtitle2View ?: subtitleView).text
        val pendingIntent =
            extractPendingIntent(titleView.parent?.parent?.parent as? View)
                ?: extractPendingIntent(titleView.parent as? View)

        val action =
            SmartspaceAction.Builder("googleWidgetCardAction", title)
                .setSubtitle(subtitle)
                .setIcon(Icon.createWithBitmap(bitmap))
                .setPendingIntent(pendingIntent)
                .build()

        return SmartspaceTarget.Builder("googleWidgetCard", WIDGET_COMPONENT, userHandle)
            .setFeatureType(SmartspaceTarget.FEATURE_CALENDAR)
            .setHeaderAction(action)
            .build()
    }

    private fun dispatchTargets(weather: SmartspaceTarget?, card: SmartspaceTarget?) {
        (weatherPlugin as? WeatherSmartspaceDataProvider)?.onWidgetTargetsAvailable(
            listOfNotNull(weather)
        )
        (cardPlugin as? CardSmartspaceDataProvider)?.onWidgetTargetsAvailable(
            listOfNotNull(card)
        )
    }

    private fun collectViews(
        group: ViewGroup,
        texts: MutableList<TextView>,
        images: MutableList<ImageView>,
    ) {
        for (i in 0 until group.childCount) {
            when (val child = group.getChildAt(i)) {
                is TextView -> if (!child.text.isNullOrEmpty()) texts.add(child)
                is ImageView -> if (child.drawable is BitmapDrawable) images.add(child)
                is ViewGroup -> collectViews(child, texts, images)
            }
        }
    }

    private fun extractBitmap(imageView: ImageView?): Bitmap? =
        (imageView?.drawable as? BitmapDrawable)?.bitmap

    private fun extractPendingIntent(view: View?): PendingIntent? =
        view?.getTag(com.android.internal.R.id.pending_intent_tag) as? PendingIntent

    private fun looksLikeTemperature(text: String): Boolean {
        val hasDigit = text.any { it.isDigit() }
        val hasUnit = text.contains("°") || text.contains("C") || text.contains("F")
        return hasDigit && hasUnit
    }

    private class HeadlessAppWidgetHost(context: Context) : AppWidgetHost(context, HOST_ID) {
        override fun onCreateView(
            context: Context,
            appWidgetId: Int,
            appWidget: AppWidgetProviderInfo?,
        ): AppWidgetHostView = HeadlessAppWidgetHostView(context)
    }

    @SuppressLint("ViewConstructor")
    private class HeadlessAppWidgetHostView(context: Context) : AppWidgetHostView(context) {
        var updateCallback: ((AppWidgetHostView) -> Unit)? = null

        override fun updateAppWidget(remoteViews: RemoteViews?) {
            super.updateAppWidget(remoteViews)
            updateCallback?.invoke(this)
        }
    }

    private companion object {
        const val TAG = "GoogleSmartspaceWidgetReader"
        const val HOST_ID = 1028
        const val PREFS_NAME = "smartspace_widget_prefs"
        const val PREF_WIDGET_ID = "google_smartspace_widget_id"
        const val GSA_PACKAGE = "com.google.android.googlequicksearchbox"
        const val WIDGET_CLASS_NAME =
            "com.google.android.apps.gsa.staticplugins.smartspace.widget.SmartspaceWidgetProvider"
        const val GSA_WEATHER_ACTIVITY =
            "com.google.android.apps.search.weather.WeatherExportedActivity"
        val WIDGET_COMPONENT = ComponentName(GSA_PACKAGE, WIDGET_CLASS_NAME)
        val WEATHER_COMPONENT = ComponentName(GSA_PACKAGE, GSA_WEATHER_ACTIVITY)
    }
}
