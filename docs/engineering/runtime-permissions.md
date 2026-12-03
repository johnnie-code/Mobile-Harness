# Runtime permission coverage

This is an app-owned approval path, not an OS sandbox. An approved agent runs inside the existing phone runtime and retains the access that runtime already has. Never interpret a denied individual call as revoking prior writes or unrelated processes.

| Runtime | Actual transport | Run grant meaning | Remaining limit |
|---|---|---|---|
| Claude Code | PreToolUse hook → atomic private mailbox tagged with app run ID → serialized inline card → atomic allow/deny response | Exact tool name plus canonical complete tool input; changed inputs ask again | Hook/mailbox host smoke and Kotlin/Compose tests do not prove pinned CLI or Android execution. Four-minute hook expiry denies. |
| MiMo Code | Existing server permission.asked and permission/{id}/reply | App repeats a once reply only for the same permission name, patterns and metadata. Vendor patterns may cover different underlying arguments; the card explicitly says so. | No native always grant or persisted vendor permission rule is written. OAuth/custom providers and arbitrary question forms remain open. |
| Antigravity | Existing headless driver has no supported approval-reply channel | None | Existing explicit headless bypass mode remains; an inline runtime permission channel cannot be claimed. |
| DeepSeek Harness / generic phone CLIs | Existing headless drivers expose no approval channel | None | No fabricated permission events or session grants. |
| freebuff | Genuine remote terminal | Native interactive terminal only | No supported phone headless prompt/event transport. |
| PocketForge | Shared Claude runtime | App tool grants remain disabled | Needs its own auth identity. |

Run grants exist only in process memory and are cleared at run shutdown. They do not cross conversations/runs/restarts and do not change Android phone-control grants or external plugin settings. Stop remains available while a decision is pending. The inline card identifies the requested action, paths and command where the protocol supplies them; once/run/deny targets wrap and have at least 48dp height. Reply failures remain visible with recovery copy.

The installed shell wrapper defers to native Claude permission handling when there is no app run ID, preserving standalone terminal use. For app-managed runs, the shipped Node hook reads bounded JSON, requires the app run identity, uses private atomic request files, rejects malformed/oversized/symlink replies and emits no implicit approval. The app rejects mismatched run IDs and malformed input. Hook protocol reference: https://code.claude.com/docs/en/hooks (PreToolUse `hookSpecificOutput.permissionDecision`). Host validation: `python3 tools/validation/claude-permission-smoke.py`; this executes the shipped hook, not a simulation of its decision function. It does not invoke Claude, inference or Android services.
