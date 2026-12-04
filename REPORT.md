# Kage workbench redesign

> Release integration: the owner subsequently authorized merging PR #18 into dev and publishing **1.0.31 / code 32**, upgrading the installed 1.0.30 / code 31. The original review evidence below describes the version-30 redesign candidate. The release integration preserves all of it, plus dev’s updater and explicit dev-publication workflow. Final release evidence will be recorded separately. No main changes or signing changes are authorized.

## Scope and base

This redesign targets **dev**, the installed Kage line, `com.jarves.mh`, **1.0.29 / versionCode 30**. Work began from native-update PR head `dcf6e50873b81abac23f2281b4d4b1f4487331a8`. The final redesign was rebased onto updated dev **`0cfd9bd2d698b441b7f0d3561e3c28d57df56b0c`**, which includes the native updater/workflow integration and the owner's Settings wrapping and Terminal follow/pause changes. PR #18 targets dev only.

No version bump, release, tag, merge, signing change, updater change, runtime change, or migration of existing projects/settings is part of this PR. Build configuration and CI publishing gates are unchanged from that dev base. Test APKs belong to the validation workflow's temporary artifacts.

## Product additions

- **Overview** is the new landing destination. It shows the current conversation, changed-file and queued-follow-up counts, and entry points into projects and setup. Chat remains one tap away; history, archived chats, project management, Cloud PC, NEX and Activity remain in the drawer.
- **Project favorites, search and sorting** help larger workspaces. Stars are independent metadata; filtering matches all search words across name, description and language, and sorting offers recent activity or name. Removing a project does not rewrite any other project's metadata.
- **Prompt library** stores up to 100 personal prompts with editable titles and bodies. Three built-in starters help plan, review and debug. The composer’s Prompts action inserts a selected prompt into the current draft without sending it. Overview also offers copy, edit and confirmed delete.
- **Readiness** gathers actual local runtime, installed-agent and GitHub state with configuration links. It deliberately does not present local installation as proof of remote account health.
- **Terminal output search** filters completed commands and sanitized visible output, case-insensitively and literally. It leaves the underlying history, live process, input and interrupt actions intact.

Favorites/prompts live in `files/workbench/presentation.json`, with a versioned format, bounded inputs, atomic replacement, and refusal to overwrite corrupt/future data. The UI only updates after a successful save. Existing preferences, chat indexes, encrypted credentials, project files and runtime state are untouched. The existing backup format does not include this new optional presentation directory; copy prompts you need to keep outside this installation. In-place upgrade retains the directory.

## Design system

The app uses an indigo identity, slate surfaces, and mint success accents. Both themes explicitly define primary/secondary/tertiary containers and their foregrounds. Theme-aware semantic roles replace fixed dark-theme accents in legacy screens, including log and editor panels. Errors retain distinct text and color.

- **Type:** 30/38 sp primary headlines, 22/28 sp section titles, 16/24 and 14/20 sp body text, captions raised to at least 12 sp where previously hardcoded below that size. All remain `sp`, honoring Android font scale.
- **Spacing:** 4, 8, 12, 16, 24 and 32 dp rhythm; panels use 20 dp padding and 12 dp internal gaps.
- **Shape/elevation:** 20–24 dp outlined panels, rounded sheets, 12 dp icon wells. Low tonal elevation and explicit outlines separate nested content without heavy shadows.
- **Iconography:** Material icons and consistent tinted icon wells; decorative icons have no extra TalkBack announcement. Actions retain descriptions and text labels.
- **Motion:** brief 180–220 ms transitions and selected-state tint changes; new navigation and destination transitions respect the system animation setting. No new perpetual animation is introduced.
- **Adaptive behavior:** wrapping section chips, scrollable bottom navigation at large font sizes, vertically stacked primary project and Cloud PC machine actions, minimum button heights, wrapping project titles/descriptions, scrollable setup/dialog content, and a larger bounded composer. Existing keyboard/inset behavior is preserved.

## Screen-by-screen changes

| Existing surface | Redesign |
| --- | --- |
| App shell, drawer, root navigation | Overview destination; shared rounded navigation with readable labels, growing height and horizontal overflow; history/search/archive/project actions retained; Cloud PC remains in the drawer and readiness links. |
| Initial language selection | Rebuilt as a scrollable welcome panel and selectable language list with radio semantics, native/display names, selected state and full-width Continue. |
| Background permissions | Preparation hierarchy, semantic colors, readable captions, rounded permission/status panels and flexible action heights. Android grants remain explicit. |
| Device readiness / runtime setup / toolchains | Shared device and toolkit hero panels, consistent surface hierarchy and semantic accents, scalable action heights. Compatibility checks, stack choices, restore and agent choices remain. |
| Installation / startup / startup errors | Shared setup hierarchy and surfaces, readable status/log text, semantic foregrounds in both themes; real stage progress and retry/log access retained. |
| Provider choice / credentials / Claude subscription / Antigravity login | Shared connection hierarchy and panels, theme-aware accents and larger captions/actions. All provider, model, key and authentication paths retained. |
| Projects / new project / ZIP import / Git clone / GitHub picker | Workbench project hero, vertically stacked create actions, search, rounded cards, wrapping titles/descriptions and separated running status. Rename, delete/Undo, import, clone, templates and update prompts retained. |
| Workspace / chat / read-only history | More generous transcript rhythm; new chat greeting and task starters; quieter assistant panels and indigo user bubbles; larger composer; saved prompts inserted into the draft; larger attachment touch targets. Queue/steer, approvals, voice, context, skills, plugins, messages and read-only continuation remain. |
| Context meter / compaction / prompt commands / plans | Shared theme, typography, sheets and outlined panels. Context figures and compaction behavior remain unchanged. |
| Files / file actions / export selection | Dedicated workspace heading and outlined hierarchy, readable metadata, new global panel system. Tree expansion, selection, uploads, rename/delete, sharing and export retained. |
| File viewer / editor / Markdown | Theme-aware code/gutter/toolbar colors, wrapping filename, readable captions, consistent dialogs. Find, undo/redo, line navigation, editing and conflict handling retained. |
| Changes / file diffs / hunk feedback | Dedicated review heading, shared outlined panels and theme-aware addition/deletion colors. File/task Keep/Undo and snapshot-aware comments remain. |
| Terminal / quick terminal | Session/history toolbar and optional output filter; themed console panel and 48 dp command input; clearer type. Existing follow/pause, command history, helper keys, input, stop and interrupt retained. |
| Local web preview | Explicit connection label and consistent themed browser toolbar; all existing loopback and navigation restrictions retained. |
| Android dashboard / health / build output / logcat | Shared Build & run heading, outlined build/health panels, scrollable section strip, theme-aware logs and larger captions. Build/install/run/export, issue navigation, health fixes and logcat controls retained. |
| Agents / native-agent configuration / models / keys / updates | New coding-partner hierarchy, shared panels, semantic accents, readable captions and scalable actions. Agent installation, account/provider configuration, model discovery and updates retained. |
| Settings home | Workspace / Connection / Appearance sections reduce the initial wall of fields; stronger grouped section hierarchy and purposeful icons. Every prior setting remains reachable. |
| All settings / appearance / language / runtime / diagnostics / About | Shared settings hero, wrapping category selection, outlined nested sections, readable captions and flexible controls. Existing label wrapping retained. |
| Backup / restore / passwords / progress | Rounded low-tone progress panels, larger spacing and captions, consistent dialogs. Existing encryption, confirmations, cancellation and restore behavior unchanged. |
| Owner instructions / version review / skills | Agent-workspace hierarchy and outlined sections for editing, imports and history. Draft/review/version behavior and per-agent/per-project scope retained. |
| Plugins / MCP servers / tools / API keys | Connection/access headings, shared outlined panels and consistent state hierarchy. Import, test, per-agent/per-tool grants, rotate/revoke and existing security semantics retained. |
| Connections / marketplace / router | Shared service hierarchy and wrapping section selection; outlined configuration panels. Existing adapters, routing, tokens and service controls retained. |
| Cloud-provider / Git / device-bridge adapters | Independent grouped action panels with task-oriented headings. Existing deploy/log, repository/PR, native Git and device operations retain their handlers. |
| Automation / jobs / memory / universal search / browser | Each is now a grouped workbench form with its own purpose and hierarchy; action rows wrap. Scheduling, execution, persistence and tool semantics unchanged. |
| NEX inbox / notes / tasks / projects / rich-text editor | New capture-organize-act hierarchy, wrapping collection navigation, collection counts and shared outlined cards. Search, filters, ordering, notes/checklists, due dates, linking, promotion and editing retained. |
| Activity / checkpoints / artifact vault / worker capabilities | Device workspace heading, wrapping feed/checkpoint/vault navigation and shared outlined record cards; filters, recovery, artifacts and dispatch retained. |
| Parallel task board / reports / task review | Shared task-workspace heading and outlined task/review panels. Existing worktree isolation, approval and explicit merge controls unchanged. |
| PocketForge sessions / shell / files / PRs | Service hierarchy, consistent panels, wrapping actions and stacked branch fields. Existing remote operations retained. |
| Cloud PC control / logs / desktop | Remote-workspace hero, wrapping section selection and vertically stacked machine controls. Desktop rendering, controls, connection/restart behavior and confirmations retained. |
| Cloud PC terminal / files / monitor / SSH | Shared theme and hierarchy, remote-file heading, wrapping actions, grouped resource metrics with real CPU progress, SSH-access heading. Existing remote input, transfer limits, host-key checks and revocation retained. |
| Cloud PC agent catalog / sessions / CLI agents | Dedicated catalog/session/agent headings, consistent cards and wrapping action rows. Existing install/authentication/session paths retained. |
| What's new | Scrollable dialog body with larger rhythm, themed type and surfaces. |
| Native crash recovery | Separately styled native Android recovery screen with theme-aware colors, scalable type, dp spacing, selectable monospace report and accessible buttons; stays independent of Compose. |

## Verification

- **Base:** dev `0cfd9bd2d698b441b7f0d3561e3c28d57df56b0c`.
- **Validated application source:** `69c4b34b3567d3c56a67c98c5caf062d9b8a1a29`. Subsequent evidence-documentation commits do not change application inputs.
- **Signed workflow:** [47288586574 — success](https://github.com/johnnie-code/Mobile-Harness/actions/runs/47288586574), branch push, publishing skipped. JDK 17; Kotlin compilation, executed unit suite, online debug APK assembly and expected certificate verification all passed.
- **Tests:** 513 executed across 106 JUnit suites; 0 failures, 0 errors, 0 skipped. This includes all 501 existing tests and 12 new persistence/filter/search tests. The same 513 tests also passed locally with JDK 17 using `./gradlew testOnlineDebugUnitTest --no-daemon`. No existing tests were changed or deleted.
- **JUnit evidence:** [unit-test-results](https://github.com/johnnie-code/Mobile-Harness/actions/runs/47288586574/artifacts/15819916267).
- **Installable signed test APK:** [mobile-harness-online-debug](https://github.com/johnnie-code/Mobile-Harness/actions/runs/47288586574/artifacts/15819051454), a temporary GitHub Actions artifact retained for 14 days. Download/extract `app-online-debug.apk`; this is not a release.
- **APK:** 115,290,039 bytes; `com.jarves.mh`, versionName 1.0.29, versionCode 30, independently checked from the downloaded APK.
- **APK SHA-256:** `946fff4935fee5d5c40c7dd791fd9575ec7b07e7622a22e63dedcb991d1a74a9`.
- **Signer SHA-256:** `47371FC43FEAF1439E9D8BD98F0422E5A2D22C8DA508D39A26C3F8F6B2C8B28A`, verified by CI against the installed-app certificate and independently by local `apksigner verify --print-certs` on the downloaded artifact.

Compiler verification found and corrected the native recovery heading property and an adaptive-layout import. Existing UI tests caught renamed/duplicate screen labels; the implementation was corrected while preserving the tests. A separate PR run encountered Maven Central HTTP 429 while downloading Robolectric's Android test dependency; the signed source run and local suite above passed. Build configuration, signing/updater code and workflow gates remain byte-for-byte unchanged from dev.

## What remains unproven

No ARM64 emulator or device is attached to this sandbox. These changes have **not** been visually verified on an Android device or emulator. Existing Compose/Robolectric tests generated native JVM fixture renders; the Chat, Agents, Settings and speech-info-sheet images were inspected, and a three-screen fixture sheet is attached to the task. Those images use test data and are not device captures or evidence for every screen. Compilation and JVM tests cannot establish clipping-free rendering, TalkBack traversal, real device keyboard behavior, network authentication, runtime operation or a successful in-place installation. New English copy uses the existing app's English-first pattern; translations for the new copy are not included.

## Device review guide

Install the signed validation APK **over** Kage without uninstalling. Confirm projects, chat history, provider configuration and runtime setup remain. The unchanged versionCode allows a same-version test update; this is not a release version bump.

Try both light and dark themes at normal and 200% font size on a narrow phone. Review Overview → favorite/search/sort, save/edit/delete a prompt, relaunch to check persistence, and insert it from Chat → Prompts. Confirm insertion preserves your current draft and does not send. Search ANSI-colored terminal output, clear the filter, and check follow/pause plus interactive input.

Walk through Projects/imports, all workspace tabs, Android build/health/logcat, agents/providers/models, Settings categories, instructions/skills/plugins/MCP, backup/restore, NEX collections, device Activity/checkpoints/vault, automation and Cloud PC tabs. Use TalkBack to check navigation order, selected states, names and actions. Verify destructive actions still require the same deliberate interaction as before.
