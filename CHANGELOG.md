# Changelog — Kriya: Automate Tasks

All notable changes to **Kriya: Automate Tasks** are documented in this file.

## [1.1.0] — 2026-12-10
### Added
- **App Rebrand**: Renamed app to **Kriya: Automate Tasks** across `en`, `de`, `ar`, `he`, and `iw` string resources.
- **Custom Adaptive Launcher Icon**: Added sky-blue to indigo-violet gradient icon with radial glow, looping arrow ring, and gradient lightning bolt (`ic_launcher_background.xml`, `ic_launcher_foreground.xml`).
- **Node Wire Manager & Multi-Way Linking**:
  - Added **Link** button on every `DagNodeCanvasCard` and interactive output ports on `TriggerCanvasCard` and `ConstraintCanvasCard`.
  - Tapping any target node card while in Link mode immediately joins the wire.
  - Added **Wires & Connections** section in `BlockConfigSheet` showing incoming wires, outgoing wires, branch label cycling (`next` / `true` / `false` / `error`), per-wire **Unplug**, **Join wire to node** chips, and **Pick on Canvas**.
- **LlamaLab Automate-Style Block Parameters & Output Variables**:
  - Added `BlockHelpCatalog.defaultParametersFor`, `parameterOptionsFor`, and `outputVariablesFor` so every block category and core block has distinct input arguments, quick-select option chips, and typed output variables.
  - Exposed upstream block output variables as tappable `{{step.*}}` variable pills in downstream `BlockConfigSheet` editors.
- **Documentation**: Added `DEVELOPMENT_LOG.md` and `CHANGELOG.md`.
- **Firebase Project & Config**: Provisioned Firebase project `kriya-automate-tasks` (`app/google-services.json` with Android and Web OAuth clients, debug SHA-1 registered, Email/Password + Google Sign-In enabled, Cloud Firestore `(default)` database created and rules deployed).
- **Normal App Login, Profile & Community Cloud Sync**:
  - Added Email/Password + Username sign-up and sign-in alongside Google Sign-In in `GoogleAuthManager` and `ProfileScreen` (removing developer `google-services.json` hints from end-user UI).
  - Synced full user profiles (`username`, `displayName`, `email`, `bio`, `tier`, `likedFlowIds`, `savedFlowIds`), user rules/widgets/scenes, and `community_flows` posts, likes, and saves to Cloud Firestore via `FirestoreSyncRepository`.

### Fixed
- Fixed `DagNodeCanvasCard` body click in connect mode so tapping a target card connects the wire instead of opening the config sheet.
- Allowed `RuleSyncController.connectNodes` to connect Triggers and Constraints directly to any DAG node via `entryNodeIds`.
- Enlarged canvas wire midpoint delete/unplug buttons (`36.dp`) for reliable touch targeting.

## [1.0.0] — 2026-12-09
### Added
- Initial release of **Automate Tasks** with dual Flowchart + Linear Card workflow editor, 491+ blocks, 56+ templates, 10 app connectors, AI flow compiler, Tasker XML importer, Home flashcards, Running/Saved tabs, Community & Plugins explore tabs, Widgets & Scenes, hybrid SQLite + Firestore persistence, Google Sign-In + User Profile (Free/Premium), post-flow permission/parameter setup checklist, and 5-locale support.
- Fixed Profile `Sp`/`Em` `OutlinedTextField` crash, added `museo_sans_rounded.ttf`, and added full-screen pop-up dialogs for Execution Trace and Permissions/Access Control.
