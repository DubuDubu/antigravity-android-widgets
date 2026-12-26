package com.antigravity.widgets.runtime

import kotlinx.coroutines.withTimeout

/**
 * Resilient hybrid JS runtime:
 * 1. Tries [primary] (Android System WebView V8 `JavaScriptSandbox`) with a short bind/run budget.
 * 2. Automatically falls back to [fallback] ([FallbackRhinoJsEngine]) if WebView Sandbox is
 *    unsupported, times out while binding in a background BroadcastReceiver, or fails on OEM ROMs.
 */
class ResilientJsSandboxEngine(
    private val primary: JsRuntimeEngine,
    private val fallback: JsRuntimeEngine,
    private val primaryAttemptTimeoutMs: Long = 3_500L
) : JsRuntimeEngine {

    @Volatile
    private var primaryHealthy = true

    override suspend fun execute(request: JsExecutionRequest): JsExecutionRawResult {
        if (primaryHealthy) {
            val primaryResult = runCatching {
                val cap = request.timeoutMs.coerceAtMost(primaryAttemptTimeoutMs)
                withTimeout(cap) {
                    primary.execute(request.copy(timeoutMs = cap))
                }
            }
            if (primaryResult.isSuccess) {
                return primaryResult.getOrThrow()
            }
            // If primary failed due to unsupported WebView / bind error, avoid stalling subsequent taps
            val msg = primaryResult.exceptionOrNull()?.message.orEmpty()
            if (msg.contains("not supported", ignoreCase = true) ||
                msg.contains("bind", ignoreCase = true) ||
                msg.contains("Service", ignoreCase = true)
            ) {
                primaryHealthy = false
            }
        }
        return fallback.execute(request)
    }

    override fun close() {
        primary.close()
        fallback.close()
    }
}
