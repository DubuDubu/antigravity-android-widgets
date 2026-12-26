package com.antigravity.widgets

import com.antigravity.widgets.data.WidgetTemplates
import com.antigravity.widgets.model.WidgetApprovalState
import com.antigravity.widgets.model.WidgetBundle
import com.antigravity.widgets.model.WidgetManifest
import com.antigravity.widgets.model.WidgetNode
import com.antigravity.widgets.model.WidgetPermission
import com.antigravity.widgets.security.WidgetPolicyEngine
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetPolicyEngineTest {

    @Test
    fun `all 6 built-in widget templates pass bundle validation`() {
        for (bundle in WidgetTemplates.all()) {
            val result = WidgetPolicyEngine.validateBundle(bundle)
            assertTrue("Template ${bundle.manifest.id} failed: ${result.errors}", result.isValid)
        }
    }

    @Test
    fun `blocks widgets declaring more than 1 connector`() {
        val bundle = WidgetBundle(
            manifest = WidgetManifest(
                id = "multi-conn",
                name = "Multi Connector",
                description = "Invalid multi connector widget",
                connectors = listOf("google_calendar", "google_sheets")
            ),
            scriptJs = "function render(ctx) { return { type: 'text', text: 'hi' }; }"
        )
        val res = WidgetPolicyEngine.validateBundle(bundle)
        assertFalse(res.isValid)
        assertTrue(res.errors.any { it.contains("at most 1") })
    }

    @Test
    fun `blocks sensitive finance and health connectors`() {
        val blocked = listOf("stripe", "quickbooks", "strava", "health_connect", "my_bank_api")
        for (conn in blocked) {
            val bundle = WidgetBundle(
                manifest = WidgetManifest(
                    id = "sens-$conn",
                    name = "Sensitive",
                    description = "Blocked connector test",
                    connectors = listOf(conn)
                ),
                scriptJs = "function render(ctx) { return { type: 'text', text: 'hi' }; }"
            )
            val res = WidgetPolicyEngine.validateBundle(bundle)
            assertFalse("Expected $conn to be blocked", res.isValid)
        }
    }

    @Test
    fun `rejects forbidden JS patterns like eval and Java bridge escape`() {
        val badScripts = listOf(
            "function render(ctx) { eval('1+1'); return { type: 'text', text: 'x' }; }",
            "function render(ctx) { var f = new Function('return 1'); return { type: 'text', text: 'x' }; }",
            "function render(ctx) { var x = java.lang.Runtime; return { type: 'text', text: 'x' }; }",
            "function render(ctx) { return { type: 'text', text: document.cookie }; }"
        )
        badScripts.forEach { script ->
            val bundle = WidgetBundle(
                manifest = WidgetManifest(id = "bad-js", name = "Bad", description = "Bad JS"),
                scriptJs = script
            )
            assertFalse(WidgetPolicyEngine.validateBundle(bundle).isValid)
        }
    }

    @Test
    fun `enforces 64KB local state size cap`() {
        val okState = JsonObject(mapOf("msg" to JsonPrimitive("a".repeat(10_000))))
        assertTrue(WidgetPolicyEngine.validateStateSize(okState).isValid)

        val oversizedState = JsonObject(mapOf("blob" to JsonPrimitive("x".repeat(65 * 1024))))
        val check = WidgetPolicyEngine.validateStateSize(oversizedState)
        assertFalse(check.isValid)
        assertTrue(check.errors.first().contains("64 KB"))
    }

    @Test
    fun `enforces 500 char text input cap`() {
        assertFalse(WidgetPolicyEngine.validateTextInput("   ").isValid)
        assertTrue(WidgetPolicyEngine.validateTextInput("a".repeat(500)).isValid)
        assertFalse(WidgetPolicyEngine.validateTextInput("a".repeat(501)).isValid)
    }

    @Test
    fun `enforces HTTPS allowlist and user approval for outbound URLs`() {
        val manifest = WidgetManifest(
            id = "net",
            name = "Net",
            description = "Network widget",
            allowedDomains = listOf("api.github.com"),
            permissions = listOf(WidgetPermission.NETWORK_FETCH)
        )
        val approved = WidgetApprovalState(
            widgetId = "net",
            approvedVersion = 1,
            approvedPermissions = setOf(WidgetPermission.NETWORK_FETCH),
            approvedDomains = setOf("api.github.com")
        )

        assertTrue(WidgetPolicyEngine.validateOutboundUrl("https://api.github.com/repos/a/b", manifest, approved).isValid)
        assertFalse(WidgetPolicyEngine.validateOutboundUrl("http://api.github.com/repos/a/b", manifest, approved).isValid)
        assertFalse(WidgetPolicyEngine.validateOutboundUrl("https://evil.example.com/steal", manifest, approved).isValid)
        assertFalse(WidgetPolicyEngine.validateOutboundUrl("https://127.0.0.1/secret", manifest, approved).isValid)
        assertFalse(WidgetPolicyEngine.validateOutboundUrl("https://api.github.com/repos/a/b", manifest, null).isValid)
    }

    @Test
    fun `enforces 7 day inactivity pause threshold`() {
        val now = 1_800_000_000_000L
        val sixDaysAgo = now - (6L * 24 * 60 * 60 * 1000)
        val eightDaysAgo = now - (8L * 24 * 60 * 60 * 1000)
        assertFalse(WidgetPolicyEngine.isPausedDueToInactivity(sixDaysAgo, now))
        assertTrue(WidgetPolicyEngine.isPausedDueToInactivity(eightDaysAgo, now))
    }

    @Test
    fun `sanitizes button minHeightDp below 32dp and strips unsafe URL schemes`() {
        val rawAst = WidgetNode.Column(
            children = listOf(
                WidgetNode.Button(
                    label = "Tiny",
                    actionId = "tap",
                    minHeightDp = 16,
                    openUrl = "javascript:alert(1)"
                )
            )
        )
        val (sanitized, result) = WidgetPolicyEngine.validateAndSanitizeAst(rawAst)
        assertTrue(result.isValid)
        val btn = (sanitized as WidgetNode.Column).children.first() as WidgetNode.Button
        assertEquals(32, btn.minHeightDp)
        assertNull(btn.openUrl)
        assertTrue(result.warnings.size >= 2)
    }
}
