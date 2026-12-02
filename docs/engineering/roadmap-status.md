# Roadmap status — 1.0.25

Conservative implemented count: **16 / 31**. “Done” means code plus repository/host evidence, not physical-device acceptance. Foundations do not count as completed features. Other existing features remain in progress until their complete required behavior is audited. No new APK is distributed while this run remains incomplete.

| Item | Status | Evidence / remaining work |
|---|---|---|
| 1 | Done | Bottom-bar policy tests; Phase 1 starting-state audit. |
| 2 | Done | Composer @ selection → removable plugin chip → granted plugin prompt prefix; existing production source and skills surface tests. |
| 3 | Done | 7d9a054; repository sheet, branch/create and issue/PR prompts; repository-evidence. |
| 4 | Done with accepted transport limit | Plugins list/detail/grants/import; starting-state audit. Streamable HTTP only; no Cloud PC forwarding. PocketForge grants disabled pending own auth identity. |
| 5 | Done for app-owned prompt shortcuts | ComposerCommands: searchable /plan, /review, /test, /explain, /fix drafts; no vendor slash API claim. Composer input evidence. |
| 6 | Done; device acceptance open | Explicit camera/gallery/files, private unique FileProvider output, bounded import and conversation identity checks. Composer input evidence. |
| 7 | Done; Android service/device acceptance open | Real SpeechRecognizer, hold/release and accessible toggle, final-only draft insertion, permission/error/cancel recovery. Android service may need network. Composer input evidence. |
| 8 | Done | Mid-run queue in MainViewModel; starting-state audit. |
| 9 | Partial with explicit protocol limit | Stop, queue/Steer correction and native local-worker pause/continue for Claude/Dsh/Antigravity/PhoneCli. MiMo has no safe pause API; remote inference/billing/timeouts are never claimed paused. Native Android signaling acceptance remains open. |
| 10 | Partial across adapters | Claude tagged hook/mailbox and MiMo real server once/reject, serialized inline once/run/deny cards and explicit grant scopes. Antigravity/Dsh/generic CLI headless modes lack approval channels; pinned Claude/Android acceptance remains open. See runtime-permissions.md. |
| 11 | Partial with explicit enforcement limit | Saved per-chat editable checklist, Markdown import, manual checkmarks, explicit save/approve/revoke and per-turn context. App-owned draft instructions are not native read-only enforcement; unsupported write-gate protocols remain open. |
| 12 | Partial at per-edit chronology | Real checkpoint file cards in chat and exact hunk feedback into editable draft; snapshot hash/ranges, binary/oversize honesty, existing Keep/Undo preserved. Adapters capture at turn end, not an immutable record of every tool edit. |
| 13 | Done with explicit measurement limit | 2px composer rule + sheet; one-tap compaction keeps the first request and last six turns and replaces the rest with a local note that quotes the user; card expands back; history sent to the agent is the compacted list; per-chat persistence. 413 green tests. Limit: no adapter reports token usage yet, so the number is an estimate from the real transcript and the percentage is taken against a user-set compact budget, labelled as such. Measured counts and real window sizes arrive with item 15's capability work. |
| 14 | In progress | History exists; complete inbox status behavior requires audit. |
| 15 | In progress | Agent/model pickers exist; effort and runtime capability coverage require audit. |
| 16 | Done | Expandable run timeline/terminal; starting-state audit. |
| 17 | In progress | Foreground notifications exist; approve/answer/open actions remain. |
| 18 | Done | Foreground runtime execution service; starting-state audit. |
| 19 | In progress | Worktree foundation only; per-chat binding and PR action remain. |
| 20 | In progress | Message fork behavior requires audit. |
| 21 | Done | 7d9a054; branch switch/new and issue/PR prompts; repository-evidence. |
| 22 | In progress | Fuzzy path autocomplete requires audit. |
| 23 | In progress | Cloud PC health exists; full bridge/QR behavior requires audit. |
| 24 | Done with accepted transport limit | Plugin detail and URL/JSON import; starting-state audit. Same limits as item 4. |
| 25 | Done | aee7e27; themed fullscreen/hideable controls, named progress and actual-ready launch; 308 green tests, cloudpc-evidence. |
| 26 | Done for app-owned phone skill library | a8624f1; import/browse/per-agent toggle in Settings, composer and chip; 311 green tests, skills-evidence. Vendor filesystem discovery/remote freebuff sync not claimed. |
| 27 | Done for MiMo parallel tasks | Production foreground coordinator, separate worktrees, durable board, scoped permissions, report-up and explicit review/commit/merge recovery; 340 green tests and real x64/ARM64 two-server protocol smoke. No device/live-model acceptance or automatic model synthesis claimed. |
| 28 | Deliberately deferred at accepted limits | c51e145 real MiMo bridge. Freebuff has no supported headless prompt/event protocol; genuine remote terminal retained. MiMo OAuth/custom providers and arbitrary question forms remain open. |
| 29 | Done with platform limits; device acceptance open | Real call/SMS fallbacks, user-enabled Accessibility/notification services, once/session/always grants and audit, pinned native Wi-Fi ADB on ARM64 Android12L+. 354 green host tests; phone-control-evidence. Actual phone permissions/actions/pairing remain unverified. |
| 30 | Partial with explicit protocol blockers | Versioned diff editor, known local files reasserted at spawn, per-chat-turn prompt injection, freebuff remote Open sync; instruction-coverage.md. Other vendor mappings and persistent-terminal per-turn reload have no verified contract; no native pinned freebuff/model acceptance. |
| 31 | Done with stated parity limits | 9d1f3c0; in-app key lifecycle (create/rotate/revoke, hashed, shown once), distinct auth failures, `/v1/ledger` generated from the live registry. Loopback only, so another machine needs `adb forward`; device, provider and Cloud PC endpoints are marked limited, never full. |

Required order: 1, 2, 3, 4, 25, 26, 27, 28, 29, 30, then 5–24, then 31. Accepted limits remain explicit; they do not count as full completion of item 28. Package/version/key stay fixed; no releases/tags/workflow edits/uploads.
