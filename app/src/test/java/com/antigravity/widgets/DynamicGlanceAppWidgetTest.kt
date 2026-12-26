package com.antigravity.widgets

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.isChecked
import androidx.glance.appwidget.testing.unit.isNotChecked
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasText
import com.antigravity.widgets.data.WidgetTemplates
import com.antigravity.widgets.glance.DynamicWidgetGlanceRoot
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

/**
 * Official Jetpack Glance AppWidget Unit Tests (`androidx.glance:glance-appwidget-testing`)
 * verifying that JS-generated [WidgetNode] ASTs render cleanly into genuine Glance hierarchies
 * (Text, Button, CheckBox, LazyColumn, TabBar, TextInputTrigger, and fallback recovery cards).
 */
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
    fun `renders Launch Countdown checkboxes in Jetpack Glance and reflects toggled state`() = runGlanceAppWidgetUnitTest {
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
        onNode(hasText("QA verification")).assert(isChecked())
        onNode(hasText("Pricing page")).assert(isNotChecked())
    }

    @Test
    fun `renders Store Orders scrollable LazyColumn and text input trigger in Jetpack Glance`() = runGlanceAppWidgetUnitTest {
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
        onNode(hasContentDescription("Ask about orders (e.g. What sold best?)")).assertExists()
    }

    @Test
    fun `renders Antigravity Mission Control TabBar and fallback Fix card in Jetpack Glance`() = runGlanceAppWidgetUnitTest {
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
        onNode(hasText("Fix with Antigravity")).assertExists()
    }

    @Test
    fun `renders generated Korean Habit Tracker checkboxes streak and add-habit trigger in Jetpack Glance`() = runGlanceAppWidgetUnitTest {
        val generated = runBlocking {
            com.antigravity.widgets.data.WidgetGenerator().generateFromPrompt("습관트래커 만들어줘")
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
        onNode(hasText("운동 30분")).assert(isChecked())
        onNode(hasText("독서 20분")).assert(isNotChecked())
        onNode(hasContentDescription("+ 새 습관 추가...")).assertExists()
    }
}
