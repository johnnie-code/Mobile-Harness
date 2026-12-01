# Phase 1 private update build

The APK adds a MiMo Code phone bridge, discovered-model selection, resumable chat turns, real streaming/tool/permission events, and recoverable installation states in the existing agent surfaces. Freebuff remains its genuine ad-supported Cloud PC terminal; it is not a phone chat adapter.

Nothing in this run was verified on a real Android device. This is a private owner-requested validation APK, not a public release or a claim that roadmap item 28 is finished.

## Verified starting point

Repository `johnnie-code/Mobile-Harness`, PR #12, branch `comma/9646123008`, base `dev` at `3e4c835`. Starting head was `b5cba3f4b9c928636d9e89a8e2d445ed836947d5`. Seven commits followed dev: `3a45da9`, `69ec5e4`, `48081ec`, `130603c`, `ee2dad2`, `70650eb`, `b5cba3f`.

The brief's claimed prior items are present in code: 1 navigation visibility (`showKageBottomBar`, policy tests); 4/24 Plugins settings/import/detail and scoped grants; 8 queued follow-ups (`MainViewModel.pendingFollowUps`/`queuedFollowUps`); 16 expandable run disclosure/terminal (`ClaudeActivityDisclosure`); 18 foreground execution (`RuntimeExecutionService`). This verifies implementation presence, not complete device acceptance of the 30-item roadmap.

The earlier adapter review was accurate: six MiMo transport/decoder tests and authenticated HTTP/SSE transport existed; no complete phone bridge/installer/row existed. Freebuff existed in the remote Cloud PC catalog/terminal only. Codex existed only in instruction-sync references; there was no Codex adapter/UI to reuse. Streamable HTTP-only MCP and the separate PocketForge plugin-identity blocker remain unchanged.

## Implemented

- Reused `MimoApi` and `MimoEventDecoder`; added a real `RuntimeBridge` implementation with PRoot PTY server startup, random per-launch HTTP Basic password, IPv4 loopback, health probing, cleanup, foreground execution/stop, official installer pinned to verified MiMo 0.1.18, executable/version checks, model discovery, saved model choice and per-project/chat remote session IDs.
- Stream subscription must acknowledge `server.connected` before submitting a prompt. Busy → idle is required for completion; EOF, transport errors and session errors fail. Existing part IDs replace snapshots rather than duplicating text. Tool events and explicit once/reject permission replies use the existing run model/cards. Parallel permission requests queue behind that single card; duplicate/stale replies cannot grant a different request. No permission-bypass flags or synthetic assistant success are used.
- Workspace checkpoints and file review are collected after successful, failed and stopped turns. Resume checks the existing remote session; missing sessions are surfaced, with no silent new-session fallback or automatic prompt replay.
- Added shared phone-agent lifecycle/capability metadata; existing terminal adapters still use their existing runtime. Registry, context/skills/tool grants, model selection, diagnostics and setup cancellation use the shared interface.
- Added MiMo's row to the existing `PhoneAgentCard` list and selected summary. Setup has real Checking/Installing labels, an indeterminate indicator, actual process cancellation, persistent failure copy, Try again and a redacted install-log dialog. Model choice and changing the saved API key are inline in the existing access region, without server/binary fields or a wizard. Agent names/descriptions can wrap to two lines; initials use the theme’s readable on-surface foreground in both palettes. No existing controls were removed.
- MiMo receives managed global instructions at `~/.config/mimocode/AGENTS.md` and enabled project/agent skills in each new turn's prompt. Existing native MiMo rules/skills/commands/agents remain vendor-owned.
- Freebuff 0.2.38's own `--help` was checked. Its genuine Cloud PC catalog copy now explicitly says ad-supported terminal and no phone chat adapter. Its login/models/ads/permissions stay upstream. No Codebuff SDK substitution, ad patch, automatic trust or terminal-exit-as-turn-complete logic was added.

The minimum visible additions are the inline discovered-model menu, Change API key, Try again/cancel actions and an install-log dialog inside existing surfaces. No separate agent details destination or new screen type was introduced. Full proposed details/updates screens, startup animation cleanup, unrelated legacy percentage UI, and translations of new English copy remain outside this implementation.

## Validation and limits

Baseline: **273 tests, 0 failures, 0 errors, 0 skipped**. Final suite: **286 tests, 0 failures, 0 errors, 0 skipped** (13 more than baseline). The intermediate 283-test pass preceded the three parallel-permission queue checks. APK certificate evidence is recorded below. Commands use JDK 17, one Gradle worker, a 1400 MiB heap, 512 MiB metaspace, and in-process Kotlin compilation. No two Gradle daemons run together.

A fresh official x64 MiMo 0.1.18 binary passed auth rejection (401), authenticated health, SSE subscription, session creation and provider discovery. The ARM64 binary passed version and the same server checks under direct QEMU using shipped core libraries. Both made **no model request**. See `phase1-evidence/mimo-host-api.json` and `mimo-arm64-api.json`.

Nested host PRoot + QEMU did **not** pass: `double free or corruption (out)`, followed by PTY `OSError: [Errno 5] Input/output error`; the exact diagnostic is retained. Direct ARM64 QEMU success is not Android PRoot validation. The phone's native PRoot/JNI lifecycle and authenticated inference/tool execution require physical-device acceptance.

Compose screenshots are production components rendered with fixture state under Robolectric, not actual installed/account-ready phone captures. Tests cover dark ready/model selection, light failure/retry/log dialog, and landscape at 1.3× font with cancellation and no fake percentage. They do not certify keyboard, cutout, gesture/three-button navigation, TalkBack, OS reduced-motion behavior or network recovery on real devices.

## Still incomplete

1. **Freebuff phone chat:** upstream 0.2.38 exposes no supported noninteractive prompt/event protocol. It remains on the existing remote terminal. No new phone row claims otherwise.
2. **MiMo accounts beyond the existing API-key pattern:** this bridge supplies an Anthropic API key; Xiaomi/OpenAI OAuth and custom-provider setup have not been wired to supported upstream auth flows. A connected-model list is not proof that a key can make a billed request.
3. **MiMo question forms:** no equivalent arbitrary question/answer surface exists in `RuntimeBridge`. `question.asked` fails explicitly with guidance to state the decision in Chat and retry; it never auto-answers or hangs indefinitely.
4. **Android/live inference acceptance:** no device, agent account or paid-model request was used. Install-over, PRoot startup, background/notification stop, streaming, permission denial, file review and resume need device verification. Package/version/signature checks below establish update compatibility metadata only.
5. **MiMo updates/full proposed details/localization:** the installer is pinned to 0.1.18; no separate MiMo upgrade/OAuth wizard/detail screen was invented. Existing settings and other agents' update controls remain. New copy currently falls back to English.
6. **Broader design contract:** no claim is made that unrelated startup animation loops, every legacy progress percentage, all inset combinations or all six existing translations were remediated tonight.

## Release evidence

Build succeeded with `assembleOnlineDebug --no-daemon --max-workers=1 --stacktrace`; all 286 unit tests passed with `testOnlineDebugUnitTest --no-daemon --max-workers=1 --stacktrace`. See the retained Gradle logs and test-count JSON files.

- APK: `Mobile-Harness-1.0.25-phase1.apk`
- Size: **113,372,421 bytes** (108.12 MiB)
- SHA-256: `bd8a6871335fef05602824fcae3669ecceee89b267fb9bde50c5606d406c68d9`
- Package: `com.jarves.mh`; version: `1.0.25`; versionCode: `25`
- Signer certificate SHA-256: `47:37:1F:C4:3F:EA:F1:43:9E:9D:8B:D9:8F:04:22:E5:A2:D2:2C:8D:A5:08:D3:9A:26:C3:F8:F6:B2:C8:B2:8A`
- The normal API-28+ verification selects v2 and succeeds. A separate `apksigner verify --min-sdk-version 23 --max-sdk-version 23` check verifies the embedded v1/JAR signature; its output is in `phase1-evidence/apksigner-legacy-v1.txt`. Both signatures are present. The custom debug config enables both, matching the repository’s existing OEM-compatibility rationale. This does not change the app’s actual minSdk 28.
- Embedded runtime bundle hash verified against `dist/runtime-bundles/manifest.json`, including the bytes inside the APK: `a659ab9188956fc4721ca86fb21b5118e0e489f47a5e02ae6b4f2fb423659d78`.
- JDK 17; Android platform 36; build tools 36.0.0 installed (AGP also fetched its default 35.0.0); NDK 28.2.13676358; CMake 3.22.1. Both native submodules checked out.
- The signing key remained outside the checkout. No keystore or workflow changes are included. No tag, release, second PR or merge was created.

Full `apksigner verify --verbose --print-certs` output:

```text
Verifies
Verified using v1 scheme (JAR signing): false
Verified using v2 scheme (APK Signature Scheme v2): true
Verified using v3 scheme (APK Signature Scheme v3): false
Verified using v3.1 scheme (APK Signature Scheme v3.1): false
Verified using v4 scheme (APK Signature Scheme v4): false
Verified for SourceStamp: false
Number of signers: 1
Signer #1 certificate DN: C=US, O=Android, CN=Android Debug
Signer #1 certificate SHA-256 digest: 47371fc43feaf1439e9d8bd98f0422e5a2d22c8da508d39a26c3f8f6b2c8b28a
Signer #1 certificate SHA-1 digest: 3b0369a703a60d02b03d8a52474b62c2f51f4e33
Signer #1 certificate MD5 digest: 5e1d0dbc3f684f9054bbd1d909f52fdc
Signer #1 key algorithm: RSA
Signer #1 key size (bits): 2048
Signer #1 public key SHA-256 digest: 6a08d9fb6218494d3b165301b26553b3dccbdd582205a5a9915c36578f85a969
Signer #1 public key SHA-1 digest: b983f7b19845009f08889994c1f0b63492678f9b
Signer #1 public key MD5 digest: 06d38508f83e23f29aacdabda2a58952
```

The implementation and this report are committed together on `comma/9646123008`; the exact commit and authenticated push result are included in the final Task Message. PR #12 remains open against dev.


## Files changed

- `app/build.gradle.kts`
- `app/src/main/assets/agents/cloud-cli.json`
- `app/src/main/java/com/jarves/mh/capabilities/AgentToolAccess.kt`
- `app/src/main/java/com/jarves/mh/instructions/AgentContextStore.kt`
- `app/src/main/java/com/jarves/mh/runtime/MimoApi.kt`
- `app/src/main/java/com/jarves/mh/runtime/MimoRuntimeBridge.kt`
- `app/src/main/java/com/jarves/mh/runtime/MimoTurn.kt`
- `app/src/main/java/com/jarves/mh/runtime/PhoneAgentRuntime.kt`
- `app/src/main/java/com/jarves/mh/runtime/PhoneCliRuntime.kt`
- `app/src/main/java/com/jarves/mh/runtime/RuntimeApprovalQueue.kt`
- `app/src/main/java/com/jarves/mh/runtime/RuntimeBridge.kt`
- `app/src/main/java/com/jarves/mh/ui/AgentToolsContent.kt`
- `app/src/main/java/com/jarves/mh/ui/KageComponents.kt`
- `app/src/main/java/com/jarves/mh/ui/MainViewModel.kt`
- `app/src/main/java/com/jarves/mh/ui/PhoneAgentsScreen.kt`
- `app/src/test/java/com/jarves/mh/runtime/MimoApiTest.kt`
- `app/src/test/java/com/jarves/mh/runtime/MimoTurnTest.kt`
- `app/src/test/java/com/jarves/mh/runtime/RuntimeApprovalQueueTest.kt`
- `app/src/test/java/com/jarves/mh/ui/MimoAgentSurfaceTest.kt`
- `docs/engineering/agent-adapters.md`
- `docs/releases/1.0.25/README.md`
- `docs/releases/1.0.25/phase1-evidence/apk-badging.txt`
- `docs/releases/1.0.25/phase1-evidence/apk-metadata.json`
- `docs/releases/1.0.25/phase1-evidence/apksigner.txt`
- `docs/releases/1.0.25/phase1-evidence/baseline-tests.json`
- `docs/releases/1.0.25/phase1-evidence/final-tests.json`
- `docs/releases/1.0.25/phase1-evidence/freebuff-0.2.38-help.txt`
- `docs/releases/1.0.25/phase1-evidence/gradle-assembly.txt`
- `docs/releases/1.0.25/phase1-evidence/gradle-tests.txt`
- `docs/releases/1.0.25/phase1-evidence/mimo-arm64-api.json`
- `docs/releases/1.0.25/phase1-evidence/mimo-dark-ready.png`
- `docs/releases/1.0.25/phase1-evidence/mimo-host-api.json`
- `docs/releases/1.0.25/phase1-evidence/mimo-landscape-install-130.png`
- `docs/releases/1.0.25/phase1-evidence/mimo-light-retry.png`
- `docs/releases/1.0.25/phase1-evidence/nested-proot-qemu-failure.txt`
- `docs/releases/1.0.25/phase1-report.md`
- `docs/releases/1.0.25/screenshots/01-drawer.png`
- `docs/releases/1.0.25/screenshots/02-chat-empty.png`
- `docs/releases/1.0.25/screenshots/03-agent-picker.png`
- `docs/releases/1.0.25/screenshots/04-agents-bubble.png`
- `docs/releases/1.0.25/screenshots/05-chat.png`
- `docs/releases/1.0.25/screenshots/12-github-repositories.png`
- `docs/releases/1.0.25/phase1-evidence/apksigner-legacy-v1.txt`
