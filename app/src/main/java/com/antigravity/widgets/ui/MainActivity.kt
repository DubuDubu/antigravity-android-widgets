package com.antigravity.widgets.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.antigravity.widgets.AntigravityWidgetsApplication
import com.antigravity.widgets.model.SettingType
import com.antigravity.widgets.model.WidgetApprovalState
import com.antigravity.widgets.model.WidgetBundle
import com.antigravity.widgets.model.WidgetNode
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.model.WidgetThemeMode
import com.antigravity.widgets.security.WidgetPolicyEngine
import kotlinx.coroutines.launch

/**
 * Antigravity Android Widget Builder & Multi-Size Storyboard Studio.
 * Supports:
 * - Natural-language prompt creation & iterative modification
 * - Starter template selection
 * - Live interactive Small / Medium / Large Storyboard preview (Light / Dark / Material You Dynamic)
 * - Explicit Permission Approval flow (Connector / Domain / AI Ask)
 * - Post-creation Widget Settings editor (e.g., goal, unit, title)
 * - 1-tap "Add to Home Screen" pinning via [WidgetPinManager]
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as AntigravityWidgetsApplication
        setContent {
            MaterialTheme {
                WidgetStudioScreen(app)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetStudioScreen(app: AntigravityWidgetsApplication) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val bundles by app.repository.bundlesFlow.collectAsState(initial = emptyList())
    val quota by app.repository.quotaFlow.collectAsState(
        initial = com.antigravity.widgets.model.DailyQuotaSnapshot("today", 0)
    )

    var selectedWidgetId by remember { mutableStateOf<String?>(null) }
    var promptText by remember { mutableStateOf("") }
    var selectedTheme by remember { mutableStateOf(WidgetThemeMode.DYNAMIC) }
    var previewNodes by remember { mutableStateOf<Map<WidgetSize, WidgetNode>>(emptyMap()) }
    var currentApproval by remember { mutableStateOf<WidgetApprovalState?>(null) }
    var currentSettings by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var stateBytes by remember { mutableStateOf(0) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var textInputRequest by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    val selectedBundle: WidgetBundle? = bundles.firstOrNull { it.manifest.id == selectedWidgetId }
        ?: bundles.firstOrNull()

    suspend fun refreshPreviews(bundle: WidgetBundle, actionId: String? = null, payload: String? = null) {
        val state = app.repository.getWidgetState(bundle.manifest.id)
        val settings = app.repository.getWidgetSettings(bundle.manifest.id)
        val approval = app.repository.getApproval(bundle.manifest.id)
        val lastOpen = app.repository.getLastAppOpenMs()
        currentApproval = approval
        currentSettings = settings

        val map = linkedMapOf<WidgetSize, WidgetNode>()
        var latestState = state
        for ((idx, sz) in bundle.manifest.supportedSizes.withIndex()) {
            val res = app.coordinator.execute(
                bundle = bundle,
                size = sz,
                themeMode = selectedTheme,
                isDark = selectedTheme == WidgetThemeMode.DARK,
                state = latestState,
                settings = settings,
                approval = approval,
                lastAppOpenEpochMs = lastOpen,
                actionId = if (idx == 0) actionId else null,
                actionPayload = if (idx == 0) payload else null
            )
            if (idx == 0 && res.updatedState != null) {
                latestState = res.updatedState
                runCatching { app.repository.saveWidgetState(bundle.manifest.id, latestState) }
            }
            map[sz] = res.root
        }
        previewNodes = map
        stateBytes = app.repository.getWidgetStateSizeBytes(bundle.manifest.id)
        map[WidgetSize.MEDIUM]?.let { app.repository.saveCachedAst(bundle.manifest.id, it) }
    }

    LaunchedEffect(Unit) {
        app.repository.seedDefaultsIfEmpty()
        app.repository.recordAppOpened()
    }

    LaunchedEffect(selectedBundle?.manifest?.id, selectedBundle?.manifest?.version, selectedTheme) {
        selectedBundle?.let { refreshPreviews(it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Antigravity Widgets", fontWeight = FontWeight.Bold)
                        Text(
                            "AI Quota ${quota.usedCalls}/${quota.maxCalls} · State ${stateBytes}B/64KB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Prompt Input (Create or Revise)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Create or modify a widget", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        placeholder = { Text("e.g., Make a water tracker widget or switch to dark mode") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (promptText.isNotBlank()) {
                                    scope.launch {
                                        runCatching {
                                            val out = app.generator.generateFromPrompt(promptText)
                                            app.repository.saveBundle(out.bundle)
                                            selectedWidgetId = out.bundle.manifest.id
                                            promptText = ""
                                            snackbarHostState.showSnackbar(out.summary)
                                        }.onFailure {
                                            snackbarHostState.showSnackbar("Error: ${it.message}")
                                        }
                                    }
                                }
                            }
                        ) { Text("Create New") }

                        if (selectedBundle != null) {
                            OutlinedButton(
                                onClick = {
                                    if (promptText.isNotBlank()) {
                                        scope.launch {
                                            runCatching {
                                                val out = app.generator.generateFromPrompt(promptText, selectedBundle)
                                                app.repository.saveBundle(out.bundle)
                                                promptText = ""
                                                snackbarHostState.showSnackbar(out.summary)
                                            }.onFailure {
                                                snackbarHostState.showSnackbar("Error: ${it.message}")
                                            }
                                        }
                                    }
                                }
                            ) { Text("Revise Current") }
                        }
                    }
                }
            }

            // 2. Widget Selector Chips
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                bundles.forEach { b ->
                    FilterChip(
                        selected = b.manifest.id == selectedBundle?.manifest?.id,
                        onClick = { selectedWidgetId = b.manifest.id },
                        label = { Text(b.manifest.name) }
                    )
                }
            }

            // 3. Selected Widget Controls + Permission Approval Banner
            if (selectedBundle != null) {
                val needsApproval = WidgetPolicyEngine.requiresApproval(selectedBundle.manifest, currentApproval)
                if (needsApproval) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Permission Approval Needed", fontWeight = FontWeight.Bold)
                                Text(
                                    "Permissions: ${selectedBundle.manifest.permissions.joinToString()}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Button(onClick = {
                                scope.launch {
                                    app.repository.approveWidget(selectedBundle)
                                    refreshPreviews(selectedBundle)
                                    snackbarHostState.showSnackbar("Approved '${selectedBundle.manifest.name}'")
                                }
                            }) { Text("Allow") }
                        }
                    }
                }

                // Theme & Actions Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WidgetThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedTheme == mode,
                            onClick = { selectedTheme = mode },
                            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val ok = WidgetPinManager.requestPin(context, selectedBundle.manifest.id)
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (ok) "Confirm on your Home Screen to add widget."
                                    else "Launcher does not support direct pin; add via Home Screen > Widgets."
                                )
                            }
                        }
                    ) { Text("Add to Home Screen") }

                    if (selectedBundle.manifest.settingsSchema.isNotEmpty()) {
                        OutlinedButton(onClick = { showSettingsDialog = true }) {
                            Text("Settings")
                        }
                    }
                }

                // 4. Multi-Size Storyboard Preview (S / M / L)
                Text("Live Interactive Storyboard", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    selectedBundle.manifest.supportedSizes.forEach { size ->
                        val node = previewNodes[size]
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(size.label, style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.height(4.dp))
                            if (node != null) {
                                WidgetPreviewSurface(
                                    root = node,
                                    themeMode = selectedTheme,
                                    modifier = Modifier.width(size.widthDp.dp).height(size.heightDp.dp),
                                    onAction = { actionId, payload ->
                                        scope.launch { refreshPreviews(selectedBundle, actionId, payload) }
                                    },
                                    onTextInputRequested = { actionId, placeholder, submitLabel ->
                                        textInputRequest = Triple(actionId, placeholder, submitLabel)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Post-creation Settings Editor Dialog (Claude Dec 23 parity)
    if (showSettingsDialog && selectedBundle != null) {
        val schema = selectedBundle.manifest.settingsSchema
        var draft by remember(selectedBundle.manifest.id) {
            mutableStateOf(schema.associate { it.key to (currentSettings[it.key] ?: it.defaultValue) })
        }
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("${selectedBundle.manifest.name} Settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    schema.forEach { def ->
                        if (def.type == SettingType.CHOICE && def.options.isNotEmpty()) {
                            Text(def.label, style = MaterialTheme.typography.labelMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                def.options.forEach { opt ->
                                    FilterChip(
                                        selected = draft[def.key] == opt,
                                        onClick = { draft = draft + (def.key to opt) },
                                        label = { Text(opt) }
                                    )
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = draft[def.key].orEmpty(),
                                onValueChange = { draft = draft + (def.key to it) },
                                label = { Text(def.label) },
                                singleLine = true
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        app.repository.saveWidgetSettings(selectedBundle.manifest.id, draft)
                        showSettingsDialog = false
                        refreshPreviews(selectedBundle)
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSettingsDialog = false }) { Text("Cancel") }
            }
        )
    }

    // In-App Text Input Sheet Dialog (mirrors WidgetTextInputActivity inside storyboard preview)
    val pendingInput = textInputRequest
    if (pendingInput != null && selectedBundle != null) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { textInputRequest = null },
            title = { Text(pendingInput.second) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(WidgetPolicyEngine.MAX_TEXT_INPUT_CHARS) },
                    supportingText = { Text("${text.length} / ${WidgetPolicyEngine.MAX_TEXT_INPUT_CHARS}") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    val check = WidgetPolicyEngine.validateTextInput(text)
                    if (check.isValid) {
                        val actionId = pendingInput.first
                        textInputRequest = null
                        scope.launch { refreshPreviews(selectedBundle, actionId, text.trim()) }
                    }
                }) { Text(pendingInput.third) }
            },
            dismissButton = {
                TextButton(onClick = { textInputRequest = null }) { Text("Cancel") }
            }
        )
    }
}
