# Authorized integration locations

Paths and line numbers refer to this restore commit.

- `app/src/main/java/com/jarves/mh/model/Models.kt`: `OPENCODE_GO(` 35; `val customHeaders:` 170; `fun parseCustomProviderHeaders` 183
- `app/src/main/java/com/jarves/mh/data/AppPreferences.kt`: `fun saveClaudeCustomHeaders` 276; `fun loadClaudeCustomHeaders` 285; `customHeaders =` 347
- `app/src/main/java/com/jarves/mh/network/ProviderApiClient.kt`: `class ProviderApiClient` 15; `fun openCodeGoHeaders` 372
- `app/src/main/java/com/jarves/mh/ui/MainViewModel.kt`: `fun finishOnboarding` 2506; `suspend fun discoverModels` 3157; `suspend fun validateProvider` 3166
- `app/src/main/java/com/jarves/mh/runtime/RuntimeBridge.kt`: `ANTHROPIC_CUSTOM_HEADERS` 101
- `app/src/main/java/com/jarves/mh/runtime/DshRuntimeBridge.kt`: `withOpenCodeGoSession(if` 118; `AgentSkillSession.prepare` 138; `route.headers.isNotEmpty` 502; `val headers:` 747; `fun withOpenCodeGoSession` 761; `ProviderKind.OPENCODE_GO ->` 807
- `app/src/main/java/com/jarves/mh/runtime/ClaudeRuntimeBridge.kt`: `AgentSkillSession.prepare` 172; `fun coexistingClaudeMcpArguments` 1191
- `app/src/main/java/com/jarves/mh/runtime/AntigravityRuntimeBridge.kt`: `AgentSkillSession.prepare` 352
- `app/src/main/java/com/jarves/mh/runtime/RuntimeInstaller.kt`: `fun requiredAntigravityUpdate` 459; `private suspend fun installAgyRelease` 486; `extraBinds:` 1601; `prepareAgentWorkspace:` 1602
- `app/src/main/java/com/jarves/mh/runtime/AgentSkillSession.kt`: `suspend fun prepare` 19; `internal fun mergeMcpConfigs` 59
- `app/src/main/java/com/jarves/mh/runtime/ManagedMcpServers.kt`: `class ManagedMcpServers` 92
- `app/src/main/java/com/jarves/mh/ui/ParallelTaskBoard.kt`: `First-time parallel-task setup` 128
