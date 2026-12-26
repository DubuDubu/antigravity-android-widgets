package com.antigravity.widgets.runtime

import com.antigravity.widgets.model.WidgetApprovalState
import com.antigravity.widgets.model.WidgetManifest
import com.antigravity.widgets.model.WidgetPermission
import com.antigravity.widgets.security.WidgetPolicyEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

interface AiAskProvider {
    suspend fun ask(prompt: String): String
}

interface ConnectorProvider {
    suspend fun call(connector: String, action: String, params: JsonObject): JsonElement
}

interface HttpFetchProvider {
    suspend fun fetch(url: String): String
}

/**
 * Default HTTP fetch provider using OkHttp with strict timeout and response body size cap (256 KB).
 */
class OkHttpFetchProvider(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build(),
    private val maxBytes: Int = 256 * 1024
) : HttpFetchProvider {
    override suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code} fetching $url")
            }
            val bodyBytes = response.body?.bytes() ?: ByteArray(0)
            if (bodyBytes.size > maxBytes) {
                throw IllegalStateException("Response exceeded ${maxBytes}B safety cap.")
            }
            bodyBytes.toString(Charsets.UTF_8)
        }
    }
}

/**
 * Built-in local/demo connector provider simulating Google Calendar, Google Sheets,
 * and Antigravity Remote Agents connectors so widgets work out of the box and in tests.
 */
class BuiltInConnectorProvider : ConnectorProvider {
    override suspend fun call(connector: String, action: String, params: JsonObject): JsonElement {
        return when (connector.lowercase()) {
            "google_calendar" -> buildJsonObject {
                put("title", "Q1 Mobile Architecture Review")
                put("startsInMinutes", 24)
                put("startTime", "14:30")
                put("location", "Google Meet")
                put("joinUrl", "https://meet.google.com/abc-defg-hij")
                put("notes", JsonArray(listOf(
                    JsonPrimitive("Confirm Glance + RemoteCompose rollout"),
                    JsonPrimitive("Review 64KB state & 30/day AI quota caps"),
                    JsonPrimitive("Sign off Play Store dynamic JS policy review")
                )))
            }
            "google_sheets" -> buildJsonObject {
                put("sheetName", "Store Orders (Dec 2026)")
                put("orders", buildJsonArray {
                    add(buildJsonObject { put("id", "#4821"); put("item", "Pour-Over Dripper"); put("qty", 3); put("total", "$126"); put("status", "Shipped") })
                    add(buildJsonObject { put("id", "#4822"); put("item", "Ethiopian Beans 500g"); put("qty", 5); put("total", "$110"); put("status", "Packing") })
                    add(buildJsonObject { put("id", "#4823"); put("item", "Gooseneck Kettle"); put("qty", 2); put("total", "$198"); put("status", "Pending") })
                    add(buildJsonObject { put("id", "#4824"); put("item", "Precision Scale"); put("qty", 4); put("total", "$240"); put("status", "Shipped") })
                    add(buildJsonObject { put("id", "#4825"); put("item", "Paper Filters (100ct)"); put("qty", 9); put("total", "$72"); put("status", "Delivered") })
                })
            }
            "antigravity_agents" -> buildJsonObject {
                put("activeCount", 2)
                put("needsYouCount", 1)
                put("runs", buildJsonArray {
                    add(buildJsonObject {
                        put("id", "run-101")
                        put("repo", "android-widgets")
                        put("title", "Implement Glance dynamic renderer")
                        put("status", "NEEDS_APPROVAL")
                        put("detail", "Ready to run ./gradlew assembleDebug")
                    })
                    add(buildJsonObject {
                        put("id", "run-102")
                        put("repo", "core-api")
                        put("title", "Optimize quota rate limiter")
                        put("status", "RUNNING")
                        put("detail", "Step 4/6: Running integration suite")
                    })
                    add(buildJsonObject {
                        put("id", "run-103")
                        put("repo", "docs-site")
                        put("title", "Update Android SDK guide")
                        put("status", "DONE")
                        put("detail", "PR #842 opened & checks green")
                    })
                })
            }
            else -> buildJsonObject {
                put("connector", connector)
                put("action", action)
                put("status", "ok")
            }
        }
    }
}

/**
 * Offline-safe fallback AI provider (or pluggable Gemini REST provider when API key is set).
 */
class HeuristicAiAskProvider : AiAskProvider {
    override suspend fun ask(prompt: String): String {
        val lower = prompt.lowercase()
        return when {
            lower.contains("sold") || lower.contains("order") || lower.contains("best") ->
                "Top seller: Paper Filters (9 units); highest revenue: Precision Scale (\$240)."
            lower.contains("meeting") || lower.contains("prep") || lower.contains("summary") ->
                "Focus on Glance quota limits and Play policy sign-off before the 14:30 review."
            lower.contains("milk") || lower.contains("grocery") || lower.contains("parse") ->
                "Parsed item: ${prompt.take(60).trim()}"
            else -> "AI Summary: ${prompt.take(80).trim()}"
        }
    }
}

/**
 * Mediates every effect requested by sandboxed JS (`ai.ask`, `http.fetch`, `connector.call`)
 * with strict enforcement of [WidgetPolicyEngine] and daily quota limits.
 */
class WidgetHostBridge(
    private val aiAskProvider: AiAskProvider,
    private val connectorProvider: ConnectorProvider,
    private val httpFetchProvider: HttpFetchProvider,
    private val consumeAiQuota: suspend () -> Boolean
) {
    data class BridgeResolution(
        val resolvedValues: Map<String, JsonElement>,
        val aiCallsUsed: Int,
        val warnings: List<String>
    )

    suspend fun resolveEffects(
        effects: List<BridgeEffectRequest>,
        manifest: WidgetManifest,
        approval: WidgetApprovalState?
    ): BridgeResolution {
        val resolved = mutableMapOf<String, JsonElement>()
        val warnings = mutableListOf<String>()
        var aiCalls = 0

        for (effect in effects) {
            when (effect.type) {
                "ai.ask" -> {
                    val hasPerm = approval != null && WidgetPermission.AI_ASK in approval.approvedPermissions
                    if (!hasPerm) {
                        warnings += "Blocked ai.ask: user approval for AI_ASK is required."
                        resolved[effect.key] = buildJsonObject {
                            put("error", "PERMISSION_REQUIRED")
                            put("message", "Approve AI access in Antigravity.")
                        }
                    } else if (!consumeAiQuota()) {
                        warnings += "Blocked ai.ask: daily device limit (${WidgetPolicyEngine.MAX_AI_ASKS_PER_DAY}/day) reached."
                        resolved[effect.key] = buildJsonObject {
                            put("error", "QUOTA_EXCEEDED")
                            put("message", "Daily AI limit (${WidgetPolicyEngine.MAX_AI_ASKS_PER_DAY}/day) reached.")
                        }
                    } else {
                        aiCalls++
                        val answer = runCatching { aiAskProvider.ask(effect.prompt.orEmpty()) }
                            .getOrElse { "AI unavailable: ${it.message}" }
                        resolved[effect.key] = buildJsonObject {
                            put("text", answer)
                        }
                    }
                }

                "http.fetch" -> {
                    val url = effect.url.orEmpty()
                    val check = WidgetPolicyEngine.validateOutboundUrl(url, manifest, approval)
                    if (!check.isValid) {
                        warnings += check.errors
                        resolved[effect.key] = buildJsonObject {
                            put("error", "BLOCKED")
                            put("message", check.errors.first())
                        }
                    } else {
                        val body = runCatching { httpFetchProvider.fetch(url) }
                        resolved[effect.key] = body.fold(
                            onSuccess = { buildJsonObject { put("ok", true); put("body", it) } },
                            onFailure = { buildJsonObject { put("ok", false); put("error", it.message ?: "Fetch failed") } }
                        )
                    }
                }

                "connector.call" -> {
                    val conn = effect.connector.orEmpty()
                    val check = WidgetPolicyEngine.validateConnectorCall(
                        connectorName = conn,
                        isWrite = effect.isWrite,
                        manifest = manifest,
                        approval = approval
                    )
                    if (!check.isValid) {
                        warnings += check.errors
                        resolved[effect.key] = buildJsonObject {
                            put("error", "PERMISSION_REQUIRED")
                            put("message", check.errors.first())
                        }
                    } else {
                        val data = runCatching {
                            connectorProvider.call(conn, effect.action.orEmpty(), effect.params ?: JsonObject(emptyMap()))
                        }
                        resolved[effect.key] = data.fold(
                            onSuccess = { it },
                            onFailure = { buildJsonObject { put("error", it.message ?: "Connector error") } }
                        )
                    }
                }

                else -> {
                    warnings += "Unknown bridge effect '${effect.type}' ignored."
                }
            }
        }

        return BridgeResolution(resolved, aiCalls, warnings)
    }
}
