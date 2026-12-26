package com.antigravity.widgets.data

import com.antigravity.widgets.model.SettingDefinition
import com.antigravity.widgets.model.SettingType
import com.antigravity.widgets.model.WidgetBundle
import com.antigravity.widgets.model.WidgetManifest
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.model.WidgetThemeMode
import com.antigravity.widgets.security.WidgetPolicyEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.UUID

/**
 * Generates or iteratively modifies a 2-file widget bundle (`manifest.json` + `widget.js`)
 * from a natural-language prompt.
 *
 * - When `geminiApiKey` is provided, invokes Gemini with Antigravity's enforced Widget Design Skill
 *   (32dp touch target rule, Light/Dark/Dynamic tokens, 64KB state cap, ES2022 zero-DOM spec).
 * - Falls back cleanly to a deterministic local synthesis/revision engine when offline or in tests.
 */
class WidgetGenerator(
    private val geminiApiKey: String? = null,
    private val httpClient: OkHttpClient = OkHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    data class GenerationOutput(
        val bundle: WidgetBundle,
        val summary: String,
        val warnings: List<String> = emptyList()
    )

    suspend fun generateFromPrompt(
        prompt: String,
        existingBundle: WidgetBundle? = null
    ): GenerationOutput {
        val trimmed = prompt.trim()
        require(trimmed.isNotBlank()) { "Prompt must not be blank." }

        if (!geminiApiKey.isNullOrBlank()) {
            val remote = runCatching { callGemini(trimmed, existingBundle) }.getOrNull()
            if (remote != null) {
                val policy = WidgetPolicyEngine.validateBundle(remote)
                if (policy.isValid) {
                    return GenerationOutput(
                        bundle = remote,
                        summary = "Generated '${remote.manifest.name}' v${remote.manifest.version} via Gemini.",
                        warnings = policy.warnings
                    )
                }
            }
        }

        // Deterministic local generator / iterative modifier (zero external dependency)
        val generated = if (existingBundle != null) {
            reviseExistingBundle(existingBundle, trimmed)
        } else {
            synthesizeNewBundle(trimmed)
        }
        val policy = WidgetPolicyEngine.validateBundle(generated)
        require(policy.isValid) { policy.errors.joinToString("; ") }
        val actionVerb = if (existingBundle != null) "Updated" else "Created"
        return GenerationOutput(
            bundle = generated,
            summary = "$actionVerb '${generated.manifest.name}' (v${generated.manifest.version}).",
            warnings = policy.warnings
        )
    }

    private fun synthesizeNewBundle(prompt: String): WidgetBundle {
        val lower = prompt.lowercase(Locale.US)
        val base = when {
            lower.contains("meeting") || lower.contains("calendar") || lower.contains("회의") ->
                WidgetTemplates.meetingPrep()
            lower.contains("countdown") || lower.contains("launch") || lower.contains("출시") || lower.contains("카운트다운") ->
                WidgetTemplates.launchCountdown()
            lower.contains("order") || lower.contains("store") || lower.contains("sheet") || lower.contains("주문") ->
                WidgetTemplates.storeOrders()
            lower.contains("pickleball") || lower.contains("score") || lower.contains("점수") ->
                WidgetTemplates.pickleballScoreboard()
            lower.contains("water") || lower.contains("hydrat") || lower.contains("물") ->
                WidgetTemplates.waterTracker()
            lower.contains("agent") || lower.contains("antigravity") || lower.contains("pr") || lower.contains("에이전트") ->
                WidgetTemplates.antigravityMissionControl()
            else -> buildCustomCounterOrChecklistWidget(prompt)
        }

        val theme = extractTheme(lower) ?: base.manifest.themeMode
        val customId = "${base.manifest.id}-${UUID.randomUUID().toString().take(6)}"
        return base.copy(
            manifest = base.manifest.copy(
                id = customId,
                themeMode = theme,
                description = prompt.take(160)
            )
        )
    }

    private fun reviseExistingBundle(existing: WidgetBundle, instruction: String): WidgetBundle {
        val lower = instruction.lowercase(Locale.US)
        var manifest = existing.manifest.copy(version = existing.manifest.version + 1)
        var script = existing.scriptJs

        extractTheme(lower)?.let { manifest = manifest.copy(themeMode = it) }

        if (lower.contains("dark") || lower.contains("다크")) {
            manifest = manifest.copy(themeMode = WidgetThemeMode.DARK)
        } else if (lower.contains("light") || lower.contains("라이트")) {
            manifest = manifest.copy(themeMode = WidgetThemeMode.LIGHT)
        } else if (lower.contains("wallpaper") || lower.contains("dynamic") || lower.contains("배경화면")) {
            manifest = manifest.copy(themeMode = WidgetThemeMode.DYNAMIC)
        }

        // Iterative rename support ("rename to ...", "title ...")
        val renameMatch = Regex("""(?:rename to|title[:\s]+)([A-Za-z0-9가-힣 _-]{2,32})""", RegexOption.IGNORE_CASE)
            .find(instruction)
        if (renameMatch != null) {
            val newTitle = renameMatch.groupValues[1].trim()
            manifest = manifest.copy(name = newTitle)
        }

        // Example iterative UI tweak: change button confirmation label ("Sure?")
        if (lower.contains("sure?")) {
            script = script.replace("Reset", "Sure?")
        }

        return WidgetBundle(manifest = manifest, scriptJs = script)
    }

    private fun buildCustomCounterOrChecklistWidget(prompt: String): WidgetBundle {
        val safeTitle = prompt.take(28).replace("\"", "'")
        return WidgetBundle(
            manifest = WidgetManifest(
                id = "custom-${UUID.randomUUID().toString().take(6)}",
                name = safeTitle,
                version = 1,
                description = prompt.take(160),
                supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
                refreshIntervalMinutes = 60,
                settingsSchema = listOf(
                    SettingDefinition("goal", "Target Count", SettingType.NUMBER, "10")
                ),
                themeMode = WidgetThemeMode.DYNAMIC
            ),
            scriptJs = """
                function onAction(actionId, payload, ctx) {
                  var count = ctx.state.get("count", 0);
                  if (actionId === "inc") ctx.state.set("count", count + 1);
                  else if (actionId === "dec") ctx.state.set("count", Math.max(0, count - 1));
                  else if (actionId === "reset") ctx.state.set("count", 0);
                }

                function render(ctx) {
                  var goal = parseInt(ctx.settings.goal || "10", 10);
                  if (isNaN(goal) || goal <= 0) goal = 10;
                  var count = ctx.state.get("count", 0);
                  var progress = Math.min(1, count / goal);
                  return {
                    type: "column",
                    paddingDp: 12,
                    spacingDp: 8,
                    background: "SURFACE",
                    cornerRadiusDp: 16,
                    fillMaxSize: true,
                    children: [
                      {
                        type: "row",
                        fillMaxWidth: true,
                        spacingDp: 6,
                        children: [
                          { type: "icon", name: "sparkles", tint: "PRIMARY", sizeDp: 18 },
                          { type: "text", text: "$safeTitle", style: "HEADLINE", bold: true, weight: 1, maxLines: 1 }
                        ]
                      },
                      { type: "text", text: count + " / " + goal, style: "DISPLAY", bold: true },
                      { type: "progress", progress: progress, color: "PRIMARY", trackColor: "SURFACE_VARIANT" },
                      { type: "spacer", weight: 1 },
                      {
                        type: "row",
                        fillMaxWidth: true,
                        spacingDp: 6,
                        children: [
                          { type: "button", label: "+1", actionId: "inc", style: "PRIMARY", minHeightDp: 36, weight: 1 },
                          { type: "button", label: "-1", actionId: "dec", style: "SECONDARY", minHeightDp: 36 },
                          { type: "button", label: "Reset", actionId: "reset", style: "GHOST", minHeightDp: 36 }
                        ]
                      }
                    ]
                  };
                }
            """.trimIndent()
        )
    }

    private fun extractTheme(lower: String): WidgetThemeMode? = when {
        lower.contains("dark") || lower.contains("다크") -> WidgetThemeMode.DARK
        lower.contains("light") || lower.contains("라이트") -> WidgetThemeMode.LIGHT
        lower.contains("dynamic") || lower.contains("wallpaper") || lower.contains("배경화면") -> WidgetThemeMode.DYNAMIC
        else -> null
    }

    private suspend fun callGemini(prompt: String, existing: WidgetBundle?): WidgetBundle =
        withContext(Dispatchers.IO) {
            val systemSpec = """
                You generate Android Home Screen widgets as JSON matching WidgetBundle { manifest, scriptJs }.
                Rules:
                - scriptJs must be ES2022 plain JS (NO DOM, NO Node, NO eval/Function) defining function render(ctx) and optional function onAction(actionId, payload, ctx).
                - Enforce touch target minHeightDp >= 32, semantic ColorToken (SURFACE, PRIMARY, etc.), max 1 connector, no finance/health connectors.
                - Return ONLY raw JSON without markdown fences.
            """.trimIndent()
            val userMsg = if (existing != null) {
                "Revise this widget bundle:\n${json.encodeToString(WidgetBundle.serializer(), existing)}\nInstruction: $prompt"
            } else {
                "Create a new Android widget for: $prompt"
            }

            val bodyJson = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", "$systemSpec\n\n$userMsg") })
                        })
                    })
                })
            }.toString()

            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$geminiApiKey"
            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Gemini API error ${resp.code}")
                val raw = resp.body?.string() ?: error("Empty Gemini response")
                val root = json.parseToJsonElement(raw).jsonObject
                val text = root["candidates"]!!.jsonArray[0].jsonObject["content"]!!
                    .jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
                    .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
                json.decodeFromString(WidgetBundle.serializer(), text)
            }
        }
}
