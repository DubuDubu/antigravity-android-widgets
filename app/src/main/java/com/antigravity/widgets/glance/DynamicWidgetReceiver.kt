package com.antigravity.widgets.glance

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * BroadcastReceiver registered in AndroidManifest for all Antigravity custom widgets.
 * Supports unlimited independent Home Screen instances bound via [WidgetRepository.bindInstance].
 */
class DynamicWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DynamicGlanceAppWidget()
}
