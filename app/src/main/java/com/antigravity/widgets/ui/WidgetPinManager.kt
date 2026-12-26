package com.antigravity.widgets.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.antigravity.widgets.AntigravityWidgetsApplication
import com.antigravity.widgets.glance.DynamicWidgetReceiver
import com.antigravity.widgets.glance.WidgetUpdateHelper
import com.antigravity.widgets.model.WidgetSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Reliable Android 12–15 widget pin manager:
 * - Uses `PendingIntent.getBroadcast` -> [WidgetPinCallbackReceiver] (never blocked by BAL).
 * - Also stores `pendingPinWidgetId` in [WidgetRepository] so launchers that skip the pin
 *   callback (e.g. some OEM launchers) still bind the exact chosen widget on first render.
 */
object WidgetPinManager {

    const val EXTRA_PINNED_WIDGET_ID = "extra_pinned_widget_id"

    fun isPinSupported(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return manager.isRequestPinAppWidgetSupported
    }

    fun requestPin(context: Context, widgetId: String): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false

        val app = context.applicationContext as? AntigravityWidgetsApplication
        if (app != null) {
            CoroutineScope(Dispatchers.IO).launch {
                app.repository.savePendingPinWidgetId(widgetId)
                WidgetUpdateHelper.renderAndPersistAllSizes(
                    app = app,
                    widgetId = widgetId,
                    primarySize = WidgetSize.LARGE,
                    updateHomeScreen = false
                )
            }
        }

        val provider = ComponentName(context, DynamicWidgetReceiver::class.java)
        val callbackIntent = Intent(context, WidgetPinCallbackReceiver::class.java).apply {
            action = "com.antigravity.widgets.ACTION_WIDGET_PINNED"
            putExtra(EXTRA_PINNED_WIDGET_ID, widgetId)
        }
        val successCallback = PendingIntent.getBroadcast(
            context,
            widgetId.hashCode(),
            callbackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        return manager.requestPinAppWidget(provider, null, successCallback)
    }
}

/**
 * Receives `AppWidgetManager.EXTRA_APPWIDGET_ID` after the user confirms pinning on the Home Screen,
 * permanently binds `appWidgetId -> widgetId`, renders all sizes, and refreshes Glance.
 */
class WidgetPinCallbackReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val widgetId = intent.getStringExtra(WidgetPinManager.EXTRA_PINNED_WIDGET_ID) ?: return
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        val app = context.applicationContext as? AntigravityWidgetsApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    app.repository.bindInstance(appWidgetId, widgetId)
                    app.repository.consumePendingPinWidgetId()
                }
                WidgetUpdateHelper.renderAndPersistAllSizes(
                    app = app,
                    widgetId = widgetId,
                    primarySize = WidgetSize.LARGE,
                    updateHomeScreen = true
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
