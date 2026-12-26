package com.antigravity.widgets.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Supported Home Screen widget size buckets matching Claude Widgets (S/M/L).
 */
@Serializable
enum class WidgetSize(val widthDp: Int, val heightDp: Int, val label: String) {
    SMALL(155, 155, "Small (2x2)"),
    MEDIUM(320, 155, "Medium (4x2)"),
    LARGE(320, 330, "Large (4x4)");

    companion object {
        fun fromDp(widthDp: Float, heightDp: Float): WidgetSize = when {
            widthDp < 230f -> SMALL
            heightDp < 240f -> MEDIUM
            else -> LARGE
        }
    }
}

/**
 * Widget color theme mode.
 * DYNAMIC maps to Android 12+ Material You wallpaper color tokens.
 */
@Serializable
enum class WidgetThemeMode {
    LIGHT,
    DARK,
    DYNAMIC
}

@Serializable
enum class WidgetPermission {
    AI_ASK,
    NETWORK_FETCH,
    CONNECTOR_READ,
    CONNECTOR_WRITE,
    TEXT_INPUT,
    BACKGROUND_REFRESH
}

@Serializable
enum class SettingType {
    TEXT,
    NUMBER,
    BOOLEAN,
    CHOICE
}

/**
 * Post-creation editable setting schema (e.g., city, °C/°F, daily goal),
 * matching Claude's December 23 widget settings feature.
 */
@Serializable
data class SettingDefinition(
    val key: String,
    val label: String,
    val type: SettingType,
    val defaultValue: String,
    val options: List<String> = emptyList()
)

/**
 * Manifest file (1 of 2 files in a Claude-parity widget bundle).
 */
@Serializable
data class WidgetManifest(
    val id: String,
    val name: String,
    val version: Int = 1,
    val description: String,
    val supportedSizes: List<WidgetSize> = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
    val refreshIntervalMinutes: Int = 30,
    val connectors: List<String> = emptyList(),
    val allowedDomains: List<String> = emptyList(),
    val permissions: List<WidgetPermission> = emptyList(),
    val settingsSchema: List<SettingDefinition> = emptyList(),
    val supportsTextInput: Boolean = false,
    val themeMode: WidgetThemeMode = WidgetThemeMode.DYNAMIC,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L
)

/**
 * Complete 2-file widget bundle: manifest.json + widget.js (ES2022, no DOM/Node).
 */
@Serializable
data class WidgetBundle(
    val manifest: WidgetManifest,
    val scriptJs: String
)

/**
 * Explicit user approval record for sensitive permissions, connector, and domains.
 */
@Serializable
data class WidgetApprovalState(
    val widgetId: String,
    val approvedVersion: Int = 0,
    val approvedPermissions: Set<WidgetPermission> = emptySet(),
    val approvedConnector: String? = null,
    val approvedDomains: Set<String> = emptySet(),
    val approvedAtEpochMs: Long = 0L
)

/**
 * Runtime context passed into widget.js `render(ctx)` and `onAction(actionId, payload, ctx)`.
 */
@Serializable
data class WidgetRuntimeContext(
    val widgetId: String,
    val size: WidgetSize,
    val widthDp: Int,
    val heightDp: Int,
    val themeMode: WidgetThemeMode,
    val isDark: Boolean,
    val nowEpochMs: Long,
    val state: JsonObject = JsonObject(emptyMap()),
    val settings: Map<String, String> = emptyMap()
)

/**
 * Device-wide daily quota snapshot for `ai.ask()` (30 calls/day limit).
 */
@Serializable
data class DailyQuotaSnapshot(
    val dateIso: String,
    val usedCalls: Int,
    val maxCalls: Int = 30
) {
    val remaining: Int get() = (maxCalls - usedCalls).coerceAtLeast(0)
    val isExhausted: Boolean get() = usedCalls >= maxCalls
}

/**
 * Result of executing widget.js inside the sandbox.
 */
@Serializable
data class WidgetRenderResult(
    val root: WidgetNode,
    val updatedState: JsonObject? = null,
    val openUrl: String? = null,
    val aiCallsUsed: Int = 0,
    val executionTimeMs: Long = 0L,
    val warnings: List<String> = emptyList()
)

@Serializable
data class ChatRevisionEntry(
    val prompt: String,
    val version: Int,
    val summary: String,
    val timestampMs: Long
)
