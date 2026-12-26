package com.antigravity.widgets.runtime

import android.content.Context
import androidx.javascriptengine.IsolateStartupParameters
import androidx.javascriptengine.JavaScriptIsolate
import androidx.javascriptengine.JavaScriptSandbox
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Production Android JS Sandbox powered by `androidx.javascriptengine` (Android System WebView V8
 * out-of-process isolated sandbox).
 *
 * Security guarantees:
 * - Separate sandboxed Linux process (no access to app files, SharedPreferences, or Android APIs).
 * - Hard heap cap (16 MB) to prevent OOM DoS in background widget refreshes.
 * - Hard execution timeout (default 20s, matching Claude Widgets spec).
 * - Fresh isolate per execution (zero cross-widget memory leakage).
 */
class AndroidJsSandboxEngine(
    private val appContext: Context,
    private val maxHeapSizeBytes: Long = 16L * 1024L * 1024L
) : JsRuntimeEngine {

    private val json = Json { encodeDefaults = true }
    private val sandboxMutex = Mutex()
    private var sandbox: JavaScriptSandbox? = null

    private suspend fun getOrCreateSandbox(): JavaScriptSandbox = sandboxMutex.withLock {
        val current = sandbox
        if (current != null) return current
        if (!JavaScriptSandbox.isSupported()) {
            throw IllegalStateException(
                "Android System WebView JavaScriptSandbox is not supported on this device. Update Android System WebView."
            )
        }
        val created = JavaScriptSandbox.createConnectedInstanceAsync(appContext).await()
        sandbox = created
        created
    }

    override suspend fun execute(request: JsExecutionRequest): JsExecutionRawResult {
        val start = System.currentTimeMillis()
        val sb = getOrCreateSandbox()
        val params = IsolateStartupParameters().apply {
            if (sb.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE)) {
                maxHeapSizeBytes = this@AndroidJsSandboxEngine.maxHeapSizeBytes
            }
        }

        val wrappedJs = JsRuntimeEngine.buildSandboxedScript(
            scriptJs = request.scriptJs,
            contextJson = json.encodeToString(request.context),
            resolvedEffectsJson = json.encodeToString(request.resolvedEffects),
            actionIdJson = json.encodeToString(request.actionId),
            actionPayloadJson = json.encodeToString(request.actionPayload)
        )

        var isolate: JavaScriptIsolate? = null
        return try {
            isolate = sb.createIsolate(params)
            val resultString = withTimeout(request.timeoutMs) {
                isolate.evaluateJavaScriptAsync(wrappedJs).await()
            }
            JsExecutionRawResult(
                outputJson = resultString,
                executionTimeMs = System.currentTimeMillis() - start
            )
        } finally {
            runCatching { isolate?.close() }
        }
    }

    override fun close() {
        runCatching { sandbox?.close() }
        sandbox = null
    }
}
