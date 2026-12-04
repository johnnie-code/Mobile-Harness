# Comma UI port — stage 1

Baseline: dev `731c83c0c418162a24d276350eb67e57ae2ce4a4` (Kage 1.0.32 / 33).
Target: Kage 1.0.33 / 34, package `com.jarves.mh`. No release is authorised until the PR is reviewed and the parent supplies the merged dev pin.

## Reference and provenance

Reference: AFK-surf/Comma `b403221fc9d90764606b9c0cbdaa1ec5946e4a16`. See SCREEN_MAP.md for the complete source-derived screen map and the explicitly unsupported features.

The images in `reference/` are actual upstream Storybook components, captured in Chromium at 390 × 844 CSS pixels with their upstream fixtures. They are not screenshots of an authenticated full web client or of an Android device. The resize-canvas handles and Chinese development controls belong to upstream Storybook, not the target product. No reference source, icons, logos, or image assets are bundled in Kage. Independently written Compose implements the observed composition. Inter is separately obtained from Google Fonts under SIL OFL 1.1; its licence is included in the app resources and docs/licenses.

- Home: `app-components-home-tasks--default` — grouped tasks, fine bordered cards, subdued metadata, compact section headings.
- Conversation: `app-components-chat-panel--default` — neutral user message, unboxed assistant prose, tool/permission surfaces, composer below the thread.
- Composer: `app-components-ai-input--default` — writing area above an action footer, rounded outline.
- Navigation: `app-components-left-rail--default` — primary destinations and Settings separated at the bottom. Phone translation uses a scrollable navigation sheet rather than a shrunken desktop rail.

Other route compositions remain source-derived at this stage. The Docker backend/mail/mock-model stack was not started. Pixel identity with the authenticated web app is not claimed.

## Stage boundary and fidelity

| Surface | Stage 1 state | Composition and deviation |
| --- | --- | --- |
| Shell/navigation | Structurally new | Replaces Work/Library/Tools/You and history drawer with Home/Inbox/Tasks/Drive/Plugins plus Settings. Compact header opens navigation everywhere; current conversation is one action away. Android touch targets are 48dp. Outlined Material icons substitute for the reference icon set; this is a fidelity deviation. |
| Home | Structurally new | Task groups precede recent conversations, with a writing area and action footer fixed below the scrolling board. Uses actual review/run state; idle saved chats are not invented completed tasks. Kage has no persisted completed-chat status, so Done stays honestly empty. Scheduled jobs/recipes are the existing backend, not a fake autonomous loop service. |
| Chat/composer | Structurally new | Flat assistant prose, neutral user surface, task context in the overflow instead of the old always-visible tool stripe, model/context/attachment/send actions below the writing area. Attachments, camera, voice, commands, plugin context, skills, approvals, queue/steer, pause/stop, code execution, read-only history and context controls remain wired to existing callbacks. Some activity/approval internals retain their previous layouts for the next stage. |
| Inbox | Reorganised | Conversation history moves out of navigation. Search, pin, rename, archive/restore, delete/undo and project context remain. Detailed reference thread/inbox composition is a later stage. |
| Tasks/projects | Essentially unchanged inside the new shell | Existing project creation/import/GitHub/library controls retained. Full Comma task-list/detail composition is a later stage. |
| Drive/files/review | Essentially unchanged inside the new shell | Existing workspace selector/file browser/editor/diffs retained. Full Drive and coding-review compositions are a later stage. |
| Builds/terminal | Entry points reorganised, bodies essentially unchanged | Available from conversation actions. All existing build, APK, logcat and terminal controls retained. Full task-activity composition is a later stage. |
| Models/providers/devices/settings | Entry points reorganised, bodies essentially unchanged | Settings provides model/device/activity access. Provider auth, runtime recovery, Cloud PC/SSH, backup/restore, diagnostics and integrations retain existing implementations. Full category/detail composition is a later stage. |
| Update modal | New interaction flow | One global dialog for launch and manual About checks. User-initiated download, real byte progress, explicit install action, retry/cancel/permission return. Uses Comma-like neutral dialog hierarchy. |
| Setup and secondary service forms | Deliberately unchanged | Existing onboarding, credential and specialised service forms remain functional; they have not yet been ported or claimed as redesigned. |

## Update behaviour and security

The cold-launch check starts after the first rendered frame and does not block runtime startup or interaction. A retained ViewModel prevents activity recreation from repeating the unsolicited check; a new process can offer again. Later dismisses only current UI state; the legacy per-version prompted/deferred preferences no longer gate the new UI. Manual About checks can open the same dialog again.

Legacy periodic/one-time updater work is cancelled at startup. Its worker no longer downloads APKs. Only Update now starts the existing transfer/store. The transfer requires response Content-Length to agree with the signed manifest's expected size (and valid Content-Range on resume); displayed progress uses the initial offset plus actual response bytes. Missing/disagreeing length fails explicitly rather than showing fabricated determinate progress. Cancel closes the active OkHttp call and fences stale callbacks; retry can resume verified-version partial bytes.

The existing URL ownership/redirect restrictions, metadata limits, SHA-256, exact APK length, package/version/minSdk and installed-signer checks remain. Cached APKs are revalidated before installation. Install new version invokes Android's installer through the existing FileProvider authority and install permission. Permission return and installer cancellation retain the ready download. The existing package-replaced receiver attempts to reopen the app after successful replacement; Android background-launch policy can still require opening Kage from the launcher. An automatic restart cannot be guaranteed on every device.

No persistence schema, project/session format, provider backend, runtime service, package ID, signer configuration, secrets handling or release workflow changes are part of this port. Version fields alone advance to 1.0.33 / 34.

## Verification

Local and signed CI both passed **554 tests across 111 suites, zero failures/errors/skips** on implementation `9a2e5d6`. Kotlin compilation, APK assembly and installed-certificate signer check passed. See [REPORT.md](REPORT.md) for run/artifact links, inspected comparisons and limitations.

No emulator/device, TalkBack session, real in-place update, successful installer/restart, or upgrade-state-retention check is claimed. JVM rendering at 360dp/200% font is evidence for fixture layout only, not a substitute for those checks.

### Retained feature homes during stage 1

- Settings → Models opens all original agents and provider setup; Devices & computers opens Cloud PC/SSH; Activity opens the existing event surface.
- Plugins opens the existing MCP manager; Integrations & marketplace opens the existing connection adapters, router/API and PocketForge forms.
- Home → Loops → Scheduled jobs & recipes opens the existing automation controls (skills/agents, memory, jobs, browser and search).
- Tasks → NEX collections retains NEX inbox, notes, task records and their real statuses. These records are not silently converted into project chat status.
- Drive retains the project/library chooser; files/diffs are reached through the selected conversation's actions until the next stage rebuilds those surfaces.
