package com.antigravity.widgets.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import com.antigravity.widgets.AntigravityWidgetsApplication
import com.antigravity.widgets.glance.DynamicGlanceAppWidget
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.security.WidgetPolicyEngine
import com.antigravity.widgets.ui.theme.AntigravityTheme
import kotlinx.coroutines.launch

class WidgetTextInputActivity : ComponentActivity() {

    companion object {
        const val EXTRA_WIDGET_ID = "extra_widget_id"
        const val EXTRA_ACTION_ID = "extra_action_id"
        const val EXTRA_PLACEHOLDER = "extra_placeholder"
        const val EXTRA_SUBMIT_LABEL = "extra_submit_label"
        const val EXTRA_APP_WIDGET_ID = "extra_app_widget_id"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sharedText = if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().take(WidgetPolicyEngine.MAX_TEXT_INPUT_CHARS)
        } else {
            ""
        }
        val widgetId = intent.getStringExtra(EXTRA_WIDGET_ID) ?: "store-orders"
        val actionId = intent.getStringExtra(EXTRA_ACTION_ID) ?: "ask_orders"
        val placeholder = intent.getStringExtra(EXTRA_PLACEHOLDER) ?: "Send to widget (max 500 chars)"
        val submitLabel = intent.getStringExtra(EXTRA_SUBMIT_LABEL) ?: "Send"

        setContent {
            AntigravityTheme {
                var inputText by remember { mutableStateOf(sharedText) }
                var errorMsg by remember { mutableStateOf<String?>(null) }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(16.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shadowElevation = 16.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Send to Widget",
                                style = MaterialTheme.typography.titleMedium
                            )
                            OutlinedTextField(
                                value = inputText,
                                onValueChange = { next ->
                                    inputText = next.take(WidgetPolicyEngine.MAX_TEXT_INPUT_CHARS)
                                    errorMsg = null
                                },
                                placeholder = { Text(placeholder) },
                                supportingText = {
                                    Text("${inputText.length} / ${WidgetPolicyEngine.MAX_TEXT_INPUT_CHARS}")
                                },
                                isError = errorMsg != null,
                                shape = RoundedCornerShape(14.dp),
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (errorMsg != null) {
                                Text(
                                    text = errorMsg!!,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = { finish() }) {
                                    Text("Cancel")
                                }
                                Button(
                                    onClick = {
                                        val check = WidgetPolicyEngine.validateTextInput(inputText)
                                        if (!check.isValid) {
                                            errorMsg = check.errors.first()
                                        } else {
                                            submitToWidget(widgetId, actionId, inputText.trim())
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(submitLabel)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun submitToWidget(widgetId: String, actionId: String, text: String) {
        val app = application as? AntigravityWidgetsApplication ?: run {
            finish()
            return
        }
        lifecycleScope.launch {
            val repo = app.repository
            val bundle = repo.getBundle(widgetId)
            if (bundle != null) {
                val res = app.coordinator.execute(
                    bundle = bundle,
                    size = WidgetSize.LARGE,
                    state = repo.getWidgetState(widgetId),
                    settings = repo.getWidgetSettings(widgetId),
                    approval = repo.getApproval(widgetId),
                    lastAppOpenEpochMs = repo.getLastAppOpenMs(),
                    actionId = actionId,
                    actionPayload = text
                )
                if (res.updatedState != null) {
                    runCatching { repo.saveWidgetState(widgetId, res.updatedState) }
                }
                repo.saveCachedAst(widgetId, res.root)
                val manager = GlanceAppWidgetManager(this@WidgetTextInputActivity)
                val widget = DynamicGlanceAppWidget()
                runCatching {
                    manager.getGlanceIds(DynamicGlanceAppWidget::class.java).forEach {
                        widget.update(this@WidgetTextInputActivity, it)
                    }
                }
            }
            finish()
        }
    }
}
