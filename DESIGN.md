# Automate Tasks — Carbon Architecture & Emil Kowalski UI Design Specification

## 1. Lightweight Engineering Mandate
- **Target**: Ultra-lightweight local-first Android automation runtime (`minSdk = 26`, `targetSdk = 36`, `compileSdk = 37`).
- **Zero Dependency Bloat**:
  - Allowed libraries ONLY: `androidx.core:core-ktx`, `androidx.lifecycle:*`, `androidx.activity:activity-compose`, `kotlinx-coroutines-android`, and `androidx.compose.{ui,material3}` via Compose BOM.
  - Forbidden libraries: Retrofit, OkHttp, Ktor, Room, Hilt, Gson, Jackson, AppCompat, Material-Icons-Extended, Navigation3.
  - JSON: Built-in `org.json.JSONObject` / `org.json.JSONArray`.
  - Networking: Built-in `java.net.HttpURLConnection` (outbound HTTP & AI endpoints) and `java.net.ServerSocket` on coroutines (opt-in local inbound webhook server on `127.0.0.1:8765`).
  - Storage: Thread-safe atomic JSON file persistence in `context.filesDir`.
  - Icons: Pure Kotlin `ImageVector.Builder` vector icons (`autoMirrored = true` for directional icons). Zero bitmap assets.
  - Shrinking: R8 `isMinifyEnabled = true` and `isShrinkResources = true` enabled for release builds.

## 2. Package & Module Contracts (`com.automatetasks.app`)

### 2.1 `core` Package
- `core.model`:
  - `BlockCategory`: `TIME_CALENDAR`, `LOCATION_PROXIMITY`, `CONNECTIVITY`, `DEVICE_SENSORS`, `APPS_UI`, `CALLS_MESSAGING`, `WEBHOOKS_MANUAL`, `FLOW_CONTROL`, `SYSTEM_SETTINGS`, `NOTIFICATIONS_DIALOGS`, `FILES_CLOUD`, `MEDIA_CAMERA`, `WEB_JSON_SHELL`, `AI_STEPS`, `PLUGINS`
  - `PowerTier`: `TIER_1_ZERO`, `TIER_2_LOW`, `TIER_3_HIGH`
  - `PrivilegeLevel`: `STANDARD_SANDBOX`, `ACCESSIBILITY_SERVICE`, `WRITE_SECURE_SETTINGS`, `SHIZUKU_ADB_SHELL`, `SUPERUSER_ROOT`
  - `CollisionPolicy`: `ABORT_NEW`, `ABORT_EXISTING`, `RUN_BOTH_TOGETHER`
  - `ActionGroup`: `NORMAL`, `SPEECH`, `JAVASCRIPT`, `FIX`, `VOICE`, `PROXY`, `PROXY_SCENE`
  - `LogicOperator`: `AND`, `OR`, `XOR`, `NOT`
  - `NodeKind`: `TRIGGER`, `CONDITION`, `ACTION`, `FORK`, `JOIN`, `LOOP`, `PLUGIN`, `AI_STEP`
  - `CanvasPosition(val x: Float, val y: Float)`
  - `RuleMetadata(val title: String, val description: String = "", val folderTag: String = "General", val isEnabled: Boolean = true, val collisionPolicy: CollisionPolicy = CollisionPolicy.ABORT_NEW, val lastTriggeredEpochMs: Long = 0L, val createdLocale: String = "en")`
  - `TriggerSpec(val id: String, val blockTypeKey: String, val parameters: Map<String, String> = emptyMap(), val position: CanvasPosition = CanvasPosition(64f, 80f))`
  - `ConstraintSpec(val id: String, val blockTypeKey: String, val operator: LogicOperator = LogicOperator.AND, val negated: Boolean = false, val powerTier: PowerTier = PowerTier.TIER_1_ZERO, val parameters: Map<String, String> = emptyMap(), val position: CanvasPosition = CanvasPosition(64f, 220f))`
  - `DagEdge(val fromNodeId: String, val toNodeId: String, val branchLabel: String = "next")` (`"next"`, `"true"`, `"false"`, `"fork"`, `"loop"`, `"error"`)
  - `DagNode(val id: String, val kind: NodeKind, val blockTypeKey: String, val parameters: Map<String, String> = emptyMap(), val restoreOnDeactivate: Boolean = false, val continueOnError: Boolean = false, val actionGroup: ActionGroup = ActionGroup.NORMAL, val position: CanvasPosition = CanvasPosition(340f, 140f))`
  - `RootDAGNode(val entryNodeIds: List<String>, val nodes: List<DagNode>, val edges: List<DagEdge>)`
  - `AutomationRuleAST(val ruleId: String, val metadata: RuleMetadata, val triggers: List<TriggerSpec>, val constraints: List<ConstraintSpec>, val executionGraph: RootDAGNode)`
  - `AstJsonCodec`: Lossless `toJson(rule)` / `fromJson(json)` / `listToJson(rules)` / `listFromJson(json)`.
  - **Cross-Language Portability**: App triggers/actions ALWAYS store Android `packageName` (e.g., `com.whatsapp`) in `parameters["packageName"]`, resolving localized display names dynamically via `PackageManager`.
- `core.registry.BlockRegistry`:
  - Provides **415+ canonical `BlockDefinition` entries** spanning all 15 `BlockCategory` values (Automate 410+ parity + MacroDroid Data SMS/Transcribe Audio + Flowroid Inbound Webhooks/AI Steps + Tasker/Locale Plugins).
- `core.projection.RuleSyncController`:
  - Bidirectional lossless projection between `FlowchartProjection` (full directed graph with coordinates & wires) and `LinearCardProjection` (`When` triggers [OR], `Only If` constraints [AND/OR/XOR/NOT], `Then` items with `SimpleActionItem` and `CollapsibleBranchBlock` for `FORK`/`LOOP`/multi-branch subgraphs), plus undo/redo stack.
- `core.variable.ScopedVariableEngine`:
  - `VariableScope`: `STEP_LOCAL` (Blue pill), `RULE_LIFECYCLE` (Green pill), `GLOBAL_PERSISTENT` (Purple pill), `SYSTEM_READONLY` (Gray pill).
  - `AutomationVariable<T>` sealed hierarchy (`StringVariable`, `IntegerVariable`, `BooleanVariable`, `JsonObjectVariable`).
  - Native dot & bracket JSON path resolution (`payload.items[0].title`) and `{{var.path}}` interpolation.
- `core.state.StateSnapshotManager`:
  - Explicit `restoreOnDeactivate: Boolean = false` differential tracking (`baselineValue` -> `targetValue`), multi-rule priority contention (most recently activated active rule holds setting until all holders deactivate), exposed as `StateFlow<List<StateDifferentialEntry>>`.
- `core.storage.AutomationRepository`:
  - Atomic JSON persistence for rules, persistent global variables, and app preferences (locale, AI provider settings, webhook port/auth).

### 2.2 `runtime` Package
- `runtime.engine.ContextEvaluator`: Sorts constraints by `PowerTier` (`TIER_1_ZERO` -> `TIER_2_LOW` -> `TIER_3_HIGH`), short-circuiting immediately on Tier 1 failure before touching high-draw sensors.
- `runtime.engine.FiberScheduler` & `ExecutionInspector`: Coroutine fiber scheduler supporting `FORK`/`JOIN`, `LOOP` (with max-iteration safety), `CollisionPolicy`, per-`ActionGroup` `Mutex` locks, single-block `testSingleNode`, and real-time `TraceEvent` + `activeNodeIds` `StateFlow` streaming.
- `runtime.privilege.PrivilegeManager` & `PermissionHealthMonitor`: Shizuku-first UID 2000 shell probe (via reflection/binder check + stdout refusal validation), Root UID 0, `WRITE_SECURE_SETTINGS`, strictly opt-in Accessibility Service, Battery Optimization & App Standby Bucket checks, Android 13+ Restricted Settings unlock guide, and Android 16 Advanced Protection graceful degradation.
- `runtime.plugin`: Layer 1 `LegacyPluginHost` (Locale/Tasker `EDIT_SETTING`/`EDIT_CONDITION`/`ACTION_EDIT_EVENT`, 25 KB `EXTRA_BUNDLE` limit, `VARIABLE_REPLACE_KEYS` interpolation, `IntentServiceParallel` check, KeyStore `HmacSHA256` signing) + Layer 2 `IReactivePluginService.aidl` + `ReactivePluginBridge` (`callbackFlow`).
- `runtime.webhook.LocalWebhookServer`: Opt-in coroutine `ServerSocket` on `127.0.0.1:8765`, authenticating `POST /webhook/{ruleId}` and injecting JSON body into `RULE_LIFECYCLE` `JsonObjectVariable`.
- `runtime.ai.AiProviderRouter`: Supports `ON_DEVICE_NANO` (100% offline deterministic NL & Tasker XML compiler), `LOCAL_HOSTED` (Ollama / LM Studio / OpenAI-compatible LAN URL), and `CLOUD_GEMINI` (`gemini-4-carbon` for complex Goal-to-AST / Recipe Translation thinking, and `gemini-4-hydrogen` for fast lightweight in-flow AI steps). Strictly decoupled from `OptInAccessibilityService` per Google Play policy.
- `runtime.service`: `AutomationForegroundService`, `EventCaptureManager`, `SystemEventReceiver`, `OptInAccessibilityService`, `AutomationQuickTileService`.

### 2.3 `i18n` & `templates` Packages
- Full XML string externalization for `en` (`values`), `de` (`values-de`), `ar` (`values-ar`, RTL), and `he` (`values-iw` + `values-he`, RTL), plus `res/xml/locales_config.xml`.
- `LocaleController`: Per-app language switching via Android 13+ `LocaleManager` and lightweight `Configuration` wrapper fallback on API 26–32 (zero AppCompat bloat).
- `BidiTextIsolator`: Unicode Bidirectional Isolate (`\u2066...\u2069` / `BidiFormatter`) around package names (`com.whatsapp`), URLs, JSON paths, and timestamps inside RTL sentences.
- `StarterTemplatesCatalog`: 56 curated cross-locale `AutomationRuleAST` starter templates across 7 categories using canonical package names, localized metadata (`en`, `de`, `ar`, `he`), and permission/placeholder checklists.

## 3. Emil Kowalski UI & Motion Craft Rules (Jetpack Compose)
Every UI screen and component MUST follow Emil Kowalski's Design Engineering rules (`emil-design-eng`, `apple-design`, `animate-expo`, `gestures`, `ui-cheatsheet`):

1. **Frequency Gate (Know What NOT to Animate)**:
   - Peer tab switches (`Rules`, `Templates`, `Trace`, `Health`) switch **instantly with zero sliding animation** (`tabs are peers, not hierarchy`).
   - Flowchart <-> Linear Card toggle uses a fast `160ms` `EmilEaseOut` opacity crossfade (no sluggish slide).
2. **Custom Curves & Springs (`ui/design/EmilMotion.kt`) — Never `EaseIn`**:
   - `EmilEaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)` for entrances, exits, popovers, chips (`120–220ms`). Asymmetric timing: exits are faster (`150ms`) than entrances (`210ms`).
   - `EmilEaseInOut = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)` for on-screen morphing.
   - `EmilSheetCurve = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)` for modal bottom sheets (`BlockPickerSheet`, `AiFlowAssistantModal`).
   - Critically damped spring (`dampingRatio = 1.0f`, no bounce) for standard interruptible UI transitions; slight bounce (`dampingRatio = 0.8f`) ONLY after momentum drag release.
   - **Never `scale(0f)`**: Entering dialogs, popovers, and toast banners start at `scale = 0.95f` + `alpha = 0f`.
3. **Press Feedback & Compositor Performance (`Modifier.emilPressable`)**:
   - Instant feedback on pointer-down (`collectIsPressedAsState()`): animate `scaleX` and `scaleY` to `0.97f` in `120ms` (`EmilEaseOut`) strictly inside `Modifier.graphicsLayer { ... }` so it runs on the GPU RenderNode without re-running Compose layout!
   - Minimum `48.dp` touch targets on all icon actions and node Test buttons.
   - **Asymmetric Hold-to-Delete**: Deleting a rule uses a press-and-hold `1500ms LinearEasing` clip-fill progress bar that snaps back in `160ms EmilEaseOut` if released early (agency & forgiveness without annoying confirmation popups).
4. **1:1 Direct Manipulation & Selective RTL Geometry**:
   - **Track Phase vs. Release Phase**: On `FlowchartCanvas`, dragging a block or panning tracks the finger 1:1 immediately (`graphicsLayer` / canvas offset, zero spring lag during drag), applying progressive `rubberband(overshoot, dimension, 0.55f)` resistance at canvas edges.
   - **Selective RTL**: Wrap `FlowchartCanvas` graph space in `CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr)` so `(x, y)` node layout, ports, and Bezier routing wires remain direction-invariant across locales, while restoring the user's `LocalLayoutDirection` inside each node card so Arabic and Hebrew text aligns naturally RTL! All other screens and `LinearCardEditor` mirror naturally in RTL.
   - **Semantic Haptics**: Trigger one light haptic tick (`HapticFeedbackType.TextHandleMove` / `LongPress`) on the exact frame a rule toggles, a wire connects, or hold-to-delete completes — never per frame.
5. **Typography, Tabular Numerals & Resilient Surfaces**:
   - Apply `fontFeatureSettings = "tnum"` (`tabular-nums`) on all counters, execution ms badges, battery/telemetry readings, state differential baselines/targets, and timestamps so numbers never jitter when changing.
   - Tight negative letter-spacing (`-0.02.em`) on large display titles; generous line-height for Arabic/Hebrew scripts; smart relative timestamps that switch to absolute dates after 7 days.
   - Semi-transparent hairline borders (`colorScheme.outlineVariant.copy(alpha = 0.35f)`) and subtle tonal elevation instead of heavy 1dp solid borders; single-line `TextOverflow.Ellipsis` + non-shrinking status pills so worst-case German or RTL strings never clip or squish badges.
   - **Reduced Motion**: Respect `ValueAnimator.areAnimatorsEnabled()` — when disabled, bypass scale/translation motion and use gentle opacity fades.
