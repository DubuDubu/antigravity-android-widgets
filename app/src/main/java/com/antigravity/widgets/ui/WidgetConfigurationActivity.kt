package com.antigravity.widgets.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import com.antigravity.widgets.AntigravityWidgetsApplication
import com.antigravity.widgets.glance.DynamicGlanceAppWidget
import com.antigravity.widgets.model.WidgetSize
import kotlinx.coroutines.launch

/**
 * Standard Android `APPWIDGET_CONFIGURE` activity shown when placing an Antigravity widget
 * from the launcher picker (allows binding any generated widget to this Home Screen slot).
 */
class WidgetConfigurationActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PRESELECTED_WIDGET_ID = "extra_preselected_widget_id"
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        val preselected = intent?.getStringExtra(EXTRA_PRESELECTED_WIDGET_ID)
        if (preselected != null && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            bindAndFinish(appWidgetId, preselected)
            return
        }

        val app = application as AntigravityWidgetsApplication

        setContent {
            MaterialTheme {
                val bundles by app.repository.bundlesFlow.collectAsState(initial = emptyList())
                Scaffold(
                    topBar = {
                        TopAppBar(title = { Text("Choose Antigravity Widget") })
                    }
                ) { padding ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(bundles, key = { it.manifest.id }) { bundle ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        bindAndFinish(appWidgetId, bundle.manifest.id)
                                    }
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(bundle.manifest.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        bundle.manifest.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun bindAndFinish(appWidgetId: Int, widgetId: String) {
        val app = application as AntigravityWidgetsApplication
        lifecycleScope.launch {
            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                app.repository.bindInstance(appWidgetId, widgetId)
                val bundle = app.repository.getBundle(widgetId)
                if (bundle != null) {
                    val res = app.coordinator.execute(
                        bundle = bundle,
                        size = WidgetSize.MEDIUM,
                        state = app.repository.getWidgetState(widgetId),
                        settings = app.repository.getWidgetSettings(widgetId),
                        approval = app.repository.getApproval(widgetId),
                        lastAppOpenEpochMs = app.repository.getLastAppOpenMs()
                    )
                    app.repository.saveCachedAst(widgetId, res.root)
                }
                val manager = GlanceAppWidgetManager(this@WidgetConfigurationActivity)
                runCatching {
                    val glanceId = manager.getGlanceIdBy(appWidgetId)
                    DynamicGlanceAppWidget().update(this@WidgetConfigurationActivity, glanceId)
                }
            }
            val resultValue = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            setResult(Activity.RESULT_OK, resultValue)
            finish()
        }
    }
}
