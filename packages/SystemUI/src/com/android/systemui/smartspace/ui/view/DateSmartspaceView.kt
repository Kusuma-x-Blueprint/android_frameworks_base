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

import android.app.smartspace.SmartspaceAction
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.icu.text.DateFormat
import android.icu.text.DisplayContext
import android.os.Handler
import android.provider.CalendarContract
import android.text.TextUtils
import android.util.AttributeSet
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.android.internal.graphics.ColorUtils
import com.android.systemui.plugins.BcSmartspaceConfigPlugin
import com.android.systemui.plugins.BcSmartspaceDataPlugin
import com.android.systemui.plugins.FalsingManager
import com.android.systemui.res.R
import com.android.systemui.smartspace.data.DateSmartspaceDataProvider
import java.util.Date
import java.util.Locale

class DateSmartspaceView
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) :
    LinearLayout(context, attrs, defStyleAttr), BcSmartspaceDataPlugin.SmartspaceView {

    private lateinit var dateView: TextView
    private lateinit var dndIconView: ImageView
    private lateinit var alarmTextView: TextView

    private val iconSize = resources.getDimensionPixelSize(R.dimen.smartspace_icon_size)
    private var dataProvider: DateSmartspaceDataProvider? = null
    private var falsingManager: FalsingManager? = null
    private var timeChangedDelegate: BcSmartspaceDataPlugin.TimeChangedDelegate? = null
    private var dateFormat: DateFormat? = null
    private var primaryTextColor: Int = Color.WHITE
    private var dozeAmount: Float = 0f
    private var currentTextColor: Int = Color.WHITE
    private var dndDrawable: Drawable? = null
    private var alarmDrawable: Drawable? = null
    private var isReceiverRegistered = false

    private val timeReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (
                    intent.action == Intent.ACTION_TIMEZONE_CHANGED ||
                        intent.action == Intent.ACTION_LOCALE_CHANGED
                ) {
                    dateFormat = null
                }
                updateDate()
            }
        }

    override fun onFinishInflate() {
        super.onFinishInflate()
        dateView = requireViewById(R.id.smartspace_date_text)
        dndIconView = requireViewById(R.id.smartspace_dnd_icon)
        alarmTextView = requireViewById(R.id.smartspace_alarm_text)

        dateView.setOnClickListener { view ->
            if (falsingManager?.isFalseTap(FalsingManager.LOW_PENALTY) == true) return@setOnClickListener
            val uri =
                CalendarContract.CONTENT_URI.buildUpon()
                    .appendPath("time")
                    .let { ContentUris.appendId(it, System.currentTimeMillis()) }
                    .build()
            val intent =
                Intent(Intent.ACTION_VIEW)
                    .setData(uri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            val action = SmartspaceAction.Builder("dateClick", "Calendar").setIntent(intent).build()
            dataProvider?.notifier?.startFromAction(action, view)
        }
        updateDate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        timeChangedDelegate?.register(::updateDate)
        if (!isReceiverRegistered) {
            val filter =
                IntentFilter().apply {
                    addAction(Intent.ACTION_TIME_CHANGED)
                    addAction(Intent.ACTION_TIMEZONE_CHANGED)
                    addAction(Intent.ACTION_LOCALE_CHANGED)
                }
            context.registerReceiver(timeReceiver, filter, Context.RECEIVER_EXPORTED)
            isReceiverRegistered = true
        }
        updateDate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        timeChangedDelegate?.unregister()
        if (isReceiverRegistered) {
            context.unregisterReceiver(timeReceiver)
            isReceiverRegistered = false
        }
    }

    private fun updateDate() {
        val formatter =
            dateFormat
                ?: DateFormat.getInstanceForSkeleton(
                        context.getString(R.string.abbrev_wday_month_day_no_year_alarm),
                        Locale.getDefault(),
                    )
                    .apply { setContext(DisplayContext.CAPITALIZATION_FOR_BEGINNING_OF_SENTENCE) }
                    .also { dateFormat = it }
        dateView.text = formatter.format(Date())
    }

    override fun registerDataProvider(plugin: BcSmartspaceDataPlugin) {
        dataProvider = plugin as? DateSmartspaceDataProvider
    }

    override fun registerConfigProvider(configProvider: BcSmartspaceConfigPlugin) {}

    override fun setUiSurface(uiSurface: String) {}

    override fun setBgHandler(bgHandler: Handler) {}

    override fun setFalsingManager(falsingManager: FalsingManager) {
        this.falsingManager = falsingManager
    }

    override fun setTimeChangedDelegate(delegate: BcSmartspaceDataPlugin.TimeChangedDelegate) {
        if (isAttachedToWindow) {
            timeChangedDelegate?.unregister()
        }
        timeChangedDelegate = delegate
        if (isAttachedToWindow) {
            delegate.register(::updateDate)
        }
    }

    override fun setPrimaryTextColor(color: Int) {
        primaryTextColor = color
        updateTextColor()
    }

    override fun setDozeAmount(amount: Float) {
        dozeAmount = amount
        updateTextColor()
    }

    override fun setDnd(image: Drawable?, description: String?) {
        dndDrawable = image?.mutate()?.apply { setBounds(0, 0, iconSize, iconSize) }
        if (dndDrawable != null) {
            dndDrawable?.setTint(currentTextColor)
            dndIconView.setImageDrawable(dndDrawable)
            dndIconView.contentDescription = description
            dndIconView.visibility = VISIBLE
        } else {
            dndIconView.setImageDrawable(null)
            dndIconView.contentDescription = null
            dndIconView.visibility = GONE
        }
    }

    override fun setNextAlarm(image: Drawable?, description: String?) {
        alarmDrawable = image?.mutate()?.apply { setBounds(0, 0, iconSize, iconSize) }
        if (alarmDrawable != null && !TextUtils.isEmpty(description)) {
            alarmDrawable?.setTint(currentTextColor)
            alarmTextView.text = description
            alarmTextView.setCompoundDrawablesRelative(alarmDrawable, null, null, null)
            alarmTextView.visibility = VISIBLE
        } else {
            alarmTextView.text = null
            alarmTextView.setCompoundDrawablesRelative(null, null, null, null)
            alarmTextView.visibility = GONE
        }
    }

    private fun updateTextColor() {
        currentTextColor = ColorUtils.blendARGB(primaryTextColor, Color.WHITE, dozeAmount)
        dateView.setTextColor(currentTextColor)
        alarmTextView.setTextColor(currentTextColor)
        dndDrawable?.setTint(currentTextColor)
        alarmDrawable?.setTint(currentTextColor)
    }
}
