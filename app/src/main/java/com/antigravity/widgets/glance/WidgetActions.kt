package com.antigravity.widgets.glance

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import com.antigravity.widgets.AntigravityWidgetsApplication
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.ui.WidgetTextInputActivity

object WidgetActionKeys {
    val WIDGET_ID = ActionParameters.Key<String>("widget_id")
    val ACTION_ID = ActionParameters.Key<String>("action_id")
    val PAYLOAD = ActionParameters.Key<String>("payload")
    val OPEN_URL = ActionParameters.Key<String>("open_url")
    val PLACEHOLDER = ActionParameters.Key<String>("placeholder")
    val SUBMIT_LABEL = ActionParameters.Key<String>("submit_label")
}

/**
 * Handles interactive widget actions (buttons, checkboxes, tabs, refresh) in background,
 * re-running sandboxed widget.js `onAction(actionId, payload, ctx)` and updating Glance UI.
 */
class ExecuteWidgetActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val widgetId = parameters[WidgetActionKeys.WIDGET_ID] ?: return
        val actionId = parameters[WidgetActionKeys.ACTION_ID] ?: return
        val payload = parameters[WidgetActionKeys.PAYLOAD] ?: ""
        val directUrl = parameters[WidgetActionKeys.OPEN_URL]

        if (!directUrl.isNullOrBlank()) {
            launchSafeUrl(context, directUrl)
            return
        }

        val app = context.applicationContext as? AntigravityWidgetsApplication ?: return
        val repo = app.repository
        val bundle = repo.getBundle(widgetId) ?: return
        val state = repo.getWidgetState(widgetId)
        val settings = repo.getWidgetSettings(widgetId)
        val approval = repo.getApproval(widgetId)
        val lastOpen = repo.getLastAppOpenMs()

        val result = app.coordinator.execute(
            bundle = bundle,
            size = WidgetSize.MEDIUM,
            state = state,
            settings = settings,
            approval = approval,
            lastAppOpenEpochMs = lastOpen,
            actionId = actionId,
            actionPayload = payload,
            isBackgroundRefresh = false
        )

        if (result.updatedState != null) {
            runCatching { repo.saveWidgetState(widgetId, result.updatedState) }
        }
        repo.saveCachedAst(widgetId, result.root)

        if (!result.openUrl.isNullOrBlank()) {
            launchSafeUrl(context, result.openUrl)
        }

        DynamicGlanceAppWidget().update(context, glanceId)
    }

    private fun launchSafeUrl(context: Context, url: String) {
        if (!url.startsWith("https://") && !url.startsWith("antigravity-widget://")) return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}

/**
 * Launches the translucent 500-char text input bottom sheet for Android widgets.
 */
class OpenTextInputActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val widgetId = parameters[WidgetActionKeys.WIDGET_ID] ?: return
        val actionId = parameters[WidgetActionKeys.ACTION_ID] ?: return
        val placeholder = parameters[WidgetActionKeys.PLACEHOLDER] ?: "Type message..."
        val submitLabel = parameters[WidgetActionKeys.SUBMIT_LABEL] ?: "Send"
        val appWidgetId = runCatching {
            GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        }.getOrDefault(-1)

        val intent = Intent(context, WidgetTextInputActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(WidgetTextInputActivity.EXTRA_WIDGET_ID, widgetId)
            putExtra(WidgetTextInputActivity.EXTRA_ACTION_ID, actionId)
            putExtra(WidgetTextInputActivity.EXTRA_PLACEHOLDER, placeholder)
            putExtra(WidgetTextInputActivity.EXTRA_SUBMIT_LABEL, submitLabel)
            putExtra(WidgetTextInputActivity.EXTRA_APP_WIDGET_ID, appWidgetId)
        }
        context.startActivity(intent)
    }
}
