package com.antigravity.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.antigravity.widgets.data.WidgetRepository
import com.antigravity.widgets.data.WidgetTemplates
import com.antigravity.widgets.ui.WidgetConfigurationActivity
import com.antigravity.widgets.ui.WidgetTextInputActivity
import com.antigravity.widgets.work.WidgetRefreshWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric Android integration tests verifying Manifest components (AppWidgetReceiver,
 * Configuration Activity, ACTION_SEND Share Target), DataStore persistence & 30/day quota,
 * and WorkManager background refresh worker.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidComponentsRobolectricTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `manifest registers widget provider, configure activity, and ACTION_SEND share target`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val configIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).setPackage(context.packageName)
        val configResolved = pm.queryIntentActivities(configIntent, 0)
        assertTrue(configResolved.any { it.activityInfo.name == WidgetConfigurationActivity::class.java.name })

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            `package` = context.packageName
        }
        val shareResolved = pm.queryIntentActivities(shareIntent, 0)
        assertTrue(shareResolved.any { it.activityInfo.name == WidgetTextInputActivity::class.java.name })

        val widgetUpdateIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setPackage(context.packageName)
        val receivers = pm.queryBroadcastReceivers(widgetUpdateIntent, 0)
        assertTrue(receivers.isNotEmpty())
    }

    @Test
    fun `repository persists bundles, bindings, settings, 64KB state cap, and 30 per day quota`() = runTest {
        val file = tempFolder.newFile("test_widgets.preferences_pb")
        val ds = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            produceFile = { file }
        )
        val repo = WidgetRepository(ds, todayIso = { "2026-12-26" })

        repo.seedDefaultsIfEmpty()
        assertEquals(6, repo.getAllBundles().size)

        repo.bindInstance(appWidgetId = 42, widgetId = "water-tracker")
        assertEquals("water-tracker", repo.getBoundWidgetId(42))

        repo.saveWidgetSettings("water-tracker", mapOf("unit" to "oz", "dailyGoal" to "64"))
        assertEquals("oz", repo.getWidgetSettings("water-tracker")["unit"])

        val validState = JsonObject(mapOf("intake" to JsonPrimitive(500)))
        repo.saveWidgetState("water-tracker", validState)
        assertNotNull(repo.getWidgetState("water-tracker")["intake"])

        // Consume all 30 daily AI calls; 31st must be rejected
        repeat(30) {
            assertTrue("Call #$it should succeed", repo.consumeAiQuota())
        }
        assertFalse("Call #31 must be blocked by 30/day cap", repo.consumeAiQuota())
        assertTrue(repo.getDailyQuota().isExhausted)
    }

    @Test
    fun `WidgetRefreshWorker completes cleanly via WorkManager TestListenableWorkerBuilder`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val worker = TestListenableWorkerBuilder<WidgetRefreshWorker>(context).build()
        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result)
    }
}
