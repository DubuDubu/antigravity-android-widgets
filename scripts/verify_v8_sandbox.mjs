#!/usr/bin/env node
/**
 * V8 Sandbox Cross-Verification Suite
 *
 * Android's `androidx.javascriptengine` executes widget.js inside V8 (Android System WebView).
 * This verifier extracts every real `scriptJs` from `WidgetTemplates.kt`, executes it inside a
 * zero-DOM / zero-Node V8 `vm.Context` with strict timeout, validates:
 *  1. Zero DOM/Node globals leakage
 *  2. Infinite-loop termination within timeout
 *  3. All 6 widgets render valid WidgetNode ASTs across Small/Medium/Large
 *  4. Interactive `onAction(...)` state transitions, settings updates, and AI bridge round-trips
 */
import fs from "node:fs";
import path from "node:path";
import vm from "node:vm";
import assert from "node:assert/strict";

const templatesPath = path.resolve(
  "app/src/main/java/com/antigravity/widgets/data/WidgetTemplates.kt"
);
const ktSource = fs.readFileSync(templatesPath, "utf8");

// Extract (id, scriptJs) pairs directly from WidgetTemplates.kt so V8 tests the exact Kotlin source
const widgetBlocks = [...ktSource.matchAll(/id\s*=\s*"([^"]+)"[\s\S]*?scriptJs\s*=\s*"""([\s\S]*?)"""\.trimIndent\(\)/g)];
assert.equal(widgetBlocks.length, 6, `Expected 6 widget templates, found ${widgetBlocks.length}`);

const MOCK_CONNECTORS = {
  google_calendar: {
    title: "Q1 Mobile Architecture Review",
    startsInMinutes: 24,
    startTime: "14:30",
    location: "Google Meet",
    joinUrl: "https://meet.google.com/abc-defg-hij",
    notes: [
      "Confirm Glance + RemoteCompose rollout",
      "Review 64KB state & 30/day AI quota caps",
      "Sign off Play Store dynamic JS policy review"
    ]
  },
  google_sheets: {
    sheetName: "Store Orders (Dec 2026)",
    orders: [
      { id: "#4821", item: "Pour-Over Dripper", qty: 3, total: "$126", status: "Shipped" },
      { id: "#4822", item: "Ethiopian Beans 500g", qty: 5, total: "$110", status: "Packing" },
      { id: "#4823", item: "Gooseneck Kettle", qty: 2, total: "$198", status: "Pending" },
      { id: "#4824", item: "Precision Scale", qty: 4, total: "$240", status: "Shipped" },
      { id: "#4825", item: "Paper Filters (100ct)", qty: 9, total: "$72", status: "Delivered" }
    ]
  },
  antigravity_agents: {
    activeCount: 2,
    needsYouCount: 1,
    runs: [
      { id: "run-101", repo: "android-widgets", title: "Implement Glance dynamic renderer", status: "NEEDS_APPROVAL", detail: "Ready to run ./gradlew assembleDebug" },
      { id: "run-102", repo: "core-api", title: "Optimize quota rate limiter", status: "RUNNING", detail: "Step 4/6: Running integration suite" },
      { id: "run-103", repo: "docs-site", title: "Update Android SDK guide", status: "DONE", detail: "PR #842 opened & checks green" }
    ]
  }
};

function runInV8Sandbox(scriptJs, inputCtx, actionId = null, actionPayload = null, resolvedEffects = {}, timeoutMs = 1000) {
  const wrapped = `(function() {
    "use strict";
    var __inputCtx = ${JSON.stringify(inputCtx)};
    var __resolved = ${JSON.stringify(resolvedEffects)};
    var __actionId = ${JSON.stringify(actionId)};
    var __actionPayload = ${JSON.stringify(actionPayload)};
    var __effects = [];
    var __state = __inputCtx.state || {};
    var __stateChanged = false;
    var __openUrl = null;
    function __clone(obj) { return JSON.parse(JSON.stringify(obj)); }
    function __enqueue(effect) {
      if (Object.prototype.hasOwnProperty.call(__resolved, effect.key)) return __resolved[effect.key];
      __effects.push(effect);
      return null;
    }
    var ctx = {
      widgetId: __inputCtx.widgetId,
      size: __inputCtx.size,
      widthDp: __inputCtx.widthDp,
      heightDp: __inputCtx.heightDp,
      themeMode: __inputCtx.themeMode,
      isDark: __inputCtx.isDark,
      nowEpochMs: __inputCtx.nowEpochMs,
      settings: __inputCtx.settings || {},
      state: {
        get: function(key, fallback) {
          if (typeof key === "undefined") return __clone(__state);
          return Object.prototype.hasOwnProperty.call(__state, key) ? __state[key] : fallback;
        },
        set: function(keyOrObj, value) {
          if (typeof keyOrObj === "string") __state[keyOrObj] = value;
          else if (keyOrObj && typeof keyOrObj === "object") __state = __clone(keyOrObj);
          __stateChanged = true;
        }
      },
      ai: { ask: function(prompt) { var p = String(prompt || ""); return __enqueue({ type: "ai.ask", key: "ai:" + p, prompt: p }); } },
      http: { fetch: function(url) { var u = String(url || ""); return __enqueue({ type: "http.fetch", key: "http:" + u, url: u }); } },
      connector: {
        call: function(connector, action, params, isWrite) {
          var c = String(connector || "");
          var a = String(action || "");
          var pObj = (params && typeof params === "object") ? params : {};
          return __enqueue({ type: "connector.call", key: "conn:" + c + ":" + a + ":" + JSON.stringify(pObj), connector: c, action: a, params: pObj, isWrite: Boolean(isWrite) });
        }
      },
      openUrl: function(url) { __openUrl = String(url || ""); }
    };
    ${scriptJs}
    if (__actionId !== null && typeof onAction === "function") onAction(__actionId, __actionPayload, ctx);
    var ui = render(ctx);
    return JSON.stringify({ ui: ui, state: __stateChanged ? __state : null, openUrl: __openUrl, effects: __effects, error: null });
  })();`;

  // Empty V8 sandbox context: NO process, NO require, NO window, NO document, NO fetch!
  const sandbox = vm.createContext(Object.create(null));
  const script = new vm.Script(wrapped, { filename: "widget.js" });
  const raw = script.runInContext(sandbox, { timeout: timeoutMs });
  return JSON.parse(raw);
}

function executeWithBridge(scriptJs, inputCtx, actionId = null, actionPayload = null) {
  let resolved = {};
  let currentState = inputCtx.state || {};
  let out = null;
  for (let round = 0; round < 3; round++) {
    out = runInV8Sandbox(
      scriptJs,
      { ...inputCtx, state: currentState },
      round === 0 ? actionId : null,
      round === 0 ? actionPayload : null,
      resolved
    );
    if (out.state !== null) currentState = out.state;
    if (!out.effects || out.effects.length === 0) break;
    for (const eff of out.effects) {
      if (eff.type === "connector.call") {
        resolved[eff.key] = MOCK_CONNECTORS[eff.connector] || { ok: true };
      } else if (eff.type === "ai.ask") {
        resolved[eff.key] = {
          text: eff.prompt.includes("Store orders")
            ? "Top seller: Paper Filters (9 units); highest revenue: Precision Scale ($240)."
            : "Focus on Glance quota limits and Play policy sign-off before the 14:30 review."
        };
      }
    }
  }
  return out;
}

// 1. Verify sandbox isolation (no process/require/window/document) & infinite loop termination
let timedOut = false;
try {
  runInV8Sandbox("function render() { while(true){} }", { widgetId: "loop", size: "SMALL" }, null, null, {}, 100);
} catch (err) {
  timedOut = String(err.message).includes("timed out");
}
assert.equal(timedOut, true, "V8 sandbox must terminate infinite loops cleanly");

const leakCheck = runInV8Sandbox(
  `function render() {
     return { type: "text", text: JSON.stringify({
       hasWindow: typeof window !== "undefined",
       hasDocument: typeof document !== "undefined",
       hasProcess: typeof process !== "undefined",
       hasRequire: typeof require !== "undefined",
       hasFetch: typeof fetch !== "undefined"
     }) };
   }`,
  { widgetId: "leak", size: "SMALL" }
);
const globals = JSON.parse(leakCheck.ui.text);
assert.deepEqual(globals, {
  hasWindow: false,
  hasDocument: false,
  hasProcess: false,
  hasRequire: false,
  hasFetch: false
});

// 2. Execute all 6 widgets across sizes & verify real V8 output
const results = {};
const byId = Object.fromEntries(widgetBlocks.map((m) => [m[1], m[2]]));

for (const [id, scriptJs] of Object.entries(byId)) {
  const sizes = id === "store-orders" || id === "antigravity-mission-control"
    ? ["MEDIUM", "LARGE"]
    : ["SMALL", "MEDIUM", "LARGE"];

  results[id] = {};
  for (const size of sizes) {
    const out = executeWithBridge(scriptJs, {
      widgetId: id,
      size,
      widthDp: size === "SMALL" ? 155 : 320,
      heightDp: size === "LARGE" ? 330 : 155,
      themeMode: "DYNAMIC",
      isDark: false,
      nowEpochMs: 1798260500000,
      state: {},
      settings: {}
    });
    assert.equal(out.error, null, `V8 render error in ${id} (${size}): ${out.error}`);
    assert.equal(out.ui.type, "column", `Root AST of ${id} should be column`);
    results[id][size] = out.ui;
  }
}

// 3. Verify interactive action flows in V8
const storeAsked = executeWithBridge(
  byId["store-orders"],
  { widgetId: "store-orders", size: "LARGE", widthDp: 320, heightDp: 330, themeMode: "DYNAMIC", isDark: false, nowEpochMs: 1798260500000, state: {}, settings: {} },
  "ask_orders",
  "What sold best?"
);
assert.ok(JSON.stringify(storeAsked.ui).includes("Paper Filters"), "Store Orders V8 AI ask failed");

const waterOz = executeWithBridge(
  byId["water-tracker"],
  { widgetId: "water-tracker", size: "MEDIUM", widthDp: 320, heightDp: 155, themeMode: "DYNAMIC", isDark: false, nowEpochMs: 1798260500000, state: {}, settings: { unit: "oz", dailyGoal: "64" } },
  "add",
  ""
);
assert.ok(JSON.stringify(waterOz.ui).includes("8 / 64 oz"), "Water Tracker V8 oz setting failed");

console.log(JSON.stringify({
  engine: `Node.js V8 ${process.versions.v8}`,
  widgetsVerified: Object.keys(byId).length,
  sandboxIsolationPassed: true,
  infiniteLoopTimeoutPassed: true,
  interactiveFlowsPassed: true,
  snapshots: results
}, null, 2));
