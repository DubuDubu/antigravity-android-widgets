package com.antigravity.widgets.data

import com.antigravity.widgets.model.SettingDefinition
import com.antigravity.widgets.model.SettingType
import com.antigravity.widgets.model.WidgetBundle
import com.antigravity.widgets.model.WidgetManifest
import com.antigravity.widgets.model.WidgetPermission
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.model.WidgetThemeMode

/**
 * Six production-ready ES2022 widget bundles providing full parity with Claude Widgets'
 * launch showcase (Meeting Prep, Launch Countdown, Store Orders w/ Scroll+Input,
 * Pickleball Scoreboard, Water Tracker) plus Antigravity Agent Mission Control.
 */
object WidgetTemplates {

    fun all(): List<WidgetBundle> = listOf(
        meetingPrep(),
        launchCountdown(),
        storeOrders(),
        pickleballScoreboard(),
        waterTracker(),
        antigravityMissionControl()
    )

    fun byId(id: String): WidgetBundle? = all().firstOrNull { it.manifest.id == id }

    fun meetingPrep(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "meeting-prep",
            name = "Meeting Prep",
            version = 1,
            description = "Next calendar meeting, AI prep notes, and a one-tap Join button.",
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
            themeMode = WidgetThemeMode.DYNAMIC
        ),
        scriptJs = """
            function onAction(actionId, payload, ctx) {
              if (actionId === "join" && payload) {
                ctx.openUrl(payload);
              } else if (actionId === "refresh") {
                ctx.state.set("lastRefresh", ctx.nowEpochMs);
              }
            }

            function render(ctx) {
              var ev = ctx.connector.call("google_calendar", "next_event", {}, false);
              if (!ev || ev.error) {
                return {
                  type: "column",
                  paddingDp: 12,
                  spacingDp: 6,
                  background: "SURFACE",
                  cornerRadiusDp: 16,
                  fillMaxSize: true,
                  children: [
                    { type: "text", text: "Meeting Prep", style: "HEADLINE", bold: true },
                    { type: "text", text: (ev && ev.message) ? ev.message : "Loading next meeting...", style: "CAPTION", color: "ON_SURFACE_MUTED" }
                  ]
                };
              }
              var aiResp = ctx.ai.ask("Summarize prep focus for meeting: " + ev.title);
              var summary = (aiResp && aiResp.text) ? aiResp.text : "Review key agenda items before joining.";
              var isSmall = ctx.size === "SMALL";
              var showNotes = (ctx.settings.showNotes || "yes") === "yes";

              var children = [
                {
                  type: "row",
                  fillMaxWidth: true,
                  spacingDp: 6,
                  children: [
                    { type: "icon", name: "calendar", tint: "PRIMARY", sizeDp: 16 },
                    { type: "text", text: "NEXT IN " + ev.startsInMinutes + "M", style: "CAPTION", color: "PRIMARY", bold: true, weight: 1 },
                    { type: "badge", text: ev.startTime, background: "PRIMARY_CONTAINER", textColor: "ON_PRIMARY_CONTAINER" }
                  ]
                },
                { type: "text", text: ev.title, style: isSmall ? "BODY" : "HEADLINE", bold: true, maxLines: 2 }
              ];

              if (!isSmall && showNotes) {
                children.push({ type: "text", text: summary, style: "CAPTION", color: "ON_SURFACE_MUTED", maxLines: ctx.size === "LARGE" ? 3 : 2 });
              }

              if (ctx.size === "LARGE" && ev.notes && ev.notes.length) {
                var noteItems = [];
                for (var i = 0; i < ev.notes.length; i++) {
                  noteItems.push({
                    type: "row",
                    spacingDp: 6,
                    children: [
                      { type: "icon", name: "check", tint: "SUCCESS", sizeDp: 14 },
                      { type: "text", text: ev.notes[i], style: "CAPTION", maxLines: 2 }
                    ]
                  });
                }
                children.push({ type: "divider" });
                children.push({ type: "scroll_list", items: noteItems, spacingDp: 4, weight: 1 });
              } else {
                children.push({ type: "spacer", weight: 1 });
              }

              children.push({
                type: "row",
                fillMaxWidth: true,
                spacingDp: 6,
                children: [
                  { type: "button", label: "Join", actionId: "join", payload: ev.joinUrl, openUrl: ev.joinUrl, style: "PRIMARY", icon: "link", minHeightDp: 36, weight: 1 },
                  { type: "button", label: "Sync", actionId: "refresh", style: "SECONDARY", minHeightDp: 36 }
                ]
              });

              return {
                type: "column",
                paddingDp: 12,
                spacingDp: 6,
                background: "SURFACE",
                cornerRadiusDp: 16,
                fillMaxSize: true,
                children: children
              };
            }
        """.trimIndent()
    )

    fun launchCountdown(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "launch-countdown",
            name = "Launch Countdown",
            version = 1,
            description = "Counts down to your launch date and tracks QA, Pricing page, and Press kit checkboxes locally.",
            supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
            refreshIntervalMinutes = 60,
            settingsSchema = listOf(
                SettingDefinition("launchTitle", "Launch Title", SettingType.TEXT, "Jan 14 Launch"),
                SettingDefinition("daysLeft", "Days Remaining", SettingType.NUMBER, "19")
            ),
            themeMode = WidgetThemeMode.DYNAMIC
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
              for (var i = 0; i < tasks.length; i++) {
                if (done[tasks[i].id]) completedCount++;
              }
              var progress = completedCount / tasks.length;

              var children = [
                {
                  type: "row",
                  fillMaxWidth: true,
                  spacingDp: 6,
                  children: [
                    { type: "icon", name: "rocket", tint: "PRIMARY", sizeDp: 18 },
                    { type: "text", text: title, style: "HEADLINE", bold: true, weight: 1, maxLines: 1 },
                    { type: "badge", text: "D-" + daysLeft, background: "PRIMARY", textColor: "ON_PRIMARY" }
                  ]
                },
                { type: "progress", progress: progress, color: "PRIMARY", trackColor: "SURFACE_VARIANT" }
              ];

              if (ctx.size === "SMALL") {
                children.push({ type: "spacer", weight: 1 });
                children.push({ type: "text", text: daysLeft + " days left", style: "TITLE", bold: true });
                children.push({ type: "text", text: completedCount + "/" + tasks.length + " tasks done", style: "CAPTION", color: "ON_SURFACE_MUTED" });
              } else {
                var listItems = [];
                for (var j = 0; j < tasks.length; j++) {
                  var t = tasks[j];
                  listItems.push({
                    type: "checkbox",
                    label: t.label,
                    checked: Boolean(done[t.id]),
                    actionId: "toggle_task",
                    payload: t.id
                  });
                }
                children.push({ type: "scroll_list", items: listItems, spacingDp: 2, weight: 1 });
              }

              return {
                type: "column",
                paddingDp: 12,
                spacingDp: 6,
                background: "SURFACE",
                cornerRadiusDp: 16,
                fillMaxSize: true,
                children: children
              };
            }
        """.trimIndent()
    )

    fun storeOrders(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "store-orders",
            name = "Store Orders",
            version = 1,
            description = "Android showcase: scroll through spreadsheet orders and type questions directly into the widget.",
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
            themeMode = WidgetThemeMode.DYNAMIC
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
                  paddingDp: 6,
                  spacingDp: 6,
                  background: "SURFACE_VARIANT",
                  cornerRadiusDp: 10,
                  children: [
                    { type: "text", text: o.id + " " + o.item, style: "CAPTION", bold: true, weight: 1, maxLines: 1 },
                    { type: "text", text: "x" + o.qty + " · " + o.total, style: "MONO", color: "PRIMARY", maxLines: 1 }
                  ]
                });
              }

              var children = [
                {
                  type: "row",
                  fillMaxWidth: true,
                  spacingDp: 6,
                  children: [
                    { type: "icon", name: "shopping", tint: "PRIMARY", sizeDp: 18 },
                    { type: "text", text: "Store Orders", style: "HEADLINE", bold: true, weight: 1 },
                    { type: "badge", text: orders.length + " orders", background: "SECONDARY_CONTAINER", textColor: "ON_SECONDARY_CONTAINER" }
                  ]
                }
              ];

              if (lastA) {
                children.push({
                  type: "row",
                  fillMaxWidth: true,
                  paddingDp: 6,
                  spacingDp: 6,
                  background: "PRIMARY_CONTAINER",
                  cornerRadiusDp: 10,
                  children: [
                    { type: "text", text: lastA, style: "CAPTION", color: "ON_PRIMARY_CONTAINER", weight: 1, maxLines: 2 },
                    { type: "button", label: "×", actionId: "clear_answer", style: "GHOST", minHeightDp: 32 }
                  ]
                });
              }

              children.push({ type: "scroll_list", items: items, spacingDp: 4, emptyText: "No orders found", weight: 1 });
              children.push({
                type: "text_input_trigger",
                placeholder: "Ask about orders (e.g. What sold best?)",
                actionId: "ask_orders",
                submitLabel: "Ask"
              });

              return {
                type: "column",
                paddingDp: 12,
                spacingDp: 6,
                background: "SURFACE",
                cornerRadiusDp: 16,
                fillMaxSize: true,
                children: children
              };
            }
        """.trimIndent()
    )

    fun pickleballScoreboard(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "pickleball-scoreboard",
            name = "Pickleball Scoreboard",
            version = 1,
            description = "Retro local scoreboard tracking wins and losses with zero AI or network usage.",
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
              if (actionId === "add_win") {
                ctx.state.set("wins", wins + 1);
              } else if (actionId === "add_loss") {
                ctx.state.set("losses", losses + 1);
              } else if (actionId === "reset") {
                ctx.state.set("wins", 0);
                ctx.state.set("losses", 0);
              }
            }

            function render(ctx) {
              var wins = ctx.state.get("wins", 4);
              var losses = ctx.state.get("losses", 2);
              var total = wins + losses;
              var ratio = total > 0 ? (wins / total) : 0;
              var team = ctx.settings.teamName || "My Season";

              return {
                type: "column",
                paddingDp: 12,
                spacingDp: 8,
                background: "SURFACE",
                cornerRadiusDp: 16,
                fillMaxSize: true,
                children: [
                  {
                    type: "row",
                    fillMaxWidth: true,
                    spacingDp: 6,
                    children: [
                      { type: "icon", name: "trophy", tint: "WARNING", sizeDp: 18 },
                      { type: "text", text: "PICKLEBALL · " + team, style: "CAPTION", bold: true, color: "ON_SURFACE_MUTED", weight: 1, maxLines: 1 }
                    ]
                  },
                  {
                    type: "row",
                    fillMaxWidth: true,
                    spacingDp: 8,
                    children: [
                      {
                        type: "column",
                        paddingDp: 8,
                        background: "PRIMARY_CONTAINER",
                        cornerRadiusDp: 12,
                        horizontalAlign: "CENTER",
                        weight: 1,
                        children: [
                          { type: "text", text: String(wins), style: "DISPLAY", bold: true, color: "ON_PRIMARY_CONTAINER" },
                          { type: "text", text: "WINS", style: "CAPTION", color: "ON_PRIMARY_CONTAINER" }
                        ]
                      },
                      {
                        type: "column",
                        paddingDp: 8,
                        background: "SURFACE_VARIANT",
                        cornerRadiusDp: 12,
                        horizontalAlign: "CENTER",
                        weight: 1,
                        children: [
                          { type: "text", text: String(losses), style: "DISPLAY", bold: true, color: "ON_SURFACE" },
                          { type: "text", text: "LOSSES", style: "CAPTION", color: "ON_SURFACE_MUTED" }
                        ]
                      }
                    ]
                  },
                  { type: "progress", progress: ratio, color: "SUCCESS", trackColor: "SURFACE_VARIANT" },
                  {
                    type: "row",
                    fillMaxWidth: true,
                    spacingDp: 6,
                    children: [
                      { type: "button", label: "+ Win", actionId: "add_win", style: "PRIMARY", minHeightDp: 36, weight: 1 },
                      { type: "button", label: "+ Loss", actionId: "add_loss", style: "SECONDARY", minHeightDp: 36, weight: 1 },
                      { type: "button", label: "Reset", actionId: "reset", style: "GHOST", minHeightDp: 36 }
                    ]
                  }
                ]
              };
            }
        """.trimIndent()
    )

    fun waterTracker(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "water-tracker",
            name = "Water Tracker",
            version = 1,
            description = "One-tap hydration tracker with post-creation goal & unit (ml/oz) settings.",
            supportedSizes = listOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.LARGE),
            refreshIntervalMinutes = 60,
            settingsSchema = listOf(
                SettingDefinition("dailyGoal", "Daily Goal", SettingType.NUMBER, "2000"),
                SettingDefinition("unit", "Unit", SettingType.CHOICE, "ml", listOf("ml", "oz"))
            ),
            themeMode = WidgetThemeMode.DYNAMIC
        ),
        scriptJs = """
            function onAction(actionId, payload, ctx) {
              var unit = ctx.settings.unit || "ml";
              var step = unit === "oz" ? 8 : 250;
              var current = ctx.state.get("intake", 0);
              if (actionId === "add") {
                ctx.state.set("intake", current + step);
              } else if (actionId === "sub") {
                ctx.state.set("intake", Math.max(0, current - step));
              } else if (actionId === "reset") {
                ctx.state.set("intake", 0);
              }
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

              return {
                type: "column",
                paddingDp: 12,
                spacingDp: 8,
                background: "SURFACE",
                cornerRadiusDp: 16,
                fillMaxSize: true,
                children: [
                  {
                    type: "row",
                    fillMaxWidth: true,
                    spacingDp: 6,
                    children: [
                      { type: "icon", name: "water", tint: "PRIMARY", sizeDp: 18 },
                      { type: "text", text: "Hydration", style: "HEADLINE", bold: true, weight: 1 },
                      { type: "badge", text: pct + "%", background: "PRIMARY_CONTAINER", textColor: "ON_PRIMARY_CONTAINER" }
                    ]
                  },
                  { type: "text", text: intake + " / " + goal + " " + unit, style: "TITLE", bold: true },
                  { type: "progress", progress: progress, color: "PRIMARY", trackColor: "SURFACE_VARIANT" },
                  { type: "spacer", weight: 1 },
                  {
                    type: "row",
                    fillMaxWidth: true,
                    spacingDp: 6,
                    children: [
                      { type: "button", label: "+" + step + unit, actionId: "add", style: "PRIMARY", minHeightDp: 36, weight: 1 },
                      { type: "button", label: "-" + step, actionId: "sub", style: "SECONDARY", minHeightDp: 36 }
                    ]
                  }
                ]
              };
            }
        """.trimIndent()
    )

    fun antigravityMissionControl(): WidgetBundle = WidgetBundle(
        manifest = WidgetManifest(
            id = "antigravity-mission-control",
            name = "Agent Mission Control",
            version = 1,
            description = "Antigravity-native developer widget: track remote coding agents, switch tabs, and jump straight to approvals.",
            supportedSizes = listOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            refreshIntervalMinutes = 15,
            connectors = listOf("antigravity_agents"),
            permissions = listOf(
                WidgetPermission.CONNECTOR_READ,
                WidgetPermission.BACKGROUND_REFRESH
            ),
            themeMode = WidgetThemeMode.DYNAMIC
        ),
        scriptJs = """
            function onAction(actionId, payload, ctx) {
              if (actionId === "select_tab" && payload) {
                ctx.state.set("tab", payload);
              } else if (actionId === "open_run" && payload) {
                ctx.openUrl("antigravity-widget://open/" + payload);
              }
            }

            function render(ctx) {
              var tab = ctx.state.get("tab", "needs_you");
              var data = ctx.connector.call("antigravity_agents", "list_runs", {}, false);
              var runs = (data && data.runs) ? data.runs : [];
              var filtered = [];
              for (var i = 0; i < runs.length; i++) {
                if (tab === "all" || runs[i].status === "NEEDS_APPROVAL") {
                  filtered.push(runs[i]);
                }
              }

              var items = [];
              for (var j = 0; j < filtered.length; j++) {
                var r = filtered[j];
                var badgeBg = r.status === "NEEDS_APPROVAL" ? "WARNING" : (r.status === "DONE" ? "SUCCESS" : "PRIMARY_CONTAINER");
                items.push({
                  type: "row",
                  fillMaxWidth: true,
                  paddingDp: 6,
                  spacingDp: 6,
                  background: "SURFACE_VARIANT",
                  cornerRadiusDp: 10,
                  children: [
                    {
                      type: "column",
                      spacingDp: 2,
                      weight: 1,
                      children: [
                        { type: "text", text: r.repo + " · " + r.title, style: "CAPTION", bold: true, maxLines: 1 },
                        { type: "text", text: r.detail, style: "CAPTION", color: "ON_SURFACE_MUTED", maxLines: 1 }
                      ]
                    },
                    { type: "badge", text: r.status === "NEEDS_APPROVAL" ? "Needs You" : r.status, background: badgeBg, textColor: "ON_PRIMARY" }
                  ]
                });
              }

              return {
                type: "column",
                paddingDp: 12,
                spacingDp: 6,
                background: "SURFACE",
                cornerRadiusDp: 16,
                fillMaxSize: true,
                children: [
                  {
                    type: "row",
                    fillMaxWidth: true,
                    spacingDp: 6,
                    children: [
                      { type: "icon", name: "robot", tint: "PRIMARY", sizeDp: 18 },
                      { type: "text", text: "Antigravity Agents", style: "HEADLINE", bold: true, weight: 1 },
                      { type: "badge", text: (data ? data.needsYouCount : 0) + " pending", background: "PRIMARY_CONTAINER", textColor: "ON_PRIMARY_CONTAINER" }
                    ]
                  },
                  {
                    type: "tab_bar",
                    selectedId: tab,
                    actionId: "select_tab",
                    tabs: [
                      { id: "needs_you", label: "Needs You" },
                      { id: "all", label: "All Runs" }
                    ]
                  },
                  { type: "scroll_list", items: items, spacingDp: 4, emptyText: "All agents clear!", weight: 1 }
                ]
              };
            }
        """.trimIndent()
    )
}
