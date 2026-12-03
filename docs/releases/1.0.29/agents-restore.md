# Agents restore — 1.0.29 (30)

Upstream source: `techjarves/Mobile-Harness` main `60e1172082f43f1e38fdf57da5a0b1502df041dc` (confirmed latest main during restoration). Fork starting point: `f3976ee16e6f74e967f21c3bb419f03c52211cad`; merge base `652b47a71e57bb1e3199aaf1f0717fdd48ea7fbe`. The restore uses the latest upstream state, not the merge base.

## Restored agent behavior

- Original AgentScreen cards, installation/update guidance, provider credentials, saved key management, connection validation, model selection, custom endpoints/headers, and Antigravity Google URL/code/license/model/effort setup.
- Only Claude Code, DeepSeek Harness and Antigravity appear in the hub, first-run setup, settings agent list and chat agent chooser. Original provider/onboarding setup replaces the fork setup redirect. Original MCP setup opens from the hub.
- Original Antigravity auth controller, model cache/refresh and minimum CLI 1.5.20 setup/update support are restored. Other installers and worker/session bridges retain fork behavior.
- Removed AgentSetup.kt, AgentSetupScreen.kt and AgentSetupTools.kt, their schema/form/catalog browser and fifteen setup destinations. Dropped the fork surface entries for PocketForge, Pi, Crush, Copilot CLI, OpenCode, Kilo, AlphaCode, Clai, Kiro, Free-code, Miii and MiMo Code. Their runtime adapters remain where non-agent code depends on them.

## Authorized integrations and compatibility adapters

1. Custom HTTP headers: Models.kt ProviderProfile/parser; AppPreferences.kt endpoint-scoped encrypted vault persistence; MainViewModel.kt save/discovery/validation; ProviderApiClient.kt original discovery/validation; RuntimeBridge.kt ANTHROPIC_CUSTOM_HEADERS forwarding exactly on the original custom-provider path.
2. OpenCode Go: Models.kt provider/preset/protocol; ProviderApiClient.kt original User-Agent and x-opencode-session discovery/test headers; DshRuntimeBridge.kt dedicated route, headers field, withOpenCodeGoSession with stable project id, and settings serialization. Other DSH routes retain fork behavior.
3. Original MCP: ManagedMcpServers.kt, McpConnectionTest.kt, McpServersScreen.kt and assets/mcp/probe.cjs. AgentSkillSession.kt stages the original managed MCP configurations and native arguments/binds. ClaudeRuntimeBridge.kt, DshRuntimeBridge.kt and AntigravityRuntimeBridge.kt add only its lifecycle, arguments and binds. RuntimeInstaller.process adds default-empty binds and a default-true workspace-preparation flag needed by the original MCP probe. The fork's independent plugin/skill transport remains intact.
4. Non-agent compatibility: ConnectionsModelChoice.kt preserves the former shared picker; ConnectionProviderApiClient.kt is byte-identical to the starting client's source except the class name, preserving its richer metadata/parser behavior for Connections. ConnectionsContent.kt and its existing client tests reference the renamed copy. Plugin/skill target names/order are preserved independently through pluginAgentTargets. MainViewModel inlines the deleted resolveAgentSecret helper’s exact own-key-or-legacy expression in the existing one-time credential migration; this preserves its behavior without keeping the deleted setup schema. The chat picker retains the existing skill and parallel-task actions through an optional workspace-actions slot around the original chooser. Retained POCKETFORGE enum branches support existing runtime/session code but are filtered from the original agents surface. RuntimeInstaller.verifyGuest returns the output it already captured, required by upstream's staged Antigravity version verification; existing callers/verification behavior remain unchanged. AGY alone opts into upstream's verified partial-download reuse and expected-size handling; the generic download path retains the fork behavior for all other callers.
5. Explicitly authorized Parallel tasks change: removed its MiMo setup callback/button and replaced the dead setup instructions with a clear first-time-setup-unavailable message. Already-configured run conditions, controller and runtime remain unchanged. No MiMo setup route or adapter is retained.
6. Version is the only other unrelated product change: 1.0.29, code 30. Package, branding, keystore, CI, worker control, histories, plugin implementation and other screens are retained. Build-host CA trust was repaired by adding the sandbox's actual download CA to the local JDK truststore; TLS verification remains enabled and no truststore is committed.

## Verification and evidence

Installable APK: **https://gofile.io/d/DNle84Hc**. Package `com.jarves.mh`; version `1.0.29`; versionCode `30`. Size **122,591,887 bytes**; SHA-256 **`701e877e21a54620122f80b94b5c33acf82ae1cea45b87f62a20dcb0f6f15d82`**.

`apksigner verify --verbose --print-certs` verifies the signature and certificate SHA-256 **`47:37:1F:C4:3F:EA:F1:43:9E:9D:8B:D9:8F:04:22:E5:A2:D2:2C:8D:A5:08:D3:9A:26:C3:F8:F6:B2:C8:B2:8A`**. `aapt2 dump badging` confirms the package and version. A fresh anonymous Chromium context downloaded all bytes; the downloaded SHA-256 matches exactly. The anonymous HTTP response is 200 with `Content-Type: application/vnd.android.package-archive` and `Content-Length: 122591887`. This supersedes the earlier intermediate link ending `ht4GRqTF`.

The Task rejects individual files over 50 MB. The complete signed APK is therefore also preserved as three raw attachment parts, with reassembly instructions and a verified concatenated hash; the public link serves the single installable APK. Screenshot and evidence archives are attached separately. Gofile is a public temporary host and may remove inactive files.

The initial station interruption preserved disk contents: source patch, toolchain, keystore, fixtures, initial results and intermediate APK. Interrupted Gradle processes were restarted, and the final APK was rebuilt from the surviving corrected production source. Source changes are committed and pushed to the existing PR #15. Machine-readable file, integration-line and test inventories are in `evidence/`; see also the [explicit file/line inventory](integration-locations.md). The APK production source is commit `6a66904`; later changes are fixture/evidence/report updates.

Full Gradle unit-test regression (`--continue`, all variants):

| Variant | Tests | Passed | Failed | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: | ---: |
| Online debug | 488 | 488 | 0 | 0 | 0 |
| Offline debug | 488 | 488 | 0 | 0 | 0 |
| Online release | 488 | 421 | 67 | 0 | 0 |
| Offline release | 488 | 421 | 67 | 0 | 0 |

Total: 1,952 test executions, 1,818 passed, 134 failed, 0 errors, 0 skips. Every release failure has the same cause: Robolectric cannot resolve `com.jarves.mh/androidx.activity.ComponentActivity`. The unchanged Gradle configuration declares `ui-test-manifest` as `debugImplementation` only (`app/build.gradle.kts:258`); release UI tests fail before rendering. The shipping online-debug suite passes completely. No release test was excluded, ignored, or counted as passing. Full XML results and exact failed test names are in the evidence archive.

Other project checks: Node app-tool suite 1/1 passed (0 skipped); Python migration scenario 1/1 passed; agent startup regression 3/3 corrected checks passed, with 3 legacy negative controls failing as expected; Claude permission smoke 9/9 passed. These host checks do not execute a native Android agent.

The final MCP-editor focused check passed 1/1; the final provider-onboarding capture check also passed 1/1 and follows the actual application's `initialStep=1` entry. Earlier captures included the preceding compatibility step, which remains documented separately by first-run runtime evidence.

Screenshot inventory (light and dark, except the MCP editor, verified in light only):

- 01–03: original hub and Claude Code / DeepSeek Harness / Antigravity cards, including not-installed guidance.
- 04–07: Claude API-key setup, original provider list including OpenCode Go, DeepSeek Go setup, custom keyless endpoint and custom headers.
- 08–11: Antigravity Google sign-in, code submission, connected account, original model selection.
- 12–13: original MCP list and add-server editor.
- 14–17: first-run language, runtime, provider onboarding and Antigravity code onboarding.
- 18–21: settings Agents entry, original provider model selection, independent Plugins entry, original chat agent chooser.

The attempted dark MCP editor capture is byte-identical to its light render because the raw-window fixture cannot settle that theme change; it is omitted from the delivered screenshot inventory rather than labeled as dark evidence.

These are explicit installed/not-installed, signed-in/signed-out and provider fixtures, with callback interaction assertions. They demonstrate layout and navigation contracts, not real remote authentication.

Test accounting preserves the initial complete run (480 tests, 4 failures, 0 errors, 0 skips) and the intermediate focused run (41 tests, 1 failure) in the attached evidence. The first failures were obsolete provider-count/auth/chooser expectations and a lazy-row scroll requirement; the remaining focused failure was fixture clock idling in the MCP editor. The editor fixture now waits for initial store loading and targets the actual popup item. Because the original dialog continually requests layout under Robolectric, the fixture reads the real editor semantics and draws its native windows directly instead of relying on global idleness. No production MCP behavior was changed to accommodate rendering.

Six suites (42 tests) for the removed fork-only schema/catalog/cards/setup were retired with that implementation; Two further tests for deleted fork-only OAuth helpers were retired, and the strict fork URL assertions were removed in favor of upstream auth behavior. The removed assertions and adjusted auth expectations are listed in `source-audit.json`. They are not reported as passing tests or hidden as skips. The replacement upstream behavior and managed MCP/Go support have dedicated tests.

Native MiMo smoke scripts require an external native runtime and were not executed. Existing-configured parallel tasks are protected by the retained runtime/controller and regression fixtures, not a claimed live phone run.

All screenshot captures are Robolectric native Compose JVM renders with named fixture state, not Android device captures. No live Google login, real phone installation/update, native ARM64 agent execution, or paid provider authentication is claimed.
