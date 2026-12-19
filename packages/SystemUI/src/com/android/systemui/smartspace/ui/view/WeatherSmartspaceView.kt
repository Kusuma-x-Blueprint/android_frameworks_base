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

package com.android.systemui.smartspace.ui.view

import android.app.smartspace.SmartspaceTarget
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Parcelable
import android.text.TextUtils
import android.util.AttributeSet
import android.widget.LinearLayout
import android.widget.TextView
import com.android.internal.graphics.ColorUtils
import com.android.systemui.plugins.BcSmartspaceConfigPlugin
import com.android.systemui.plugins.BcSmartspaceDataPlugin
import com.android.systemui.plugins.FalsingManager
import com.android.systemui.res.R
import com.android.systemui.smartspace.data.WeatherSmartspaceDataProvider

class WeatherSmartspaceView
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) :
    LinearLayout(context, attrs, defStyleAttr),
    BcSmartspaceDataPlugin.SmartspaceTargetListener,
    BcSmartspaceDataPlugin.SmartspaceView {

    private lateinit var weatherTextView: TextView
    private val iconSize = resources.getDimensionPixelSize(R.dimen.smartspace_icon_size)

    private var dataProvider: WeatherSmartspaceDataProvider? = null
    private var falsingManager: FalsingManager? = null
    private var primaryTextColor: Int = Color.WHITE
    private var dozeAmount: Float = 0f

    override fun onFinishInflate() {
        super.onFinishInflate()
        weatherTextView = requireViewById(R.id.smartspace_weather_text)
        visibility = GONE
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        dataProvider?.registerListener(this)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        dataProvider?.unregisterListener(this)
    }

    override fun onSmartspaceTargetsUpdated(targets: List<Parcelable>) {
        val target =
            targets.filterIsInstance<SmartspaceTarget>().firstOrNull {
                it.featureType == SmartspaceTarget.FEATURE_WEATHER
            }
        if (target == null) {
            visibility = GONE
            weatherTextView.text = null
            weatherTextView.setCompoundDrawablesRelative(null, null, null, null)
            setOnClickListener(null)
            return
        }

        val templateSubtitle = target.templateData?.subtitleItem
        if (templateSubtitle != null) {
            val text = templateSubtitle.text?.text
            if (TextUtils.isEmpty(text)) {
                visibility = GONE
                return
            }
            weatherTextView.text = text
            val iconDrawable = loadScaledDrawable(templateSubtitle.icon?.icon?.loadDrawable(context))
            weatherTextView.setCompoundDrawablesRelative(iconDrawable, null, null, null)
            weatherTextView.contentDescription = templateSubtitle.icon?.contentDescription ?: text
            val tapAction = templateSubtitle.tapAction
            setOnClickListener(
                if (tapAction != null) {
                    OnClickListener { view ->
                        if (falsingManager?.isFalseTap(FalsingManager.LOW_PENALTY) == true) {
                            return@OnClickListener
                        }
                        dataProvider?.notifier?.startFromAction(tapAction, view)
                    }
                } else {
                    null
                }
            )
            visibility = VISIBLE
            return
        }

        val headerAction = target.headerAction
        val text =
            headerAction?.title?.takeUnless(TextUtils::isEmpty)
                ?: headerAction?.subtitle?.takeUnless(TextUtils::isEmpty)
        if (headerAction == null || TextUtils.isEmpty(text)) {
            visibility = GONE
            return
        }

        weatherTextView.text = text
        val iconDrawable = loadScaledDrawable(headerAction.icon?.loadDrawable(context))
        weatherTextView.setCompoundDrawablesRelative(iconDrawable, null, null, null)
        weatherTextView.contentDescription = headerAction.contentDescription ?: text
        setOnClickListener { view ->
            if (falsingManager?.isFalseTap(FalsingManager.LOW_PENALTY) == true) {
                return@setOnClickListener
            }
            dataProvider?.notifier?.startFromAction(headerAction, view)
        }
        visibility = VISIBLE
    }

    private fun loadScaledDrawable(drawable: Drawable?): Drawable? =
        drawable?.apply { setBounds(0, 0, iconSize, iconSize) }

    override fun registerDataProvider(plugin: BcSmartspaceDataPlugin) {
        dataProvider?.unregisterListener(this)
        dataProvider = plugin as? WeatherSmartspaceDataProvider
        if (isAttachedToWindow) {
            dataProvider?.registerListener(this)
        }
    }

    override fun registerConfigProvider(configProvider: BcSmartspaceConfigPlugin) {}

    override fun setUiSurface(uiSurface: String) {}

    override fun setBgHandler(bgHandler: Handler) {}

    override fun setFalsingManager(falsingManager: FalsingManager) {
        this.falsingManager = falsingManager
    }

    override fun setPrimaryTextColor(color: Int) {
        primaryTextColor = color
        updateTextColor()
    }

    override fun setDozeAmount(amount: Float) {
        dozeAmount = amount
        updateTextColor()
    }

    private fun updateTextColor() {
        weatherTextView.setTextColor(ColorUtils.blendARGB(primaryTextColor, Color.WHITE, dozeAmount))
    }
}
