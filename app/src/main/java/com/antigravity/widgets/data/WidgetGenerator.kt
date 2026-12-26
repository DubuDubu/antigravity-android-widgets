package com.antigravity.widgets.data

import com.antigravity.widgets.model.SettingDefinition
import com.antigravity.widgets.model.SettingType
import com.antigravity.widgets.model.WidgetBundle
import com.antigravity.widgets.model.WidgetManifest
import com.antigravity.widgets.model.WidgetPermission
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.model.WidgetThemeMode
import com.antigravity.widgets.security.WidgetPolicyEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.UUID

/**
 * Generates or iteratively modifies a 2-file widget bundle (`manifest.json` + `widget.js`)
 * from Korean or English natural-language prompts.
 *
 * - When a Gemini API key is configured (via app Settings or constructor), uses Gemini 2.5 Flash
 *   to synthesize arbitrary custom ES2022 widgets validated by [WidgetPolicyEngine].
 * - In offline/no-key mode, uses rich domain-specific widget synthesizers (Habit Tracker, To-Do,
 *   Pomodoro Focus, Quick Notes, Reading Tracker, Meeting Prep, Countdown, Store Orders,
 *   Scoreboard, Water Tracker, Agent Mission Control) with prompt-driven item extraction.
 */
class WidgetGenerator(
    private val apiKeyProvider: suspend () -> String? = { null },
    private val httpClient: OkHttpClient = OkHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    constructor(geminiApiKey: String?) : this(apiKeyProvider = { geminiApiKey })

    data class GenerationOutput(
        val bundle: WidgetBundle,
        val summary: String,
        val usedGemini: Boolean = false,
        val warnings: List<String> = emptyList()
    )

    companion object {
        /**
         * Detects whether a prompt clearly intends to create a brand-new widget
         * even if the user forgot to switch the composer toggle from Edit to New.
         */
        fun looksLikeNewWidgetRequest(prompt: String): Boolean {
            val lower = prompt.lowercase(Locale.US)
            val createSignals = listOf(
                "만들어", "생성", "새 위젯", "위젯 만들어", "트래커", "타이머", "투두", "체크리스트", "메모장",
                "make me", "make a", "create a", "create new", "build a", "build me", "habit tracker", "todo list"
            )
            val editSignals = listOf(
                "바꿔", "수정", "변경", "고쳐", "추가해", "지워", "삭제",
                "change", "switch to", "rename", "update", "replace", "remove", "make it dark", "make it light"
            )
            val hasCreate = createSignals.any { lower.contains(it) }
            val hasEdit = editSignals.any { lower.contains(it) }
            return hasCreate && !hasEdit
        }
    }

    suspend fun generateFromPrompt(
        prompt: String,
        existingBundle: WidgetBundle? = null
    ): GenerationOutput {
        val trimmed = prompt.trim()
        require(trimmed.isNotBlank()) { "Prompt must not be blank." }

        val effectiveExisting = if (existingBundle != null && looksLikeNewWidgetRequest(trimmed)) {
            null
        } else {
            existingBundle
        }

        val apiKey = apiKeyProvider()?.trim().orEmpty()
        if (apiKey.isNotEmpty()) {
            val remote = runCatching { callGemini(apiKey, trimmed, effectiveExisting) }.getOrNull()
            if (remote != null) {
                val policy = WidgetPolicyEngine.validateBundle(remote)
                if (policy.isValid) {
                    return GenerationOutput(
                        bundle = remote,
                        summary = "Gemini generated '${remote.manifest.name}' v${remote.manifest.version}.",
                        usedGemini = true,
                        warnings = policy.warnings
                    )
                }
            }
        }

        val generated = if (effectiveExisting != null) {
            reviseExistingBundle(effectiveExisting, trimmed)
        } else {
            synthesizeNewBundle(trimmed)
        }
        val policy = WidgetPolicyEngine.validateBundle(generated)
        require(policy.isValid) { policy.errors.joinToString("; ") }
        val actionVerb = if (effectiveExisting != null) "Updated" else "Created"
        return GenerationOutput(
            bundle = generated,
            summary = "$actionVerb '${generated.manifest.name}' (v${generated.manifest.version}).",
            usedGemini = false,
            warnings = policy.warnings
        )
    }

    private fun synthesizeNewBundle(prompt: String): WidgetBundle {
        val lower = prompt.lowercase(Locale.US)
        val theme = extractTheme(lower)

        val base = when {
            lower.contains("습관") || lower.contains("habit") || lower.contains("루틴") || lower.contains("routine") ->
                buildHabitTrackerWidget(prompt)
            lower.contains("할일") || lower.contains("할 일") || lower.contains("투두") || lower.contains("todo") ||
                lower.contains("task") || lower.contains("체크리스트") || lower.contains("장보기") ->
                buildTodoListWidget(prompt)
            lower.contains("뽀모도로") || lower.contains("pomodoro") || lower.contains("집중") || lower.contains("focus") || lower.contains("타이머") ->
                buildPomodoroWidget(prompt)
            lower.contains("메모") || lower.contains("노트") || lower.contains("note") || lower.contains("memo") ->
                buildQuickNotesWidget(prompt)
            lower.contains("독서") || lower.contains("책") || lower.contains("reading") || lower.contains("book") ->
                buildReadingTrackerWidget(prompt)
            lower.contains("meeting") || lower.contains("calendar") || lower.contains("회의") || lower.contains("일정") ->
                WidgetTemplates.meetingPrep()
            lower.contains("countdown") || lower.contains("launch") || lower.contains("출시") || lower.contains("카운트다운") || lower.contains("디데이") || lower.contains("d-day") ->
                WidgetTemplates.launchCountdown()
            lower.contains("order") || lower.contains("store") || lower.contains("sheet") || lower.contains("주문") ->
                WidgetTemplates.storeOrders()
            lower.contains("pickleball") || lower.contains("score") || lower.contains("점수") ->
                WidgetTemplates.pickleballScoreboard()
            lower.contains("water") || lower.contains("hydrat") || lower.contains("물") ->
                WidgetTemplates.waterTracker()
            lower.contains("agent") || lower.contains("antigravity") || lower.contains("pr") || lower.contains("에이전트") ->
                WidgetTemplates.antigravityMissionControl()
            else -> buildCustomCounterWidget(prompt)
        }

        val customId = "${base.manifest.id}-${UUID.randomUUID().toString().take(6)}"
        return base.copy(
            manifest = base.manifest.copy(
                id = customId,
                themeMode = theme ?: base.manifest.themeMode,
                description = prompt.take(160)
            )
        )
    }

    /**
     * Full-featured Habit Tracker widget:
     * - Streak counter & daily completion badge
     * - 7-day weekly visual completion dots (M T W T F S S)
     * - Interactive scrollable habit checkboxes (extracted from prompt or smart Korean/English defaults)
     * - Inline "+ Add habit" 500-char text input trigger
     * - Post-creation editable settings (Title, Streak Goal)
     */
    private fun buildHabitTrackerWidget(prompt: String): WidgetBundle {
        val isKorean = containsKorean(prompt)
        val extracted = extractListItems(prompt)
        val defaultHabits = if (extracted.isNotEmpty()) {
            extracted
        } else if (isKorean) {
            listOf("물 2L 마시기", "운동 30분", "독서 20분", "명상 10분")
        } else {
            listOf("Drink 2L water", "30m workout", "Read 20 pages", "10m meditation")
        }
        val title = if (isKorean) "습관 트래커" else "Habit Tracker"
        val defaultHabitsJson = defaultHabits.joinToString(",") { "\"${escapeJs(it)}\"" }
        val dayLabelsJson = if (isKorean) {
            "[\"월\",\"화\",\"수\",\"목\",\"금\",\"토\",\"일\"]"
        } else {
            "[\"M\",\"T\",\"W\",\"T\",\"F\",\"S\",\"S\"]"
        }
        val placeholder = if (isKorean) "+ 새 습관 추가..." else "+ Add new habit..."
        val submitLabel = if (isKorean) "추가" else "Add"
        val streakSuffix = if (isKorean) "일 연속" else "d streak"
        val resetLabel = if (isKorean) "초기화" else "Reset"
        val doneTag = if (isKorean) "완료" else "Done"
        val leftTag = if (isKorean) "남음" else "To do"

        return WidgetBundle(
            manifest = WidgetManifest(
                id = "habit-tracker",
                name = title,
                version = 1,
                description = prompt.take(160),
                supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
                refreshIntervalMinutes = 60,
                permissions = listOf(WidgetPermission.TEXT_INPUT),
                supportsTextInput = true,
                settingsSchema = listOf(
                    SettingDefinition("title", if (isKorean) "위젯 제목" else "Title", SettingType.TEXT, title),
                    SettingDefinition("baseStreak", if (isKorean) "현재 연속일" else "Current Streak", SettingType.NUMBER, "6")
                ),
                themeMode = WidgetThemeMode.DARK
            ),
            scriptJs = """
                var DEFAULT_HABITS = [$defaultHabitsJson];
                var DAY_LABELS = $dayLabelsJson;

                function getHabits(ctx) {
                  var list = ctx.state.get("habits", null);
                  if (!list || !list.length) return DEFAULT_HABITS.slice();
                  return list;
                }

                function onAction(actionId, payload, ctx) {
                  var done = ctx.state.get("done", {});
                  if (actionId === "toggle_habit" && payload) {
                    done[payload] = !done[payload];
                    ctx.state.set("done", done);
                  } else if (actionId === "add_habit" && payload) {
                    var trimmed = String(payload).trim();
                    if (trimmed.length > 0) {
                      var habits = getHabits(ctx);
                      habits.push(trimmed);
                      ctx.state.set("habits", habits);
                    }
                  } else if (actionId === "reset_today") {
                    ctx.state.set("done", {});
                  } else if (actionId === "complete_next") {
                    var hs = getHabits(ctx);
                    for (var i = 0; i < hs.length; i++) {
                      if (!done[hs[i]]) {
                        done[hs[i]] = true;
                        ctx.state.set("done", done);
                        break;
                      }
                    }
                  }
                }

                function render(ctx) {
                  var title = ctx.settings.title || "$title";
                  var baseStreak = parseInt(ctx.settings.baseStreak || "6", 10);
                  if (isNaN(baseStreak) || baseStreak < 0) baseStreak = 6;

                  var habits = getHabits(ctx);
                  var done = ctx.state.get("done", {});
                  var completed = 0;
                  for (var i = 0; i < habits.length; i++) if (done[habits[i]]) completed++;
                  var total = habits.length || 1;
                  var allDone = completed >= total;
                  var streak = allDone ? (baseStreak + 1) : baseStreak;

                  if (ctx.size === "SMALL") {
                    return {
                      type: "column",
                      paddingDp: 14,
                      spacingDp: 6,
                      bgHex: "#0F4C3A",
                      cornerRadiusDp: 26,
                      horizontalAlign: "CENTER",
                      fillMaxSize: true,
                      children: [
                        {
                          type: "row", fillMaxWidth: true, spacingDp: 6,
                          children: [
                            { type: "text", text: title, style: "CAPTION", bold: true, colorHex: "#A7F3D0", weight: 1, maxLines: 1 },
                            { type: "badge", text: streak + "$streakSuffix", bgHex: "#1E6B52", textHex: "#ECFDF5" }
                          ]
                        },
                        {
                          type: "ring_gauge",
                          progress: completed / total,
                          centerText: completed + "/" + total,
                          subText: allDone ? "$doneTag!" : (total - completed) + " $leftTag",
                          sizeDp: 70,
                          strokeDp: 6,
                          colorHex: "#6EE7B7",
                          trackHex: "#1F624D",
                          textHex: "#FFFFFF"
                        },
                        {
                          type: "button",
                          label: allDone ? "$resetLabel" : "+1 Check",
                          actionId: allDone ? "reset_today" : "complete_next",
                          bgHex: "#ECFDF5",
                          fgHex: "#064E3B",
                          minHeightDp: 32,
                          pill: true
                        }
                      ]
                    };
                  }

                  var todayDot = allDone ? "TARGET" : "TODAY";
                  var matrixRows = [
                    { label: "W1", dots: ["DONE", "DONE", "PAST", "DONE", "DONE", "DONE", "PAST"] },
                    { label: "W2", dots: ["DONE", "DONE", "DONE", "DONE", "PAST", "DONE", "DONE"] },
                    { label: "W3", dots: ["DONE", "DONE", "DONE", "DONE", "DONE", todayDot, "EMPTY"] }
                  ];

                  var habitNodes = [];
                  for (var h = 0; h < habits.length; h++) {
                    var label = habits[h];
                    var isDone = Boolean(done[label]);
                    habitNodes.push({
                      type: "checkbox",
                      label: label,
                      checked: isDone,
                      actionId: "toggle_habit",
                      payload: label,
                      trailingText: isDone ? "$doneTag" : "$leftTag",
                      textHex: "#ECFDF5",
                      accentHex: "#6EE7B7"
                    });
                  }

                  var children = [
                    {
                      type: "row", fillMaxWidth: true, spacingDp: 6,
                      children: [
                        {
                          type: "column", spacingDp: 1, weight: 1,
                          children: [
                            { type: "text", text: title, style: "CAPTION", bold: true, colorHex: "#A7F3D0" },
                            { type: "text", text: streak + "$streakSuffix", style: "TITLE", bold: true, colorHex: "#FFFFFF" }
                          ]
                        },
                        { type: "badge", text: completed + " / " + total, bgHex: allDone ? "#6EE7B7" : "#1C634C", textHex: allDone ? "#064E3B" : "#ECFDF5" }
                      ]
                    }
                  ];

                  if (ctx.size === "LARGE") {
                    children.push({
                      type: "dot_matrix",
                      columnHeaders: DAY_LABELS,
                      rows: matrixRows,
                      pastHex: "#1E5E4A",
                      doneHex: "#6EE7B7",
                      todayHex: "#FFFFFF",
                      targetHex: "#FDE68A",
                      emptyHex: "#0B3A2C",
                      labelHex: "#A7F3D0"
                    });
                  }

                  children.push({ type: "scroll_list", items: habitNodes, spacingDp: 2, weight: 1 });

                  if (ctx.size === "LARGE") {
                    children.push({
                      type: "row", fillMaxWidth: true, spacingDp: 6,
                      children: [
                        {
                          type: "column", weight: 1,
                          children: [{
                            type: "text_input_trigger",
                            placeholder: "$placeholder",
                            actionId: "add_habit",
                            submitLabel: "$submitLabel",
                            bgHex: "#185D47",
                            textHex: "#D1FAE5",
                            accentHex: "#6EE7B7"
                          }]
                        },
                        { type: "button", label: "$resetLabel", actionId: "reset_today", bgHex: "#185D47", fgHex: "#D1FAE5", minHeightDp: 36, pill: true }
                      ]
                    });
                  }

                  return {
                    type: "column",
                    paddingDp: 15,
                    spacingDp: 7,
                    bgHex: "#0F4C3A",
                    cornerRadiusDp: 26,
                    fillMaxSize: true,
                    children: children
                  };
                }
            """.trimIndent()
        )
    }

    private fun buildTodoListWidget(prompt: String): WidgetBundle {
        val isKorean = containsKorean(prompt)
        val extracted = extractListItems(prompt)
        val items = if (extracted.isNotEmpty()) extracted else if (isKorean) {
            listOf("오전 스탠드업 정리", "PR 코드 리뷰", "운동 가방 챙기기")
        } else {
            listOf("Review pull requests", "Send sprint update", "Buy groceries")
        }
        val title = if (isKorean) "오늘 할 일" else "Today's Tasks"
        val itemsJson = items.joinToString(",") { "\"${escapeJs(it)}\"" }
        val placeholder = if (isKorean) "+ 할 일 추가..." else "+ Add a task..."
        val submitLabel = if (isKorean) "추가" else "Add"
        val clearLabel = if (isKorean) "완료 정리" else "Clear"

        return WidgetBundle(
            manifest = WidgetManifest(
                id = "todo-list",
                name = title,
                version = 1,
                description = prompt.take(160),
                supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
                refreshIntervalMinutes = 60,
                permissions = listOf(WidgetPermission.TEXT_INPUT),
                supportsTextInput = true,
                settingsSchema = listOf(
                    SettingDefinition("title", if (isKorean) "목록 이름" else "List Title", SettingType.TEXT, title)
                ),
                themeMode = WidgetThemeMode.DYNAMIC
            ),
            scriptJs = """
                var DEFAULT_ITEMS = [$itemsJson];
                function getItems(ctx) {
                  var list = ctx.state.get("items", null);
                  return (list && list.length) ? list : DEFAULT_ITEMS.slice();
                }
                function onAction(actionId, payload, ctx) {
                  var done = ctx.state.get("done", {});
                  if (actionId === "toggle" && payload) {
                    done[payload] = !done[payload];
                    ctx.state.set("done", done);
                  } else if (actionId === "add_item" && payload) {
                    var items = getItems(ctx);
                    items.unshift(String(payload).trim());
                    ctx.state.set("items", items);
                  } else if (actionId === "clear_done") {
                    var remaining = getItems(ctx).filter(function(it) { return !done[it]; });
                    ctx.state.set("items", remaining);
                    ctx.state.set("done", {});
                  }
                }
                function render(ctx) {
                  var title = ctx.settings.title || "$title";
                  var items = getItems(ctx);
                  var done = ctx.state.get("done", {});
                  var left = 0;
                  for (var i = 0; i < items.length; i++) if (!done[items[i]]) left++;
                  var nodes = items.map(function(it) {
                    return { type: "checkbox", label: it, checked: Boolean(done[it]), actionId: "toggle", payload: it };
                  });
                  var children = [
                    {
                      type: "row", fillMaxWidth: true, spacingDp: 6,
                      children: [
                        { type: "icon", name: "check", tint: "PRIMARY", sizeDp: 16 },
                        { type: "text", text: title, style: "HEADLINE", bold: true, weight: 1, maxLines: 1 },
                        { type: "badge", text: String(left), background: "PRIMARY_CONTAINER", textColor: "ON_PRIMARY_CONTAINER" }
                      ]
                    },
                    { type: "scroll_list", items: nodes, spacingDp: 4, emptyText: "All done!", weight: 1 }
                  ];
                  if (ctx.size !== "SMALL") {
                    children.push({
                      type: "row", fillMaxWidth: true, spacingDp: 6,
                      children: [
                        { type: "column", weight: 1, children: [{ type: "text_input_trigger", placeholder: "$placeholder", actionId: "add_item", submitLabel: "$submitLabel" }] },
                        { type: "button", label: "$clearLabel", actionId: "clear_done", style: "GHOST", minHeightDp: 36 }
                      ]
                    });
                  }
                  return { type: "column", paddingDp: 14, spacingDp: 8, background: "SURFACE", cornerRadiusDp: 24, fillMaxSize: true, children: children };
                }
            """.trimIndent()
        )
    }

    private fun buildPomodoroWidget(prompt: String): WidgetBundle {
        val isKorean = containsKorean(prompt)
        val title = if (isKorean) "집중 뽀모도로" else "Focus Pomodoro"
        return WidgetBundle(
            manifest = WidgetManifest(
                id = "pomodoro-focus",
                name = title,
                version = 1,
                description = prompt.take(160),
                supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
                refreshIntervalMinutes = 60,
                settingsSchema = listOf(
                    SettingDefinition("dailySessions", if (isKorean) "하루 목표 세션" else "Daily Sessions", SettingType.NUMBER, "6"),
                    SettingDefinition("sessionMinutes", if (isKorean) "세션 시간(분)" else "Minutes / Session", SettingType.CHOICE, "25", listOf("25", "50"))
                ),
                themeMode = WidgetThemeMode.DARK
            ),
            scriptJs = """
                function onAction(actionId, payload, ctx) {
                  var done = ctx.state.get("sessions", 2);
                  if (actionId === "add_session") ctx.state.set("sessions", done + 1);
                  else if (actionId === "undo") ctx.state.set("sessions", Math.max(0, done - 1));
                  else if (actionId === "reset") ctx.state.set("sessions", 0);
                }
                function render(ctx) {
                  var goal = parseInt(ctx.settings.dailySessions || "6", 10) || 6;
                  var mins = parseInt(ctx.settings.sessionMinutes || "25", 10) || 25;
                  var done = ctx.state.get("sessions", 2);
                  var dots = [];
                  for (var i = 0; i < Math.min(goal, 8); i++) {
                    dots.push({
                      type: "box", paddingDp: 6,
                      background: i < done ? "PRIMARY" : "SURFACE_VARIANT",
                      cornerRadiusDp: 99, weight: 1, children: []
                    });
                  }
                  return {
                    type: "column", paddingDp: 14, spacingDp: 8, background: "SURFACE", cornerRadiusDp: 24, fillMaxSize: true,
                    children: [
                      {
                        type: "row", fillMaxWidth: true, spacingDp: 6,
                        children: [
                          { type: "icon", name: "clock", tint: "PRIMARY", sizeDp: 16 },
                          { type: "text", text: "$title", style: "HEADLINE", bold: true, weight: 1, maxLines: 1 },
                          { type: "badge", text: (done * mins) + "m", background: "PRIMARY_CONTAINER", textColor: "ON_PRIMARY_CONTAINER" }
                        ]
                      },
                      { type: "text", text: done + " / " + goal + " sessions", style: "TITLE", bold: true },
                      { type: "row", fillMaxWidth: true, spacingDp: 5, children: dots },
                      { type: "spacer", weight: 1 },
                      {
                        type: "row", fillMaxWidth: true, spacingDp: 6,
                        children: [
                          { type: "button", label: "+" + mins + "m", actionId: "add_session", style: "PRIMARY", minHeightDp: 36, weight: 1 },
                          { type: "button", label: "-1", actionId: "undo", style: "SECONDARY", minHeightDp: 36 },
                          { type: "button", label: "Reset", actionId: "reset", style: "GHOST", minHeightDp: 36 }
                        ]
                      }
                    ]
                  };
                }
            """.trimIndent()
        )
    }

    private fun buildQuickNotesWidget(prompt: String): WidgetBundle {
        val isKorean = containsKorean(prompt)
        val title = if (isKorean) "퀵 메모" else "Quick Notes"
        val placeholder = if (isKorean) "메모 입력..." else "Jot a quick note..."
        val submitLabel = if (isKorean) "저장" else "Save"
        return WidgetBundle(
            manifest = WidgetManifest(
                id = "quick-notes",
                name = title,
                version = 1,
                description = prompt.take(160),
                supportedSizes = listOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
                refreshIntervalMinutes = 60,
                permissions = listOf(WidgetPermission.TEXT_INPUT),
                supportsTextInput = true,
                themeMode = WidgetThemeMode.DYNAMIC
            ),
            scriptJs = """
                function onAction(actionId, payload, ctx) {
                  var notes = ctx.state.get("notes", ["Tap below to add a note"]);
                  if (actionId === "add_note" && payload) {
                    notes.unshift(String(payload).trim());
                    ctx.state.set("notes", notes.slice(0, 12));
                  } else if (actionId === "clear") {
                    ctx.state.set("notes", []);
                  }
                }
                function render(ctx) {
                  var notes = ctx.state.get("notes", ["Tap below to add a note"]);
                  var rows = notes.map(function(n) {
                    return {
                      type: "row", fillMaxWidth: true, paddingDp: 8, background: "SURFACE_VARIANT", cornerRadiusDp: 10,
                      children: [{ type: "text", text: n, style: "CAPTION", maxLines: 2 }]
                    };
                  });
                  return {
                    type: "column", paddingDp: 14, spacingDp: 8, background: "SURFACE", cornerRadiusDp: 24, fillMaxSize: true,
                    children: [
                      {
                        type: "row", fillMaxWidth: true, spacingDp: 6,
                        children: [
                          { type: "icon", name: "sparkles", tint: "PRIMARY", sizeDp: 16 },
                          { type: "text", text: "$title", style: "HEADLINE", bold: true, weight: 1 },
                          { type: "button", label: "Clear", actionId: "clear", style: "GHOST", minHeightDp: 32 }
                        ]
                      },
                      { type: "scroll_list", items: rows, spacingDp: 5, emptyText: "No notes yet", weight: 1 },
                      { type: "text_input_trigger", placeholder: "$placeholder", actionId: "add_note", submitLabel: "$submitLabel" }
                    ]
                  };
                }
            """.trimIndent()
        )
    }

    private fun buildReadingTrackerWidget(prompt: String): WidgetBundle {
        val isKorean = containsKorean(prompt)
        val title = if (isKorean) "독서 트래커" else "Reading Log"
        return WidgetBundle(
            manifest = WidgetManifest(
                id = "reading-tracker",
                name = title,
                version = 1,
                description = prompt.take(160),
                supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
                refreshIntervalMinutes = 60,
                settingsSchema = listOf(
                    SettingDefinition("bookTitle", if (isKorean) "현재 읽는 책" else "Current Book", SettingType.TEXT, if (isKorean) "클린 아키텍처" else "Atomic Habits"),
                    SettingDefinition("totalPages", if (isKorean) "전체 페이지" else "Total Pages", SettingType.NUMBER, "320")
                ),
                themeMode = WidgetThemeMode.DYNAMIC
            ),
            scriptJs = """
                function onAction(actionId, payload, ctx) {
                  var p = ctx.state.get("page", 84);
                  if (actionId === "add10") ctx.state.set("page", p + 10);
                  else if (actionId === "add25") ctx.state.set("page", p + 25);
                  else if (actionId === "sub10") ctx.state.set("page", Math.max(0, p - 10));
                }
                function render(ctx) {
                  var book = ctx.settings.bookTitle || "Atomic Habits";
                  var total = parseInt(ctx.settings.totalPages || "320", 10) || 320;
                  var page = Math.min(total, ctx.state.get("page", 84));
                  var pct = Math.round((page / total) * 100);
                  return {
                    type: "column", paddingDp: 14, spacingDp: 8, background: "SURFACE", cornerRadiusDp: 24, fillMaxSize: true,
                    children: [
                      {
                        type: "row", fillMaxWidth: true, spacingDp: 6,
                        children: [
                          { type: "icon", name: "sparkles", tint: "PRIMARY", sizeDp: 16 },
                          { type: "text", text: book, style: "HEADLINE", bold: true, weight: 1, maxLines: 1 },
                          { type: "badge", text: pct + "%", background: "PRIMARY_CONTAINER", textColor: "ON_PRIMARY_CONTAINER" }
                        ]
                      },
                      { type: "text", text: "p." + page + " / " + total, style: "TITLE", bold: true },
                      { type: "progress", progress: page / total, color: "PRIMARY", trackColor: "SURFACE_VARIANT" },
                      { type: "spacer", weight: 1 },
                      {
                        type: "row", fillMaxWidth: true, spacingDp: 6,
                        children: [
                          { type: "button", label: "+10p", actionId: "add10", style: "PRIMARY", minHeightDp: 36, weight: 1 },
                          { type: "button", label: "+25p", actionId: "add25", style: "SECONDARY", minHeightDp: 36, weight: 1 },
                          { type: "button", label: "-10", actionId: "sub10", style: "GHOST", minHeightDp: 36 }
                        ]
                      }
                    ]
                  };
                }
            """.trimIndent()
        )
    }

    private fun reviseExistingBundle(existing: WidgetBundle, instruction: String): WidgetBundle {
        val lower = instruction.lowercase(Locale.US)
        var manifest = existing.manifest.copy(version = existing.manifest.version + 1)
        var script = existing.scriptJs

        extractTheme(lower)?.let { manifest = manifest.copy(themeMode = it) }

        // Rename support (English & Korean)
        val enRename = Regex("""(?:rename to|title[:\s]+)([A-Za-z0-9가-힣 _-]{2,32})""", RegexOption.IGNORE_CASE)
            .find(instruction)
        val koRename = Regex("""(?:이름을|제목을)\s*['"]?([A-Za-z0-9가-힣 _-]{2,28})['"]?(?:으?로)""")
            .find(instruction)
        val newTitle = (enRename?.groupValues?.get(1) ?: koRename?.groupValues?.get(1))?.trim()
        if (!newTitle.isNullOrBlank()) {
            manifest = manifest.copy(name = newTitle)
        }

        // Add habit / todo item directly via chat revision
        val addItemMatch = Regex("""(?:add|추가(?:해줘|해)?)\s*[:'"]?\s*([A-Za-z0-9가-힣 ]{2,24})""", RegexOption.IGNORE_CASE)
            .find(instruction)
        if (addItemMatch != null && script.contains("DEFAULT_HABITS = [")) {
            val item = escapeJs(addItemMatch.groupValues[1].trim())
            script = script.replaceFirst("DEFAULT_HABITS = [", "DEFAULT_HABITS = [\"$item\", ")
        }

        if (lower.contains("sure?")) {
            script = script.replace("Reset", "Sure?")
        }

        return WidgetBundle(manifest = manifest, scriptJs = script)
    }

    private fun buildCustomCounterWidget(prompt: String): WidgetBundle {
        val safeTitle = escapeJs(prompt.take(28))
        return WidgetBundle(
            manifest = WidgetManifest(
                id = "custom-${UUID.randomUUID().toString().take(6)}",
                name = safeTitle,
                version = 1,
                description = prompt.take(160),
                supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
                refreshIntervalMinutes = 60,
                settingsSchema = listOf(
                    SettingDefinition("goal", "Target Count", SettingType.NUMBER, "10")
                ),
                themeMode = WidgetThemeMode.DYNAMIC
            ),
            scriptJs = """
                function onAction(actionId, payload, ctx) {
                  var count = ctx.state.get("count", 0);
                  if (actionId === "inc") ctx.state.set("count", count + 1);
                  else if (actionId === "dec") ctx.state.set("count", Math.max(0, count - 1));
                  else if (actionId === "reset") ctx.state.set("count", 0);
                }

                function render(ctx) {
                  var goal = parseInt(ctx.settings.goal || "10", 10);
                  if (isNaN(goal) || goal <= 0) goal = 10;
                  var count = ctx.state.get("count", 0);
                  var progress = Math.min(1, count / goal);
                  return {
                    type: "column",
                    paddingDp: 14,
                    spacingDp: 8,
                    background: "SURFACE",
                    cornerRadiusDp: 24,
                    fillMaxSize: true,
                    children: [
                      {
                        type: "row",
                        fillMaxWidth: true,
                        spacingDp: 6,
                        children: [
                          { type: "icon", name: "sparkles", tint: "PRIMARY", sizeDp: 16 },
                          { type: "text", text: "$safeTitle", style: "HEADLINE", bold: true, weight: 1, maxLines: 1 }
                        ]
                      },
                      { type: "text", text: count + " / " + goal, style: "DISPLAY", bold: true },
                      { type: "progress", progress: progress, color: "PRIMARY", trackColor: "SURFACE_VARIANT" },
                      { type: "spacer", weight: 1 },
                      {
                        type: "row",
                        fillMaxWidth: true,
                        spacingDp: 6,
                        children: [
                          { type: "button", label: "+1", actionId: "inc", style: "PRIMARY", minHeightDp: 36, weight: 1 },
                          { type: "button", label: "-1", actionId: "dec", style: "SECONDARY", minHeightDp: 36 },
                          { type: "button", label: "Reset", actionId: "reset", style: "GHOST", minHeightDp: 36 }
                        ]
                      }
                    ]
                  };
                }
            """.trimIndent()
        )
    }

    private fun extractTheme(lower: String): WidgetThemeMode? = when {
        lower.contains("dark") || lower.contains("다크") || lower.contains("어둡") -> WidgetThemeMode.DARK
        lower.contains("light") || lower.contains("라이트") || lower.contains("밝") -> WidgetThemeMode.LIGHT
        lower.contains("dynamic") || lower.contains("wallpaper") || lower.contains("배경화면") -> WidgetThemeMode.DYNAMIC
        else -> null
    }

    private fun containsKorean(text: String): Boolean =
        text.any { it in '\uAC00'..'\uD7A3' || it in '\u3131'..'\u318E' }

    /**
     * Extracts comma-separated items from prompts like "운동, 독서, 영단어 습관트래커 만들어줘"
     * or "habit tracker for gym, reading, water".
     */
    private fun extractListItems(prompt: String): List<String> {
        if (!prompt.contains(",")) return emptyList()
        val cleaned = prompt
            .replace(Regex("""(습관\s*트래커|트래커|투두|할\s*일|체크리스트|위젯|만들어\s*줘|만들어|생성해\s*줘|habit\s*tracker|todo\s*list|widget|make\s+me|make\s+a|create\s+a|for)""", RegexOption.IGNORE_CASE), "")
            .trim()
        return cleaned.split(",")
            .map { it.trim().trim(':', '-', '·', '"', '\'') }
            .filter { it.length in 1..28 }
            .take(8)
    }

    private fun escapeJs(raw: String): String =
        raw.replace("\\", "\\\\").replace("\"", "'").replace("\n", " ")

    private suspend fun callGemini(apiKey: String, prompt: String, existing: WidgetBundle?): WidgetBundle =
        withContext(Dispatchers.IO) {
            val systemSpec = """
                You generate Android Home Screen widgets as JSON matching WidgetBundle { manifest, scriptJs }.
                Rules:
                - scriptJs must be ES2022 plain JS (NO DOM, NO Node, NO eval/Function) defining function render(ctx) and optional function onAction(actionId, payload, ctx).
                - Use WidgetNode types: column, row, box, scroll_list, text, icon, badge, progress, button, checkbox, tab_bar, text_input_trigger, spacer, divider.
                - Enforce touch target minHeightDp >= 32, semantic ColorToken (SURFACE, SURFACE_VARIANT, ON_SURFACE, ON_SURFACE_MUTED, PRIMARY, ON_PRIMARY, PRIMARY_CONTAINER, ON_PRIMARY_CONTAINER, SECONDARY_CONTAINER, ON_SECONDARY_CONTAINER, SUCCESS, WARNING, ERROR), max 1 connector, no finance/health connectors.
                - Return ONLY raw JSON without markdown fences.
            """.trimIndent()
            val userMsg = if (existing != null) {
                "Revise this widget bundle:\n${json.encodeToString(WidgetBundle.serializer(), existing)}\nInstruction: $prompt"
            } else {
                "Create a rich, polished Android widget for: $prompt"
            }

            val bodyJson = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", "$systemSpec\n\n$userMsg") })
                        })
                    })
                })
            }.toString()

            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Gemini API error ${resp.code}")
                val raw = resp.body?.string() ?: error("Empty Gemini response")
                val root = json.parseToJsonElement(raw).jsonObject
                val text = root["candidates"]!!.jsonArray[0].jsonObject["content"]!!
                    .jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
                    .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
                json.decodeFromString(WidgetBundle.serializer(), text)
            }
        }
}
