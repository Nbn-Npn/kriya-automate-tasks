# Development Log — Kriya: Automate Tasks

## Project Overview
- **App Name**: Kriya: Automate Tasks (`com.automatetasks.app`)
- **Platform**: Android (Jetpack Compose, Material 3, edge-to-edge)
- **Architecture**: Carbon-inspired deterministic graph & state differential engine executed on a lightweight Hydrogen runtime (no Room, Hilt, Retrofit, OkHttp, Gson, or AppCompat).
- **Locales**: `en`, `de`, `ar`, `he`, `iw` (with explicit BiDi isolation for technical identifiers and LTR graph coordinates).

---

## Chronological Engineering Log

### 1. Core Automation Engine & Lightweight Storage
- Implemented `AutomationRuleAST`, `ExecutionGraph`, `DagNode`, `DagEdge`, `TriggerSpec`, and `ConstraintSpec` in `core/model`.
- Built `RuleSyncController` for bidirectional projection between **Flowchart DAG** mode and **Linear Card** mode with full undo/redo history.
- Built `FiberScheduler` with fork/join synchronization, loop execution, collision policies, and `ExplicitStateDifferential` baseline capture/restore.
- Built `ScopedVariableEngine` supporting `SYSTEM`, `GLOBAL`, `RULE`, and `STEP` scopes with `{{variable}}` and JSONPath interpolation.
- Built `PowerAwareContextEvaluator` (3-tier power gating) and `LocalWebhookServer` for inbound HTTP triggers.
- Built `AutomationDatabaseHelper` (native `SQLiteOpenHelper`) + `AutomationRepository` (hybrid local SQLite + optional Firestore sync via `GoogleAuthManager` & `FirestoreSyncRepository`, degrading cleanly offline when `google-services.json` is absent).

### 2. Catalog, Templates, App Connectors & AI Compiler
- Populated `BlockRegistry` with 491+ automation blocks across 14 categories (`TIME_CALENDAR`, `CONNECTIVITY`, `LOCATION_PROXIMITY`, `DEVICE_SENSORS`, `SYSTEM_SETTINGS`, `APPS_UI`, `CALLS_MESSAGING`, `NOTIFICATIONS_DIALOGS`, `FILES_CLOUD`, `MEDIA_CAMERA`, `WEB_JSON_SHELL`, `AI_STEPS`, `FLOW_CONTROL`, `PLUGINS`).
- Populated `StarterTemplatesCatalog` with 56+ ready-to-use templates across categories plus Popular and Trending feeds.
- Added `AppConnectorRegistry` for downloadable third-party app plugins (Instagram, Slack, Discord, Telegram, Spotify, Notion, GitHub, Home Assistant, Hue, WhatsApp) with HMAC verification.
- Built `OfflineAiFlowCompiler` and `TaskerXmlTranslator` for natural-language flow generation and Tasker XML import.

### 3. UI & Motion System (Emil Kowalski Craft + IFTTT Flashcards)
- Applied Emil Kowalski physics & timing tokens (`emilPressable`, spring detents, reduced-motion support, `Museo Sans Rounded` variable typography).
- Redesigned Home (`HomeDashboardScreen`) with `Running` and `Saved` tabs, IFTTT-style flashcards, and a persistent floating Speed-Dial `+` FAB (AI Mode, Manual Mode, Import) across all primary tabs.
- Built `ExploreScreen` (Templates, Community with flow sharing/starring/copying, Plugins with search and category filters).
- Built `WidgetsScenesScreen` for home-screen pinned widgets and Tasker-style custom scenes.
- Built `ProfileScreen` with User Profile card (Name, Email, Free/Premium version badge), Login dialog (Google Sign-In + local/email profile), Theme & 5-language picker, Access Control & Safety settings, full-screen Execution Trace & Permissions pop-up dialogs, and legal/about sheets.

### 4. Flowchart Wire Control & LlamaLab Automate-Style Block Parameters
- **Wire Control Upgrade (`FlowchartCanvas`, `RuleSyncController`, `BlockConfigSheet`)**:
  - Enabled joining wires from Triggers, Constraints, or DAG nodes to any DAG node via:
    1. Dragging from an output port socket directly onto a target node.
    2. Tapping a node's **Link** button (or output port) and tapping **anywhere** on any target node card.
    3. Using the **Wires & Connections** manager inside `BlockConfigSheet` (**Join wire to node** chips, **Pick on Canvas**, branch label cycling `next`/`true`/`false`/`error`, and per-wire **Unplug**).
  - Enlarged `WireMidpointDeletePill` unplug/delete target (`36.dp`) and placed midpoint pills above cards in Z-order.
- **Block-Specific Parameters & Output Variables (`BlockHelpCatalog`, `BlockConfigSheet`, `WorkflowEditorScreen`)**:
  - Modeled per-block input parameters, discrete option chips (e.g., `proceed`: `When changed`/`Immediately`, `method`: `GET`/`POST`/`PUT`/`DELETE`/`PATCH`, `state`: `on`/`off`/`toggle`, `provider`: `balanced`/`gps`/`network`/`passive`, `priority`, `stream`, `operator`), and block-specific **Output Variables** (e.g., `responseStatus`/`responseBody` for HTTP, `latitude`/`longitude`/`accuracy` for Location, `notifTitle`/`notifText` for Notifications, `stdout`/`exitCode` for Shell) inspired by **Automate by LlamaLab**.
  - Exposed upstream block output variables dynamically as `{{step.*}}` variable pills in downstream blocks.

### 5. Branding & Iconography
- Renamed application to **Kriya: Automate Tasks** across all 5 locales.
- Updated adaptive launcher icon (`ic_launcher_background.xml`, `ic_launcher_foreground.xml`) to a blue-violet gradient squircle with upper-left radial glow, 60% white looping arrow ring, and white-to-ice-blue lightning bolt.

### 6. Firebase Provisioning, Account Auth & Community Cloud Sync
- Provisioned Firebase project `kriya-automate-tasks` with registered Android app `com.automatetasks.app`, debug SHA-1 fingerprint, generated `app/google-services.json` (Android + Web OAuth clients), Email/Password + Google Sign-In providers in `firebase.json`, and Cloud Firestore `(default)` database.
- Deployed updated `firestore.rules` validating owner-scoped `users/{userId}` profiles (`username`, `displayName`, `email`, `bio`, `tier`, `likedFlowIds`, `savedFlowIds`, `createdAtMs`, `updatedAtMs`), `users/{userId}` subcollections (`rules`, `widgets`, `scenes`), and public `community_flows/{flowId}` posts with constrained star/save engagement toggles.
- Expanded `GoogleAuthManager` (`signUpWithEmail`, `signInWithEmail`, `signInWithGoogle`) and `ProfileScreen` (`UserLoginDialog` with Sign In / Create Account toggle, username, bio, and Google Sign-In without developer config jargon).
- Wired `FirestoreSyncRepository` and `AutomationViewModel` so user profiles, saved rules/widgets/scenes, shared community flow posts, likes, and saved community flows sync automatically with Cloud Firestore while keeping local SQLite authoritative offline.
