package com.antigravity.widgets.security

import com.antigravity.widgets.model.WidgetApprovalState
import com.antigravity.widgets.model.WidgetBundle
import com.antigravity.widgets.model.WidgetManifest
import com.antigravity.widgets.model.WidgetNode
import com.antigravity.widgets.model.WidgetPermission
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.net.URI
import java.util.Locale

data class PolicyValidationResult(
    val isValid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
)

/**
 * Enforces Claude Widgets parity limits, Google Play dynamic-code-safety guardrails,
 * layout taste rules, and Android RemoteViews bounds.
 */
object WidgetPolicyEngine {
    const val MAX_STATE_BYTES = 64 * 1024 // 64 KB per widget
    const val MAX_EXECUTION_MS = 20_000L // 20 seconds max runtime
    const val MAX_AI_ASKS_PER_DAY = 30 // 30 AI asks per device per day
    const val MAX_TEXT_INPUT_CHARS = 500 // 500 chars max text input
    const val INACTIVITY_PAUSE_DAYS = 7L // Pause background updates after 7 days without app open
    const val MIN_TOUCH_TARGET_DP = 32 // Minimum touch target size enforced by layout taste rules
    const val MAX_CONNECTORS_PER_WIDGET = 1 // Max 1 connected app per widget
    const val MIN_WORKMANAGER_REFRESH_MINUTES = 15 // Android OS WorkManager floor
    const val MAX_AST_NODES = 160 // Prevent Android RemoteViews IPC TransactionTooLargeException
    const val MAX_AST_DEPTH = 10

    val BLOCKED_SENSITIVE_CONNECTORS = setOf(
        "quickbooks",
        "turbotax",
        "credit_karma",
        "stripe",
        "plaid",
        "bank",
        "banking",
        "robinhood",
        "coinbase",
        "strava",
        "apple_health",
        "health_connect",
        "fitbit",
        "garmin",
        "myfitnesspal",
        "zapier",
        "square",
        "amazon_selling_partner"
    )

    private val FORBIDDEN_JS_PATTERNS = listOf(
        Regex("""\beval\s*\("""),
        Regex("""\bnew\s+Function\s*\("""),
        Regex("""\bimport\s*\("""),
        Regex("""\brequire\s*\("""),
        Regex("""\bPackages\."""),
        Regex("""\bjava\.lang\."""),
        Regex("""\bprocess\.env\b"""),
        Regex("""\bchild_process\b"""),
        Regex("""\bXMLHttpRequest\b"""),
        Regex("""\bdocument\.cookie\b""")
    )

    private val json = Json { encodeDefaults = false }

    /**
     * Validates a 2-file widget bundle (manifest.json + widget.js) before storing or executing.
     */
    fun validateBundle(bundle: WidgetBundle): PolicyValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val manifest = bundle.manifest

        if (manifest.id.isBlank()) errors += "Widget id must not be blank."
        if (manifest.name.isBlank()) errors += "Widget name must not be blank."
        if (manifest.supportedSizes.isEmpty()) errors += "At least one supported widget size is required."

        // Single connector rule
        if (manifest.connectors.size > MAX_CONNECTORS_PER_WIDGET) {
            errors += "A widget can connect to at most $MAX_CONNECTORS_PER_WIDGET app connector (found ${manifest.connectors.size})."
        }

        // Sensitive connector blocklist (finance, health/fitness, restricted connectors)
        manifest.connectors.forEach { raw ->
            val normalized = raw.trim().lowercase(Locale.US).replace("-", "_").replace(" ", "_")
            if (normalized in BLOCKED_SENSITIVE_CONNECTORS ||
                normalized.contains("health") ||
                normalized.contains("bank") ||
                normalized.contains("finance")
            ) {
                errors += "Connector '$raw' is blocked by safety policy (finance/health/restricted connectors are not supported)."
            }
        }

        // Allowed domain validation
        manifest.allowedDomains.forEach { domain ->
            val clean = domain.trim().lowercase(Locale.US)
            if (clean.isBlank() || clean.contains("://") || clean.contains("/") || clean == "localhost" || clean.startsWith("127.") || clean.startsWith("10.") || clean.startsWith("192.168.")) {
                errors += "Invalid or disallowed domain '$domain'. Use bare public HTTPS hostnames (e.g. api.github.com)."
            }
        }

        // Refresh interval warning (Android WorkManager floor is 15 minutes)
        if (manifest.refreshIntervalMinutes < MIN_WORKMANAGER_REFRESH_MINUTES) {
            warnings += "Requested refresh interval (${manifest.refreshIntervalMinutes}m) is below Android WorkManager's ${MIN_WORKMANAGER_REFRESH_MINUTES}m minimum; OS will clamp background refreshes to >= ${MIN_WORKMANAGER_REFRESH_MINUTES}m."
        }

        // Static JS safety scan
        if (bundle.scriptJs.isBlank()) {
            errors += "widget.js must not be blank."
        } else {
            if (!bundle.scriptJs.contains("function render")) {
                errors += "widget.js must define a `function render(ctx)` entrypoint."
            }
            FORBIDDEN_JS_PATTERNS.forEach { pattern ->
                if (pattern.containsMatchIn(bundle.scriptJs)) {
                    errors += "widget.js contains forbidden API/construct matching `${pattern.pattern}`."
                }
            }
        }

        return PolicyValidationResult(errors.isEmpty(), errors, warnings)
    }

    /**
     * Validates that persisted widget state stays strictly within the 64 KB cap.
     */
    fun validateStateSize(state: JsonObject): PolicyValidationResult {
        val bytes = json.encodeToString(state).toByteArray(Charsets.UTF_8).size
        return if (bytes > MAX_STATE_BYTES) {
            PolicyValidationResult(
                isValid = false,
                errors = listOf("Widget state exceeds 64 KB limit ($bytes bytes > $MAX_STATE_BYTES bytes).")
            )
        } else {
            PolicyValidationResult(isValid = true)
        }
    }

    /**
     * Validates and sanitizes text submitted through the Android widget input sheet (max 500 chars).
     */
    fun validateTextInput(text: String): PolicyValidationResult {
        if (text.isBlank()) {
            return PolicyValidationResult(false, listOf("Input text cannot be blank."))
        }
        if (text.length > MAX_TEXT_INPUT_CHARS) {
            return PolicyValidationResult(
                false,
                listOf("Input text exceeds $MAX_TEXT_INPUT_CHARS character limit (${text.length} chars).")
            )
        }
        return PolicyValidationResult(true)
    }

    /**
     * Validates an outbound HTTP fetch URL against HTTPS + manifest allowlist + user approval.
     */
    fun validateOutboundUrl(
        url: String,
        manifest: WidgetManifest,
        approval: WidgetApprovalState?
    ): PolicyValidationResult {
        val uri = runCatching { URI(url) }.getOrNull()
            ?: return PolicyValidationResult(false, listOf("Malformed URL: $url"))

        if (!"https".equals(uri.scheme, ignoreCase = true)) {
            return PolicyValidationResult(false, listOf("Only HTTPS URLs are permitted (got '${uri.scheme}')."))
        }

        val host = uri.host?.lowercase(Locale.US)
            ?: return PolicyValidationResult(false, listOf("URL missing host: $url"))

        if (host == "localhost" || host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.") || host == "169.254.169.254") {
            return PolicyValidationResult(false, listOf("Access to loopback/private host '$host' is forbidden."))
        }

        val manifestAllowed = manifest.allowedDomains.any { matchesDomain(host, it) }
        if (!manifestAllowed) {
            return PolicyValidationResult(false, listOf("Host '$host' is not declared in manifest.allowedDomains."))
        }

        val userApproved = approval != null &&
            WidgetPermission.NETWORK_FETCH in approval.approvedPermissions &&
            approval.approvedDomains.any { matchesDomain(host, it) }
        if (!userApproved) {
            return PolicyValidationResult(false, listOf("User has not approved network access to '$host'. Tap Allow in Antigravity."))
        }

        return PolicyValidationResult(true)
    }

    /**
     * Validates whether a connector call is permitted by manifest and explicit user approval.
     */
    fun validateConnectorCall(
        connectorName: String,
        isWrite: Boolean,
        manifest: WidgetManifest,
        approval: WidgetApprovalState?
    ): PolicyValidationResult {
        if (connectorName !in manifest.connectors) {
            return PolicyValidationResult(false, listOf("Connector '$connectorName' is not declared in widget manifest."))
        }
        val neededPerm = if (isWrite) WidgetPermission.CONNECTOR_WRITE else WidgetPermission.CONNECTOR_READ
        if (approval == null || approval.approvedConnector != connectorName || neededPerm !in approval.approvedPermissions) {
            return PolicyValidationResult(false, listOf("User approval required for connector '$connectorName' ($neededPerm)."))
        }
        return PolicyValidationResult(true)
    }

    /**
     * Checks whether background updates should pause due to 7-day app inactivity.
     */
    fun isPausedDueToInactivity(lastAppOpenEpochMs: Long, nowEpochMs: Long): Boolean {
        if (lastAppOpenEpochMs <= 0L) return false
        val sevenDaysMs = INACTIVITY_PAUSE_DAYS * 24L * 60L * 60L * 1000L
        return (nowEpochMs - lastAppOpenEpochMs) > sevenDaysMs
    }

    /**
     * Checks if a widget requires user permission approval before connecting to external apps/web/AI.
     */
    fun requiresApproval(manifest: WidgetManifest, approval: WidgetApprovalState?): Boolean {
        val sensitivePerms = manifest.permissions.filter {
            it == WidgetPermission.AI_ASK ||
                it == WidgetPermission.NETWORK_FETCH ||
                it == WidgetPermission.CONNECTOR_READ ||
                it == WidgetPermission.CONNECTOR_WRITE
        }
        if (sensitivePerms.isEmpty() && manifest.connectors.isEmpty() && manifest.allowedDomains.isEmpty()) {
            return false
        }
        if (approval == null || approval.approvedVersion < manifest.version) return true
        if (!approval.approvedPermissions.containsAll(sensitivePerms)) return true
        if (manifest.connectors.isNotEmpty() && approval.approvedConnector != manifest.connectors.first()) return true
        if (!approval.approvedDomains.containsAll(manifest.allowedDomains.map { it.lowercase(Locale.US) })) return true
        return false
    }

    /**
     * Validates and sanitizes the generated WidgetNode AST against layout taste rules
     * (min 32dp touch target, max depth, max node count).
     */
    fun validateAndSanitizeAst(root: WidgetNode): Pair<WidgetNode, PolicyValidationResult> {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        var nodeCount = 0

        fun visit(node: WidgetNode, depth: Int): WidgetNode {
            nodeCount++
            if (depth > MAX_AST_DEPTH) {
                errors += "UI tree exceeds max depth ($MAX_AST_DEPTH)."
                return WidgetNode.Spacer()
            }
            if (nodeCount > MAX_AST_NODES) {
                errors += "UI tree exceeds max node count ($MAX_AST_NODES) to avoid Android RemoteViews IPC limits."
                return WidgetNode.Spacer()
            }

            return when (node) {
                is WidgetNode.Column -> node.copy(children = node.children.map { visit(it, depth + 1) })
                is WidgetNode.Row -> node.copy(children = node.children.map { visit(it, depth + 1) })
                is WidgetNode.Box -> node.copy(children = node.children.map { visit(it, depth + 1) })
                is WidgetNode.ScrollList -> node.copy(items = node.items.map { visit(it, depth + 1) })
                is WidgetNode.Button -> {
                    val sanitizedHeight = if (node.minHeightDp < MIN_TOUCH_TARGET_DP) {
                        warnings += "Button '${node.label}' minHeightDp (${node.minHeightDp}dp) raised to ${MIN_TOUCH_TARGET_DP}dp."
                        MIN_TOUCH_TARGET_DP
                    } else {
                        node.minHeightDp
                    }
                    val safeUrl = node.openUrl?.takeIf {
                        it.startsWith("https://") || it.startsWith("antigravity-widget://")
                    }
                    if (node.openUrl != null && safeUrl == null) {
                        warnings += "Disallowed URL scheme stripped from button '${node.label}'."
                    }
                    node.copy(minHeightDp = sanitizedHeight, openUrl = safeUrl)
                }
                is WidgetNode.ProgressBar -> node.copy(progress = node.progress.coerceIn(0f, 1f))
                else -> node
            }
        }

        val sanitized = visit(root, 0)
        return sanitized to PolicyValidationResult(errors.isEmpty(), errors, warnings)
    }

    private fun matchesDomain(host: String, allowedPattern: String): Boolean {
        val clean = allowedPattern.trim().lowercase(Locale.US)
        return host == clean || host.endsWith(".$clean")
    }
}
