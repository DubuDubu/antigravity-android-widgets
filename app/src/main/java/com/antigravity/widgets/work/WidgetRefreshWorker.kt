package com.antigravity.widgets.work

import android.content.Context
import android.os.PowerManager
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.antigravity.widgets.AntigravityWidgetsApplication
import com.antigravity.widgets.glance.DynamicGlanceAppWidget
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.security.WidgetPolicyEngine
import java.util.concurrent.TimeUnit

/**
 * Background WorkManager refresh worker (15-minute minimum cadence per Android OS floor).
 * Respects:
 * - Android Battery Saver mode (pauses automatic refreshes when Battery Saver is active, matching Claude Android docs)
 * - 7-day app inactivity pause ("Update in Antigravity" fallback card)
 * - Explicit user permission approvals and 30/day AI ask quota
 */
class WidgetRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val powerManager = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (powerManager?.isPowerSaveMode == true) {
            return Result.success()
        }

        val app = applicationContext as? AntigravityWidgetsApplication ?: return Result.success()
        val repo = app.repository
        val bindings = repo.getAllBindings()
        if (bindings.isEmpty()) return Result.success()

        val lastOpen = repo.getLastAppOpenMs()
        val now = System.currentTimeMillis()
        val glanceManager = GlanceAppWidgetManager(applicationContext)
        val glanceWidget = DynamicGlanceAppWidget()

        val uniqueWidgetIds = bindings.values.toSet()
        for (widgetId in uniqueWidgetIds) {
            val bundle = repo.getBundle(widgetId) ?: continue
            val res = app.coordinator.execute(
                bundle = bundle,
                size = WidgetSize.MEDIUM,
                state = repo.getWidgetState(widgetId),
                settings = repo.getWidgetSettings(widgetId),
                approval = repo.getApproval(widgetId),
                lastAppOpenEpochMs = lastOpen,
                nowEpochMs = now,
                isBackgroundRefresh = true
            )
            if (res.updatedState != null) {
                runCatching { repo.saveWidgetState(widgetId, res.updatedState) }
            }
            repo.saveCachedAst(widgetId, res.root)
        }

        val glanceIds = runCatching {
            glanceManager.getGlanceIds(DynamicGlanceAppWidget::class.java)
        }.getOrDefault(emptyList())
        glanceIds.forEach { gid ->
            runCatching { glanceWidget.update(applicationContext, gid) }
        }

        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "antigravity_widget_periodic_refresh"

        fun schedulePeriodic(context: Context, intervalMinutes: Long = 15L) {
            val clamped = intervalMinutes.coerceAtLeast(WidgetPolicyEngine.MIN_WORKMANAGER_REFRESH_MINUTES.toLong())
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(clamped, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
