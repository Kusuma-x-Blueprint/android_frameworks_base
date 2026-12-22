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
import android.widget.ListView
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
    private val prefs =
        context
            .createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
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

    private val unlockReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                uiExecutor.execute { refreshBinding() }
            }
        }

    private val userTrackerCallback =
        object : UserTracker.Callback {
            override fun onUserChanged(newUser: Int, userContext: Context) {
                uiExecutor.execute { refreshBinding() }
            }
        }

    fun init() {
        val packageFilter =
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
        context.registerReceiver(packageReceiver, packageFilter, Context.RECEIVER_EXPORTED)

        val unlockFilter =
            IntentFilter().apply {
                addAction(Intent.ACTION_USER_UNLOCKED)
                addAction(Intent.ACTION_BOOT_COMPLETED)
            }
        context.registerReceiver(unlockReceiver, unlockFilter, Context.RECEIVER_EXPORTED)
        userTracker.addCallback(userTrackerCallback, uiExecutor)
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
        var cardRoot: ViewGroup = appWidgetHostView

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
        } else {
            // TNG widget has smartspace content in a ListView
            findFirstListView(appWidgetHostView)?.let { listView ->
                val adapter = listView.adapter ?: return@let
                if (adapter.count == 0) return@let
                val itemView = adapter.getView(0, null, listView) as? ViewGroup ?: return@let
                val lvTexts = mutableListOf<TextView>()
                val lvImages = mutableListOf<ImageView>()
                collectViews(itemView, lvTexts, lvImages)
                cardIconView = lvImages.firstOrNull()
                titleView = lvTexts.getOrNull(0)
                subtitleView = lvTexts.getOrNull(1)
                cardRoot = itemView
            }
        }

        val userHandle = UserHandle.of(userTracker.userId)
        val weatherTarget =
            buildWeatherTarget(weatherIconView, temperatureText, appWidgetHostView, userHandle)
        val cardTarget =
            buildCardTarget(
                cardIconView,
                titleView,
                subtitleView,
                subtitle2View,
                cardRoot,
                userHandle,
            )
        dispatchTargets(weather = weatherTarget, card = cardTarget)
    }

    private fun buildWeatherTarget(
        weatherIconView: ImageView?,
        temperatureView: TextView?,
        root: ViewGroup,
        userHandle: UserHandle,
    ): SmartspaceTarget? {
        val bitmap = extractBitmap(weatherIconView) ?: return null
        val temperature = temperatureView?.text?.toString()?.trim()
        if (temperature.isNullOrEmpty() || !looksLikeTemperature(temperature)) {
            return null
        }

        val pendingIntent =
            findPendingIntent(temperatureView, root) ?: findPendingIntent(weatherIconView, root)
        val action =
            SmartspaceAction.Builder("googleWidgetWeatherAction", temperature)
                .setIcon(Icon.createWithBitmap(bitmap))
                .setPendingIntent(pendingIntent)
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
        root: ViewGroup,
        userHandle: UserHandle,
    ): SmartspaceTarget? {
        val bitmap = extractBitmap(cardIconView) ?: return null
        if (titleView == null || subtitleView == null) return null

        val title =
            titleView.text.toString() +
                if (subtitle2View != null) " ${subtitleView.text}" else ""
        val subtitle = (subtitle2View ?: subtitleView).text
        val pendingIntent =
            findPendingIntent(titleView, root) ?: findPendingIntent(subtitleView, root)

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

    private fun findFirstListView(group: ViewGroup): ListView? {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child is ListView) return child
            if (child is ViewGroup) {
                findFirstListView(child)?.let { return it }
            }
        }
        return null
    }

    private fun extractBitmap(imageView: ImageView?): Bitmap? =
        (imageView?.drawable as? BitmapDrawable)?.bitmap

    private fun findPendingIntent(startView: View?, root: ViewGroup): PendingIntent? {
        var current: View? = startView
        while (current != null) {
            val pi = current.getTag(com.android.internal.R.id.pending_intent_tag) as? PendingIntent
            if (pi != null) return pi
            if (current === root) break
            current = current.parent as? View
        }
        return null
    }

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
        val WIDGET_COMPONENT = ComponentName(GSA_PACKAGE, WIDGET_CLASS_NAME)
    }
}
