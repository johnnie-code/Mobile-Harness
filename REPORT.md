# Kage 1.0.32 — structural workspace redesign

This replaces the rejected 1.0.31 organization. Base: dev `0061eae5b05087073a3e1b18cfb02bf2da515c64`; package `com.jarves.mh`; version 1.0.32 / code 33. Main, signing configuration, updater verification, runtime implementation and existing data formats are unchanged.

## Information architecture and task flows

Four areas replace Overview / Agents / Settings / Chat navigation:

- **Work:** a current-work landing page, with an explicit live/continue entry followed by new-work and tooling actions.
- **Library:** project collection first; Add opens one sheet for quick/new projects, ZIP, Git URL and GitHub. Favorites, sorting, personal prompts and readiness remain available.
- **Tools:** a directory grouped into compute/intelligence and capture/operations, linking Agents, Cloud PC, NEX and Activity.
- **You:** a category directory for connection, appearance, agent workspace, advanced settings and About/updates.

Outside the workspace, a persistent strip returns directly to the current project. Inside it, Chat / Files / Review / Terminal / Preview / Build are visible in a scrollable section strip. The project name and chat title form a persistent context header. History, search, pinning, rename, delete and GitHub remain reachable. Modal, keyboard, detail and Cloud PC navigation rules are retained.

## Main surfaces: what actually changed

| Surface | Classification | Structural difference from 1.0.31 | Retained controls |
| --- | --- | --- | --- |
| Landing | New composition | Three numbered work stages replace stacked hero/project cards and landing tabs. One primary current-work action; project/prompt/tool routes are separate. | Resume, projects, prompts, readiness, drawer/history/search |
| Projects | Reorganized | Collection and search come first; creation/import choices move from the top of the scrolling list into an Add sheet. | Quick/new/Android templates, ZIP, Git URL, GitHub, rename/delete, update prompts; favorites/sorting via library sheet |
| Chat/composer | Reorganized | Persistent project header and section strip; agent/context controls move above the transcript; a two-column starter chooser replaces four large stacked cards; the draft precedes its context-tool tray. | Attachments/camera/gallery, speech, commands, plans, skills/plugins, approval, queue/steer, stop/pause, message actions |
| Files | Reorganized | Source/path header, loaded-path search and compact utility row replace the repeated hero hierarchy. Search can reveal already-loaded descendants of collapsed folders without changing expansion state. | Tree, folder actions, edit/view, export selection, upload/share/rename/delete |
| Diffs | New selection pattern | A file selector and one automatically opened patch replace the accordion stack. Selection safely falls back when a file disappears. | Per-file and whole-task keep/undo, diff rows, chat hunk feedback |
| Builds | Reorganized | A source-to-phone pipeline, open output by default and pinned primary action replace a large inline action card and closed output. | Health/logcat, issues, clean/force rebuild, install/run, share/save APK, app details |
| Terminal | New input/output arrangement | Command entry is pinned below independently scrolling output, with explicit Run command / Send input. Multiline entry is bounded to four visible lines. | History, helper keys, live output, interrupt/stop, literal output filter, pause/follow |
| Agents/providers | Reorganized | Vertical roster with installation state replaces compressed three-way tabs; provider choice moves to a sheet. Account/model/endpoint configuration follows the selected agent. | All three agents, install/update, keys, endpoint/protocol, model discovery, account auth, validation, MCP |
| Settings | New index flow | A category index replaces landing tabs and stacked forms; categories open focused forms. About & updates is directly reachable. | Connection/device identity, appearance, instructions/skills/plugins/phone controls, advanced settings, backup/runtime/diagnostics, update channel |

The project cards, tree-row mechanics, transcript message bodies, provider credential fields, file editor, health checks and logcat controls are retained within these arrangements. They are not claimed as independently redesigned widgets.

## Essentially unchanged in this pass

First-run language/runtime/provider onboarding, runtime installation and recovery, credential/authentication semantics, owner-instruction/skill/plugin editors, NEX collection interiors, Activity, automation, PocketForge and Cloud PC interiors retain the 1.0.31 layouts. They are regrouped through Tools or You where applicable. This pass does not claim every secondary service form is structurally new.

## Compatibility and behavior tests

Existing projects, chat drafts/history, settings, credentials, runtime state and the prompt/favorite file use their existing storage. There is no data migration. The existing updater still checks SHA-256, package/version and the installed signer set. The signing workflow and secret handling are unchanged.

New tests cover area routing, loaded-path search (collapsed descendants, all-word/case-insensitive/literal matching and clear behavior), review selection fallback, and build/install/run action decisions. UI fixture tests exercise area-to-workspace return and every Add-sheet import route. The existing 513 tests are retained unchanged.

## Visual evidence and limits

Before/after pairs are rendered from production Compose surfaces using Robolectric native graphics, at 412 × 915 dp, dark theme, with fixture projects/files/diffs/output. They are JVM renders, not phone screenshots. The baseline is 1.0.31 source; the new side is this implementation. The same fixture data is used for each pair. A provider-sheet pair uses the existing provider fixture. Renders must be inspected before delivery; rendering alone is not proof of usability or device behavior.

No device/emulator is attached. Actual in-place installation, retained state after installation, TalkBack traversal, keyboard behavior and all layouts at large font scales remain unproven on a phone. Existing large-font/light-landscape tests remain part of the suite. New text is English-first. Prompt/favorite metadata remains outside the existing backup format.

## Device review

Install over Kage without uninstalling. The first obvious change should be Work / Library / Tools / You and the “What’s next?” work page. Enter the workspace and use visible Files / Review / Terminal / Build controls. Add/import from Library, switch diff files, type while scrolling terminal history, and open You → About & updates. Confirm existing projects, chats, providers and runtime remain intact. Try light/dark, 200% fonts, keyboard open and TalkBack.

## Verified branch evidence

Implementation head: `e5bb166befa2864627dd9fd96db9ac75a038e992` (parent/base dev `0061eae5b05087073a3e1b18cfb02bf2da515c64`). Documentation and comparison images are added separately; application code is identical to that validated head.

- [Signed validation](https://github.com/johnnie-code/Mobile-Harness/actions/runs/47302875871): success; Kotlin compilation, **536 tests in 109 suites**, zero failures/errors/skips, APK assembly and installed-certificate signer check passed.
- [PR validation](https://github.com/johnnie-code/Mobile-Harness/actions/runs/47302933551): success on rerun; **536 tests in 109 suites**, zero failures/errors/skips. Its first attempt hit the unchanged CloudCliAgentTest asynchronous detach assertion; no check or existing test was changed to get the green rerun.
- Focused local JVM rendering: **12 tests**, build successful with JDK 17. The baseline and new renders were inspected, including corrected Projects captures that do not auto-navigate into Chat.
- [All comparison images](docs/redesign-1.0.32/README.md), with 1.0.31 on the left and 1.0.32 on the right: [overview sheet](docs/redesign-1.0.32/all-surfaces.png). Individual pairs cover [landing](docs/redesign-1.0.32/landing.png), [projects](docs/redesign-1.0.32/projects.png), [chat/composer](docs/redesign-1.0.32/chat.png), [files](docs/redesign-1.0.32/files.png), [diffs](docs/redesign-1.0.32/diffs.png), [builds](docs/redesign-1.0.32/builds.png), [terminal](docs/redesign-1.0.32/terminal.png), [agents](docs/redesign-1.0.32/agents.png), [provider selection](docs/redesign-1.0.32/provider.png), and [Settings](docs/redesign-1.0.32/settings.png).

Release publication and independent download verification follow the dev merge; their final evidence is supplied in the delivery message. No device verification is claimed.
