package com.antigravity.widgets.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.widgets.AntigravityWidgetsApplication
import com.antigravity.widgets.glance.WidgetIconRegistry
import com.antigravity.widgets.model.DailyQuotaSnapshot
import com.antigravity.widgets.model.SettingType
import com.antigravity.widgets.model.WidgetApprovalState
import com.antigravity.widgets.model.WidgetBundle
import com.antigravity.widgets.model.WidgetNode
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.model.WidgetThemeMode
import com.antigravity.widgets.security.WidgetPolicyEngine
import com.antigravity.widgets.ui.theme.AntigravityTheme
import kotlinx.coroutines.launch

private enum class WallpaperPreset(
    val label: String,
    val dotColor: Color,
    val colors: List<Color>,
    val isLightText: Boolean
) {
    STUDIO(
        "Studio",
        Color(0xFFE7E4DC),
        listOf(Color(0xFFF4F2EC), Color(0xFFECE9E0), Color(0xFFE6E2D8)),
        false
    ),
    AURORA(
        "Aurora",
        Color(0xFF3B82F6),
        listOf(Color(0xFF0A1024), Color(0xFF152957), Color(0xFF1E1B4B)),
        true
    ),
    OCEAN(
        "Ocean",
        Color(0xFF0EA5E9),
        listOf(Color(0xFF09203F), Color(0xFF1B4F72), Color(0xFF1A5276)),
        true
    ),
    SUNSET(
        "Sunset",
        Color(0xFFF97316),
        listOf(Color(0xFF2B142C), Color(0xFF6B2643), Color(0xFFB45339)),
        true
    )
}

private enum class ComposerMode { CREATE, REVISE }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as AntigravityWidgetsApplication
        setContent {
            AntigravityTheme {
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
        initial = DailyQuotaSnapshot("today", 0)
    )

    var selectedWidgetId by remember { mutableStateOf<String?>(null) }
    var selectedSize by remember { mutableStateOf(WidgetSize.LARGE) }
    var selectedTheme by remember { mutableStateOf(WidgetThemeMode.DYNAMIC) }
    var selectedWallpaper by remember { mutableStateOf(WallpaperPreset.STUDIO) }
    var composerMode by remember { mutableStateOf(ComposerMode.CREATE) }
    var promptText by remember { mutableStateOf("") }
    var hasGeminiKey by remember { mutableStateOf(false) }

    var previewNode by remember { mutableStateOf<WidgetNode?>(null) }
    var currentApproval by remember { mutableStateOf<WidgetApprovalState?>(null) }
    var currentSettings by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var stateBytes by remember { mutableStateOf(0) }

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showInspectorSheet by remember { mutableStateOf(false) }
    var textInputRequest by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    val selectedBundle: WidgetBundle? = bundles.firstOrNull { it.manifest.id == selectedWidgetId }
        ?: bundles.firstOrNull()

    // Ensure selectedSize is always valid for current widget
    LaunchedEffect(selectedBundle?.manifest?.id) {
        selectedBundle?.let { b ->
            if (selectedSize !in b.manifest.supportedSizes) {
                selectedSize = b.manifest.supportedSizes.first()
            }
        }
    }

    suspend fun refreshPreview(
        bundle: WidgetBundle,
        size: WidgetSize,
        actionId: String? = null,
        payload: String? = null
    ) {
        val state = app.repository.getWidgetState(bundle.manifest.id)
        val settings = app.repository.getWidgetSettings(bundle.manifest.id)
        val approval = app.repository.getApproval(bundle.manifest.id)
        val lastOpen = app.repository.getLastAppOpenMs()
        currentApproval = approval
        currentSettings = settings

        val res = app.coordinator.execute(
            bundle = bundle,
            size = size,
            themeMode = selectedTheme,
            isDark = selectedTheme == WidgetThemeMode.DARK,
            state = state,
            settings = settings,
            approval = approval,
            lastAppOpenEpochMs = lastOpen,
            actionId = actionId,
            actionPayload = payload
        )
        if (res.updatedState != null) {
            runCatching { app.repository.saveWidgetState(bundle.manifest.id, res.updatedState) }
        }
        previewNode = res.root
        stateBytes = app.repository.getWidgetStateSizeBytes(bundle.manifest.id)
        app.repository.saveCachedAst(bundle.manifest.id, res.root)
    }

    LaunchedEffect(Unit) {
        app.repository.seedDefaultsIfEmpty()
        app.repository.recordAppOpened()
        hasGeminiKey = !app.repository.getGeminiApiKey().isNullOrBlank()
    }

    LaunchedEffect(selectedBundle?.manifest?.id, selectedBundle?.manifest?.version, selectedSize, selectedTheme) {
        selectedBundle?.let { refreshPreview(it, selectedSize) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            StudioTopBar(
                quota = quota,
                onOpenInspector = { showInspectorSheet = true }
            )
        },
        bottomBar = {
            FloatingPromptComposer(
                promptText = promptText,
                onPromptChange = { promptText = it },
                mode = composerMode,
                onModeChange = { composerMode = it },
                hasSelectedWidget = selectedBundle != null,
                onQuickPrompt = { suggestion, mode ->
                    promptText = suggestion
                    composerMode = mode
                },
                onSubmit = {
                    val trimmed = promptText.trim()
                    if (trimmed.isNotEmpty()) {
                        scope.launch {
                            runCatching {
                                val target = if (composerMode == ComposerMode.REVISE) selectedBundle else null
                                val out = app.generator.generateFromPrompt(trimmed, target)
                                val isNewWidget = out.bundle.manifest.id != selectedBundle?.manifest?.id
                                app.repository.saveBundle(out.bundle)
                                selectedWidgetId = out.bundle.manifest.id
                                selectedTheme = out.bundle.manifest.themeMode
                                if (isNewWidget && WidgetSize.LARGE in out.bundle.manifest.supportedSizes) {
                                    selectedSize = WidgetSize.LARGE
                                }
                                promptText = ""
                                snackbarHostState.showSnackbar(out.summary)
                            }.onFailure {
                                snackbarHostState.showSnackbar("Error: ${it.message}")
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Horizontal Visual Widget Carousel
            if (bundles.isNotEmpty()) {
                WidgetCarousel(
                    bundles = bundles,
                    selectedId = selectedBundle?.manifest?.id,
                    onSelect = { selectedWidgetId = it.manifest.id }
                )
            }

            // 2. Hero Home Screen Wallpaper Stage
            if (selectedBundle != null) {
                val needsApproval = WidgetPolicyEngine.requiresApproval(selectedBundle.manifest, currentApproval)

                HomeScreenPreviewStage(
                    bundle = selectedBundle,
                    node = previewNode,
                    selectedSize = selectedSize,
                    selectedTheme = selectedTheme,
                    wallpaper = selectedWallpaper,
                    needsApproval = needsApproval,
                    onSelectWallpaper = { selectedWallpaper = it },
                    onSelectSize = { selectedSize = it },
                    onSelectTheme = { selectedTheme = it },
                    onApprove = {
                        scope.launch {
                            app.repository.approveWidget(selectedBundle)
                            refreshPreview(selectedBundle, selectedSize)
                            snackbarHostState.showSnackbar("Approved ${selectedBundle.manifest.name}")
                        }
                    },
                    onAction = { actionId, payload ->
                        scope.launch { refreshPreview(selectedBundle, selectedSize, actionId, payload) }
                    },
                    onTextInputRequested = { actionId, placeholder, submitLabel ->
                        textInputRequest = Triple(actionId, placeholder, submitLabel)
                    }
                )

                // 3. One-Thumb Primary CTA + Compact Utility Pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            val ok = WidgetPinManager.requestPin(context, selectedBundle.manifest.id)
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (ok) "Confirm on your Home Screen to place widget."
                                    else "Long-press Home Screen → Widgets → Antigravity Widgets."
                                )
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            painter = painterResource(WidgetIconRegistry.resolve("sparkles")),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Add to Home Screen", fontWeight = FontWeight.SemiBold)
                    }

                    if (selectedBundle.manifest.settingsSchema.isNotEmpty()) {
                        Surface(
                            onClick = { showSettingsSheet = true },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    painter = painterResource(WidgetIconRegistry.resolve("settings")),
                                    contentDescription = "Settings",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("Tune", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    Surface(
                        onClick = { showInspectorSheet = true },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(WidgetIconRegistry.resolve("code")),
                                contentDescription = "Inspect",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    // Settings Modal Bottom Sheet
    if (showSettingsSheet && selectedBundle != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val schema = selectedBundle.manifest.settingsSchema
        var draft by remember(selectedBundle.manifest.id) {
            mutableStateOf(schema.associate { it.key to (currentSettings[it.key] ?: it.defaultValue) })
        }
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "${selectedBundle.manifest.name} Settings",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "Changes apply immediately without regenerating widget code.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                schema.forEach { def ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(def.label, style = MaterialTheme.typography.labelMedium)
                        if (def.type == SettingType.CHOICE && def.options.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                def.options.forEach { opt ->
                                    val selected = draft[def.key] == opt
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(
                                                if (selected) MaterialTheme.colorScheme.primary
                                                else Color.Transparent
                                            )
                                            .clickable { draft = draft + (def.key to opt) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = opt.uppercase(),
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = draft[def.key].orEmpty(),
                                onValueChange = { draft = draft + (def.key to it) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        scope.launch {
                            app.repository.saveWidgetSettings(selectedBundle.manifest.id, draft)
                            showSettingsSheet = false
                            refreshPreview(selectedBundle, selectedSize)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Apply Changes", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    // Safety, Quota, Gemini API & Source Inspector Modal Bottom Sheet
    if (showInspectorSheet && selectedBundle != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var apiKeyDraft by remember { mutableStateOf("") }
        LaunchedEffect(showInspectorSheet) {
            apiKeyDraft = app.repository.getGeminiApiKey().orEmpty()
        }
        ModalBottomSheet(
            onDismissRequest = { showInspectorSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("AI Engine & Sandbox Inspector", style = MaterialTheme.typography.titleMedium)

                // Optional Gemini API Key for live LLM arbitrary widget generation
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Widget Generator Engine", style = MaterialTheme.typography.labelMedium)
                            Text(
                                if (hasGeminiKey) "Gemini 2.5 Flash" else "Built-in Local",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        OutlinedTextField(
                            value = apiKeyDraft,
                            onValueChange = { apiKeyDraft = it },
                            placeholder = { Text("Paste Gemini API Key (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        app.repository.saveGeminiApiKey(apiKeyDraft)
                                        hasGeminiKey = apiKeyDraft.trim().isNotEmpty()
                                        snackbarHostState.showSnackbar(
                                            if (hasGeminiKey) "Gemini API Key saved locally."
                                            else "Switched to Built-in Local synthesizer."
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(10.dp)
                            ) { Text("Save Key") }
                        }
                    }
                }

                // Quota + State meters
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Daily AI Ask Quota", style = MaterialTheme.typography.labelMedium)
                            Text("${quota.usedCalls} / ${quota.maxCalls}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        LinearProgressIndicator(
                            progress = { (quota.usedCalls.toFloat() / quota.maxCalls).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp))
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Widget Local State", style = MaterialTheme.typography.labelMedium)
                            Text("${stateBytes}B / 64KB", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        LinearProgressIndicator(
                            progress = { (stateBytes.toFloat() / WidgetPolicyEngine.MAX_STATE_BYTES).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp))
                        )
                        Text(
                            "Runtime: V8 Isolated Sandbox · 20s timeout · 7-day auto-pause",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    "widget.js (v${selectedBundle.manifest.version})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(
                        text = selectedBundle.scriptJs.take(1200),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }

    // 500-char Input Sheet inside Preview
    val pendingInput = textInputRequest
    if (pendingInput != null && selectedBundle != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var text by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { textInputRequest = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(pendingInput.second, style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(WidgetPolicyEngine.MAX_TEXT_INPUT_CHARS) },
                    placeholder = { Text("e.g., What sold best?") },
                    supportingText = { Text("${text.length} / ${WidgetPolicyEngine.MAX_TEXT_INPUT_CHARS}") },
                    shape = RoundedCornerShape(14.dp),
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { textInputRequest = null }) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val check = WidgetPolicyEngine.validateTextInput(text)
                            if (check.isValid) {
                                val actionId = pendingInput.first
                                textInputRequest = null
                                scope.launch { refreshPreview(selectedBundle, selectedSize, actionId, text.trim()) }
                            }
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(pendingInput.third) }
                }
            }
        }
    }
}

@Composable
private fun StudioTopBar(
    quota: DailyQuotaSnapshot,
    onOpenInspector: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(WidgetIconRegistry.resolve("sparkles")),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Antigravity", style = MaterialTheme.typography.titleMedium)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "WIDGETS",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        Surface(
            onClick = onOpenInspector,
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF22C55E))
                )
                Text(
                    "AI ${quota.usedCalls}/${quota.maxCalls}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun WidgetCarousel(
    bundles: List<WidgetBundle>,
    selectedId: String?,
    onSelect: (WidgetBundle) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        bundles.forEach { bundle ->
            val selected = bundle.manifest.id == selectedId
            val iconName = guessIconForBundle(bundle.manifest.id)
            val accentColor = guessAccentForBundle(bundle.manifest.id)
            val borderColor by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                label = "cardBorder"
            )
            val containerColor by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.surface,
                label = "cardBg"
            )

            Surface(
                onClick = { onSelect(bundle) },
                shape = RoundedCornerShape(16.dp),
                color = containerColor,
                border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
                modifier = Modifier.width(142.dp)
            ) {
                Column(
                    modifier = Modifier.padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(accentColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(WidgetIconRegistry.resolve(iconName)),
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        val isConnected = bundle.manifest.connectors.isNotEmpty()
                        Text(
                            text = if (isConnected) "LIVE" else "LOCAL",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = bundle.manifest.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "v${bundle.manifest.version} · ${bundle.manifest.supportedSizes.size} sizes",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreenPreviewStage(
    bundle: WidgetBundle,
    node: WidgetNode?,
    selectedSize: WidgetSize,
    selectedTheme: WidgetThemeMode,
    wallpaper: WallpaperPreset,
    needsApproval: Boolean,
    onSelectWallpaper: (WallpaperPreset) -> Unit,
    onSelectSize: (WidgetSize) -> Unit,
    onSelectTheme: (WidgetThemeMode) -> Unit,
    onApprove: () -> Unit,
    onAction: (String, String) -> Unit,
    onTextInputRequested: (String, String, String) -> Unit
) {
    val animWidth by animateDpAsState(
        targetValue = selectedSize.widthDp.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "widgetWidth"
    )
    val animHeight by animateDpAsState(
        targetValue = selectedSize.heightDp.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "widgetHeight"
    )
    val stageFg = if (wallpaper.isLightText) Color.White else Color(0xFF0F172A)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Wallpaper Stage Container
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(wallpaper.colors))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(28.dp))
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Simulated Home Screen top bar + wallpaper dots
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Home Screen Preview",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = stageFg.copy(alpha = 0.72f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WallpaperPreset.entries.forEach { preset ->
                            val active = preset == wallpaper
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(preset.dotColor)
                                    .border(
                                        width = if (active) 2.dp else 1.dp,
                                        color = if (active) Color.White else Color.White.copy(alpha = 0.35f),
                                        shape = CircleShape
                                    )
                                    .clickable { onSelectWallpaper(preset) }
                            )
                        }
                    }
                }

                // Inline permission approval pill if required
                if (needsApproval) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Black.copy(alpha = 0.42f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Allow external data access",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    bundle.manifest.connectors.firstOrNull() ?: "AI Ask",
                                    color = Color.White.copy(alpha = 0.75f),
                                    fontSize = 11.sp
                                )
                            }
                            Button(
                                onClick = onApprove,
                                shape = RoundedCornerShape(999.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text("Allow", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Centered Animated Widget Preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (node != null) {
                        WidgetPreviewSurface(
                            root = node,
                            themeMode = selectedTheme,
                            modifier = Modifier.width(animWidth).height(animHeight),
                            onAction = onAction,
                            onTextInputRequested = onTextInputRequested
                        )
                    }
                }
            }
        }

        // Sleek Dual Segmented Bar: Size (S/M/L) + Theme (Auto/Light/Dark)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Size switcher
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(13.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                bundle.manifest.supportedSizes.forEach { sz ->
                    val active = sz == selectedSize
                    val shortLabel = when (sz) {
                        WidgetSize.SMALL -> "S"
                        WidgetSize.MEDIUM -> "M"
                        WidgetSize.LARGE -> "L"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) MaterialTheme.colorScheme.surface else Color.Transparent)
                            .clickable { onSelectSize(sz) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = shortLabel,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Theme switcher
            Row(
                modifier = Modifier
                    .weight(1.35f)
                    .clip(RoundedCornerShape(13.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                WidgetThemeMode.entries.forEach { mode ->
                    val active = mode == selectedTheme
                    val label = when (mode) {
                        WidgetThemeMode.DYNAMIC -> "Auto"
                        WidgetThemeMode.LIGHT -> "Light"
                        WidgetThemeMode.DARK -> "Dark"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) MaterialTheme.colorScheme.surface else Color.Transparent)
                            .clickable { onSelectTheme(mode) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingPromptComposer(
    promptText: String,
    onPromptChange: (String) -> Unit,
    mode: ComposerMode,
    onModeChange: (ComposerMode) -> Unit,
    hasSelectedWidget: Boolean,
    onQuickPrompt: (String, ComposerMode) -> Unit,
    onSubmit: () -> Unit
) {
    val quickPrompts = listOf(
        Triple("습관 트래커", "운동, 독서, 물 마시기, 명상 습관트래커 만들어줘", ComposerMode.CREATE),
        Triple("오늘 할 일", "오늘 할 일 투두 위젯 만들어줘", ComposerMode.CREATE),
        Triple("집중 뽀모도로", "뽀모도로 집중 타이머 만들어줘", ComposerMode.CREATE),
        Triple("다크모드", "다크모드로 바꿔줘", ComposerMode.REVISE)
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Quick prompt chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickPrompts.forEach { (chipLabel, fullPrompt, targetMode) ->
                    Surface(
                        onClick = { onQuickPrompt(fullPrompt, targetMode) },
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = chipLabel,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Capsule composer bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(24.dp))
                    .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Compact New / Edit toggle pill
                Surface(
                    onClick = {
                        if (hasSelectedWidget) {
                            onModeChange(if (mode == ComposerMode.REVISE) ComposerMode.CREATE else ComposerMode.REVISE)
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    color = if (mode == ComposerMode.CREATE) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surface
                ) {
                    Text(
                        text = if (mode == ComposerMode.CREATE) "New" else "Edit",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (mode == ComposerMode.CREATE) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    if (promptText.isEmpty()) {
                        Text(
                            text = if (mode == ComposerMode.CREATE) "Describe a new widget..."
                            else "Tweak this widget...",
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BasicTextField(
                        value = promptText,
                        onValueChange = onPromptChange,
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.5.sp
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                val canSend = promptText.isNotBlank()
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            if (canSend) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline
                        )
                        .clickable(enabled = canSend) { onSubmit() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(WidgetIconRegistry.resolve("send")),
                        contentDescription = "Send",
                        tint = if (canSend) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

private fun guessIconForBundle(id: String): String = when {
    id.contains("habit") -> "check"
    id.contains("todo") -> "check"
    id.contains("pomodoro") -> "clock"
    id.contains("reading") -> "sparkles"
    id.contains("note") -> "send"
    id.contains("meeting") -> "calendar"
    id.contains("launch") -> "rocket"
    id.contains("order") -> "shopping"
    id.contains("pickleball") -> "trophy"
    id.contains("water") -> "water"
    id.contains("antigravity") -> "robot"
    else -> "sparkles"
}

private fun guessAccentForBundle(id: String): Color = when {
    id.contains("habit") -> Color(0xFF22C55E)
    id.contains("todo") -> Color(0xFF38BDF8)
    id.contains("pomodoro") -> Color(0xFFF43F5E)
    id.contains("reading") -> Color(0xFFA855F7)
    id.contains("note") -> Color(0xFFFACC15)
    id.contains("meeting") -> Color(0xFF3B82F6)
    id.contains("launch") -> Color(0xFF8B5CF6)
    id.contains("order") -> Color(0xFF10B981)
    id.contains("pickleball") -> Color(0xFFF59E0B)
    id.contains("water") -> Color(0xFF06B6D4)
    id.contains("antigravity") -> Color(0xFF6366F1)
    else -> Color(0xFFEC4899)
}
