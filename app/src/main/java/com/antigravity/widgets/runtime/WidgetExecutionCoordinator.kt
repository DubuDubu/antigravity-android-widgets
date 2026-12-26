package com.antigravity.widgets.runtime

import com.antigravity.widgets.model.ButtonStyle
import com.antigravity.widgets.model.ColorToken
import com.antigravity.widgets.model.TextStyleToken
import com.antigravity.widgets.model.WidgetApprovalState
import com.antigravity.widgets.model.WidgetBundle
import com.antigravity.widgets.model.WidgetNode
import com.antigravity.widgets.model.WidgetRenderResult
import com.antigravity.widgets.model.WidgetRuntimeContext
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.model.WidgetThemeMode
import com.antigravity.widgets.security.WidgetPolicyEngine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * Coordinates end-to-end execution of a 2-file widget bundle inside the JS sandbox:
 * 1. Validates bundle policy & 7-day inactivity pause (for external/AI background refreshes)
 * 2. Checks explicit user permission approval gate
 * 3. Runs up to 2 sandbox rounds to resolve host bridge effects within the 20s budget
 * 4. Validates 64KB state cap & layout AST rules (32dp touch targets, depth/node limits)
 * 5. Produces resilient fallback UI ("Fix with Antigravity" / "Update in Antigravity" / "Allow in Antigravity")
 */
class WidgetExecutionCoordinator(
    private val jsEngine: JsRuntimeEngine,
    private val hostBridge: WidgetHostBridge,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        classDiscriminator = "type"
    }
) {
    suspend fun execute(
        bundle: WidgetBundle,
        size: WidgetSize,
        themeMode: WidgetThemeMode = bundle.manifest.themeMode,
        isDark: Boolean = false,
        state: JsonObject = JsonObject(emptyMap()),
        settings: Map<String, String> = emptyMap(),
        approval: WidgetApprovalState? = null,
        lastAppOpenEpochMs: Long = System.currentTimeMillis(),
        nowEpochMs: Long = System.currentTimeMillis(),
        actionId: String? = null,
        actionPayload: String? = null,
        isBackgroundRefresh: Boolean = false
    ): WidgetRenderResult {
        val manifest = bundle.manifest

        // 1. Validate bundle static policies
        val bundlePolicy = WidgetPolicyEngine.validateBundle(bundle)
        if (!bundlePolicy.isValid) {
            return WidgetRenderResult(
                root = buildFixWithAntigravityCard(
                    widgetId = manifest.id,
                    title = manifest.name,
                    reason = bundlePolicy.errors.first()
                ),
                warnings = bundlePolicy.errors
            )
        }

        // 2. Enforce 7-day inactivity pause for widgets that rely on external apps / AI / web
        val usesExternalResources = manifest.connectors.isNotEmpty() ||
            manifest.allowedDomains.isNotEmpty() ||
            manifest.permissions.any { it.name == "AI_ASK" }
        if (isBackgroundRefresh && usesExternalResources &&
            WidgetPolicyEngine.isPausedDueToInactivity(lastAppOpenEpochMs, nowEpochMs)
        ) {
            return WidgetRenderResult(
                root = buildUpdateInAntigravityCard(manifest.id, manifest.name),
                warnings = listOf("Background updates paused after 7 days without opening Antigravity.")
            )
        }

        // 3. Enforce explicit user approval gate before external resource access
        if (WidgetPolicyEngine.requiresApproval(manifest, approval)) {
            return WidgetRenderResult(
                root = buildApprovalRequiredCard(manifest.id, manifest.name),
                warnings = listOf("Widget requires explicit user permission approval.")
            )
        }

        // 4. Execute sandboxed JS with effect resolution loop (up to 3 rounds for connector -> AI chains, 20s total budget)
        val mergedSettings = manifest.settingsSchema.associate { it.key to it.defaultValue } + settings
        var currentState = state
        var stateWasModified = false
        val resolvedEffects = mutableMapOf<String, JsonElement>()
        val warnings = mutableListOf<String>()
        warnings += bundlePolicy.warnings
        var totalAiCalls = 0
        val startEpoch = System.currentTimeMillis()
        var lastRawOutput: SandboxRawOutput? = null

        for (round in 0 until 3) {
            val remainingMs = (WidgetPolicyEngine.MAX_EXECUTION_MS - (System.currentTimeMillis() - startEpoch))
                .coerceAtLeast(100L)

            val runtimeContext = WidgetRuntimeContext(
                widgetId = manifest.id,
                size = size,
                widthDp = size.widthDp,
                heightDp = size.heightDp,
                themeMode = themeMode,
                isDark = isDark,
                nowEpochMs = nowEpochMs,
                state = currentState,
                settings = mergedSettings
            )

            val rawResult = runCatching {
                jsEngine.execute(
                    JsExecutionRequest(
                        scriptJs = bundle.scriptJs,
                        context = runtimeContext,
                        actionId = if (round == 0) actionId else null,
                        actionPayload = if (round == 0) actionPayload else null,
                        resolvedEffects = resolvedEffects,
                        timeoutMs = remainingMs
                    )
                )
            }.getOrElse { err ->
                return WidgetRenderResult(
                    root = buildFixWithAntigravityCard(
                        widgetId = manifest.id,
                        title = manifest.name,
                        reason = "Runtime error: ${err.message ?: err::class.simpleName}"
                    ),
                    executionTimeMs = System.currentTimeMillis() - startEpoch,
                    warnings = warnings + (err.message ?: "Execution failed")
                )
            }

            val parsed = runCatching {
                json.decodeFromString<SandboxRawOutput>(rawResult.outputJson)
            }.getOrElse { err ->
                return WidgetRenderResult(
                    root = buildFixWithAntigravityCard(
                        widgetId = manifest.id,
                        title = manifest.name,
                        reason = "Invalid widget output JSON: ${err.message}"
                    ),
                    executionTimeMs = System.currentTimeMillis() - startEpoch,
                    warnings = warnings + "JSON parse failure"
                )
            }

            if (parsed.error != null) {
                return WidgetRenderResult(
                    root = buildFixWithAntigravityCard(
                        widgetId = manifest.id,
                        title = manifest.name,
                        reason = parsed.error
                    ),
                    executionTimeMs = System.currentTimeMillis() - startEpoch,
                    warnings = warnings + parsed.error
                )
            }

            if (parsed.state != null) {
                currentState = parsed.state
                stateWasModified = true
            }
            lastRawOutput = parsed
            if (parsed.effects.isEmpty() || round == 2) {
                break
            }

            val bridgeResult = hostBridge.resolveEffects(parsed.effects, manifest, approval)
            resolvedEffects.putAll(bridgeResult.resolvedValues)
            totalAiCalls += bridgeResult.aiCallsUsed
            warnings += bridgeResult.warnings
        }

        val finalOutput = lastRawOutput ?: return WidgetRenderResult(
            root = buildFixWithAntigravityCard(manifest.id, manifest.name, "Widget returned empty output.")
        )

        // 5. Enforce 64KB state cap
        val updatedState = if (stateWasModified) currentState else null
        if (updatedState != null) {
            val stateCheck = WidgetPolicyEngine.validateStateSize(updatedState)
            if (!stateCheck.isValid) {
                return WidgetRenderResult(
                    root = buildFixWithAntigravityCard(manifest.id, manifest.name, stateCheck.errors.first()),
                    aiCallsUsed = totalAiCalls,
                    executionTimeMs = System.currentTimeMillis() - startEpoch,
                    warnings = warnings + stateCheck.errors
                )
            }
        }

        // 6. Decode and validate WidgetNode AST (32dp touch target & IPC safety)
        val uiElement = finalOutput.ui ?: return WidgetRenderResult(
            root = buildFixWithAntigravityCard(manifest.id, manifest.name, "render(ctx) did not return a UI tree.")
        )
        val decodedNode = runCatching {
            json.decodeFromJsonElement<WidgetNode>(uiElement)
        }.getOrElse { err ->
            return WidgetRenderResult(
                root = buildFixWithAntigravityCard(manifest.id, manifest.name, "Unsupported UI node: ${err.message}"),
                aiCallsUsed = totalAiCalls,
                executionTimeMs = System.currentTimeMillis() - startEpoch,
                warnings = warnings + (err.message ?: "AST decode error")
            )
        }

        val (sanitizedNode, astCheck) = WidgetPolicyEngine.validateAndSanitizeAst(decodedNode)
        warnings += astCheck.warnings
        if (!astCheck.isValid) {
            return WidgetRenderResult(
                root = buildFixWithAntigravityCard(manifest.id, manifest.name, astCheck.errors.first()),
                aiCallsUsed = totalAiCalls,
                executionTimeMs = System.currentTimeMillis() - startEpoch,
                warnings = warnings + astCheck.errors
            )
        }

        return WidgetRenderResult(
            root = sanitizedNode,
            updatedState = updatedState,
            openUrl = finalOutput.openUrl,
            aiCallsUsed = totalAiCalls,
            executionTimeMs = System.currentTimeMillis() - startEpoch,
            warnings = warnings
        )
    }

    companion object {
        fun buildFixWithAntigravityCard(widgetId: String, title: String, reason: String): WidgetNode =
            WidgetNode.Column(
                paddingDp = 12,
                spacingDp = 8,
                background = ColorToken.SURFACE,
                cornerRadiusDp = 16,
                fillMaxSize = true,
                children = listOf(
                    WidgetNode.Row(
                        spacingDp = 6,
                        children = listOf(
                            WidgetNode.Icon(name = "alert", tint = ColorToken.ERROR, sizeDp = 18),
                            WidgetNode.Text(text = title, style = TextStyleToken.HEADLINE, bold = true, maxLines = 1)
                        )
                    ),
                    WidgetNode.Text(
                        text = reason,
                        style = TextStyleToken.CAPTION,
                        color = ColorToken.ON_SURFACE_MUTED,
                        maxLines = 3
                    ),
                    WidgetNode.Spacer(weight = 1f),
                    WidgetNode.Button(
                        label = "Fix with Antigravity",
                        actionId = "fix_widget",
                        payload = widgetId,
                        style = ButtonStyle.PRIMARY,
                        openUrl = "antigravity-widget://fix/$widgetId"
                    )
                )
            )

        fun buildUpdateInAntigravityCard(widgetId: String, title: String): WidgetNode =
            WidgetNode.Column(
                paddingDp = 12,
                spacingDp = 8,
                background = ColorToken.SURFACE,
                cornerRadiusDp = 16,
                fillMaxSize = true,
                children = listOf(
                    WidgetNode.Row(
                        spacingDp = 6,
                        children = listOf(
                            WidgetNode.Icon(name = "clock", tint = ColorToken.WARNING, sizeDp = 18),
                            WidgetNode.Text(text = title, style = TextStyleToken.HEADLINE, bold = true, maxLines = 1)
                        )
                    ),
                    WidgetNode.Text(
                        text = "Updates paused after 7 days. Open Antigravity to resume.",
                        style = TextStyleToken.CAPTION,
                        color = ColorToken.ON_SURFACE_MUTED,
                        maxLines = 3
                    ),
                    WidgetNode.Spacer(weight = 1f),
                    WidgetNode.Button(
                        label = "Update in Antigravity",
                        actionId = "open_app",
                        payload = widgetId,
                        style = ButtonStyle.SECONDARY,
                        openUrl = "antigravity-widget://open/$widgetId"
                    )
                )
            )

        fun buildApprovalRequiredCard(widgetId: String, title: String): WidgetNode =
            WidgetNode.Column(
                paddingDp = 12,
                spacingDp = 8,
                background = ColorToken.SURFACE,
                cornerRadiusDp = 16,
                fillMaxSize = true,
                children = listOf(
                    WidgetNode.Row(
                        spacingDp = 6,
                        children = listOf(
                            WidgetNode.Icon(name = "sparkles", tint = ColorToken.PRIMARY, sizeDp = 18),
                            WidgetNode.Text(text = title, style = TextStyleToken.HEADLINE, bold = true, maxLines = 1)
                        )
                    ),
                    WidgetNode.Text(
                        text = "Permission approval required before reading external data.",
                        style = TextStyleToken.CAPTION,
                        color = ColorToken.ON_SURFACE_MUTED,
                        maxLines = 3
                    ),
                    WidgetNode.Spacer(weight = 1f),
                    WidgetNode.Button(
                        label = "Allow in Antigravity",
                        actionId = "approve_widget",
                        payload = widgetId,
                        style = ButtonStyle.PRIMARY,
                        openUrl = "antigravity-widget://open/$widgetId"
                    )
                )
            )
    }
}
