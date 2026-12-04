# Freebuff and MiMo Code integration work

Item 28 remains in progress. MiMo now has a phone bridge using the existing agent registry and UI; freebuff remains on its genuine Cloud PC terminal. See the [Phase 1 report](../releases/1.0.25/phase1-report.md) for test counts, release evidence and explicit limits.

## MiMo Code

The official 0.1.18 executable exposes a localhost server API. Kage's transport uses HTTP Basic authentication, refuses redirects and non-loopback URLs, reads bounded SSE events, discovers connected providers/models, creates sessions, submits prompts and sends explicit `once`/`reject` permission replies. It does not use `run --dangerously-skip-permissions`. Event mapping filters sessions and user messages, applies text deltas as replaceable part snapshots, maps tool/permission events and requires an observed busy state before accepting idle as completion.

`tools/validation/mimo-server-smoke.py /path/to/mimo` checks an unmodified host binary in a real PTY with an isolated temporary home. It makes no model request. The 0.1.18 host binary passed authentication, health, event subscription, session creation and provider discovery checks; see `mimo-host-smoke.json`. This does not validate Android PRoot/ARM64 execution.

Phase 1 adds the official pinned installer/detection, PRoot PTY lifecycle, authenticated subscription before prompting, foreground service/stop/cleanup, workspace checkpoints, discovered-model choice, explicit permission cards and managed global instructions. Still missing: question-answer forms, upstream OAuth/custom-provider setup, a separate upgrade surface, and live Android/account validation. The current key entry supplies an Anthropic API key. Unsupported questions fail explicitly; they are never auto-answered.

Official sources: https://github.com/XiaomiMiMo/MiMo-Code (server routes, session bus schema and installer). The install script is https://mimo.xiaomi.com/install; the same repository's `install` script is available when that origin cannot be reached.

## Freebuff

Official 0.2.38 is a terminal UI. Its CLI deliberately has no headless prompt argument. Do not borrow Codebuff's `--prompt` flags, silently trust agents, inject preloads, patch its ad flow or claim that terminal exit means a chat turn completed. A genuine PTY terminal integration is required; permissions and model selection must follow supported upstream controls. The npm wrapper supports Linux ARM64 and verifies the downloaded binary checksum.

Global house instructions are read from `~/.AGENTS.md` (preferred) or `~/.CLAUDE.md`. This is distinct from Claude Code's `~/.claude/CLAUDE.md`.

Official sources: https://github.com/CodebuffAI/freebuff (`cli/src/cli-args.ts`, `sdk/src/run-state.ts`, and the user-knowledge-file tests).
