# PF11: NEX and app tools

Built on PF10's floating pill and existing theme. Version 17 / `1.0.16-pf11`.

## NEX screens and storage

The five root destinations are Projects, Agents, NEX, Activity and Settings. Activity has Feed, Checkpoints and Vault chips; Vault is two taps from another root destination. Existing project Files and workspace navigation remain intact.

NEX has Inbox, Notes, Projects and Tasks chips. No sample records are seeded.

- Inbox: offline single-field capture, an item count and conversion actions to Notes, Projects or Tasks. Conversion writes both collections atomically.
- Notes: selection-aware Markdown formatting toolbar for bold/italic, headings, lists, fenced code, quotes and checklists; rich-text preview; named folders, pinning, search, creation/update timestamps and deletion. Markdown is the durable format, not HTML or a WYSIWYG document model.
- Projects: ideas/briefs, status, numeric progress, plan sections, milestone text/checklists, linked notes, linked task summaries and archive. Saved ideas can be promoted through `MainViewModel.executePhoneProject(create)` → the existing `createProject`; the NEX item stores only that code project's ID. Promotion serializes competing requests and completes the link even when opening the new workspace disposes the NEX screen.
- Tasks: title/notes, P0–P3, optional local due date, overdue color, todo/doing/done/blocked, optional NEX project, status filters, updated/priority/due sorting and quick creation.
- The home-screen NEX capture widget opens a small capture activity using the same registry and saves to Inbox offline.

All four collections live in app-private `nex/workspace.json`, schema version 1. Writes use a sibling temporary file, fsync and rename; unknown future schemas and corrupt JSON are refused without replacement. Version 0 (the same collections without a version marker) migrates on the next write. Updates merge known fields, enforce title/types/ranges and linked IDs, and retain timestamps. Deleting a project removes dangling links; deleting a note removes project note links. Limits are 10,000 rows per collection and 64 KiB per item; hitting a limit returns an error rather than evicting user work.

The existing `.mhbackup` path includes `nex/`. Restore merges IDs, retains the newer local version and remaps promoted code-project IDs when the existing restore path assigns a new code-project ID. NEX does not require the settings/secrets restore switch. No extra project registry is created.

## One registry and two transports

`CapabilityRegistry` owns names, descriptions, object schemas and execution functions. It rejects missing, unknown and mistyped parameters and returns `{ok:true,result:...}` or `{ok:false,error:{code,message}}`. `NexCapabilities` is the pure-JVM NEX binding; `AppCapabilities` connects the existing phone components. Code-project operations validate registered project IDs; memory is project scoped, checkpoints validate task/project membership and native operations preserve existing busy/runtime protections. NEX linked project IDs refer to NEX projects, a separate namespace from code projects.

NEX, widget capture and the existing UI mutation callbacks for checkpoint controls/restore, worker acceptance, memory writes/deletes, scheduled jobs, skill execution, browser actions, Git list/branches/commit/push, cloud list/deploy, device adb/SSH, connection testing, channel sending and universal search route through the registry. Existing specialized UI rendering, collection subscriptions, file-sharing grants and vendor-specific controls remain in their original components.

### Native agents

Settings → Connections → App tools is off by default, with independent Claude/DeepSeek/Antigravity toggles (also off initially). Enable the listener explicitly and start a new agent turn. The listener shares the existing foreground `LocalApiService`, binds only `127.0.0.1:8765`, and exposes authenticated JSON-RPC at `/mcp`. The MCP token lives in `ApiKeyVault`; it is independent of the provider API token. A missing or incorrect Bearer token gets HTTP 401 before body parsing. Disabling App tools immediately refuses `/mcp`; per-agent changes apply to new sessions. No service is started automatically after reboot/process death.

- **Claude Code:** `--mcp-config /tmp/mh-mcp-<random>.json`. The file is generated under the PRoot rootfs's `tmp`, outside every project repository, and removed when the turn finishes. Next preparation removes leftovers from an interrupted process. It declares server `mobile-harness`, type `http`, URL `http://127.0.0.1:8765/mcp`, header `Authorization: Bearer ${MH_TOOLS_TOKEN}`. The value is expanded by Claude from the injected environment; the file contains no credential.
- **DeepSeek Harness:** no unverified native MCP flag. At session start the app writes executable `/usr/local/bin/mh` inside the PRoot rootfs, and prepends the tool instruction block through its existing context-preamble mechanism. Existing launch remains `/usr/local/bin/dsh --profile sdk`.
- **Antigravity:** the same executable and stable preamble are injected into the existing workspace prompt. No guessed CLI flags or settings keys are added.
- The two shell-backed agents call `mh tools` first, then e.g. `mh call nex.notes.list '{}'`. The Node executable makes authenticated requests to the same endpoint, prints clean JSON and exits nonzero on structured tool, input, authentication or transport failure. It reads `MH_TOOLS_TOKEN` only from the app-injected process environment. Neither script nor config stores the token.

Each harness row shows `tools: N` and last preparation status (`Config written` or `mh installed; instructions injected` with timestamp). A Test button invokes `nex.notes.list` over the actual HTTP listener and displays HTTP status, measured elapsed milliseconds, raw response byte size and the returned JSON. This proves a listener round-trip; it does **not** prove a CLI consumed its configuration. The service has one active request at a time and returns 503 when busy, preserving the existing bounded request handling.

### PocketForge

The authenticated phone worker advertises `capability.list` and `capability.invoke` in `pocketforge-project-v1`. These do not require the MCP listener. They use exactly the same registry, input checks and structured operation results. Worker start/stop and Accept new jobs govern access. Example payloads:

```json
{"operation":"capability.list"}
{"operation":"capability.invoke","name":"nex.tasks.save","arguments":{"data":{"title":"Review brief","priority":1,"status":"todo"}}}
```

`capability.list` returns `{tools:[...]}`; invoke returns the registry's `{ok,result/error}` envelope. If a job includes a code `projectId`, a conflicting `arguments.projectId` is rejected. Existing lease, journal, cancellation and at-most-once execution behavior remains. The server-side tool must forward these payloads; end-to-end server forwarding is a device/server acceptance check.

## Registry operations (59)

- `nex.{inbox,notes,projects,tasks}.{list,get,save,delete}` (16). `save` takes `{data:{...}}`; include `data.id` to update. `list` accepts optional `query`.
- `nex.search`, `nex.inbox.convert`, `nex.projects.promote`.
- `vault.list`, `vault.get`, `vault.share` (returns the local artifact path/size; UI owns Android recipient grants).
- `checkpoints.list`, `checkpoints.pause`, `checkpoints.resume`, `checkpoints.cancel`, `checkpoints.restore`.
- `activity.query`.
- `connections.list`, `connections.status`, `connections.test`.
- `router.choose`, `router.explain` (ranked models with existing heuristic explanations).
- `jobs.create`, `jobs.list`, `jobs.cancel`.
- `memory.read`, `memory.write`, `memory.search`, `memory.delete`.
- `skills.list`, `skills.run`.
- `search.universal`.
- `browser.navigate`, `browser.read`, `browser.click`, `browser.fill`, `browser.screenshot`.
- `git.repos`, `git.branches`, `git.commit` (staged changes only), `git.push` (no force).
- `cloud.list`, `cloud.deploy`.
- `device.adb`, `device.ssh`.
- `channels.send`.
- `worker.capabilities`, `worker.acceptJobs`.

Exact required/optional fields are discoverable through `tools/list`, `mh tools` or `capability.list`.

## Practical limits

- Android UI, widget installation, foreground-service lifetime, Keystore access, Claude environment expansion, PRoot shell inheritance and live model tool use require a phone. No device rendering or screenshots are claimed from this sandbox.
- The shell-backed harnesses have a real executable and injected instructions, but tool choice remains under the model's control; they do not gain a native MCP tool-picker protocol.
- Browser tools require the existing attached automation WebView. Native Git/device commands require a prepared runtime and retain busy checks; they cannot interleave with a native agent that already owns execution. Checkpoint pause/resume is limited to active native process jobs; restoring saved before-images requires a stopped worker/native execution. Cloud vendor payload/adapter limits and paired/trusted adb/SSH requirements remain.
- The registry covers the requested minimum families. Existing specialized UI controls (for example connection editing/removal, skill authoring, vendor-specific extra requests and Android share/save intents) are not all registered operations yet. It is not a claim that every settings/editor action is remotely callable.
- The online APK is the deliverable. `assembleDebug` also builds an offline flavor, but absent optional offline bundles mean that artifact is not a distributable offline installation. The pinned Antigravity bundle is included in the online APK.
