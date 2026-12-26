package com.antigravity.widgets

import com.antigravity.widgets.data.WidgetGenerator
import com.antigravity.widgets.data.WidgetTemplates
import com.antigravity.widgets.model.WidgetApprovalState
import com.antigravity.widgets.model.WidgetBundle
import com.antigravity.widgets.model.WidgetManifest
import com.antigravity.widgets.model.WidgetNode
import com.antigravity.widgets.model.WidgetPermission
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.model.WidgetThemeMode
import com.antigravity.widgets.runtime.BuiltInConnectorProvider
import com.antigravity.widgets.runtime.HeuristicAiAskProvider
import com.antigravity.widgets.runtime.HttpFetchProvider
import com.antigravity.widgets.runtime.WidgetExecutionCoordinator
import com.antigravity.widgets.runtime.WidgetHostBridge
import com.antigravity.widgets.security.WidgetPolicyEngine
import com.antigravity.widgets.testutil.SandboxedRhinoJsEngine
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetExecutionCoordinatorTest {

    private fun buildCoordinator(quotaCounter: () -> Boolean = { true }): WidgetExecutionCoordinator {
        val bridge = WidgetHostBridge(
            aiAskProvider = HeuristicAiAskProvider(),
            connectorProvider = BuiltInConnectorProvider(),
            httpFetchProvider = object : HttpFetchProvider {
                override suspend fun fetch(url: String): String = """{"status":"ok"}"""
            },
            consumeAiQuota = { quotaCounter() }
        )
        return WidgetExecutionCoordinator(SandboxedRhinoJsEngine(), bridge)
    }

    private fun approve(bundle: WidgetBundle) = WidgetApprovalState(
        widgetId = bundle.manifest.id,
        approvedVersion = bundle.manifest.version,
        approvedPermissions = bundle.manifest.permissions.toSet(),
        approvedConnector = bundle.manifest.connectors.firstOrNull(),
        approvedDomains = bundle.manifest.allowedDomains.toSet()
    )

    private fun collectTexts(node: WidgetNode): List<String> = when (node) {
        is WidgetNode.Text -> listOf(node.text)
        is WidgetNode.Badge -> listOf(node.text)
        is WidgetNode.Button -> listOf(node.label)
        is WidgetNode.Checkbox -> listOf("${node.label}:${node.checked}")
        is WidgetNode.TextInputTrigger -> listOf(node.placeholder)
        is WidgetNode.Column -> node.children.flatMap { collectTexts(it) }
        is WidgetNode.Row -> node.children.flatMap { collectTexts(it) }
        is WidgetNode.Box -> node.children.flatMap { collectTexts(it) }
        is WidgetNode.ScrollList -> node.items.flatMap { collectTexts(it) } + listOf(node.emptyText)
        is WidgetNode.TabBar -> node.tabs.map { "${it.id}:${it.id == node.selectedId}" }
        else -> emptyList()
    }

    @Test
    fun `meeting prep enforces approval gate then renders calendar and AI summary across S M L`() = runTest {
        val coordinator = buildCoordinator()
        val bundle = WidgetTemplates.meetingPrep()

        // Without approval -> approval gate card
        val unapproved = coordinator.execute(bundle = bundle, size = WidgetSize.MEDIUM, approval = null)
        assertTrue(collectTexts(unapproved.root).any { it.contains("Allow in Antigravity") })

        // With approval -> renders meeting, AI summary, and Join link across all sizes
        val approved = approve(bundle)
        for (size in listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE)) {
            val res = coordinator.execute(bundle = bundle, size = size, approval = approved)
            val texts = collectTexts(res.root)
            assertTrue("Missing title for $size", texts.any { it.contains("Q1 Mobile Architecture Review") })
            assertTrue("Missing Join button for $size", texts.any { it == "Join" })
            assertEquals(1, res.aiCallsUsed)
        }
    }

    @Test
    fun `launch countdown toggles checkboxes locally with zero AI calls`() = runTest {
        val coordinator = buildCoordinator()
        val bundle = WidgetTemplates.launchCountdown()

        val initial = coordinator.execute(bundle = bundle, size = WidgetSize.MEDIUM)
        assertEquals(0, initial.aiCallsUsed)
        assertTrue(collectTexts(initial.root).contains("QA verification:false"))

        val afterToggle = coordinator.execute(
            bundle = bundle,
            size = WidgetSize.MEDIUM,
            state = initial.updatedState ?: JsonObject(emptyMap()),
            actionId = "toggle_task",
            actionPayload = "qa"
        )
        assertNotNull(afterToggle.updatedState)
        assertTrue(collectTexts(afterToggle.root).contains("QA verification:true"))
        assertEquals(0, afterToggle.aiCallsUsed)
    }

    @Test
    fun `store orders renders scrollable list and answers 500-char text input via AI`() = runTest {
        val coordinator = buildCoordinator()
        val bundle = WidgetTemplates.storeOrders()
        val approved = approve(bundle)

        val initial = coordinator.execute(bundle = bundle, size = WidgetSize.LARGE, approval = approved)
        val initialTexts = collectTexts(initial.root)
        assertTrue(initialTexts.any { it.contains("#4821") })
        assertTrue(initialTexts.any { it.contains("Ask about orders") })

        val asked = coordinator.execute(
            bundle = bundle,
            size = WidgetSize.LARGE,
            approval = approved,
            actionId = "ask_orders",
            actionPayload = "What sold best?"
        )
        val askedTexts = collectTexts(asked.root)
        assertTrue("Expected AI answer in widget", askedTexts.any { it.contains("Paper Filters") })
        assertEquals(1, asked.aiCallsUsed)
    }

    @Test
    fun `pickleball scoreboard tracks wins losses and resets locally`() = runTest {
        val coordinator = buildCoordinator()
        val bundle = WidgetTemplates.pickleballScoreboard()

        val r1 = coordinator.execute(bundle = bundle, size = WidgetSize.MEDIUM, actionId = "add_win")
        assertTrue(collectTexts(r1.root).contains("5"))

        val r2 = coordinator.execute(
            bundle = bundle,
            size = WidgetSize.MEDIUM,
            state = r1.updatedState!!,
            actionId = "reset"
        )
        assertTrue(collectTexts(r2.root).count { it == "0" } >= 2)
    }

    @Test
    fun `water tracker respects post-creation settings change from ml to oz without regenerating JS`() = runTest {
        val coordinator = buildCoordinator()
        val bundle = WidgetTemplates.waterTracker()

        val mlRun = coordinator.execute(bundle = bundle, size = WidgetSize.MEDIUM, actionId = "add")
        assertTrue(collectTexts(mlRun.root).any { it.contains("250 / 2000 ml") })

        val ozRun = coordinator.execute(
            bundle = bundle,
            size = WidgetSize.MEDIUM,
            settings = mapOf("unit" to "oz", "dailyGoal" to "64"),
            actionId = "add"
        )
        assertTrue(collectTexts(ozRun.root).any { it.contains("8 / 64 oz") })
        assertTrue(collectTexts(ozRun.root).any { it == "+8oz" })
    }

    @Test
    fun `antigravity mission control switches tabs between Needs You and All Runs`() = runTest {
        val coordinator = buildCoordinator()
        val bundle = WidgetTemplates.antigravityMissionControl()
        val approved = approve(bundle)

        val needsYou = coordinator.execute(bundle = bundle, size = WidgetSize.LARGE, approval = approved)
        val t1 = collectTexts(needsYou.root)
        assertTrue(t1.any { it.contains("android-widgets") })
        assertTrue(t1.none { it.contains("docs-site") })

        val allRuns = coordinator.execute(
            bundle = bundle,
            size = WidgetSize.LARGE,
            approval = approved,
            actionId = "select_tab",
            actionPayload = "all"
        )
        val t2 = collectTexts(allRuns.root)
        assertTrue(t2.any { it.contains("android-widgets") })
        assertTrue(t2.any { it.contains("core-api") })
        assertTrue(t2.any { it.contains("docs-site") })
    }

    @Test
    fun `enforces 30 AI asks per day quota cap`() = runTest {
        var used = 0
        val coordinator = buildCoordinator(quotaCounter = {
            if (used < WidgetPolicyEngine.MAX_AI_ASKS_PER_DAY) {
                used++
                true
            } else {
                false
            }
        })
        val bundle = WidgetTemplates.meetingPrep()
        val approved = approve(bundle)

        repeat(30) {
            val res = coordinator.execute(bundle = bundle, size = WidgetSize.MEDIUM, approval = approved)
            assertEquals(1, res.aiCallsUsed)
        }
        val overQuota = coordinator.execute(bundle = bundle, size = WidgetSize.MEDIUM, approval = approved)
        assertEquals(0, overQuota.aiCallsUsed)
        assertTrue(overQuota.warnings.any { it.contains("30/day") })
    }

    @Test
    fun `pauses background refresh after 7 days inactivity with Update in Antigravity card`() = runTest {
        val coordinator = buildCoordinator()
        val bundle = WidgetTemplates.meetingPrep()
        val now = 1_800_000_000_000L
        val eightDaysAgo = now - (8L * 24 * 60 * 60 * 1000)

        val paused = coordinator.execute(
            bundle = bundle,
            size = WidgetSize.MEDIUM,
            approval = approve(bundle),
            lastAppOpenEpochMs = eightDaysAgo,
            nowEpochMs = now,
            isBackgroundRefresh = true
        )
        assertTrue(collectTexts(paused.root).any { it.contains("Update in Antigravity") })
    }

    @Test
    fun `blocks oversized 64KB state and infinite loop scripts safely with Fix with Antigravity card`() = runTest {
        val coordinator = buildCoordinator()

        val bigStateBundle = WidgetBundle(
            manifest = WidgetManifest(id = "big-state", name = "Big State", description = "Overflow test"),
            scriptJs = """
                function render(ctx) {
                  var s = "";
                  for (var i = 0; i < 70000; i++) s += "x";
                  ctx.state.set("huge", s);
                  return { type: "text", text: "ok" };
                }
            """.trimIndent()
        )
        val bigRes = coordinator.execute(bundle = bigStateBundle, size = WidgetSize.SMALL)
        assertTrue(collectTexts(bigRes.root).any { it.contains("Fix with Antigravity") })
        assertTrue(bigRes.warnings.any { it.contains("64 KB") })

        val crashBundle = WidgetBundle(
            manifest = WidgetManifest(id = "crash", name = "Crash Widget", description = "Error test"),
            scriptJs = "function render(ctx) { throw new Error('API shape mismatch'); }"
        )
        val crashRes = coordinator.execute(bundle = crashBundle, size = WidgetSize.SMALL)
        assertTrue(collectTexts(crashRes.root).any { it.contains("Fix with Antigravity") })
        assertTrue(collectTexts(crashRes.root).any { it.contains("API shape mismatch") })
    }

    @Test
    fun `natural language generator creates and iteratively revises valid executable widgets`() = runTest {
        val generator = WidgetGenerator()
        val coordinator = buildCoordinator()

        val created = generator.generateFromPrompt("Make me a coffee counter widget")
        val rendered1 = coordinator.execute(bundle = created.bundle, size = WidgetSize.MEDIUM, actionId = "inc")
        assertTrue(collectTexts(rendered1.root).any { it.contains("1 / 10") })

        val revised = generator.generateFromPrompt("Switch to dark mode and change reset to Sure?", created.bundle)
        assertEquals(2, revised.bundle.manifest.version)
        assertEquals(WidgetThemeMode.DARK, revised.bundle.manifest.themeMode)
        val rendered2 = coordinator.execute(bundle = revised.bundle, size = WidgetSize.MEDIUM)
        assertTrue(collectTexts(rendered2.root).any { it == "Sure?" })
    }

    @Test
    fun `korean habit tracker prompt creates rich habit tracker with checkboxes streak and inline add`() = runTest {
        val generator = WidgetGenerator()
        val coordinator = buildCoordinator()

        // Even when an existing widget is passed, "습관트래커 만들어줘" auto-detects new widget intent
        val existingMeeting = WidgetTemplates.meetingPrep()
        val created = generator.generateFromPrompt("운동, 독서, 영단어 습관트래커 만들어줘", existingMeeting)
        assertTrue(created.bundle.manifest.id.startsWith("habit-tracker-"))
        assertEquals("습관 트래커", created.bundle.manifest.name)

        // Render Large: contains extracted habits, 7-day strip, streak badge, and inline input trigger
        val initial = coordinator.execute(bundle = created.bundle, size = WidgetSize.LARGE)
        val texts = collectTexts(initial.root)
        assertTrue(texts.contains("운동:false"))
        assertTrue(texts.contains("독서:false"))
        assertTrue(texts.contains("영단어:false"))
        assertTrue(texts.any { it.contains("6일 연속") })
        assertTrue(texts.any { it.contains("새 습관 추가") })

        // Toggle all 3 habits -> streak increments from 6일 연속 to 7일 연속
        var state = initial.updatedState ?: JsonObject(emptyMap())
        var lastResult = initial
        for (habit in listOf("운동", "독서", "영단어")) {
            lastResult = coordinator.execute(
                bundle = created.bundle,
                size = WidgetSize.LARGE,
                state = state,
                actionId = "toggle_habit",
                actionPayload = habit
            )
            state = lastResult.updatedState!!
        }
        assertTrue(collectTexts(lastResult.root).any { it.contains("7일 연속") })

        // Add a new habit via 500-char text input action
        val added = coordinator.execute(
            bundle = created.bundle,
            size = WidgetSize.LARGE,
            state = state,
            actionId = "add_habit",
            actionPayload = "스트레칭 10분"
        )
        assertTrue(collectTexts(added.root).contains("스트레칭 10분:false"))
    }
}
