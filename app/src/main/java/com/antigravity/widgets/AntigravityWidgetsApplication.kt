package com.antigravity.widgets

import android.app.Application
import com.antigravity.widgets.data.WidgetGenerator
import com.antigravity.widgets.data.WidgetRepository
import com.antigravity.widgets.runtime.AndroidJsSandboxEngine
import com.antigravity.widgets.runtime.BuiltInConnectorProvider
import com.antigravity.widgets.runtime.HeuristicAiAskProvider
import com.antigravity.widgets.runtime.JsRuntimeEngine
import com.antigravity.widgets.runtime.OkHttpFetchProvider
import com.antigravity.widgets.runtime.WidgetExecutionCoordinator
import com.antigravity.widgets.runtime.WidgetHostBridge
import com.antigravity.widgets.work.WidgetRefreshWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application-scoped dependency container for the Antigravity Android Dynamic Widget Engine.
 */
class AntigravityWidgetsApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var repository: WidgetRepository
        private set

    lateinit var jsEngine: JsRuntimeEngine
        private set

    lateinit var hostBridge: WidgetHostBridge
        private set

    lateinit var coordinator: WidgetExecutionCoordinator
        private set

    lateinit var generator: WidgetGenerator
        private set

    override fun onCreate() {
        super.onCreate()
        repository = WidgetRepository(this)
        jsEngine = com.antigravity.widgets.runtime.ResilientJsSandboxEngine(
            primary = AndroidJsSandboxEngine(this),
            fallback = com.antigravity.widgets.runtime.FallbackRhinoJsEngine()
        )
        hostBridge = WidgetHostBridge(
            aiAskProvider = HeuristicAiAskProvider(),
            connectorProvider = BuiltInConnectorProvider(),
            httpFetchProvider = OkHttpFetchProvider(),
            consumeAiQuota = { repository.consumeAiQuota() }
        )
        coordinator = WidgetExecutionCoordinator(jsEngine, hostBridge)
        generator = WidgetGenerator(apiKeyProvider = { repository.getGeminiApiKey() })

        appScope.launch {
            repository.seedDefaultsIfEmpty()
        }
        if (androidx.work.WorkManager.isInitialized()) {
            WidgetRefreshWorker.schedulePeriodic(this)
        }
    }

    override fun onTerminate() {
        super.onTerminate()
        jsEngine.close()
    }
}
