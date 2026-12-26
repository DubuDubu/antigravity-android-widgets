package com.antigravity.widgets.data

import com.antigravity.widgets.model.SettingDefinition
import com.antigravity.widgets.model.SettingType
import com.antigravity.widgets.model.WidgetBundle
import com.antigravity.widgets.model.WidgetManifest
import com.antigravity.widgets.model.WidgetPermission
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.model.WidgetThemeMode

/**
 * Eight editorial-grade ES2022 widget bundles crafted with bespoke palettes, Serif/Sans
 * typography, Dot-Matrix calendars, circular Ring Gauges, Pie Charts, and Metric Bars.
 */
object WidgetTemplates {

    fun all(): List<WidgetBundle> = listOf(
        habitTracker(),
        launchCountdown(),
        todayEditorial(),
        waterTracker(),
        storeOrders(),
        meetingPrep(),
        antigravityMissionControl(),
        pickleballScoreboard()
    )

    fun byId(id: String): WidgetBundle? = all().firstOrNull { it.manifest.id == id }

    /**
     * Deep Forest Emerald Habit Tracker with 4-week Dot Matrix calendar, streak badge,
     * hollow-circle interactive checklist, and inline "+ 새 습관 추가..." input bar.
     */
    fun habitTracker(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "habit-tracker",
            name = "습관 트래커",
            version = 1,
            description = "4주 도트 매트릭스 캘린더, 연속 달성 배지, 원형 체크리스트 및 인라인 습관 추가.",
            supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
            refreshIntervalMinutes = 60,
            permissions = listOf(WidgetPermission.TEXT_INPUT),
            supportsTextInput = true,
            settingsSchema = listOf(
                SettingDefinition("title", "위젯 제목", SettingType.TEXT, "습관 트래커"),
                SettingDefinition("baseStreak", "현재 연속일", SettingType.NUMBER, "6")
            ),
            themeMode = WidgetThemeMode.DARK
        ),
        scriptJs = """
            var DEFAULT_HABITS = ["물 2L 마시기", "운동 30분", "독서 20분", "명상 10분"];
            var DAY_HEADERS = ["월", "화", "수", "목", "금", "토", "일"];

            function getHabits(ctx) {
              var list = ctx.state.get("habits", null);
              return (list && list.length) ? list : DEFAULT_HABITS.slice();
            }

            function onAction(actionId, payload, ctx) {
              var done = ctx.state.get("done", {});
              if (actionId === "toggle_habit" && payload) {
                done[payload] = !done[payload];
                ctx.state.set("done", done);
              } else if (actionId === "add_habit" && payload) {
                var trimmed = String(payload).trim();
                if (trimmed.length > 0) {
                  var hs = getHabits(ctx);
                  hs.push(trimmed);
                  ctx.state.set("habits", hs);
                }
              } else if (actionId === "reset_today") {
                ctx.state.set("done", {});
              } else if (actionId === "complete_next") {
                var hs2 = getHabits(ctx);
                for (var i = 0; i < hs2.length; i++) {
                  if (!done[hs2[i]]) {
                    done[hs2[i]] = true;
                    ctx.state.set("done", done);
                    break;
                  }
                }
              }
            }

            function render(ctx) {
              var title = ctx.settings.title || "습관 트래커";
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
                        { type: "badge", text: streak + "일", bgHex: "#1E6B52", textHex: "#ECFDF5" }
                      ]
                    },
                    {
                      type: "ring_gauge",
                      progress: completed / total,
                      centerText: completed + "/" + total,
                      subText: allDone ? "오늘 완료!" : (total - completed) + "개 남음",
                      sizeDp: 70,
                      strokeDp: 6,
                      colorHex: "#6EE7B7",
                      trackHex: "#1F624D",
                      textHex: "#FFFFFF"
                    },
                    {
                      type: "button",
                      label: allDone ? "초기화" : "+1 체크",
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
                var lbl = habits[h];
                var isDone = Boolean(done[lbl]);
                habitNodes.push({
                  type: "checkbox",
                  label: lbl,
                  checked: isDone,
                  actionId: "toggle_habit",
                  payload: lbl,
                  trailingText: isDone ? "완료" : "남음",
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
                        { type: "text", text: streak + "일 연속", style: "TITLE", bold: true, colorHex: "#FFFFFF" }
                      ]
                    },
                    { type: "badge", text: completed + " / " + total, bgHex: allDone ? "#6EE7B7" : "#1C634C", textHex: allDone ? "#064E3B" : "#ECFDF5" }
                  ]
                }
              ];

              if (ctx.size === "LARGE") {
                children.push({
                  type: "dot_matrix",
                  columnHeaders: DAY_HEADERS,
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
                        placeholder: "+ 새 습관 추가...",
                        actionId: "add_habit",
                        submitLabel: "추가",
                        bgHex: "#185D47",
                        textHex: "#D1FAE5",
                        accentHex: "#6EE7B7"
                      }]
                    },
                    { type: "button", label: "초기화", actionId: "reset_today", bgHex: "#185D47", fgHex: "#D1FAE5", minHeightDp: 36, pill: true }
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

    /**
     * Deep Crimson-Magenta Launch Countdown with 6-week Dot Matrix Calendar
     * (directly inspired by Claude's signature "Launch in 31 days" showcase card).
     */
    fun launchCountdown(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "launch-countdown",
            name = "Launch Countdown",
            version = 1,
            description = "Deep magenta editorial countdown with dot-matrix calendar & interactive launch checklist.",
            supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
            refreshIntervalMinutes = 60,
            settingsSchema = listOf(
                SettingDefinition("launchTitle", "Launch Title", SettingType.TEXT, "Jan 14 Launch"),
                SettingDefinition("daysLeft", "Days Remaining", SettingType.NUMBER, "19")
            ),
            themeMode = WidgetThemeMode.DARK
        ),
        scriptJs = """
            function onAction(actionId, payload, ctx) {
              if (actionId === "toggle_task") {
                var done = ctx.state.get("done", {});
                done[payload] = !done[payload];
                ctx.state.set("done", done);
              }
            }

            function render(ctx) {
              var title = ctx.settings.launchTitle || "Jan 14 Launch";
              var daysLeft = parseInt(ctx.settings.daysLeft || "19", 10);
              if (isNaN(daysLeft)) daysLeft = 19;
              var done = ctx.state.get("done", {});
              var tasks = [
                { id: "qa", label: "QA verification" },
                { id: "pricing", label: "Pricing page" },
                { id: "press", label: "Press kit" }
              ];
              var completedCount = 0;
              for (var i = 0; i < tasks.length; i++) if (done[tasks[i].id]) completedCount++;
              var leftTasks = tasks.length - completedCount;

              if (ctx.size === "SMALL") {
                return {
                  type: "column",
                  paddingDp: 15,
                  spacingDp: 6,
                  bgHex: "#9E0B4B",
                  cornerRadiusDp: 26,
                  fillMaxSize: true,
                  children: [
                    { type: "text", text: title, style: "CAPTION", colorHex: "#F9C6D9", bold: true, maxLines: 1 },
                    { type: "text", text: daysLeft + " days", style: "DISPLAY", colorHex: "#FFFFFF", bold: true },
                    { type: "badge", text: "D-" + daysLeft, bgHex: "#BE2364", textHex: "#FFE4EE" },
                    { type: "spacer", weight: 1 },
                    { type: "progress", progress: completedCount / tasks.length, colorHex: "#FDE68A", trackHex: "#7A0D3D" },
                    { type: "text", text: leftTasks + " tasks left", style: "CAPTION", colorHex: "#F9C6D9" }
                  ]
                };
              }

              var listItems = [];
              for (var j = 0; j < tasks.length; j++) {
                var t = tasks[j];
                var checked = Boolean(done[t.id]);
                listItems.push({
                  type: "checkbox",
                  label: t.label,
                  checked: checked,
                  actionId: "toggle_task",
                  payload: t.id,
                  trailingText: checked ? "Done" : "To do",
                  textHex: "#FFFFFF",
                  accentHex: "#FDE68A"
                });
              }

              var children = [
                {
                  type: "row", fillMaxWidth: true, spacingDp: 6,
                  children: [
                    {
                      type: "column", spacingDp: 1, weight: 1,
                      children: [
                        { type: "text", text: title, style: "CAPTION", colorHex: "#F9C6D9" },
                        { type: "text", text: daysLeft + " days", style: "TITLE", colorHex: "#FFFFFF", bold: true }
                      ]
                    },
                    { type: "badge", text: "D-" + daysLeft, bgHex: "#BE2364", textHex: "#FFF1F6" }
                  ]
                }
              ];

              if (ctx.size === "LARGE") {
                children.push({
                  type: "dot_matrix",
                  columnHeaders: ["M", "T", "W", "T", "F", "S", "S"],
                  rows: [
                    { label: "Dec 14", dots: ["PAST", "PAST", "PAST", "PAST", "PAST", "PAST", "PAST"] },
                    { label: "Dec 21", dots: ["PAST", "PAST", "PAST", "PAST", "PAST", "TODAY", "DONE"] },
                    { label: "Dec 28", dots: ["DONE", "DONE", "DONE", "DONE", "DONE", "DONE", "DONE"] },
                    { label: "Jan 4",  dots: ["DONE", "DONE", "DONE", "DONE", "DONE", "DONE", "DONE"] },
                    { label: "Jan 11", dots: ["DONE", "DONE", "DONE", "TARGET", "EMPTY", "EMPTY", "EMPTY"] }
                  ],
                  pastHex: "#B83268",
                  doneHex: "#F6B3A8",
                  todayHex: "#FFFFFF",
                  targetHex: "#FDE68A",
                  emptyHex: "#7A0D3D",
                  labelHex: "#F9C6D9"
                });
              }

              children.push({ type: "text", text: leftTasks + " tasks left", style: "CAPTION", bold: true, colorHex: "#F9C6D9" });
              children.push({ type: "scroll_list", items: listItems, spacingDp: 2, weight: 1 });

              return {
                type: "column",
                paddingDp: 15,
                spacingDp: 6,
                bgHex: "#9E0B4B",
                cornerRadiusDp: 26,
                fillMaxSize: true,
                children: children
              };
            }
        """.trimIndent()
    )

    /**
     * Warm Newsprint Serif "Today" Editorial Card + Sunny Sticky Note small mode!
     */
    fun todayEditorial(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "today-editorial",
            name = "Today Editorial",
            version = 1,
            description = "Warm paper newspaper Serif daily focus card with crisp hairline rules & reset pill.",
            supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
            refreshIntervalMinutes = 60,
            settingsSchema = listOf(
                SettingDefinition("heroTask", "Main Focus", SettingType.TEXT, "Finish the grant draft")
            ),
            themeMode = WidgetThemeMode.LIGHT
        ),
        scriptJs = """
            function onAction(actionId, payload, ctx) {
              var done = ctx.state.get("done", {});
              if (actionId === "toggle" && payload) {
                done[payload] = !done[payload];
                ctx.state.set("done", done);
              } else if (actionId === "reset") {
                ctx.state.set("done", {});
              }
            }

            function render(ctx) {
              var hero = ctx.settings.heroTask || "Finish the grant draft";
              var done = ctx.state.get("done", {});
              var tasks = [
                { id: "t1", label: hero },
                { id: "t2", label: "Lunch with Mom" },
                { id: "t3", label: "Book the plumber" }
              ];
              var left = 0;
              for (var i = 0; i < tasks.length; i++) if (!done[tasks[i].id]) left++;

              if (ctx.size === "SMALL") {
                return {
                  type: "column",
                  paddingDp: 14,
                  spacingDp: 6,
                  bgHex: "#FFF07A",
                  cornerRadiusDp: 26,
                  horizontalAlign: "CENTER",
                  fillMaxSize: true,
                  children: [
                    {
                      type: "ring_gauge",
                      progress: (3 - left) / 3,
                      centerText: String(left),
                      subText: "left to do",
                      sizeDp: 72,
                      strokeDp: 5,
                      colorHex: "#1E293B",
                      trackHex: "#E5D35C",
                      textHex: "#1E293B"
                    },
                    { type: "text", text: hero, style: "CAPTION", fontFamily: "SERIF", bold: true, colorHex: "#1E293B", maxLines: 2 }
                  ]
                };
              }

              return {
                type: "column",
                paddingDp: 16,
                spacingDp: 7,
                bgHex: "#FAF7F0",
                cornerRadiusDp: 26,
                fillMaxSize: true,
                children: [
                  {
                    type: "row", fillMaxWidth: true,
                    children: [
                      { type: "text", text: "Today", style: "DISPLAY", fontFamily: "SERIF", bold: true, colorHex: "#18181B", weight: 1 },
                      { type: "text", text: left + " to go", style: "CAPTION", bold: true, colorHex: "#C2412D" }
                    ]
                  },
                  { type: "divider", colorHex: "#18181B", thicknessDp: 2 },
                  { type: "checkbox", label: hero, checked: Boolean(done.t1), actionId: "toggle", payload: "t1", textHex: "#18181B", accentHex: "#18181B", square: true },
                  { type: "divider", colorHex: "#E4DFD3", thicknessDp: 1 },
                  {
                    type: "row", fillMaxWidth: true, spacingDp: 8,
                    children: [
                      { type: "column", weight: 1, children: [{ type: "checkbox", label: "Lunch with Mom", checked: Boolean(done.t2), actionId: "toggle", payload: "t2", textHex: "#27272A", accentHex: "#18181B", square: true }] },
                      { type: "column", weight: 1, children: [{ type: "checkbox", label: "Book the plumber", checked: Boolean(done.t3), actionId: "toggle", payload: "t3", textHex: "#27272A", accentHex: "#18181B", square: true }] }
                    ]
                  },
                  { type: "spacer", weight: 1 },
                  {
                    type: "row", fillMaxWidth: true,
                    children: [
                      { type: "button", label: "Start over", actionId: "reset", style: "OUTLINED", fgHex: "#3F3F46", icon: "refresh", minHeightDp: 32, pill: true }
                    ]
                  }
                ]
              };
            }
        """.trimIndent()
    )

    /**
     * Pure Minimal White Goal Ring Tracker (inspired by "148 of 400 km" coral ring card).
     */
    fun waterTracker(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "water-tracker",
            name = "Water Tracker",
            version = 1,
            description = "Minimal coral ring-gauge hydration tracker with post-creation ml/oz & goal settings.",
            supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
            refreshIntervalMinutes = 60,
            settingsSchema = listOf(
                SettingDefinition("dailyGoal", "Daily Goal", SettingType.NUMBER, "2000"),
                SettingDefinition("unit", "Unit", SettingType.CHOICE, "ml", listOf("ml", "oz"))
            ),
            themeMode = WidgetThemeMode.LIGHT
        ),
        scriptJs = """
            function onAction(actionId, payload, ctx) {
              var unit = ctx.settings.unit || "ml";
              var step = unit === "oz" ? 8 : 250;
              var current = ctx.state.get("intake", 0);
              if (actionId === "add") ctx.state.set("intake", current + step);
              else if (actionId === "sub") ctx.state.set("intake", Math.max(0, current - step));
              else if (actionId === "reset") ctx.state.set("intake", 0);
            }

            function render(ctx) {
              var unit = ctx.settings.unit || "ml";
              var defaultGoal = unit === "oz" ? 64 : 2000;
              var goal = parseInt(ctx.settings.dailyGoal || String(defaultGoal), 10);
              if (isNaN(goal) || goal <= 0) goal = defaultGoal;
              var step = unit === "oz" ? 8 : 250;
              var intake = ctx.state.get("intake", 0);
              var progress = Math.min(1, intake / goal);
              var pct = Math.round(progress * 100);

              if (ctx.size === "SMALL") {
                return {
                  type: "column",
                  paddingDp: 13,
                  spacingDp: 6,
                  bgHex: "#FFFFFF",
                  cornerRadiusDp: 26,
                  horizontalAlign: "CENTER",
                  fillMaxSize: true,
                  children: [
                    {
                      type: "ring_gauge",
                      progress: progress,
                      centerText: String(intake),
                      subText: "of " + goal + " " + unit,
                      sizeDp: 72,
                      strokeDp: 7,
                      colorHex: "#E05344",
                      trackHex: "#F1ECEB",
                      textHex: "#18181B"
                    },
                    {
                      type: "row", fillMaxWidth: true, spacingDp: 5,
                      children: [
                        { type: "button", label: "+" + step + unit, actionId: "add", bgHex: "#18181B", fgHex: "#FFFFFF", minHeightDp: 32, pill: true, weight: 1 },
                        { type: "button", label: "-" + step, actionId: "sub", bgHex: "#F1F5F9", fgHex: "#334155", minHeightDp: 32, pill: true }
                      ]
                    }
                  ]
                };
              }

              return {
                type: "column",
                paddingDp: 15,
                spacingDp: 8,
                bgHex: "#FFFFFF",
                cornerRadiusDp: 26,
                fillMaxSize: true,
                children: [
                  {
                    type: "row", fillMaxWidth: true, spacingDp: 12,
                    children: [
                      {
                        type: "ring_gauge",
                        progress: progress,
                        centerText: pct + "%",
                        sizeDp: 76,
                        strokeDp: 7,
                        colorHex: "#E05344",
                        trackHex: "#F3ECEB",
                        textHex: "#18181B"
                      },
                      {
                        type: "column", spacingDp: 3, weight: 1,
                        children: [
                          { type: "text", text: "HYDRATION GOAL", style: "CAPTION", bold: true, colorHex: "#E05344" },
                          { type: "text", text: intake + " / " + goal + " " + unit, style: "TITLE", bold: true, colorHex: "#18181B" },
                          { type: "text", text: Math.max(0, goal - intake) + " " + unit + " remaining today", style: "CAPTION", colorHex: "#64748B" }
                        ]
                      }
                    ]
                  },
                  { type: "spacer", weight: 1 },
                  {
                    type: "row", fillMaxWidth: true, spacingDp: 6,
                    children: [
                      { type: "button", label: "+" + step + unit, actionId: "add", bgHex: "#18181B", fgHex: "#FFFFFF", minHeightDp: 36, pill: true, weight: 1 },
                      { type: "button", label: "-" + step, actionId: "sub", bgHex: "#F1F5F9", fgHex: "#334155", minHeightDp: 36, pill: true },
                      { type: "button", label: "Reset", actionId: "reset", bgHex: "#F8FAFC", fgHex: "#64748B", minHeightDp: 36, pill: true }
                    ]
                  }
                ]
              };
            }
        """.trimIndent()
    )

    /**
     * Crisp Ice-Blue Store Orders Analytics with real Pie Chart + Scrollable Orders + 500ch AI Input
     * (inspired by "265 orders in December").
     */
    fun storeOrders(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "store-orders",
            name = "Store Orders",
            version = 1,
            description = "Ice-blue analytics pie chart + scrollable spreadsheet orders + 500-char AI Q&A.",
            supportedSizes = listOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            refreshIntervalMinutes = 30,
            connectors = listOf("google_sheets"),
            permissions = listOf(
                WidgetPermission.CONNECTOR_READ,
                WidgetPermission.AI_ASK,
                WidgetPermission.TEXT_INPUT,
                WidgetPermission.BACKGROUND_REFRESH
            ),
            supportsTextInput = true,
            themeMode = WidgetThemeMode.LIGHT
        ),
        scriptJs = """
            function onAction(actionId, payload, ctx) {
              if (actionId === "ask_orders" && payload) {
                ctx.state.set("lastQuestion", payload);
                ctx.state.set("needsAnswer", true);
              } else if (actionId === "clear_answer") {
                ctx.state.set("lastQuestion", "");
                ctx.state.set("lastAnswer", "");
                ctx.state.set("needsAnswer", false);
              }
            }

            function render(ctx) {
              var sheet = ctx.connector.call("google_sheets", "list_orders", {}, false);
              var orders = (sheet && sheet.orders) ? sheet.orders : [];
              var lastQ = ctx.state.get("lastQuestion", "");
              var lastA = ctx.state.get("lastAnswer", "");
              var needsAnswer = ctx.state.get("needsAnswer", false);

              if (needsAnswer && lastQ && orders.length > 0) {
                var resp = ctx.ai.ask("Store orders question: " + lastQ + " | Orders: " + JSON.stringify(orders));
                if (resp && (resp.text || resp.message)) {
                  lastA = resp.text || resp.message;
                  ctx.state.set("lastAnswer", lastA);
                  ctx.state.set("needsAnswer", false);
                }
              }

              var items = [];
              for (var i = 0; i < orders.length; i++) {
                var o = orders[i];
                items.push({
                  type: "row",
                  fillMaxWidth: true,
                  paddingDp: 7,
                  spacingDp: 6,
                  bgHex: "#FFFFFF",
                  cornerRadiusDp: 10,
                  children: [
                    { type: "text", text: o.id + " " + o.item, style: "CAPTION", bold: true, colorHex: "#0F172A", weight: 1, maxLines: 1 },
                    { type: "text", text: "x" + o.qty + " · " + o.total, style: "MONO", colorHex: "#2563EB", maxLines: 1 }
                  ]
                });
              }

              var children = [
                {
                  type: "row", fillMaxWidth: true, spacingDp: 6,
                  children: [
                    { type: "text", text: "Store Orders", style: "HEADLINE", bold: true, colorHex: "#0F172A", weight: 1 },
                    { type: "badge", text: "265 this month", bgHex: "#DBEAFE", textHex: "#1D4ED8" }
                  ]
                }
              ];

              if (ctx.size === "LARGE") {
                children.push({
                  type: "row", fillMaxWidth: true, spacingDp: 12,
                  children: [
                    {
                      type: "pie_chart",
                      sizeDp: 68,
                      separatorHex: "#EFF6FF",
                      slices: [
                        { label: "Website", value: 142, colorHex: "#1D4ED8" },
                        { label: "Wholesale", value: 61, colorHex: "#3B82F6" },
                        { label: "Phone", value: 38, colorHex: "#60A5FA" },
                        { label: "Market", value: 24, colorHex: "#93C5FD" }
                      ]
                    },
                    {
                      type: "column", spacingDp: 3, weight: 1,
                      children: [
                        { type: "row", spacingDp: 6, children: [{ type: "badge", text: "142", bgHex: "#1D4ED8", textHex: "#FFFFFF" }, { type: "text", text: "Website", style: "CAPTION", colorHex: "#1E3A8A" }] },
                        { type: "row", spacingDp: 6, children: [{ type: "badge", text: "61", bgHex: "#3B82F6", textHex: "#FFFFFF" }, { type: "text", text: "Wholesale", style: "CAPTION", colorHex: "#1E3A8A" }] },
                        { type: "row", spacingDp: 6, children: [{ type: "badge", text: "38", bgHex: "#60A5FA", textHex: "#FFFFFF" }, { type: "text", text: "Phone", style: "CAPTION", colorHex: "#1E3A8A" }] }
                      ]
                    }
                  ]
                });
              }

              if (lastA) {
                children.push({
                  type: "row", fillMaxWidth: true, paddingDp: 7, spacingDp: 6,
                  bgHex: "#DBEAFE", cornerRadiusDp: 10,
                  children: [
                    { type: "text", text: lastA, style: "CAPTION", colorHex: "#1E3A8A", weight: 1, maxLines: 2 },
                    { type: "button", label: "×", actionId: "clear_answer", bgHex: "#BFDBFE", fgHex: "#1E3A8A", minHeightDp: 32, pill: true }
                  ]
                });
              }

              children.push({ type: "scroll_list", items: items, spacingDp: 4, emptyText: "No orders found", weight: 1 });
              children.push({
                type: "text_input_trigger",
                placeholder: "Ask about orders (e.g. What sold best?)",
                actionId: "ask_orders",
                submitLabel: "Ask",
                bgHex: "#FFFFFF",
                textHex: "#64748B",
                accentHex: "#1D4ED8"
              });

              return {
                type: "column",
                paddingDp: 15,
                spacingDp: 7,
                bgHex: "#EFF6FF",
                cornerRadiusDp: 26,
                fillMaxSize: true,
                children: children
              };
            }
        """.trimIndent()
    )

    /**
     * Deep Midnight Navy Meeting Prep with Warm Gold Accent & Serif Title.
     */
    fun meetingPrep(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "meeting-prep",
            name = "Meeting Prep",
            version = 1,
            description = "Midnight navy executive meeting brief with AI prep notes & one-tap Join pill.",
            supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
            refreshIntervalMinutes = 15,
            connectors = listOf("google_calendar"),
            permissions = listOf(
                WidgetPermission.CONNECTOR_READ,
                WidgetPermission.AI_ASK,
                WidgetPermission.BACKGROUND_REFRESH
            ),
            settingsSchema = listOf(
                SettingDefinition("showNotes", "Show prep notes", SettingType.CHOICE, "yes", listOf("yes", "no"))
            ),
            themeMode = WidgetThemeMode.DARK
        ),
        scriptJs = """
            function onAction(actionId, payload, ctx) {
              if (actionId === "join" && payload) ctx.openUrl(payload);
              else if (actionId === "refresh") ctx.state.set("lastRefresh", ctx.nowEpochMs);
            }

            function render(ctx) {
              var ev = ctx.connector.call("google_calendar", "next_event", {}, false);
              if (!ev || ev.error) {
                return {
                  type: "column", paddingDp: 15, spacingDp: 6, bgHex: "#0E1730", cornerRadiusDp: 26, fillMaxSize: true,
                  children: [
                    { type: "text", text: "Meeting Prep", style: "HEADLINE", fontFamily: "SERIF", bold: true, colorHex: "#FFFFFF" },
                    { type: "text", text: (ev && ev.message) ? ev.message : "Loading next meeting...", style: "CAPTION", colorHex: "#94A3B8" }
                  ]
                };
              }
              var aiResp = ctx.ai.ask("Summarize prep focus for meeting: " + ev.title);
              var summary = (aiResp && aiResp.text) ? aiResp.text : "Review key agenda items before joining.";
              var isSmall = ctx.size === "SMALL";
              var showNotes = (ctx.settings.showNotes || "yes") === "yes";

              var children = [
                {
                  type: "row", fillMaxWidth: true, spacingDp: 6,
                  children: [
                    { type: "icon", name: "calendar", tintHex: "#FDE68A", sizeDp: 15 },
                    { type: "text", text: "NEXT IN " + ev.startsInMinutes + "M", style: "CAPTION", colorHex: "#FDE68A", bold: true, weight: 1 },
                    { type: "badge", text: ev.startTime, bgHex: "#1E2B4D", textHex: "#F8FAFC" }
                  ]
                },
                { type: "text", text: ev.title, style: isSmall ? "BODY" : "HEADLINE", fontFamily: "SERIF", bold: true, colorHex: "#FFFFFF", maxLines: 2 }
              ];

              if (!isSmall && showNotes) {
                children.push({ type: "text", text: summary, style: "CAPTION", colorHex: "#CBD5E1", maxLines: ctx.size === "LARGE" ? 3 : 2 });
              }

              if (ctx.size === "LARGE" && ev.notes && ev.notes.length) {
                var noteItems = [];
                for (var i = 0; i < ev.notes.length; i++) {
                  noteItems.push({
                    type: "row", spacingDp: 6,
                    children: [
                      { type: "icon", name: "check", tintHex: "#FDE68A", sizeDp: 13 },
                      { type: "text", text: ev.notes[i], style: "CAPTION", colorHex: "#E2E8F0", maxLines: 2 }
                    ]
                  });
                }
                children.push({ type: "divider", colorHex: "#24345C" });
                children.push({ type: "scroll_list", items: noteItems, spacingDp: 5, weight: 1 });
              } else {
                children.push({ type: "spacer", weight: 1 });
              }

              children.push({
                type: "row", fillMaxWidth: true, spacingDp: 6,
                children: [
                  { type: "button", label: "Join", actionId: "join", payload: ev.joinUrl, openUrl: ev.joinUrl, bgHex: "#FDE68A", fgHex: "#0E1730", icon: "link", minHeightDp: 34, pill: true, weight: 1 },
                  { type: "button", label: "Sync", actionId: "refresh", bgHex: "#1E2B4D", fgHex: "#E2E8F0", minHeightDp: 34, pill: true }
                ]
              });

              return {
                type: "column", paddingDp: 15, spacingDp: 7, bgHex: "#0E1730", cornerRadiusDp: 26, fillMaxSize: true,
                children: children
              };
            }
        """.trimIndent()
    )

    /**
     * Soft Lavender Agent Pipeline (inspired by "Backend engineer / Applied 64" metric bars card).
     */
    fun antigravityMissionControl(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "antigravity-mission-control",
            name = "Agent Pipeline",
            version = 1,
            description = "Soft lavender Antigravity coding agent pipeline with live MetricBars & interactive tabs.",
            supportedSizes = listOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            refreshIntervalMinutes = 15,
            connectors = listOf("antigravity_agents"),
            permissions = listOf(
                WidgetPermission.CONNECTOR_READ,
                WidgetPermission.BACKGROUND_REFRESH
            ),
            themeMode = WidgetThemeMode.LIGHT
        ),
        scriptJs = """
            function onAction(actionId, payload, ctx) {
              if (actionId === "select_tab" && payload) ctx.state.set("tab", payload);
              else if (actionId === "open_run" && payload) ctx.openUrl("antigravity-widget://open/" + payload);
            }

            function render(ctx) {
              var tab = ctx.state.get("tab", "needs_you");
              var data = ctx.connector.call("antigravity_agents", "list_runs", {}, false);
              var runs = (data && data.runs) ? data.runs : [];
              var filtered = [];
              for (var i = 0; i < runs.length; i++) {
                if (tab === "all" || runs[i].status === "NEEDS_APPROVAL") filtered.push(runs[i]);
              }

              var items = [];
              for (var j = 0; j < filtered.length; j++) {
                var r = filtered[j];
                var badgeBg = r.status === "NEEDS_APPROVAL" ? "#4F34C2" : (r.status === "DONE" ? "#059669" : "#7C3AED");
                items.push({
                  type: "row", fillMaxWidth: true, paddingDp: 7, spacingDp: 6,
                  bgHex: "#EFEAFF", cornerRadiusDp: 10,
                  children: [
                    {
                      type: "column", spacingDp: 2, weight: 1,
                      children: [
                        { type: "text", text: r.repo + " · " + r.title, style: "CAPTION", bold: true, colorHex: "#1E1148", maxLines: 1 },
                        { type: "text", text: r.detail, style: "CAPTION", colorHex: "#4C3A85", maxLines: 1 }
                      ]
                    },
                    { type: "badge", text: r.status === "NEEDS_APPROVAL" ? "Needs You" : r.status, bgHex: badgeBg, textHex: "#FFFFFF" }
                  ]
                });
              }

              var children = [
                {
                  type: "row", fillMaxWidth: true, spacingDp: 8,
                  children: [
                    {
                      type: "column", spacingDp: 1, weight: 1,
                      children: [
                        { type: "text", text: "Antigravity Agents", style: "HEADLINE", bold: true, colorHex: "#1E1148" },
                        { type: "text", text: (data ? data.activeCount : 0) + " active · " + (data ? data.needsYouCount : 0) + " pending", style: "CAPTION", colorHex: "#4C3A85" }
                      ]
                    },
                    { type: "badge", text: "LIVE", bgHex: "#5B3FE0", textHex: "#FFFFFF" }
                  ]
                }
              ];

              if (ctx.size === "LARGE") {
                children.push({ type: "metric_bar", label: "Completed", valueText: "18", progress: 0.78, barHex: "#5B3FE0", trackHex: "#CBBDFC", textHex: "#1E1148" });
                children.push({ type: "metric_bar", label: "Running", valueText: "7", progress: 0.34, barHex: "#7C5FF2", trackHex: "#CBBDFC", textHex: "#1E1148" });
              }

              children.push({
                type: "tab_bar",
                selectedId: tab,
                actionId: "select_tab",
                activeHex: "#5B3FE0",
                trackHex: "#D1C4FA",
                tabs: [
                  { id: "needs_you", label: "Needs You" },
                  { id: "all", label: "All Runs" }
                ]
              });
              children.push({ type: "scroll_list", items: items, spacingDp: 4, emptyText: "All agents clear!", weight: 1 });

              return {
                type: "column", paddingDp: 15, spacingDp: 7, bgHex: "#E2D8FF", cornerRadiusDp: 26, fillMaxSize: true,
                children: children
              };
            }
        """.trimIndent()
    )

    /**
     * Rich Forest Green Turf Scoreboard (inspired by the green Dice card).
     */
    fun pickleballScoreboard(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "pickleball-scoreboard",
            name = "Pickleball Scoreboard",
            version = 1,
            description = "Forest-green retro turf scoreboard tracking wins and losses with zero AI usage.",
            supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
            refreshIntervalMinutes = 60,
            settingsSchema = listOf(
                SettingDefinition("teamName", "Player / Team", SettingType.TEXT, "My Season")
            ),
            themeMode = WidgetThemeMode.DARK
        ),
        scriptJs = """
            function onAction(actionId, payload, ctx) {
              var wins = ctx.state.get("wins", 4);
              var losses = ctx.state.get("losses", 2);
              if (actionId === "add_win") ctx.state.set("wins", wins + 1);
              else if (actionId === "add_loss") ctx.state.set("losses", losses + 1);
              else if (actionId === "reset") {
                ctx.state.set("wins", 0);
                ctx.state.set("losses", 0);
              }
            }

            function render(ctx) {
              var wins = ctx.state.get("wins", 4);
              var losses = ctx.state.get("losses", 2);
              var team = ctx.settings.teamName || "My Season";

              return {
                type: "column", paddingDp: 14, spacingDp: 8, bgHex: "#146B3A", cornerRadiusDp: 26, fillMaxSize: true,
                children: [
                  {
                    type: "row", fillMaxWidth: true, spacingDp: 6,
                    children: [
                      { type: "icon", name: "trophy", tintHex: "#FDE68A", sizeDp: 16 },
                      { type: "text", text: "PICKLEBALL · " + team, style: "CAPTION", bold: true, colorHex: "#D1FAE5", weight: 1, maxLines: 1 }
                    ]
                  },
                  {
                    type: "row", fillMaxWidth: true, spacingDp: 8,
                    children: [
                      {
                        type: "column", paddingDp: 8, bgHex: "#FFFFFF", cornerRadiusDp: 14, horizontalAlign: "CENTER", weight: 1,
                        children: [
                          { type: "text", text: String(wins), style: "DISPLAY", bold: true, colorHex: "#0F5132" },
                          { type: "text", text: "WINS", style: "CAPTION", bold: true, colorHex: "#15803D" }
                        ]
                      },
                      {
                        type: "column", paddingDp: 8, bgHex: "#1E824B", cornerRadiusDp: 14, horizontalAlign: "CENTER", weight: 1,
                        children: [
                          { type: "text", text: String(losses), style: "DISPLAY", bold: true, colorHex: "#FFFFFF" },
                          { type: "text", text: "LOSSES", style: "CAPTION", bold: true, colorHex: "#BBF7D0" }
                        ]
                      }
                    ]
                  },
                  { type: "spacer", weight: 1 },
                  {
                    type: "row", fillMaxWidth: true, spacingDp: 6,
                    children: [
                      { type: "button", label: "+ Win", actionId: "add_win", bgHex: "#FFFFFF", fgHex: "#0F5132", minHeightDp: 34, pill: true, weight: 1 },
                      { type: "button", label: "+ Loss", actionId: "add_loss", bgHex: "#1E824B", fgHex: "#FFFFFF", minHeightDp: 34, pill: true, weight: 1 },
                      { type: "button", label: "Reset", actionId: "reset", bgHex: "#0E522C", fgHex: "#D1FAE5", minHeightDp: 34, pill: true }
                    ]
                  }
                ]
              };
            }
        """.trimIndent()
    )
}
