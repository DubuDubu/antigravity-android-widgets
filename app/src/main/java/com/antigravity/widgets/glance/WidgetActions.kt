package com.antigravity.widgets.glance

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.antigravity.widgets.AntigravityWidgetsApplication
import com.antigravity.widgets.model.WidgetNode
import com.antigravity.widgets.model.WidgetRenderResult
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.ui.WidgetTextInputActivity

object WidgetActionKeys {
    val WIDGET_ID = ActionParameters.Key<String>("widget_id")
    val ACTION_ID = ActionParameters.Key<String>("action_id")
    val PAYLOAD = ActionParameters.Key<String>("payload")
    val WIDGET_SIZE = ActionParameters.Key<String>("widget_size")
    val OPEN_URL = ActionParameters.Key<String>("open_url")
    val PLACEHOLDER = ActionParameters.Key<String>("placeholder")
    val SUBMIT_LABEL = ActionParameters.Key<String>("submit_label")
}

/**
 * Single source of truth for executing a widget action (or refresh), saving updated state,
 * rendering ALL supported sizes (SMALL/MEDIUM/LARGE) into DataStore, and updating all
 * Home Screen Glance instances so clicks NEVER corrupt widget sizing or show stale state.
 */
object WidgetUpdateHelper {

    suspend fun renderAndPersistAllSizes(
        app: AntigravityWidgetsApplication,
        widgetId: String,
        primarySize: WidgetSize = WidgetSize.LARGE,
        actionId: String? = null,
        payload: String? = null,
        isBackgroundRefresh: Boolean = false,
        updateHomeScreen: Boolean = true
    ): WidgetRenderResult? {
        val repo = app.repository
        val bundle = repo.getBundle(widgetId) ?: return null
        val initialState = repo.getWidgetState(widgetId)
        val settings = repo.getWidgetSettings(widgetId)
        val approval = repo.getApproval(widgetId)
        val lastOpen = repo.getLastAppOpenMs()

        val targetPrimary = if (primarySize in bundle.manifest.supportedSizes) {
            primarySize
        } else {
            bundle.manifest.supportedSizes.first()
        }

        // 1. Run primary size with the user's action (mutates state once)
        val primaryResult = app.coordinator.execute(
            bundle = bundle,
            size = targetPrimary,
            state = initialState,
            settings = settings,
            approval = approval,
            lastAppOpenEpochMs = lastOpen,
            actionId = actionId,
            actionPayload = payload,
            isBackgroundRefresh = isBackgroundRefresh
        )

        val latestState = primaryResult.updatedState ?: initialState
        if (primaryResult.updatedState != null) {
            runCatching { repo.saveWidgetState(widgetId, primaryResult.updatedState) }
        }

        // 2. Render all supported sizes with the updated state so resizing or multi-size
        //    Home Screen instances stay 100% synchronized.
        val nodesBySize = linkedMapOf<WidgetSize, WidgetNode>()
        nodesBySize[targetPrimary] = primaryResult.root
        for (sz in bundle.manifest.supportedSizes) {
            if (sz == targetPrimary) continue
            val otherRes = app.coordinator.execute(
                bundle = bundle,
                size = sz,
                state = latestState,
                settings = settings,
                approval = approval,
                lastAppOpenEpochMs = lastOpen,
                actionId = null,
                actionPayload = null,
                isBackgroundRefresh = isBackgroundRefresh
            )
            nodesBySize[sz] = otherRes.root
        }

        repo.saveCachedAsts(widgetId, nodesBySize)

        if (updateHomeScreen) {
            runCatching { DynamicGlanceAppWidget().updateAll(app) }
        }

        return primaryResult
    }
}

/**
 * Handles interactive widget actions (buttons, checkboxes, tabs, refresh) reliably in background,
 * preserving exact widget size and refreshing all Home Screen instances via reactive DataStore.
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
        val sizeName = parameters[WidgetActionKeys.WIDGET_SIZE]
        val tappedSize = sizeName?.let { runCatching { WidgetSize.valueOf(it) }.getOrNull() }
            ?: WidgetSize.LARGE

        val app = context.applicationContext as? AntigravityWidgetsApplication ?: return
        val result = WidgetUpdateHelper.renderAndPersistAllSizes(
            app = app,
            widgetId = widgetId,
            primarySize = tappedSize,
            actionId = actionId,
            payload = payload,
            isBackgroundRefresh = false,
            updateHomeScreen = true
        )

        val directUrl = parameters[WidgetActionKeys.OPEN_URL] ?: result?.openUrl
        if (!directUrl.isNullOrBlank() &&
            (directUrl.startsWith("https://") || directUrl.startsWith("antigravity-widget://"))
        ) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(directUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }
    }
}

/**
 * Compatibility helper building a BAL-safe Activity Intent for [WidgetTextInputActivity].
 * Used directly with Glance's `actionStartActivity(intent)` so Android 12+ never blocks opening
 * the 500-char translucent input sheet from a Home Screen widget tap.
 */
object WidgetIntentFactory {
    private const val APP_PACKAGE = "com.antigravity.widgets"

    fun buildTextInputIntent(
        widgetId: String,
        actionId: String,
        placeholder: String,
        submitLabel: String,
        size: WidgetSize
    ): Intent = Intent().apply {
        component = android.content.ComponentName(APP_PACKAGE, WidgetTextInputActivity::class.java.name)
        // Unique action per widget+actionId ensures PendingIntent extras do not collide across widgets
        action = "com.antigravity.widgets.INPUT.$widgetId.$actionId"
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        putExtra(WidgetTextInputActivity.EXTRA_WIDGET_ID, widgetId)
        putExtra(WidgetTextInputActivity.EXTRA_ACTION_ID, actionId)
        putExtra(WidgetTextInputActivity.EXTRA_PLACEHOLDER, placeholder)
        putExtra(WidgetTextInputActivity.EXTRA_SUBMIT_LABEL, submitLabel)
        putExtra(WidgetTextInputActivity.EXTRA_WIDGET_SIZE, size.name)
    }

    fun buildSafeUrlIntent(url: String): Intent? {
        if (!url.startsWith("https://") && !url.startsWith("antigravity-widget://")) return null
        return Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
