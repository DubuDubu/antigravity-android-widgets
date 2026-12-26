package com.antigravity.widgets.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.antigravity.widgets.model.DailyQuotaSnapshot
import com.antigravity.widgets.model.WidgetApprovalState
import com.antigravity.widgets.model.WidgetBundle
import com.antigravity.widgets.model.WidgetNode
import com.antigravity.widgets.security.WidgetPolicyEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import java.time.ZoneId

private val Context.widgetDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "antigravity_widgets_store"
)

/**
 * Persists widget bundles, per-widget local state (<=64KB), post-creation settings,
 * permission approvals, GlanceId-to-WidgetId bindings, cached rendered ASTs,
 * daily AI quota (<=30/day), and last app-open timestamp (7-day inactivity rule).
 */
class WidgetRepository(
    private val dataStore: DataStore<Preferences>,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val todayIso: () -> String = { LocalDate.now(ZoneId.systemDefault()).toString() }
) {
    constructor(context: Context) : this(context.applicationContext.widgetDataStore)

    private object Keys {
        val BUNDLES = stringPreferencesKey("bundles_json")
        val BINDINGS = stringPreferencesKey("glance_bindings_json")
        val APPROVALS = stringPreferencesKey("approvals_json")
        val SETTINGS = stringPreferencesKey("settings_json")
        val STATES = stringPreferencesKey("states_json")
        val CACHED_ASTS = stringPreferencesKey("cached_asts_json")
        val QUOTA = stringPreferencesKey("daily_quota_json")
        val LAST_APP_OPEN_MS = longPreferencesKey("last_app_open_ms")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val TEMPLATE_CATALOG_VERSION = longPreferencesKey("template_catalog_version")
        val PENDING_PIN_WIDGET_ID = stringPreferencesKey("pending_pin_widget_id")
    }

    data class WidgetRenderSnapshot(
        val widgetId: String,
        val themeMode: com.antigravity.widgets.model.WidgetThemeMode,
        val astBySize: Map<com.antigravity.widgets.model.WidgetSize, WidgetNode>
    )

    companion object {
        private const val CURRENT_CATALOG_VERSION = 2L
    }

    val bundlesFlow: Flow<List<WidgetBundle>> = dataStore.data.map { prefs ->
        decodeMap<WidgetBundle>(prefs[Keys.BUNDLES]).values.sortedByDescending { it.manifest.updatedAtEpochMs }
    }

    val quotaFlow: Flow<DailyQuotaSnapshot> = dataStore.data.map { prefs ->
        parseQuota(prefs[Keys.QUOTA])
    }

    /**
     * Reactive stream consumed inside `DynamicGlanceAppWidget.provideContent` via `collectAsState()`.
     * Ensures every button tap, checkbox toggle, text input submission, setting update, or pin
     * binding immediately recomposes the live Android Home Screen widget with zero stale closures.
     */
    fun observeWidgetSnapshot(appWidgetId: Int): Flow<WidgetRenderSnapshot?> = dataStore.data.map { prefs ->
        val bundles = decodeMap<WidgetBundle>(prefs[Keys.BUNDLES])
        val bindings = decodeMap<String>(prefs[Keys.BINDINGS])
        val pendingPin = prefs[Keys.PENDING_PIN_WIDGET_ID]
        val widgetId = bindings[appWidgetId.toString()]
            ?: pendingPin?.takeIf { it in bundles }
            ?: bundles.values.sortedByDescending { it.manifest.updatedAtEpochMs }.firstOrNull()?.manifest?.id
            ?: return@map null
        val bundle = bundles[widgetId] ?: return@map null
        val cached = decodeMap<WidgetNode>(prefs[Keys.CACHED_ASTS])
        val bySize = buildMap {
            for (sz in com.antigravity.widgets.model.WidgetSize.entries) {
                val node = cached["$widgetId:${sz.name}"] ?: cached[widgetId]
                if (node != null) put(sz, node)
            }
        }
        WidgetRenderSnapshot(
            widgetId = widgetId,
            themeMode = bundle.manifest.themeMode,
            astBySize = bySize
        )
    }

    suspend fun savePendingPinWidgetId(widgetId: String) {
        dataStore.edit { prefs -> prefs[Keys.PENDING_PIN_WIDGET_ID] = widgetId }
    }

    suspend fun consumePendingPinWidgetId(): String? {
        var result: String? = null
        dataStore.edit { prefs ->
            result = prefs[Keys.PENDING_PIN_WIDGET_ID]
            prefs.remove(Keys.PENDING_PIN_WIDGET_ID)
        }
        return result
    }

    suspend fun seedDefaultsIfEmpty() {
        val prefs = dataStore.data.first()
        val existingMap = decodeMap<WidgetBundle>(prefs[Keys.BUNDLES]).toMutableMap()
        val storedVersion = prefs[Keys.TEMPLATE_CATALOG_VERSION] ?: 0L
        if (existingMap.isEmpty() || storedVersion < CURRENT_CATALOG_VERSION) {
            val now = clockMs()
            val defaults = WidgetTemplates.all()
            defaults.forEachIndexed { idx, bundle ->
                existingMap[bundle.manifest.id] = bundle.copy(
                    manifest = bundle.manifest.copy(
                        createdAtEpochMs = now - (idx * 1000L),
                        updatedAtEpochMs = now - (idx * 1000L)
                    )
                )
            }
            dataStore.edit { editPrefs ->
                editPrefs[Keys.BUNDLES] = json.encodeToString(existingMap)
                editPrefs[Keys.TEMPLATE_CATALOG_VERSION] = CURRENT_CATALOG_VERSION
                editPrefs[Keys.LAST_APP_OPEN_MS] = now
                editPrefs.remove(Keys.CACHED_ASTS)
            }
        }
    }

    suspend fun recordAppOpened() {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_APP_OPEN_MS] = clockMs()
        }
    }

    suspend fun getLastAppOpenMs(): Long {
        return dataStore.data.first()[Keys.LAST_APP_OPEN_MS] ?: clockMs()
    }

    suspend fun setLastAppOpenMsForTest(epochMs: Long) {
        dataStore.edit { prefs -> prefs[Keys.LAST_APP_OPEN_MS] = epochMs }
    }

    suspend fun saveBundle(bundle: WidgetBundle) {
        val policy = WidgetPolicyEngine.validateBundle(bundle)
        require(policy.isValid) { policy.errors.joinToString("; ") }
        val now = clockMs()
        val timestamped = bundle.copy(
            manifest = bundle.manifest.copy(
                createdAtEpochMs = if (bundle.manifest.createdAtEpochMs == 0L) now else bundle.manifest.createdAtEpochMs,
                updatedAtEpochMs = now
            )
        )
        dataStore.edit { prefs ->
            val current = decodeMap<WidgetBundle>(prefs[Keys.BUNDLES]).toMutableMap()
            current[timestamped.manifest.id] = timestamped
            prefs[Keys.BUNDLES] = json.encodeToString(current)
        }
    }

    suspend fun getBundle(widgetId: String): WidgetBundle? {
        return decodeMap<WidgetBundle>(dataStore.data.first()[Keys.BUNDLES])[widgetId]
    }

    suspend fun getAllBundles(): List<WidgetBundle> {
        return decodeMap<WidgetBundle>(dataStore.data.first()[Keys.BUNDLES]).values.toList()
    }

    suspend fun deleteBundle(widgetId: String) {
        dataStore.edit { prefs ->
            val current = decodeMap<WidgetBundle>(prefs[Keys.BUNDLES]).toMutableMap()
            current.remove(widgetId)
            prefs[Keys.BUNDLES] = json.encodeToString(current)

            val states = decodeMap<JsonObject>(prefs[Keys.STATES]).toMutableMap()
            states.remove(widgetId)
            prefs[Keys.STATES] = json.encodeToString(states)

            val approvals = decodeMap<WidgetApprovalState>(prefs[Keys.APPROVALS]).toMutableMap()
            approvals.remove(widgetId)
            prefs[Keys.APPROVALS] = json.encodeToString(approvals)
        }
    }

    suspend fun saveWidgetState(widgetId: String, state: JsonObject) {
        val check = WidgetPolicyEngine.validateStateSize(state)
        require(check.isValid) { check.errors.joinToString("; ") }
        dataStore.edit { prefs ->
            val current = decodeMap<JsonObject>(prefs[Keys.STATES]).toMutableMap()
            current[widgetId] = state
            prefs[Keys.STATES] = json.encodeToString(current)
        }
    }

    suspend fun getWidgetState(widgetId: String): JsonObject {
        return decodeMap<JsonObject>(dataStore.data.first()[Keys.STATES])[widgetId]
            ?: JsonObject(emptyMap())
    }

    suspend fun getWidgetStateSizeBytes(widgetId: String): Int {
        val state = getWidgetState(widgetId)
        return json.encodeToString(state).toByteArray(Charsets.UTF_8).size
    }

    suspend fun saveWidgetSettings(widgetId: String, settings: Map<String, String>) {
        dataStore.edit { prefs ->
            val current = decodeMap<Map<String, String>>(prefs[Keys.SETTINGS]).toMutableMap()
            current[widgetId] = settings
            prefs[Keys.SETTINGS] = json.encodeToString(current)
        }
    }

    suspend fun getWidgetSettings(widgetId: String): Map<String, String> {
        return decodeMap<Map<String, String>>(dataStore.data.first()[Keys.SETTINGS])[widgetId]
            ?: emptyMap()
    }

    suspend fun approveWidget(bundle: WidgetBundle) {
        val manifest = bundle.manifest
        val approval = WidgetApprovalState(
            widgetId = manifest.id,
            approvedVersion = manifest.version,
            approvedPermissions = manifest.permissions.toSet(),
            approvedConnector = manifest.connectors.firstOrNull(),
            approvedDomains = manifest.allowedDomains.map { it.lowercase() }.toSet(),
            approvedAtEpochMs = clockMs()
        )
        dataStore.edit { prefs ->
            val current = decodeMap<WidgetApprovalState>(prefs[Keys.APPROVALS]).toMutableMap()
            current[manifest.id] = approval
            prefs[Keys.APPROVALS] = json.encodeToString(current)
        }
    }

    suspend fun getApproval(widgetId: String): WidgetApprovalState? {
        return decodeMap<WidgetApprovalState>(dataStore.data.first()[Keys.APPROVALS])[widgetId]
    }

    suspend fun bindInstance(appWidgetId: Int, widgetId: String) {
        dataStore.edit { prefs ->
            val current = decodeMap<String>(prefs[Keys.BINDINGS]).toMutableMap()
            current[appWidgetId.toString()] = widgetId
            prefs[Keys.BINDINGS] = json.encodeToString(current)
            if (prefs[Keys.PENDING_PIN_WIDGET_ID] == widgetId) {
                prefs.remove(Keys.PENDING_PIN_WIDGET_ID)
            }
        }
    }

    suspend fun getBoundWidgetId(appWidgetId: Int): String? {
        return decodeMap<String>(dataStore.data.first()[Keys.BINDINGS])[appWidgetId.toString()]
    }

    suspend fun getAllBindings(): Map<Int, String> {
        return decodeMap<String>(dataStore.data.first()[Keys.BINDINGS])
            .mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }
            .toMap()
    }

    suspend fun saveCachedAst(widgetId: String, node: WidgetNode) {
        dataStore.edit { prefs ->
            val current = decodeMap<WidgetNode>(prefs[Keys.CACHED_ASTS]).toMutableMap()
            current[widgetId] = node
            prefs[Keys.CACHED_ASTS] = json.encodeToString(current)
        }
    }

    suspend fun saveCachedAsts(
        widgetId: String,
        nodesBySize: Map<com.antigravity.widgets.model.WidgetSize, WidgetNode>
    ) {
        dataStore.edit { prefs ->
            val current = decodeMap<WidgetNode>(prefs[Keys.CACHED_ASTS]).toMutableMap()
            nodesBySize.forEach { (sz, node) ->
                current["$widgetId:${sz.name}"] = node
            }
            val fallback = nodesBySize[com.antigravity.widgets.model.WidgetSize.LARGE]
                ?: nodesBySize[com.antigravity.widgets.model.WidgetSize.MEDIUM]
                ?: nodesBySize.values.firstOrNull()
            if (fallback != null) {
                current[widgetId] = fallback
            }
            prefs[Keys.CACHED_ASTS] = json.encodeToString(current)
        }
    }

    suspend fun getCachedAst(
        widgetId: String,
        size: com.antigravity.widgets.model.WidgetSize? = null
    ): WidgetNode? {
        val map = decodeMap<WidgetNode>(dataStore.data.first()[Keys.CACHED_ASTS])
        if (size != null) {
            map["$widgetId:${size.name}"]?.let { return it }
        }
        return map[widgetId]
    }

    suspend fun getDailyQuota(): DailyQuotaSnapshot {
        return parseQuota(dataStore.data.first()[Keys.QUOTA])
    }

    suspend fun consumeAiQuota(): Boolean {
        var allowed = false
        dataStore.edit { prefs ->
            val current = parseQuota(prefs[Keys.QUOTA])
            if (current.usedCalls < current.maxCalls) {
                val updated = current.copy(usedCalls = current.usedCalls + 1)
                prefs[Keys.QUOTA] = json.encodeToString(updated)
                allowed = true
            }
        }
        return allowed
    }

    suspend fun saveGeminiApiKey(apiKey: String) {
        dataStore.edit { prefs ->
            val trimmed = apiKey.trim()
            if (trimmed.isEmpty()) prefs.remove(Keys.GEMINI_API_KEY)
            else prefs[Keys.GEMINI_API_KEY] = trimmed
        }
    }

    suspend fun getGeminiApiKey(): String? {
        return dataStore.data.first()[Keys.GEMINI_API_KEY]?.takeIf { it.isNotBlank() }
    }

    private fun parseQuota(raw: String?): DailyQuotaSnapshot {
        val today = todayIso()
        val decoded = raw?.let { runCatching { json.decodeFromString<DailyQuotaSnapshot>(it) }.getOrNull() }
        return if (decoded != null && decoded.dateIso == today) {
            decoded
        } else {
            DailyQuotaSnapshot(dateIso = today, usedCalls = 0, maxCalls = WidgetPolicyEngine.MAX_AI_ASKS_PER_DAY)
        }
    }

    private inline fun <reified T> decodeMap(raw: String?): Map<String, T> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, T>>(raw) }.getOrDefault(emptyMap())
    }
}
