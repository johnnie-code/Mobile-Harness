# 1.0.25 execution record

The owner's latest order is 1, 2, 3, 4, 25, 26, 27, 28, 29, 30, then 5–24, followed by newly requested item 31. Continue on PR #12 (`comma/9646123008`, base `dev`). Version remains 1.0.25 / 25. No merge, main push, tag, release, workflow edit, or GitHub asset upload. New validation APKs remain local; the owner handles delivery. Earlier Phase 1 uploads predate this instruction and are not authorization to upload another build.

The approved design contract is `kage-design-contract.md` supplied in Task TASK/1796166602.975000. Implementation uses existing Kage/Material surfaces and semantic theme roles. Host tests and fixture renders are evidence of host behavior, never physical-device acceptance.

## Design remediation

- `OperationProgress.kt`: download percentages require valid downloaded/total bytes and a determinate transfer. Extraction and other stages stay indeterminate. Stage labels are polite live regions; byte updates are not. The system animator setting is observed; disabled motion uses static Working text.
- `PocketDevApp.kt`: static startup branding and real stage replace pulse/message carousel; workspace readiness no longer follows a stage fraction. Setup progress uses byte-derived download progress. Startup errors show recovery copy while diagnostics remain explicitly accessible. Status/approval/selection colors use semantic theme roles. Setup and startup error content can scroll with IME/insets; permission actions have a 48dp minimum.
- `AgentScreen.kt`: setup progress preserves indeterminate/stage semantics; the engine selector scrolls instead of squeezing four equal-width labels. Installer failures persist with a retry action. Custom discover/add-key/summary controls have a 48dp minimum; decorative typing loop is static work text.
- `MainViewModel.kt`: carries real indeterminate/byte state without stale transfer counters; installer stdout is kept out of the setup headline; failure copy is safe and recoverable; selected built-in rows show failure/stopped state consistently.
- `RuntimeSetupService.kt`: notification progress is byte-derived for a real transfer, otherwise indeterminate; the notification headline shows the operation rather than raw command output.
- `KageComponents.kt`: named legacy geometry aliases; semantic Ready color plus readable status text; scrollable IME-aware sheets; reduced-motion press feedback; offline banner delegates top inset to its root.
- `KageHome.kt`: owns and consumes the top system inset once, including while the offline banner is visible.
- `PhoneAgentsScreen.kt`: named row geometry and theme status roles; names/descriptions grow; active-operation explanation; operation indicator precedes recovery/cancel actions; existing sign-in/model/diagnostic controls remain.
- `CloudCliAgent.kt`: inspect → install only if missing → verify before launch; the genuine terminal still owns login/ads/permissions.
- `CloudPcModel.kt`: per-agent operation state lives in the ViewModel across surface re-entry; duplicate operations are blocked and failures have safe copy with redacted diagnostics.
- `CloudCliPanel.kt`: one primary Open action runs the real pipeline; explicit Check/Install/Login/Open controls remain. Operation names, retry and diagnostic dialog replace raw exception presentation.
- Tests: `OperationProgressTest`, `OperationSurfaceTest`, `CloudCliPreparationTest`, and the updated `MimoAgentSurfaceTest` cover real byte ratios, reduced motion, readable status, pipeline ordering/cancellation/failure, and production existing surfaces in both themes/large-font landscape.

Validation: **296 tests, 0 failures, 0 errors, 0 skipped** (286 before this remediation). `testOnlineDebugUnitTest assembleOnlineRelease --no-daemon --max-workers=1 --stacktrace` passed. Local APK metadata, certificate and Gradle log are in `docs/releases/1.0.25/design-evidence/`. The local APK was not uploaded. Foreground phone setup now also covers noncancellable older adapters, with notification Stop suppressed when no stop hook exists; Settings/phone setup cannot overlap. Device-only acceptance (cutout/IME/navigation/TalkBack, Android PRoot, physical install-over and actual inference) remains open. MiMo OAuth/custom providers and arbitrary question forms, plus freebuff phone chat, retain the precise blockers in the Phase 1 report. No Codex runtime exists in the starting tree; instruction synchronization is not a Codex adapter.

## Items 3 / 21 — repository context

- `RepositoryActions.kt`: argument-array git operations, current/local/remote branch discovery, validated clean-only switch/create; no force, stash, push or implicit commit.
- `GitHubPromptReference.kt`: strict GitHub origin parsing and issue/PR prompt references with explicitly untrusted excerpts.
- `MainViewModel.kt`: bounded git/gh calls through existing phone runtime authentication, stale-request guards, busy/dirty editor protection and queued prompts during branch mutation.
- `RepositoryContext.kt`, `KageHome.kt`, `KageComponents.kt`: existing GitHub sheet includes local branch controls, remote refresh and first 100 recently updated open issues/PRs as prompt actions. Existing repository picker remains. Wrapped titles, semantic roles, retry/empty/loading states and 48dp actions reuse existing components.
- Tests: actual temporary host git repositories, origin/prompt boundaries, light retry and dark create interaction fixtures. **304 tests, 0 failures, 0 errors, 0 skipped** (296 before). Debug assembly succeeded; expected signer verified. Evidence in `docs/releases/1.0.25/repository-evidence/`.

No actual phone GitHub authentication, PRoot git operation or device install was tested. Branch switch deliberately requires a clean workspace; new branches remain local until an explicit push outside this surface. Item 19 worktree binding is separate. Validation APK remains local; metadata/hash and signer output are recorded in evidence.

## Item 25 — Cloud PC interaction remediation

- `CloudPcScreen.kt`: retains Connection/Control/Terminal/Files/Monitor/Agent/SSH, logs and the existing full-screen immersive desktop dialog. Active machine requests show a named indeterminate operation; stage counters never claim a total percentage. Start/stop/restart cannot overlap. Failed actions have safe copy and explicit Try again; the original response remains in explicit logs. The overlay uses a themed Surface with wrapping, scrolling 48dp keyboard/clipboard/fit/exit/hide controls and safe drawing/IME insets. Hidden controls leave only the Controls restore action. Terminal colors now use semantic roles.
- `CloudPcModel.kt`: one Open desktop request starts a stopped machine, then opens only after an actual ready/running status poll. Cancel stops waiting without claiming the machine was stopped. Disconnect, failed status, control failure and a 120-second wait end the pending open honestly. Per-action errors are recoverable and explicit diagnostics redact the stored key and common credential labels.
- `PcPresentation.kt`: shared ready-status boundary and bounded credential redaction.
- `MainViewModel.kt`: corrected the queued-branch recovery toast to name the existing Steer control.
- `DesktopControlsTest`, `PcPresentationTest`: dark landscape at 1.3x, all retained keyboard/clipboard actions, 48dp targets, light pending launch/duplicate prevention, ready boundary and diagnostic redaction. Existing desktop hide/restore/exit tests remain.

The app-wide Settings → All settings route already restores Connections, automation, backup, runtime, language and diagnostics; this phase retains it. No controls were removed. Cloud PC server provisioning, cutouts/system bars/IME, pointer gestures and physical-device acceptance remain unverified. Renders are host fixtures, not device certification.

Validation: **308 tests, 0 failures, 0 errors, 0 skipped** (304 before). `testOnlineDebugUnitTest assembleOnlineRelease --no-daemon --max-workers=1 --stacktrace` succeeded. Package com.jarves.mh, 1.0.25 / 25 and required certificate verified; local artifact facts in `docs/releases/1.0.25/cloudpc-evidence/`. No upload.

## Item 26 — Skills in the agent-chip picker

- `AgentContextScreens.kt`: extracts the existing per-agent skill sheet into `AgentSkillsAction`, shared by composer and agent-chip picker. Live preference observation refreshes counts across entry points. Composer plugin/skill controls have named accessibility semantics and 48dp targets; context actions wrap rather than overflow. The existing Markdown import/browse/project/per-agent toggle flow stays intact, with safe read/save recovery copy and its actual character limit. Settings child content uses bottom/IME insets beneath the root’s top-inset owner.
- `KageHome.kt`: agent-chip sheet adds the same Skills action. Agent names/descriptions wrap fully and unavailable selection actions honor their existing enabled state.
- `KageComponents.kt`: optional enabled/subtitle-line limits preserve defaults for existing callers; disabled plugin context rows are now semantically disabled and their recovery copy wraps.
- `AgentContextStore.kt`: import revisions notify all active skill entry points; storage layout and per-agent/project defaults remain compatible.
- `SkillContextSurfaceTest.kt`: per-agent toggle reaches the real next-turn prompt, another agent remains disabled, cross-entry count changes, composer accessibility/minimum targets and unavailable plugin semantics. Actual dialog windows are composited for fixture evidence.

Validation: **311 tests, 0 failures, 0 errors, 0 skipped** (308 before). Debug assembly succeeded; com.jarves.mh / 1.0.25 / 25 and required signer verified. Reviewed dark skill sheet, light composer, full agent picker and Settings skill/import fixture. Evidence: `docs/releases/1.0.25/skills-evidence/` plus updated existing screenshots. APK remains local. This is the app-owned Markdown skill library for phone chat agents; it does not claim vendor skill filesystem discovery or remote Freebuff context synchronization (item 30 plumbing). No real-device or model acceptance claimed.

## Item 27 — worktree foundation (item remains incomplete)

- `WorktreeActions.kt`: real argument-array Git worktrees anchored to a clean, unchanged source revision/branch; controlled run/task paths; explicit task commit and uncommitted merge preparation; merge finish/abort retain conflict files and refuse unexpected branches. No force/reset, implicit source commit, push or automatic cleanup.
- `GuestExecutionOptions.kt`: per-task log identities, coordinator-owned foreground option and exact absolute-path Git metadata mounts, including linked source worktrees.
- `RuntimeInstaller.kt`: optional validated same-path mounts keep .git metadata pointers accessible from the guest; existing launch defaults are preserved. Mount destinations cannot escape the guest filesystem.
- `MimoRuntimeBridge.kt`: accepts the shared execution options; scoped launches use unique logs and can delegate notification/stop ownership to a coordinator. Normal phone runs retain their foreground lifecycle.
- `AgentToolAccess.kt`: serializes managed file preparation across runtime instances.
- `WorktreeActionsTest.kt`, `GuestExecutionOptionsTest.kt`: actual host Git worktrees with simultaneous writers, guarded commits, merge/abort/conflict retention, changed/dirty source refusal, linked Git metadata and invalid path/log identifiers. Initial validation found two leading-hyphen checks too permissive; corrected before this commit.

Validation: **320 tests, 0 failures, 0 errors, 0 skipped** (311 before), debug assembly passed, required package/version/signer verified. Evidence: `docs/releases/1.0.25/worktree-foundation-evidence/`. APK remains local. **No parallel-agent UI is exposed by this foundation.** The coordinator, durable board/report-up/merge controls and dedicated foreground owner still need implementation before item 27 can be complete. Android PRoot worktree mounts and real parallel inference have not been verified on a device.

## Item 31 — added owner requirement (not implemented yet)

After the existing required execution order: generate a single full-authorization key inside the app, show key existence, rotate and revoke. An off-device agent must have a genuinely reachable capability API with parity against the app’s real controls (projects, agents/chat, files/code, commands/builds/previews, skills, connected accounts, plugins/MCP, Cloud PC and exposed settings); no artificial per-capability scopes or rate limits. Missing, wrong and revoked credentials must be distinguishable. Enumerate the app-control-to-endpoint map and name every remaining unreachable action and OS/account/reachability boundary. Do not imply an anywhere relay where only LAN access exists. Add tests for randomness/generation, auth failures, rotation/revocation and endpoint coverage. Package/version/signer and no-upload constraints remain. Host/mocked tests must be labeled; physical device acceptance remains open.

## Item 27 — coordinator and recovery checkpoint (item remains incomplete)

- `ParallelRunEngine.kt`: injected existing RuntimeBridge lifecycle, sequential Git worktree registration followed by actual concurrent children. Success requires an explicit SessionCompleted event and returned session cleanup. Separate runtime instances, task/session/approval routing, duplicate-decision guards and acknowledgements prevent sibling permission crossover. Stops, parent cancellation and preparation/runtime failures retain worktrees and review data. Returning without a completion event fails honestly. No production parallel UI is exposed by this checkpoint.
- `ParallelRunStore.kt`: bounded private atomic recovery journal, controlled task/branch/path validation and retained corrupt journals. Restart marks active tasks Interrupted, never resumes a process, never restores a pending permission or invents completion. Finished output remains available.
- `GuestExecutionOptions.kt`, `MimoRuntimeBridge.kt`: original project identity for app-owned skills in child contexts; cancellation checks during server startup preserve Stop requests. Existing serial defaults remain.
- `AgentToolAccess.kt`: skip an identical mh script; otherwise install via executable temporary file and atomic rename, avoiding script truncation underneath another running child.
- `ParallelRunEngineTest.kt`: eight protocol-fixture tests with real host Git worktrees cover overlapping writers, explicit completion, failure review retention, scoped permission IDs/no automatic approval, Stop all, parent cancellation, independent runtime enforcement and dirty-source refusal. RuntimeBridge is simulated in these tests; there is no live-model/device claim.
- `ParallelRunStoreTest.kt`: four host Android/JSON tests cover interrupted-state recovery without approval replay, finished reports, corrupt-journal retention and path rejection. The first validation caught a test mutation that did not change JSON-escaped paths; the fixture now mutates parsed JSON and verifies the actual rejection.

Validation: **332 tests, 0 failures, 0 errors, 0 skipped** (320 before); debug assembly passed, required com.jarves.mh / 1.0.25 / 25 and signer verified. APK stays local. Evidence is recorded in `docs/releases/1.0.25/parallel-coordinator-evidence/`. The dedicated foreground owner, production runtime factory, task board, report-up and explicit merge/conflict recovery UI remain the next work before item 27 can count as complete. `docs/engineering/roadmap-status.md` records the conservative per-item tally. Item 31 and the Render relay option are recorded; no external API relay has been deployed.
