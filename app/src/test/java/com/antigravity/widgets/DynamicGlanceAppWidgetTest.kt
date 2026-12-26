package com.antigravity.widgets

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.testing.unit.hasRunCallbackClickAction
import androidx.glance.appwidget.testing.unit.hasStartActivityClickAction
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasClickAction
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasText
import com.antigravity.widgets.data.WidgetGenerator
import com.antigravity.widgets.data.WidgetTemplates
import com.antigravity.widgets.glance.DynamicWidgetGlanceRoot
import com.antigravity.widgets.glance.ExecuteWidgetActionCallback
import com.antigravity.widgets.glance.WidgetActionKeys
import com.antigravity.widgets.glance.WidgetIntentFactory
import com.antigravity.widgets.model.WidgetApprovalState
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.model.WidgetThemeMode
import com.antigravity.widgets.runtime.BuiltInConnectorProvider
import com.antigravity.widgets.runtime.HeuristicAiAskProvider
import com.antigravity.widgets.runtime.HttpFetchProvider
import com.antigravity.widgets.runtime.WidgetExecutionCoordinator
import com.antigravity.widgets.runtime.WidgetHostBridge
import com.antigravity.widgets.testutil.SandboxedRhinoJsEngine
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Official Jetpack Glance AppWidget Unit Tests (`androidx.glance:glance-appwidget-testing`)
 * running on Android 14 (Robolectric) to verify:
 * 1. JS-generated [WidgetNode] ASTs render cleanly into genuine Glance hierarchies.
 * 2. Interactive buttons, checkboxes, and tabs wire [ExecuteWidgetActionCallback] with exact
 *    [WidgetActionKeys.WIDGET_SIZE] matching `LocalSize.current`.
 * 3. `TextInputTrigger` and `openUrl` buttons wire BAL-safe direct `actionStartActivity(intent)`
 *    so Android 12-15 never blocks launching input sheets or deep links from the Home Screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DynamicGlanceAppWidgetTest {

    private val coordinator = WidgetExecutionCoordinator(
        jsEngine = SandboxedRhinoJsEngine(),
        hostBridge = WidgetHostBridge(
            aiAskProvider = HeuristicAiAskProvider(),
            connectorProvider = BuiltInConnectorProvider(),
            httpFetchProvider = object : HttpFetchProvider {
                override suspend fun fetch(url: String) = "{}"
            },
            consumeAiQuota = { true }
        )
    )

    @Test
    fun `renders Launch Countdown custom checkboxes with MEDIUM click action parameters`() = runGlanceAppWidgetUnitTest {
        val bundle = WidgetTemplates.launchCountdown()
        val toggled = runBlocking {
            coordinator.execute(
                bundle = bundle,
                size = WidgetSize.MEDIUM,
                actionId = "toggle_task",
                actionPayload = "qa"
            )
        }

        setAppWidgetSize(DpSize(320.dp, 155.dp))
        provideComposable {
            DynamicWidgetGlanceRoot(
                root = toggled.root,
                widgetId = bundle.manifest.id,
                themeMode = WidgetThemeMode.LIGHT
            )
        }

        onNode(hasText("Jan 14 Launch")).assertExists()
        onNode(hasText("D-19")).assertExists()
        onNode(hasContentDescription("QA verification, checked"))
            .assertExists()
            .assert(
                hasRunCallbackClickAction<ExecuteWidgetActionCallback>(
                    parameters = actionParametersOf(
                        WidgetActionKeys.WIDGET_ID to bundle.manifest.id,
                        WidgetActionKeys.ACTION_ID to "toggle_task",
                        WidgetActionKeys.PAYLOAD to "qa",
                        WidgetActionKeys.WIDGET_SIZE to WidgetSize.MEDIUM.name
                    )
                )
            )
        onNode(hasContentDescription("Pricing page, unchecked"))
            .assertExists()
            .assert(hasClickAction())
    }

    @Test
    fun `renders Store Orders LazyColumn and BAL-safe TextInputTrigger activity launch`() = runGlanceAppWidgetUnitTest {
        val bundle = WidgetTemplates.storeOrders()
        val approval = WidgetApprovalState(
            widgetId = bundle.manifest.id,
            approvedVersion = 1,
            approvedPermissions = bundle.manifest.permissions.toSet(),
            approvedConnector = "google_sheets"
        )
        val rendered = runBlocking {
            coordinator.execute(
                bundle = bundle,
                size = WidgetSize.LARGE,
                approval = approval,
                actionId = "ask_orders",
                actionPayload = "What sold best?"
            )
        }

        setAppWidgetSize(DpSize(320.dp, 330.dp))
        provideComposable {
            DynamicWidgetGlanceRoot(
                root = rendered.root,
                widgetId = bundle.manifest.id,
                themeMode = WidgetThemeMode.DARK
            )
        }

        onNode(hasText("Store Orders")).assertExists()
        onNode(hasText("#4821 Pour-Over Dripper")).assertExists()
        onNode(hasText("#4825 Paper Filters (100ct)")).assertExists()
        onNode(hasText("Top seller: Paper Filters")).assertExists()

        val expectedIntent = WidgetIntentFactory.buildTextInputIntent(
            widgetId = bundle.manifest.id,
            actionId = "ask_orders",
            placeholder = "Ask about orders (e.g. What sold best?)",
            submitLabel = "Ask",
            size = WidgetSize.LARGE
        )
        onNode(hasContentDescription("Ask about orders (e.g. What sold best?)"))
            .assertExists()
            .assert(hasStartActivityClickAction(expectedIntent))
    }

    @Test
    fun `renders fallback Fix card with BAL-safe direct deep-link activity action`() = runGlanceAppWidgetUnitTest {
        val fixCard = WidgetExecutionCoordinator.buildFixWithAntigravityCard(
            widgetId = "broken-1",
            title = "Broken Widget",
            reason = "State exceeded 64 KB limit"
        )

        setAppWidgetSize(DpSize(155.dp, 155.dp))
        provideComposable {
            DynamicWidgetGlanceRoot(
                root = fixCard,
                widgetId = "broken-1",
                themeMode = WidgetThemeMode.LIGHT
            )
        }

        onNode(hasText("Broken Widget")).assertExists()
        val expectedDeepLink = WidgetIntentFactory.buildSafeUrlIntent("antigravity-widget://fix/broken-1")!!
        onNode(hasContentDescription("Fix with Antigravity"))
            .assertExists()
            .assert(hasStartActivityClickAction(expectedDeepLink))
    }

    @Test
    fun `renders Habit Tracker LARGE with clickable habit rows and BAL-safe add-habit trigger`() = runGlanceAppWidgetUnitTest {
        val generated = runBlocking {
            WidgetGenerator().generateFromPrompt("습관트래커 만들어줘")
        }
        val rendered = runBlocking {
            coordinator.execute(
                bundle = generated.bundle,
                size = WidgetSize.LARGE,
                actionId = "toggle_habit",
                actionPayload = "운동 30분"
            )
        }

        setAppWidgetSize(DpSize(320.dp, 330.dp))
        provideComposable {
            DynamicWidgetGlanceRoot(
                root = rendered.root,
                widgetId = generated.bundle.manifest.id,
                themeMode = WidgetThemeMode.DARK
            )
        }

        onNode(hasText("습관 트래커")).assertExists()
        onNode(hasText("6일 연속")).assertExists()
        onNode(hasContentDescription("운동 30분, checked"))
            .assertExists()
            .assert(
                hasRunCallbackClickAction<ExecuteWidgetActionCallback>(
                    parameters = actionParametersOf(
                        WidgetActionKeys.WIDGET_ID to generated.bundle.manifest.id,
                        WidgetActionKeys.ACTION_ID to "toggle_habit",
                        WidgetActionKeys.PAYLOAD to "운동 30분",
                        WidgetActionKeys.WIDGET_SIZE to WidgetSize.LARGE.name
                    )
                )
            )
        onNode(hasContentDescription("독서 20분, unchecked"))
            .assertExists()
            .assert(hasClickAction())

        val expectedAddIntent = WidgetIntentFactory.buildTextInputIntent(
            widgetId = generated.bundle.manifest.id,
            actionId = "add_habit",
            placeholder = "+ 새 습관 추가...",
            submitLabel = "추가",
            size = WidgetSize.LARGE
        )
        onNode(hasContentDescription("+ 새 습관 추가..."))
            .assertExists()
            .assert(hasStartActivityClickAction(expectedAddIntent))
    }

    @Test
    fun `renders Water Tracker SMALL button with SMALL size parameter preserved`() = runGlanceAppWidgetUnitTest {
        val bundle = WidgetTemplates.waterTracker()
        val rendered = runBlocking {
            coordinator.execute(bundle = bundle, size = WidgetSize.SMALL)
        }

        setAppWidgetSize(DpSize(155.dp, 155.dp))
        provideComposable {
            DynamicWidgetGlanceRoot(
                root = rendered.root,
                widgetId = bundle.manifest.id,
                themeMode = WidgetThemeMode.LIGHT
            )
        }

        onNode(hasContentDescription("+250ml"))
            .assertExists()
            .assert(
                hasRunCallbackClickAction<ExecuteWidgetActionCallback>(
                    parameters = actionParametersOf(
                        WidgetActionKeys.WIDGET_ID to bundle.manifest.id,
                        WidgetActionKeys.ACTION_ID to "add",
                        WidgetActionKeys.PAYLOAD to "",
                        WidgetActionKeys.WIDGET_SIZE to WidgetSize.SMALL.name
                    )
                )
            )
    }

    @Test
    fun `renders Mission Control TabBar tabs with exact click action callbacks`() = runGlanceAppWidgetUnitTest {
        val bundle = WidgetTemplates.antigravityMissionControl()
        val approval = WidgetApprovalState(
            widgetId = bundle.manifest.id,
            approvedVersion = bundle.manifest.version,
            approvedPermissions = bundle.manifest.permissions.toSet(),
            approvedConnector = bundle.manifest.connectors.firstOrNull(),
            approvedDomains = bundle.manifest.allowedDomains.map { it.lowercase() }.toSet()
        )
        val rendered = runBlocking {
            coordinator.execute(bundle = bundle, size = WidgetSize.MEDIUM, approval = approval)
        }

        setAppWidgetSize(DpSize(320.dp, 155.dp))
        provideComposable {
            DynamicWidgetGlanceRoot(
                root = rendered.root,
                widgetId = bundle.manifest.id,
                themeMode = WidgetThemeMode.DARK
            )
        }

        onNode(hasContentDescription("Tab All Runs"))
            .assertExists()
            .assert(
                hasRunCallbackClickAction<ExecuteWidgetActionCallback>(
                    parameters = actionParametersOf(
                        WidgetActionKeys.WIDGET_ID to bundle.manifest.id,
                        WidgetActionKeys.ACTION_ID to "select_tab",
                        WidgetActionKeys.PAYLOAD to "all",
                        WidgetActionKeys.WIDGET_SIZE to WidgetSize.MEDIUM.name
                    )
                )
            )
    }
}
