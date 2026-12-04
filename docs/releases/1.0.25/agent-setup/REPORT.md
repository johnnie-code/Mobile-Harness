# Agent setup and execution repair · 1.0.26 (27)

## Scope and release provenance

The default branch is still the 1.0.10 line. The recorded 1.0.24 release is `3e4c835` on dev; the measured 1.0.25 APK records `d5275fa`, versionCode 25, in `docs/releases/1.0.25/api-keys-evidence/apk.json`. This patch starts from the 1.0.25 branch `origin/comma/9646123008` at `d61f01e`, preserving that release's features. Per the integration steer, the fixes PR targets `comma/9646123008`, not main. Head is `comma/5763337216`. No release-to-main merge is included; both the release line and this fixes PR remain unmerged until separately reviewed. No 1.0.24/25 git tag exists in this checkout.

The 1.0.24 → 1.0.25 diff adds MiMo transport and model discovery, shared owner instructions and plugins, parallel runs, Claude approval hooks, planning, compaction, and incoming app API keys. The last API-key change authenticates callers of the app's local server; these incoming keys are not credentials for Anthropic, Google, GitHub or other model providers.

## Established defects

1. **Cross-agent credential corruption (inherited from 1.0.24, still present in 1.0.25).** `MainViewModel.saveAgentLogin` wrote every guest credential except Copilot/Kiro into the global `ANTHROPIC` slot as well as its own slot. `phoneAgentSecret` then fell back to that mutable global slot for every other guest. Saving a different credential could replace the account used by Claude/DeepSeek Anthropic profiles and all guests without an explicit credential. The UI could still call these agents ready because it tested only presence. Credentials now have independent encrypted slots. Existing shared credentials are copied once into previously unset guest slots to preserve working installs; future changes cannot leak across agents. A previously overwritten credential cannot be recovered automatically: the owner must enter the correct credential in that agent's setup.
2. **Shared startup failure handling.** `startPrompt` set `isRunning=true` and invoked `RuntimeBridge.startSession` without a catch. An exception escaping bridge startup had no terminal event, so the running state and follow-ups could remain stuck. A shared cancellation-aware boundary now delivers `SessionFailed` to the existing event reducer, which clears running/approval state and persists the visible failed timeline. This is tested by injecting a startup exception for every catalog ID; it does not assert that every real bridge throws on a phone.
3. **Configuration/selection mismatch.** Agent cards called `selectChatAgent`, which persisted selection and started installation. Readiness checked credentials/install markers rather than endpoint/model validity; sending checked transient `phoneLoginNeeded` and `phoneAgentName` flags. Setup now uses the same schema for missing-item status, validation and the send gate, including queued sends. Missing/invalid config opens setup before adding the user message or starting a run. Empty, partial and invalid configs cannot save.
4. **Hardcoded models.** Six guest adapters always passed `claude-sonnet-4-6`. Their setup model field now reaches the actual CLI argv; other adapters keep their genuine account/default/model-discovery mechanisms rather than showing controls they cannot honor.

These are concrete reproducible defects. No phone logs or account credentials were supplied, and no live model request or ARM64 phone execution was performed. A single cause explaining the owner's statement that *every* agent failed has not been established; this report does not claim the fixes certify all agents on the owner's device.

Baseline source evidence in `d5275fa:app/src/main/java/com/jarves/mh/ui/MainViewModel.kt`: shared fallback at line 467, readiness at 2487, the shared provider overwrite at 2609, request preparation at 5534, unguarded initial launch at 5608 and unguarded credential retry at 6113. The new boundary covers both launches and synchronous preparation. Guest failures also no longer rotate an unrelated provider's key pool.

`python3 tools/validation/agent-startup-regression.py` compiles the production helpers and a fixture restoring the exact old shared write / exception propagation. It requires all three legacy scenarios to fail and all three repaired scenarios to pass. This is a JVM replay of those effects, not an ARM64 APK reproduction.

## Execution path audited

`PhoneAgentCard` / Chat picker → setup → explicit save → `selectChatAgent` → `openAgent` → registry/runtime → `startPrompt` → provider profile and own credential → CLI argv/environment / MiMo transport → runtime events → `onRuntimeEvent` → transcript/work-item rendering → `persistMessages`. Existing decoder, checkpoint and history tests remain part of the full suite. Production bridges retain real provider/API behavior; no fake response or success fallback was introduced.

## UI changes

- Cards and the Chat picker open a full-screen per-agent setup destination without changing selection. Save and use explicitly selects and prepares the runtime.
- Shared schema supports text, secret, select, number, toggle, URL and absolute-path validation; actual fields follow agent metadata and supported runtime options. Google sign-in and MiMo discovered models retain their dedicated flows. Free-code truthfully needs no credential.
- Agent identity, connection/model sections, a missing-item count and error list, masked secrets with accessible reveal controls, descriptive help, provider names, fixed primary action, and separate runtime progress/retry/log controls.
- Material 3/Kage colors and type, 8/16dp spacing, wrapping content and scrolling, IME padding, appropriate keyboards, 48dp minimum actions. Required fields gate the primary action. Saving prevents duplicate submission; confirmed persistence failures retain entries for retry; saved status does not claim provider verification.
- Secrets stay in memory while editing and in the encrypted vault when saved; they are never placed in saved-instance-state form drafts.
- Compose previews cover empty/partial, invalid/dark/large-font, saving and saved states. Robolectric interaction checks cover empty/partial, valid save, saving, saved and save error; screenshots are production Compose fixture renders, not phone/network verification.

## Signing

Per the owner’s follow-up, versionName is 1.0.26 and versionCode is 27, newer than the installed 1.0.25 (26) build. The keystore was downloaded from the supplied Base44 URL, stored outside the checkout, and verified before APK assembly. Existing `*.keystore` and `*.jks` ignore rules already cover keys. Debug packaging now refuses a missing signing environment; partial sets already failed configuration. Unsigned unit-test tasks still work without signing variables.

The Task’s attached final report records the exact APK source commit, full test results, certificate verification outputs and artifact measurements. The keytool output and JVM regression replay are also retained beside this repository report.
