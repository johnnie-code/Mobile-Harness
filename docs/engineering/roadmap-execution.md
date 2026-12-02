# 1.0.25 execution record

The owner's latest order is 1, 2, 3, 4, 25, 26, 27, 28, 29, 30, then 5–24. Continue on PR #12 (`comma/9646123008`, base `dev`). Version remains 1.0.25 / 25. No merge, main push, tag, release, workflow edit, or GitHub asset upload. New validation APKs remain local; the owner handles delivery. Earlier Phase 1 uploads predate this instruction and are not authorization to upload another build.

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
