package com.antigravity.widgets.testutil

import com.antigravity.widgets.runtime.JsExecutionRawResult
import com.antigravity.widgets.runtime.JsExecutionRequest
import com.antigravity.widgets.runtime.JsRuntimeEngine
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.mozilla.javascript.ClassShutter
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory

/**
 * Pure-JVM sandboxed JavaScript engine backed by Mozilla Rhino for deterministic unit testing.
 * Mirrors Android's `androidx.javascriptengine` constraints:
 * - Zero DOM / Node / Java class access (`ClassShutter { false }` + `initSafeStandardObjects`).
 * - Hard wall-clock timeout enforced via Rhino instruction observer (stops `while(true){}` safely).
 */
class SandboxedRhinoJsEngine : JsRuntimeEngine {

    private val json = Json { encodeDefaults = true }

    private class TimedContext(factory: ContextFactory, val deadlineMs: Long) : Context(factory)

    private class SandboxContextFactory(private val timeoutMs: Long) : ContextFactory() {
        override fun makeContext(): Context {
            val ctx = TimedContext(this, System.currentTimeMillis() + timeoutMs)
            ctx.languageVersion = Context.VERSION_ES6
            ctx.optimizationLevel = -1 // Interpreted mode required for instruction observer
            ctx.instructionObserverThreshold = 10_000
            ctx.setClassShutter(ClassShutter { false })
            return ctx
        }

        override fun observeInstructionCount(cx: Context, instructionCount: Int) {
            val timed = cx as TimedContext
            if (System.currentTimeMillis() > timed.deadlineMs) {
                throw TimeoutError("JS execution exceeded ${timeoutMs}ms timeout")
            }
        }
    }

    private class TimeoutError(message: String) : Error(message)

    override suspend fun execute(request: JsExecutionRequest): JsExecutionRawResult {
        val start = System.currentTimeMillis()
        val wrapped = JsRuntimeEngine.buildSandboxedScript(
            scriptJs = request.scriptJs,
            contextJson = json.encodeToString(request.context),
            resolvedEffectsJson = json.encodeToString(request.resolvedEffects),
            actionIdJson = json.encodeToString(request.actionId),
            actionPayloadJson = json.encodeToString(request.actionPayload)
        )

        val factory = SandboxContextFactory(request.timeoutMs)
        val cx = factory.enterContext()
        return try {
            val scope = cx.initSafeStandardObjects()
            val result = cx.evaluateString(scope, wrapped, "widget.js", 1, null)
            JsExecutionRawResult(
                outputJson = Context.toString(result),
                executionTimeMs = System.currentTimeMillis() - start
            )
        } catch (e: TimeoutError) {
            throw RuntimeException(e.message)
        } finally {
            Context.exit()
        }
    }
}
