# PocketForge phone worker

The PocketForge screen has an explicit **Start phone worker** / **Stop phone worker** control. The foreground notification also has Stop. The worker does not auto-start on boot or after process death. It shares the activity's process-lifetime MainViewModel; it does not load a second project registry, scan directories, or sync/reset a checkout. Every job resolves its project ID from the current native StateFlow. Create and open call the native methods on Main. Native creation saves `projects_json`, creates the workspace and first chat, and updates the visible project list.

## REST contract

All requests are POST JSON to the **origin** of the saved MCP endpoint with `Authorization: Bearer <saved token>`. Use an **admin/unscoped** PocketForge token. A scoped MCP agent token is insufficient. Redirects and automatic transport retries are disabled for worker requests. HTTP 401/403 stop polling with an actionable status on the PocketForge screen; no alternate token is attempted. Other network errors also stop polling; explicitly start again to reconnect.

- `/api/workers/heartbeat`: `{id,name:"Mobile Harness Android",platform:"android",capabilities:{projects:true,shell:true,git:true,build:true,browser:true},busy}`. `id` is a persistent installation UUID. Response `{worker}`.
- `/api/workers/claim`: `{workerId}`. Response `{job:null}` or `{job:{id,kind:"project",payload,status:"leased",workerId,targetWorkerId,...}}`. The app requires the kind, status, worker ID and target ID to match before execution.
- `/api/workers/jobs/{id}/checkpoint`: `{workerId,checkpoint:{phase:"starting"}}` before side effects, then `{workerId,checkpoint:{phase:"executing"}}` every 15 seconds during long execution. A failed checkpoint cancels execution; terminal cancellation stops its native process. The server owns the 60-second lease and never requeues expired work.
- `/api/workers/jobs/{id}/complete`: `{workerId,result,error?}`. Success results below. Failure is `{workerId,error:"message",result:{ok:false,error:{code,message},...}}`. Command failures also retain `execution`, `projectId`, `exitCode`, `output`. Error codes are `INVALID_INPUT`, `PROJECT_NOT_FOUND`, `BUSY`, `RUNTIME_UNAVAILABLE`, `INTERRUPTED`, `TIMEOUT`, `EXECUTION_FAILED`.

Payload accepts only `operation,projectId,name,path,destination,content,command,timeoutMs,port,prompt,agent`. Caller cwd, absolute file paths, credentials and other keys are rejected. Serialized payloads are limited to 1.2 MB; result arrays/log tails are truncated with `truncated:true` to stay under the server’s 2 MB result limit. Phase-only checkpoint bodies are well below 200 KB. String fields require JSON strings; port and timeout must be integer numbers. Project ID is required except for list/create. The operations are exactly:

| Operation | Inputs beyond operation/projectId | Success result |
| --- | --- | --- |
| `list` | none | `{projects:[{id,name,slug,rootPath}],activeProjectId}` |
| `create` | `name` (1–120 characters) | `{project:{id,name,slug,rootPath}}` |
| `open` | none | `{project:{id,name,slug,rootPath}}` |
| `files.list` | `path` optional, default empty | `{files:[{name,path,directory,size}]}` (up to 2,000 entries) |
| `files.read` | `path` | `{content}` (UTF-8, up to 256 KiB) |
| `files.write` | `path,content` | `{written:true}` (up to 256 KiB); refreshes active native file list |
| `files.delete` | `path` | `{deleted:true}`; refuses project root |
| `files.rename` | `path,destination` | `{renamed:true,path}`; same project only, no overwrite, existing destination parent required |
| `terminal` | `command,timeoutMs?` | `{exitCode,output}` |
| `git` | `command` beginning `git `, `timeoutMs?` | `{exitCode,output}` |
| `build` | `command,timeoutMs?` | `{exitCode,output}`; no `task` field |
| `preview.start` | `command,port,timeoutMs?` | `{url,port,running:true,detection:{method,binding,warning?}}` |
| `preview.status` | none | `{url,port,running,detection}` |
| `preview.stop` | none | `{running:false}` |
| `preview.request` | relative `path`, **no leading slash** | `{status,headers,body,truncated}` |
| `agent.start` | `prompt,agent?` | `{running:true,agent}` |
| `agent.status` | none | `{running,agent,output}` |
| `agent.stop` | none | `{running:false}` |

All successes except list/create also include `execution:"phone",projectId`. `rootPath` is the native project's relative root selection, **not an absolute host directory**. The native helper resolves the real directory beneath `files/workspaces/<native-id>` and binds that directory to `/workspace/<native-slug>` in the existing PRoot runtime. Commands start at that guest project root, not a previous terminal cwd. Commands are authorized shell execution in the existing PRoot environment, not a security sandbox against shell commands accessing other runtime data.

Switching/mutating operations reject native task/build/terminal busy state, including the global terminal. Read/status operations are allowed; stop operations affect only the requested active/tracked project. No read-only open fallback is used by the worker.

Terminal/git/build use the existing project terminal execution path, history, process stopping and PRoot installation. Default timeout is 60,000 ms, permitted range 100–600,000 ms. Returned output is the last 65,536 characters. Terminal in-memory accumulation is bounded, and worker commands are stopped if their output log exceeds 4 MiB (sampled every 200 ms; preview monitoring every second after startup). This is a sampled ceiling, not a strict disk quota. Build commands run through this terminal path; the Android APK install action is not automatically invoked.

## Preview and native agent behavior

Preview starts in its own native session/process group, with the existing RuntimeInstaller PRoot workspace binding. It does not enter the project-terminal job or its timeout/cleanup lifecycle. `timeoutMs` (default 60 seconds) limits **startup readiness only**; a successful start leaves the server alive until preview.stop, server exit, or Android terminates it. A terminal/build timeout or worker-job completion cannot signal this preview group. One preview is tracked at a time; another start returns BUSY until the live owner is stopped.

Ownership is saved before returning readiness under private `files/pocketforge-preview/owner.properties`: native project ID, port, PID, process start ticks, and boot ID. Status/stop reload it and validate the same process session/group/start time to prevent signalling a reused PID. A surviving process can therefore be controlled by a new MainViewModel after restart; Android force-stop/reboot may kill it, and the app does not auto-replay the launch. `/proc` access to this app's own processes and boot ID is required for safe durable identity. Termination targets only the owned group, with TERM/grace/KILL and group-exit confirmation. If confirmation is unavailable it fails rather than claiming stop succeeded. The preview environment sets `CI=true` so dev servers such as Vite do not exit on stdin EOF. Server stdin and stdout/stderr are `/dev/null` so there is no job pipe/PTY dependency or unbounded server log; preview status reports readiness, not captured server output.

Existing occupied loopback ports are rejected. The command receives `HOST=127.0.0.1` and `HOSTNAME=127.0.0.1`; callers should also pass the server's explicit host flag. Before returning running, the worker checks `/proc/net/tcp{,6}`, then `ss` if available, and confirms a loopback TCP connection **and HTTP response**. Neither `/proc/net` access nor `ss` is required for readiness. The result identifies `proc`, `ss`, or `loopback-tcp-http`. Wildcard/unknown binding produces a warning instead of preventing startup. Configure `--host 127.0.0.1` explicitly. No external hosting is involved.

The existing preview URL/browser state receives `http://127.0.0.1:<port>`, also restored on a successful preview.status for the active project. Preview request constructs only that fixed loopback URL, disables redirects, limits connect/read timeouts to five seconds, and caps the body at 256 KiB. Headers are arrays of values. A 3xx redirect is returned without following it. Stop only controls this preview owner and cannot stop a different project's terminal or preview.

Agent operations use the app's selected installed agent and existing device credentials/provider settings. No agent names are hard-coded in this adapter. If supplied, `agent` must equal the selected agent's stable ID; use the app to change the selected agent. Start does not queue behind native work. Existing native authentication or approval UI can still require user interaction.

## Interruption and duplicates

A write-ahead file journal is scoped to the PocketForge origin. Each job's started marker is fsynced before native execution. Results are persisted before completion is posted. On explicit restart, pending completions are resent; a started job without a result is reported INTERRUPTED and is never executed again. Completed IDs retain tombstones. HTTP 400 on completion is treated as a terminal lease rejection, never as a reason to re-execute. A stopped/restarted worker resumes polling only after recovery. This guarantees duplicate suppression on this installation, not rollback of shell/file/agent effects that happened before interruption. Clearing app data also clears installation identity and journal.

## Build and obtain APK

JDK 17, Android SDK 36, Build Tools 35/36, NDK 28.2.13676358, CMake 3.22.1 are required by this checkout. Keep the existing checksum-pinned Antigravity asset at `dist/runtime-bundles/pocketdev-agy-arm64-2026.09.1.tar.zst`; acquire it from the existing upstream runtime-2026.09.4 release or build it with `scripts/runtime-bundles/build-agy-from-official.sh`. Other offline bundles are needed to distribute a functional offline flavor. Agent installation code and runtime manifests are unchanged.

```sh
./gradlew :app:testOnlineDebugUnitTest :app:assembleDebug --console=plain
# Online APK: app/build/outputs/apk/online/debug/app-online-debug.apk
# JVM report: app/build/reports/tests/testOnlineDebugUnitTest/index.html
```

Use the online debug APK for validation. Debug builds have the local debug signing identity. An existing release signed by another key cannot be updated by this debug APK: preserve data with the app's existing backup feature and use a build signed by the same release key for an in-place update. Do not uninstall or clear data to bypass signature errors. A same-key update preserves native project storage and journal.

## Scripted phone checks — NOT executed in the cloud sandbox

No phone/emulator is connected. These steps require an ARM64 Android phone with the existing runtime installed and an updated PocketForge server exposing the REST worker routes and forge_project. Desktop tests do not prove Android project persistence, PRoot execution, notifications, service survival, agent authentication, or actual phone preview behavior.

1. Back up existing projects. Record the installed app signing identity/version, then install an APK signed with the matching key using `adb install -r <apk>`. Open Mobile Harness. Verify existing projects and installed agents (including Antigravity and its CLI) still work. For a separate clean test install, the debug APK can be used directly.
2. Open PocketForge, save the server endpoint and **admin/unscoped** token, tap Start phone worker. Verify its ongoing notification and connected worker UUID. Check server heartbeat: projects/shell/git/build/browser all true. A scoped token must produce the explicit 403 admin-token message; invalid token must produce 401, with no continued polling.
3. Using the server's MCP `forge_project` interface and that worker UUID, submit `{operation:"create",name:"Phone Worker Acceptance"}`. Save returned `project.id`. Confirm it immediately appears in the native project list and opens with its first chat. Submit list; compare ID, slug and rootPath with the app. Force-stop/reopen the app and confirm the same native project and ID remain. Explicitly start the worker again after a force-stop.
4. Submit files.write for `src/hello.txt` with `hello from phone`; confirm the active file UI refreshes without restarting. Read/list it. Submit `../escape`, `/absolute`, and a symlink to another workspace followed by a read/write through it; each must fail INVALID_INPUT and leave the other workspace untouched. Use terminal to create the symlink only within this disposable acceptance project.
5. Submit terminal `pwd; printf phone-ok` and verify `/workspace/<returned slug>`, real exit 0 and output. Submit `exit 7` and verify EXECUTION_FAILED with exitCode 7. Submit `sleep 30` with timeoutMs 1000 and confirm TIMEOUT/process stop. Run a genuine project git/build command and inspect native terminal history and exit code. During a native task/build/terminal, attempt create/open/files.write/agent.start and verify BUSY without read-only navigation.
6. Start the project's installed dev server with an explicit loopback host, e.g. `npm run dev -- --host 127.0.0.1 --port 5173`, using preview.start port 5173. Verify it returns only after an HTTP response; inspect detection method/binding/warning. Confirm the native preview browser opens the returned local URL. preview.request `index.html` must return the local response. Reject `/index.html`, absolute URLs, `//host`, and backslashes. A locally served 302 redirect to an external host must return 302 without fetching the destination. Verify preview.status and stop; repeat against another project and confirm stop cannot kill the first project's process.
7. For each installed/selected native agent, run agent.start with a small prompt, inspect native task UI, call status, then stop. Confirm credentials come from the device. A mismatched agent stable ID must fail without changing the selected agent.
8. Submit a long terminal job; observe checkpoint requests approximately every 15 seconds. Kill the app process after a durable started marker. Reopen/start the worker. Verify the job is failed INTERRUPTED or already terminal after lease expiry, and its side effect counter is not incremented twice. Replay a previously claimed job ID in a test server response; verify duplicate execution is suppressed. Revoke/expire the lease during a running command; checkpoint failure must stop execution and never requeue it.
9. Stop from the worker notification. Confirm polling stops. Reopen the app, verify existing projects/data, and manually start the worker again. Do not treat foreground service operation as a promise of unlimited background execution under OEM battery restrictions.

## PocketForge in the existing agent selector

In **Agents**, tap **PocketForge** alongside Claude Code, DeepSeek and Antigravity. Configure endpoint/admin token and start the worker in **Settings → PocketForge**; return to a native project's ordinary Chat tab and send a prompt. Registration lives in `model/Models.kt` (AgentKind), `runtime/AgentDriver.kt` (AgentRegistry), and `pocketforge/PocketforgeRuntimeBridge.kt` (RuntimeBridge). MainViewModel reuses the existing prompt/chat persistence, follow-ups, activity, stop, file review and preview UI. Dev at this implementation base has no Codex enum/bridge; the existing native bridges/installers are preserved.

The app-facing protocol is separate from worker agent.start:

- `POST /api/native-sessions {workerId,projectId}` returns `{sessionId,workerId,projectId}`. The binding is verified.
- `POST /api/native-sessions/{id}/turns {prompt,requestId}` returns `{turnId,status}`. A fresh request UUID is allocated per user send; there are no automatic turn retries. No model/AI is hard-coded.
- `GET /api/native-sessions/{id}?after=<integer>` returns the authoritative `{sessionId,workerId,projectId,status,messages,events,nextCursor,hasMore}` page. Polls run every second during a turn; backlog pages drain immediately. Assistant snapshots update stable native chat IDs; tool events become existing runtime activity. Terminal events are correlated with the returned turn ID. Each native chat persists its server session ID in the existing agent conversation store.
- `POST /api/native-sessions/{id}/cancel {}` returns `{status:"cancelling"}`. Chat remains running with cancellation activity until the server reports a terminal turn event. Request failure reports unconfirmed cancellation.

HTTP 404/405 is the capability probe, showing that the server has no native sessions yet. HTTP 401/403 has explicit token/worker-capability guidance. There is no cloud-checkout or worker-agent fallback. On polling network failure, the client attempts cancellation and stops the phone worker to prevent abandoned tool dispatch.

While PocketForge owns a running native chat, worker jobs can mutate that same project through the common adapter. Another project's jobs are BUSY; local native tasks/builds/terminals remain exclusive. Worker agent.start requires selecting an installed native agent; it explicitly refuses PocketForge selection and cannot recurse.

### Worker cancellation addition

Claim accepts optional `cancelRequested` (default false). Queued cancellation completes without execution. Checkpoint responses inspect `job.cancelRequested`. For running terminal work the app invokes native termination, the existing 400 ms grace/SIGKILL path, and up to three seconds of exit/state confirmation. Only confirmed termination (or work never started) completes `{workerId,result:{cancelled:true},error:"CANCELLED"}`. Unconfirmed termination reports INTERRUPTED. File mutations already performed are not rolled back or labelled cancelled.

### Additional unexecuted phone checks

Select PocketForge, send two turns in an existing project chat, and verify stable snapshots, tool activity, native files and preview. Confirm all server tool jobs retain the same worker/project binding. Stop a long command and observe cancelling until exit acknowledgement. On an old server verify capability error and no fallback. Restart and confirm the per-chat session ID remains available on the next send. These checks require a phone and the new server build; they have not been executed here.

## pf5/dev integration

The PR is based on `dev`, the pf5 release line. Dev-only changes were the original foreground shell worker and Settings accordion; `/mcp` and `/api` URL normalization; workspace folder discovery (including the empty-registry fix); and the dormant `ci/android-debug.yml` template with submodule checkout. The Settings entry, encrypted vault token, saved endpoint (migrated once), CI template, scripts and existing registered projects remain. The old worker service is replaced by the native-project worker to avoid two pollers executing incompatible jobs. Folder discovery is removed: new worker projects register through `MainViewModel.createProject`, StateFlow and `projects_json`; already registered pf5 projects remain in that registry. Unregistered directories are left intact and are not silently imported.

## pf7 detached-preview regression acceptance (device checks unexecuted here)

Version 13 / 1.0.12-pf7. Start a loopback dev server with preview.start and timeoutMs 5000. After readiness, wait more than 60 seconds and verify preview.status and preview.request still succeed. Run a separate terminal `sleep 5` with timeoutMs 1000; verify TIMEOUT then that preview still answers. Stop/restart the worker and verify status still resolves the same owner. Restart the app without force-stopping its OS process group where supported, and verify durable status/stop if the OS left the server alive; a force-stop may legitimately terminate it. A second client must see the same status and BUSY on another preview.start. preview.stop must confirm group exit; the port must no longer answer, and an unrelated terminal must remain alive. Repeat cancellation/disconnection during preview startup and verify no untracked server remains.

The JVM suite includes a Linux native C session-helper regression: a preview owns its own session/group and survives termination of the terminal group. Durable identity tests cover store reload, PID reuse, boot change and group/session mismatch. These host checks do not prove Android/PRoot survival or signal behavior.
