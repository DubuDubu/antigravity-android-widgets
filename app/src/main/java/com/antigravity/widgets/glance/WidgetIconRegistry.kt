package com.antigravity.widgets.glance

import androidx.annotation.DrawableRes
import com.antigravity.widgets.R

/**
 * Maps semantic icon identifiers emitted by widget.js to curated bundled vector drawables
 * (paralleling Claude's curated Phosphor icon set for widgets).
 */
object WidgetIconRegistry {
    @DrawableRes
    fun resolve(name: String): Int = when (name.trim().lowercase()) {
        "calendar" -> R.drawable.ic_widget_calendar
        "clock" -> R.drawable.ic_widget_clock
        "rocket" -> R.drawable.ic_widget_rocket
        "check" -> R.drawable.ic_widget_check
        "water" -> R.drawable.ic_widget_water
        "trophy" -> R.drawable.ic_widget_trophy
        "shopping" -> R.drawable.ic_widget_shopping
        "robot" -> R.drawable.ic_widget_robot
        "refresh" -> R.drawable.ic_widget_refresh
        "alert" -> R.drawable.ic_widget_alert
        "send" -> R.drawable.ic_widget_send
        "link" -> R.drawable.ic_widget_link
        "code" -> R.drawable.ic_widget_code
        "sun" -> R.drawable.ic_widget_sun
        "settings" -> R.drawable.ic_widget_settings
        else -> R.drawable.ic_widget_sparkles
    }
}
