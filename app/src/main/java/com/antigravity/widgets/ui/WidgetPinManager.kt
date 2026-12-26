package com.antigravity.widgets.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.antigravity.widgets.glance.DynamicWidgetReceiver

/**
 * Android-native 1-tap "Add to Home Screen" helper using `AppWidgetManager.requestPinAppWidget()`
 * (paralleling Claude for Android's direct chat-card pin flow).
 */
object WidgetPinManager {

    fun isPinSupported(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return manager.isRequestPinAppWidgetSupported
    }

    fun requestPin(context: Context, widgetId: String): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false

        val provider = ComponentName(context, DynamicWidgetReceiver::class.java)
        val callbackIntent = Intent(context, WidgetConfigurationActivity::class.java).apply {
            putExtra(WidgetConfigurationActivity.EXTRA_PRESELECTED_WIDGET_ID, widgetId)
        }
        val successCallback = PendingIntent.getActivity(
            context,
            widgetId.hashCode(),
            callbackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        return manager.requestPinAppWidget(provider, null, successCallback)
    }
}
