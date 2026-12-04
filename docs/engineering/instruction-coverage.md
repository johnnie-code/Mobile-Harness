# Owner instruction coverage

One app-owned, versioned USER.md / AGENTS.md editor remains the source. Save requires a visible diff review. Managed blocks include explicit USER → global AGENTS → project AGENTS → per-agent precedence; current user requests remain authoritative. Marker lines are reserved, and malformed managed files stop synchronization instead of truncating user text.

| Surface | Actual behavior | Limit |
|---|---|---|
| App-managed phone chat | MainViewModel reads current saved documents and enabled skills at every new/queued turn before RuntimeBridge.startSession | Model obedience is not enforceable or device-verified |
| MiMo parallel tasks | MiMo bridge injects current source-project owner/skill prompt before each child turn | No live-model acceptance |
| Local runtime spawn | AgentToolAccess.prepare reasserts managed files independently of app-tool grants | Existing processes can cache native config; current chat prompt still includes saved documents |
| Claude native file | `/root/.claude/CLAUDE.md` | Existing unmanaged bytes retained |
| Codex native file | `/root/.codex/AGENTS.md` | No Codex runtime exists; config synchronization is not an adapter |
| MiMo native file | `/root/.config/mimocode/AGENTS.md` | Confirmed from official source `packages/cli/src/session/instruction.ts` and `packages/shared/src/global.ts`; current bridge does not override MIMOCODE_HOME/XDG_CONFIG_HOME |
| freebuff equivalent | Local `/root/.AGENTS.md`; actual catalog freebuff isolated Cloud PC HOME `.AGENTS.md` | Real freebuff remains a remote interactive terminal, with no headless turn hook |
| Other catalog terminals | No verified per-vendor global mapping | Not advertised as synchronized; requires each vendor’s documented instruction mechanism |

Freebuff path evidence: CodebuffAI/freebuff `sdk/src/run-state.ts::loadUserKnowledgeFiles` and its `sdk/src/__tests__/user-knowledge-files.test.ts` select home `.AGENTS.md` before `.CLAUDE.md`; `common/src/constants/knowledge.ts` recognizes project AGENTS.md/CLAUDE.md. This is read-only source review, not use of its SDK as a replacement runtime. Sources reviewed on 2026-12-02; the main source is newer than the pinned CLI, and native model consumption in pinned freebuff 0.2.38 has not been tested.

Remote synchronization happens before each app-requested Open/login/PTY attach, under a filesystem lock, using UTF-8 bytes and atomic private replacement. It does not write into the project tree or commit instructions into somebody’s repository. Empty owner documents remove only managed blocks. Symlinks, invalid UTF-8, overlarge files and unmatched markers fail honestly. No CLI process is started or restarted by synchronization alone. The UI says explicitly that already running terminal sessions may cache instructions and must start a new native session to reload. There is no claim of per-terminal-turn reassertion.

Item 30 remains **partial**: app chat/local known native files and freebuff Open synchronization are real, but literal every-agent/everywhere/per-run coverage requires verified vendor mappings and a supported turn/config-reload protocol for remote terminal sessions. Forcing restarts would discard active interactive state; patching vendor binaries or pretending a terminal submit hook exists is not implemented. No physical-device or live-model instruction-following acceptance is claimed.
