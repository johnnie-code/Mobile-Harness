# Android capture fidelity pass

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

Five labelled comparisons have been inspected and attached to the Task. The owner references are left; Kage JVM fixtures are right. References are real Android captures supplied by the owner; Kage renders will be JVM fixtures, not device screenshots. Device rendering, TalkBack, system font/keyboard/insets, live update/install/restart and upgrade-state retention remain unproven.

## Per-screen fidelity notes

The labelled `evidence/compare-*.png` files place the owner's Android capture on the left and our real Compose JVM render on the right. These are not mockups. The fixture reserves 24dp above and 12dp below the app for platform areas; it does not render Android status icons or a gesture handle. Settings uses an extended-height fixture to compare the full index. The other fixtures use 360×800dp.

- **Home:** matches greeting/search hierarchy, dashed integration card, task heading/actions, flat task row, status pill and separate navigation/assistant pills. Material service vectors replace the reference's brand logos; copy describes Kage's real integrations. The greeting reflects test execution time. Font metrics, task wrapping, card height and glass highlights differ; this is composition parity, not pixel parity.
- **Chat:** matches floating circular controls, rounded bubbles and separate add/composer surface. Agent selection replaces the Comma assistant control; task actions replace calling because Kage has no call service. The fixture contains two shorter messages and a PDF attachment, not the reference's long answer and embedded screenshot. Existing Markdown, attachments, approvals, streaming, tools and send/stop remain. Glass, control geometry and mic/send sizes differ.
- **Inbox:** matches centered title/actions, dated flat task list, unread dot/time and bottom pills. Date labels and age use actual conversation timestamps. A neutral conversation glyph replaces a review-state icon when stored history has no review-state metadata; no invented review status is persisted.
- **Apps:** matches centered title/divider, upper empty state and bottom pills. Empty-state copy describes actual project workspaces. Tapping it opens the existing create/import flow; populated workspaces remain usable. Kage has no hosted-app registry, so this does not pretend to install hosted Comma apps. The grid icon and type metrics differ.
- **Settings:** matches centered title, account/workspace cards, section hierarchy and rounded grouped rows with chevrons. The account is GitHub identity, not a Comma email account. Kage-specific routes retain providers, runtime recovery, project/prompt library, NEX and updates. Notifications, font-size preference, experimental glass preference, shared tasks/task requests, additional Comma accounts and account deletion are omitted because there is no corresponding working Kage setting/service. GitHub disconnect is labelled explicitly and preserves local data. Open-source licence information remains in existing About details rather than a new index row. Group lengths, vertical positions and icon artwork therefore differ.

At 200% fixture font scale the status selector uses icons with full accessibility labels to avoid wrapped words swelling the bottom bar; the account avatar grows with text. This is an intentional phone accessibility adaptation. JVM reachability assertions are not a claim of tested TalkBack behavior.

## Scope and unchanged surfaces

This pass rebuilds the five primary compositions and their entry flows. Settings detail forms, setup/recovery bodies and secondary project/file/diff/build/terminal/provider screens retain their existing implementations. They are reachable through the new shell; they are not claimed as capture-matched redesigns. No domain layer, repository, persistence format, provider implementation, updater security, package identifier, signing configuration or release workflow changes are included in this branch diff.

The update dialog is retained from the base. Its fixture proves a 30,000,000/120,000,000-byte state displays 25% and a cancel action; the base update tests cover transitions. The JVM dialog capture has window-placement limitations and is component evidence, not a faithful full-screen/device capture. Live download/install/restart, real keyboard/system insets, device rendering, TalkBack, system-level 200% fonts and upgrade-state retention remain unproven.


## Executed validation (source head c96120d)

Both runs completed successfully on `c96120db96eacf6f5f882addb5af5a960b27d8ac`:

- Push: https://github.com/johnnie-code/Mobile-Harness/actions/runs/47325034581
- Pull request: https://github.com/johnnie-code/Mobile-Harness/actions/runs/47325043465
- Downloaded XML results from each run: **112 suites, 563 tests, 0 failures, 0 errors, 0 skipped**. Kotlin compilation and online debug APK assembly passed. New phone policy tests cover greeting boundaries, genuine task status precedence and history date grouping; UI regression tests exercise Settings navigation/details, GitHub repository filtering and large-font entry points. Existing updater tests remain.
- Signed APK artifact: https://github.com/johnnie-code/Mobile-Harness/actions/runs/47325034581/artifacts/15834823904
- Downloaded APK: **116,129,757 bytes**, SHA-256 `c8b1e991341e186db8cf5a52f14835d2676c0bda67fb54c8d5b67220891390af`.
- Independently verified with local Android SDK `apksigner verify --print-certs`: certificate SHA-256 `47371fc43feaf1439e9d8bd98f0422e5a2d22c8da508d39a26c3f8f6b2c8b28a`, matching the installed release certificate. `aapt dump badging` confirms `com.jarves.mh`, versionName `1.0.33`, code `34` (unchanged from this branch's base).
- No release, tag, public manifest promotion or dev merge occurred in this capture pass. PR #23 is the review boundary.

Local renders use the production Compose surfaces under Robolectric native graphics. An earlier local full run suffered coroutine timeouts during station interruption; it is not represented as a passing run. The two clean CI runs above provide the complete suite evidence.
