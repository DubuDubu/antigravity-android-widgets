package com.antigravity.widgets.runtime

import com.antigravity.widgets.model.WidgetRuntimeContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
data class BridgeEffectRequest(
    val type: String, // "ai.ask", "http.fetch", "connector.call"
    val key: String,
    val prompt: String? = null,
    val url: String? = null,
    val connector: String? = null,
    val action: String? = null,
    val isWrite: Boolean = false,
    val params: JsonObject? = null
)

@Serializable
data class SandboxRawOutput(
    val ui: JsonElement? = null,
    val state: JsonObject? = null,
    val openUrl: String? = null,
    val effects: List<BridgeEffectRequest> = emptyList(),
    val error: String? = null
)

data class JsExecutionRequest(
    val scriptJs: String,
    val context: WidgetRuntimeContext,
    val actionId: String? = null,
    val actionPayload: String? = null,
    val resolvedEffects: Map<String, JsonElement> = emptyMap(),
    val timeoutMs: Long = 20_000L
)

data class JsExecutionRawResult(
    val outputJson: String,
    val executionTimeMs: Long
)

/**
 * Abstraction for sandboxed JavaScript execution.
 * - Production Android: [AndroidJsSandboxEngine] (`androidx.javascriptengine.JavaScriptSandbox`, V8 out-of-process).
 * - JVM Unit Tests: Sandboxed Rhino / V8 engine.
 */
interface JsRuntimeEngine {
    suspend fun execute(request: JsExecutionRequest): JsExecutionRawResult
    fun close() {}

    companion object {
        /**
         * Wraps user/AI-generated ES2022 widget.js inside a zero-DOM, zero-Node harness
         * that exposes a deterministic `ctx` API and returns structured JSON.
         */
        fun buildSandboxedScript(
            scriptJs: String,
            contextJson: String,
            resolvedEffectsJson: String,
            actionIdJson: String,
            actionPayloadJson: String
        ): String {
            return """
                (function() {
                  "use strict";
                  var __inputCtx = $contextJson;
                  var __resolved = $resolvedEffectsJson;
                  var __actionId = $actionIdJson;
                  var __actionPayload = $actionPayloadJson;
                  var __effects = [];
                  var __state = __inputCtx.state || {};
                  var __stateChanged = false;
                  var __openUrl = null;

                  function __clone(obj) {
                    return JSON.parse(JSON.stringify(obj));
                  }

                  function __enqueue(effect) {
                    if (Object.prototype.hasOwnProperty.call(__resolved, effect.key)) {
                      return __resolved[effect.key];
                    }
                    __effects.push(effect);
                    return null;
                  }

                  var ctx = {
                    widgetId: __inputCtx.widgetId,
                    size: __inputCtx.size,
                    widthDp: __inputCtx.widthDp,
                    heightDp: __inputCtx.heightDp,
                    themeMode: __inputCtx.themeMode,
                    isDark: __inputCtx.isDark,
                    nowEpochMs: __inputCtx.nowEpochMs,
                    settings: __inputCtx.settings || {},
                    state: {
                      get: function(key, fallback) {
                        if (typeof key === "undefined") return __clone(__state);
                        return Object.prototype.hasOwnProperty.call(__state, key) ? __state[key] : fallback;
                      },
                      set: function(keyOrObj, value) {
                        if (typeof keyOrObj === "string") {
                          __state[keyOrObj] = value;
                        } else if (keyOrObj && typeof keyOrObj === "object") {
                          __state = __clone(keyOrObj);
                        }
                        __stateChanged = true;
                      }
                    },
                    ai: {
                      ask: function(prompt) {
                        var p = String(prompt || "");
                        return __enqueue({ type: "ai.ask", key: "ai:" + p, prompt: p });
                      }
                    },
                    http: {
                      fetch: function(url) {
                        var u = String(url || "");
                        return __enqueue({ type: "http.fetch", key: "http:" + u, url: u });
                      }
                    },
                    connector: {
                      call: function(connector, action, params, isWrite) {
                        var c = String(connector || "");
                        var a = String(action || "");
                        var pObj = (params && typeof params === "object") ? params : {};
                        var k = "conn:" + c + ":" + a + ":" + JSON.stringify(pObj);
                        return __enqueue({
                          type: "connector.call",
                          key: k,
                          connector: c,
                          action: a,
                          params: pObj,
                          isWrite: Boolean(isWrite)
                        });
                      }
                    },
                    openUrl: function(url) {
                      __openUrl = String(url || "");
                    }
                  };

                  try {
                    $scriptJs

                    if (__actionId !== null && typeof onAction === "function") {
                      onAction(__actionId, __actionPayload, ctx);
                    }
                    if (typeof render !== "function") {
                      return JSON.stringify({ error: "Missing required function render(ctx)" });
                    }
                    var ui = render(ctx);
                    return JSON.stringify({
                      ui: ui,
                      state: __stateChanged ? __state : null,
                      openUrl: __openUrl,
                      effects: __effects,
                      error: null
                    });
                  } catch (e) {
                    return JSON.stringify({
                      error: (e && e.message) ? String(e.message) : String(e),
                      effects: []
                    });
                  }
                })();
            """.trimIndent()
        }
    }
}
