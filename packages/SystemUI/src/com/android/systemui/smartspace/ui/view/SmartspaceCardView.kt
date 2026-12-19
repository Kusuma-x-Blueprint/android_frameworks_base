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
import com.android.systemui.smartspace.data.CardSmartspaceDataProvider

class SmartspaceCardView
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) :
    LinearLayout(context, attrs, defStyleAttr),
    BcSmartspaceDataPlugin.SmartspaceTargetListener,
    BcSmartspaceDataPlugin.SmartspaceView {

    private lateinit var titleView: TextView
    private lateinit var subtitleView: TextView
    private val iconSize = resources.getDimensionPixelSize(R.dimen.smartspace_icon_size)

    private var dataProvider: CardSmartspaceDataProvider? = null
    private var falsingManager: FalsingManager? = null
    private var primaryTextColor: Int = Color.WHITE
    private var dozeAmount: Float = 0f

    private var cardTarget: SmartspaceTarget? = null
    private var mediaTarget: SmartspaceTarget? = null

    override fun onFinishInflate() {
        super.onFinishInflate()
        titleView = requireViewById(R.id.smartspace_card_title)
        subtitleView = requireViewById(R.id.smartspace_card_subtitle)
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
        cardTarget =
            targets.filterIsInstance<SmartspaceTarget>().firstOrNull {
                it.featureType != SmartspaceTarget.FEATURE_WEATHER &&
                    it.featureType != SmartspaceTarget.FEATURE_MEDIA
            }
        renderActiveTarget()
    }

    override fun setMediaTarget(target: SmartspaceTarget?) {
        mediaTarget = target
        renderActiveTarget()
    }

    private fun renderActiveTarget() {
        val target = cardTarget ?: mediaTarget
        if (target == null) {
            visibility = GONE
            titleView.text = null
            titleView.setCompoundDrawablesRelative(null, null, null, null)
            subtitleView.text = null
            subtitleView.visibility = GONE
            setOnClickListener(null)
            return
        }

        val templateData = target.templateData
        if (templateData != null) {
            val titleText = templateData.subtitleItem?.text?.text
            val subtitleText = templateData.subtitleSupplementalItem?.text?.text
            if (TextUtils.isEmpty(titleText)) {
                visibility = GONE
                return
            }
            titleView.text = titleText
            val iconDrawable =
                loadScaledDrawable(templateData.subtitleItem?.icon?.icon?.loadDrawable(context))
            titleView.setCompoundDrawablesRelative(iconDrawable, null, null, null)
            if (!TextUtils.isEmpty(subtitleText)) {
                subtitleView.text = subtitleText
                subtitleView.visibility = VISIBLE
            } else {
                subtitleView.text = null
                subtitleView.visibility = GONE
            }
            val tapAction = templateData.primaryItem?.tapAction ?: templateData.subtitleItem?.tapAction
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
        val titleText = headerAction?.title
        val subtitleText = headerAction?.subtitle
        if (headerAction == null || TextUtils.isEmpty(titleText)) {
            visibility = GONE
            return
        }

        titleView.text = titleText
        val iconDrawable = loadScaledDrawable(headerAction.icon?.loadDrawable(context))
        titleView.setCompoundDrawablesRelative(iconDrawable, null, null, null)

        if (!TextUtils.isEmpty(subtitleText)) {
            subtitleView.text = subtitleText
            subtitleView.visibility = VISIBLE
        } else {
            subtitleView.text = null
            subtitleView.visibility = GONE
        }

        val hasAction = headerAction.pendingIntent != null || headerAction.intent != null
        setOnClickListener(
            if (hasAction) {
                OnClickListener { view ->
                    if (falsingManager?.isFalseTap(FalsingManager.LOW_PENALTY) == true) {
                        return@OnClickListener
                    }
                    dataProvider?.notifier?.startFromAction(headerAction, view)
                }
            } else {
                null
            }
        )
        visibility = VISIBLE
    }

    private fun loadScaledDrawable(drawable: Drawable?): Drawable? =
        drawable?.apply { setBounds(0, 0, iconSize, iconSize) }

    override fun registerDataProvider(plugin: BcSmartspaceDataPlugin) {
        dataProvider?.unregisterListener(this)
        dataProvider = plugin as? CardSmartspaceDataProvider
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

    override fun getSelectedPage(): Int = 0

    override fun getCurrentCardTopPadding(): Int = 0

    override fun setHorizontalPaddings(horizontalPadding: Int) {
        setPaddingRelative(horizontalPadding, paddingTop, horizontalPadding, paddingBottom)
    }

    private fun updateTextColor() {
        val color = ColorUtils.blendARGB(primaryTextColor, Color.WHITE, dozeAmount)
        titleView.setTextColor(color)
        subtitleView.setTextColor(color)
    }
}
