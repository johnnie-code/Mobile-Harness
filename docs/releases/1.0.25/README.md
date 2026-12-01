# 1.0.25 — agent context workspace

This branch is an ongoing implementation of the owner's feature list. The first tranche restores navigation/settings and adds reusable instructions and skills. Version 1.0.25 / code 25 is reserved for the complete 30-item build. Intermediate signed builds are internal validation only and must not be uploaded or distributed. No authenticated phone or Cloud PC session is claimed by UI fixtures.

## First tranche

- **1:** Bottom navigation hides in chat detail, Cloud PC, keyboard and modal flows, and Settings detail routes. The history drawer still reaches other destinations.
- **2, partial:** `@` opens a built-in app-tools plugin picker. Selecting an authorized plugin adds a removable context chip; sending includes its context. Selection never grants tool access.
- **3, partial:** GitHub header action lists repositories from the connected account, filters them, and opens an existing local project or clones the default branch through the existing authenticated clone path. Active turns retain their workspace. Sign-in remains available through Projects. Branch switching/creation and issue/PR selection are follow-up work.
- **4/24, partial:** Settings → Plugins restores the built-in MCP app-tools provider, shows its actual tool names/descriptions and permissions, and extends its per-agent switches to the existing phone adapters. Third-party MCP URL/JSON import is not included yet.
- **25:** Cloud PC suppresses app bottom navigation. Its desktop dialog explicitly uses edge-to-edge immersive system bars and reapplies hiding on window focus. Hide controls removes the entire toolbar except a small restore control. The existing Agent jobs tab is reachable again. Settings → All settings restores the older real settings and callbacks for connections, automation, backup/restore, diagnostics, runtime/dev stacks, language, account/model options and updates, while preserving the current main Settings layout.
- **26:** Import Markdown into app-owned global/project skill directories; enable independently for each agent. Composer toggles show the enabled count. Enabled content is included automatically on each new turn, with its source filename in the run timeline. Importing never executes scripts. This is app-managed skill storage; filesystem-wide discovery of arbitrary vendor skill directories is not claimed.
- **30, partial:** One versioned USER.md/AGENTS.md editor with full before/after review on save, saved history and restore-to-draft. Both documents are sent on each new turn, including explicit precedence instructions. Local spawns reassert managed blocks in `~/.claude/CLAUDE.md` and `~/.codex/AGENTS.md`, independent of app-tools permissions. Unmanaged text is preserved, duplicate managed blocks are consolidated, and broken markers refuse to overwrite the file. Remote Cloud CLI config synchronization, other vendors' global paths, and project/per-agent-file provenance remain to be integrated.

Existing camera/file attachments, queued follow-ups, Stop, live timeline and foreground runtime execution are retained. Additional 5–24 work is not claimed by this tranche.

## Next wave in this same Task/PR

Per the owner's latest direction: finish external MCP plugins (4/24), freebuff/MiMo adapters (28), phone-control permission cards/audit/services (29), orchestrator/worktree board (27), then remaining 5–24. Keep PR #12 open into dev. Publish only once the whole list is implemented and verified. Do not substitute placeholders for working integration.

## Validation

Baseline commit 130603c passed all 259 local unit tests and both PR CI checks. Production Compose screenshots use Robolectric fixture state; they are not authenticated device captures. External plugin work is still under validation. Internal signed release assembly and measured APK metadata are tracked separately; matching package and signer do not claim a physical-device update test. Package remains `com.jarves.mh`; version is configured as `1.0.25` / `25`.
