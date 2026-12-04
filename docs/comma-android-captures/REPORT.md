# Android capture fidelity pass (in progress)

This supersedes the desktop/Storybook target used by PR #22. The authoritative references are the five owner-supplied Android captures in `reference/`. The attempted 1.0.33 publishing run 47319329624 was cancelled; no v1.0.33 release existed when cancellation was verified.

Base: dev merge `f317d6e1f0104f8f04a4c7c4817ba72c163ebda7`. Branch: `comma/android-captures-1796366739`. No further version bump, pipeline/signing/package change, publication or dev write is part of this pass. Stop at a fresh PR for visual review.

## Screen map

- Home → greeting based on local time and actual connected GitHub identity (no invented account), search, dashed integrations card, status-selected task row, status pill, four-destination bottom pill and assistant.
- Inbox → real conversation history, recent rows with actual elapsed age/unread state; filter/overflow; long-press for rename/pin/archive/restore/delete, keeping Undo. Search and creation remain in overflow.
- Apps → actual project workspaces; empty state starts the existing create/import flow, project rows open their existing workspace. Kage has no Comma hosted-app installation registry; this difference is explicit.
- Settings → account/workspace cards and grouped index, routing into existing Drive, Plugins, provider, device/runtime, automation, preferences, diagnostics and About/update screens. Existing details remain unchanged.
- Chat → circular back/model/preview/actions, rounded thread bubbles, separate + control and message pill with actual Android voice input and send/stop. The + menu retains media, provider, context and tools/commands; all existing actions remain in overflow.

## Explicit deviations to verify with renders

Kage has no Comma account service, shared-task service, calls or delete-account endpoint. No fake sign-out/delete-account/calling/shared-task controls are provided. GitHub sign-out uses the existing disconnect callback with confirmation, preserving local work. The chat's fourth circle opens real task actions in place of calling; the center circle picks the existing agent. The globe opens the existing web preview. Service icons use existing Material vectors rather than shipping third-party brand assets. The glass edge uses independently drawn gradients/borders, not Comma's native rendering implementation. Dynamic greeting, identity, task state and time come from Kage, not fixed screenshot text.

The global update flow from PR #22 is preserved: after-frame launch check, explicit download, byte progress/cancel, verified cached install, permission/installer return. Domain/repository/services/persistence models and release/signing pipeline are untouched.

## Evidence and verification

Pending inspected Compose renders, five labelled comparisons and executed suite/CI results. References are real Android captures supplied by the owner; Kage renders will be JVM fixtures, not device screenshots. Device rendering, TalkBack, system font/keyboard/insets, live update/install/restart and upgrade-state retention remain unproven.
