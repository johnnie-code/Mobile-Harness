# Comma port: stage 1 review

Base: dev `731c83c0c418162a24d276350eb67e57ae2ce4a4`. Implementation tested at `9a2e5d60c11c6acb923c9fc52eefe9ea05bcca51`; subsequent evidence commit changes documentation/images only. Branch `comma/port-1796366739`, [PR #22](https://github.com/johnnie-code/Mobile-Harness/pull/22). Candidate version 1.0.33 / 34, package `com.jarves.mh`. No release or merge performed.

## What changed, and what has not

- **Structurally new:** shell/navigation, Home board and task composer, conversation/composer, global update modal. Home/Inbox/Tasks/Drive/Plugins replace the previous four-area navigation. Conversation history is Inbox; task tools are in conversation actions; composing uses a writing area above the action footer.
- **Reorganised:** Inbox/history, Settings entry points for Models, Devices and Activity; Plugins/integrations and Loops/automation routes. Existing features use their existing callbacks and state.
- **Essentially unchanged bodies:** Tasks/project library, Drive/files/diffs, builds/terminal, agents/providers, runtime/device forms and Settings categories. These are reachable inside the shell and require the next port stage.
- **Deliberately unchanged:** onboarding/setup and secondary service/credential forms. Unsupported Comma meetings/calls/team/billing/hosted applications are not fabricated.

Full route mapping, retained feature homes and per-screen fidelity notes are in [SCREEN_MAP.md](SCREEN_MAP.md) and [STAGE_1.md](STAGE_1.md).

## Visual evidence

The left sides below are real upstream Storybook component captures at Comma `b403221fc9d90764606b9c0cbdaa1ec5946e4a16`. Right sides render actual Kage production composables with Robolectric native graphics at 360dp. Fixtures differ because Kage uses real project/run/review state, not Comma's invented task status. No authenticated reference app or Android device screenshots are claimed.

- [Home comparison](evidence/compare-home.png): grouped tasks and neutral fine-bordered cards; Kage adds a fixed writing area and honest empty states.
- [Conversation comparison](evidence/compare-conversation.png): attachments above neutral user message, unboxed assistant prose, separate composer; Kage's existing change/approval cards remain for a later stage.
- [Composer comparison](evidence/compare-composer.png): writing area over attachment/model/context/send footer. Existing voice/tools live under +. Material icons replace the reference icons; typography and touch-target density differ.
- [Navigation comparison](evidence/compare-navigation.png): reference desktop rail translated to a phone sheet, Settings separated at bottom; right side uses 200% font.
- [Home dark](evidence/home-dark.png), [conversation dark](evidence/chat-dark.png), [Home 200%](evidence/home-large.png), [conversation 200%](evidence/chat-large.png).
- [Update progress component/window-root render](evidence/update-progress.png): 30,000,000 actual fixture bytes of 120,000,000 → 25%. Robolectric's multi-window root compositor places the dialog at the top and does not reproduce device dimming/placement. This image proves content rendering, not Android window position.

Reference Home/chat/composer/navigation captures were inspected in Chromium. All other references, including dark aliases and authenticated route behaviour, are source-derived. Independent Compose code implements the compositions. No upstream implementation/assets enter the APK; Inter is separately licensed under SIL OFL.

## Update flow

Launch check starts after the first frame, without blocking use. Later suppresses the current launch's modal; latest produces no modal. Settings → About & updates opens the same flow. Update now starts an explicit cancellable transfer, response Content-Length and bytes drive progress, verification leads to Install new version, then Android's package installer. Permission return and installer cancellation retain the ready APK. Cache-only install lookup cannot download. Missing/incorrect length fails honestly. Tests cover byte callbacks, cancellation/resume, invalid lengths, state transitions and offline cached preparation.

URL ownership, redirect restrictions, hash/package/version/minSdk/signer verification remain in the existing updater. Persistence formats, runtime/provider backends, signing configuration and pipeline are unchanged.

## Executed validation

- [Signed push CI](https://github.com/johnnie-code/Mobile-Harness/actions/runs/47317217485): success, Kotlin compilation, **554 tests across 111 suites, zero failures/errors/skips**, APK assembly, update manifest generation and installed-certificate signer check.
- [PR validation](https://github.com/johnnie-code/Mobile-Harness/actions/runs/47317270268): success. Uses the pipeline's isolated PR key; use the signed push artifact for installation.
- [Signed APK artifact](https://github.com/johnnie-code/Mobile-Harness/actions/runs/47317217485/artifacts/15831967359): APK **115,930,245 bytes**, signer SHA-256 `47371FC43FEAF1439E9D8BD98F0422E5A2D22C8DA508D39A26C3F8F6B2C8B28A`.
- Local full rerun/evidence generation: **554 tests across 111 suites, zero failures/errors/skips**; `BUILD SUCCESSFUL in 7m 25s` on JDK 17.

## Device checklist and limits

Install the signed push APK over 1.0.32 without uninstalling. Start with Home's grouped board/writing area, open navigation → Inbox, resume a conversation, and inspect the composer footer and + tools. Check Settings → About & updates; a real full update needs a published version newer than the running app.

Still unproven: Android device/emulator rendering; live TalkBack/focus order; real 200% system-font/keyboard/inset behaviour; a live network update through system installation; permission/cancel return on OEM installers; automatic restart after replacement; actual upgrade-state retention. JVM assertions/renders and certificate compatibility do not prove these device behaviours. Pixel-perfect equivalence is not claimed. Stage 1 is ready for review only after final evidence and checks; merge requires the parent's authorization and pin before publishing.
