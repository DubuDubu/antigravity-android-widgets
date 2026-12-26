package com.antigravity.widgets.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import com.antigravity.widgets.AntigravityWidgetsApplication
import com.antigravity.widgets.glance.DynamicGlanceAppWidget
import com.antigravity.widgets.glance.WidgetIconRegistry
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.ui.theme.AntigravityTheme
import kotlinx.coroutines.launch

class WidgetConfigurationActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PRESELECTED_WIDGET_ID = "extra_preselected_widget_id"
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
            AntigravityTheme {
                val bundles by app.repository.bundlesFlow.collectAsState(initial = emptyList())
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        TopAppBar(
                            title = { Text("Choose Widget", style = MaterialTheme.typography.titleMedium) },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background
                            )
                        )
                    }
                ) { padding ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(bundles, key = { it.manifest.id }) { bundle ->
                            val iconName = when {
                                bundle.manifest.id.contains("meeting") -> "calendar"
                                bundle.manifest.id.contains("launch") -> "rocket"
                                bundle.manifest.id.contains("order") -> "shopping"
                                bundle.manifest.id.contains("pickleball") -> "trophy"
                                bundle.manifest.id.contains("water") -> "water"
                                bundle.manifest.id.contains("antigravity") -> "robot"
                                else -> "sparkles"
                            }
                            Surface(
                                onClick = { bindAndFinish(appWidgetId, bundle.manifest.id) },
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            painter = painterResource(WidgetIconRegistry.resolve(iconName)),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(bundle.manifest.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            bundle.manifest.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2
                                        )
                                    }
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
