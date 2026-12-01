# Cloud PC (contract v1)

The Cloud PC destination is part of the existing root navigation. Play opens a native fullscreen
viewer; Exit desktop only detaches that viewer. PocketForge settings supply the existing endpoint
origin and the existing encrypted bearer token. The phone stores no SSH keys or machine credentials.

`CloudPcApi`/`CloudPcClient` contain HTTP/WebSocket shapes. HTTP and transition SSE reuse
`IntegrationClient`; OkHttp supplies WebSockets, which the existing JDK transport cannot provide.
The existing versioned `DeviceLedger` stores only reconnect IDs, event cursor, machine identity and
selected job ID. Cloud PC operations are also registered in `AppCapabilities`, accessible through
the existing `capability.list` / `capability.invoke` worker bridge.

## Wire protocol

- GET `/cloudpc/status`; POST `/cloudpc/start`, `/cloudpc/stop`, `/cloudpc/restart`.
- GET `/cloudpc/events?since=<event-id>`; SSE `id` is persisted. Poll status every three seconds as a fallback.
- WS `/cloudpc/desktop?session=<id>` and `/cloudpc/terminal?session=<id>`.
- POST `/cloudpc/agent/exec` submits `{cmd,cwd?,env?,timeout_ms?,tty?}` and returns `{job_id}`.
- GET `/cloudpc/agent/jobs` lists jobs. GET `/cloudpc/agent/jobs/<id>?since=<cursor>` returns
  `state`, `cursor`, `chunks:[{seq,stream,data}]`, `exit_code`, `truncated` and job metadata.
  There is no long-running HTTP execute request and the viewer never owns the job lifetime.

Desktop server frames use lowercase `type`:

- `connected {session,width,height,encodings}` allocates the framebuffer; it does not display a fake image.
- `resolution {width,height}` reallocates and waits for real pixels.
- `frame {rects:[{x,y,width,height,encoding,data}]}` applies dirty rectangles.
  PNG tiles decode through BitmapFactory; `raw` is base64 RGBA, top-down with no padding.
  Dimensions and decoded bounds are checked before drawing.
- `clipboard {text}`, `disconnected {reason,recoverable}`, `pong`.

Client frames: `pointer {x,y,buttons}` uses RFB masks, `key {key,down}` uses numeric X11 keysyms,
`scroll {dx,dy,x,y}`, `clipboard {text}`, `detach`, `ping` every 15 seconds. No binary frames.
The client reconnects with exponential backoff (1–30 s) using the same durable session ID, and
honors `recoverable:false`. Exit detaches without calling machine stop or job cancellation.

Terminal sends `stdin {data}`, `resize {cols,rows}`, `signal {signal}`, `detach`; receives
`stdout {data}`, `state {state}`, `exit {code}`. Attach reuses the saved ID. Scrollback is capped at
256 Ki characters, selectable for copy; the input field supports Android paste. The terminal is
a native text PTY surface, not a full VT screen emulator.

## Files and monitoring

No dedicated file/monitor routes have been specified in v1. Until those routes are defined, both
panels run Python 3 utilities as bounded asynchronous jobs on the same machine. There are no
invented routes. The server needs Python 3 and Linux `/proc` for these fallbacks.

- Browse: at most 500 entries; text open/edit, rename and delete (empty directories only).
- Upload/download/edit: 512 KiB per file; SAF document pickers keep Android file permissions scoped.
- Secret paths (`.ssh`, `.gnupg`, `.aws`, `.config`, `.env*`, `.pem`, `.key`, keystores) are blocked
  by resolved path. The file UI never fetches those files. Commands still execute with the server user's permissions.
- Monitoring: measured CPU deltas, MemAvailable RAM usage, disk usage and real processes.
  Snapshots refresh five seconds after completion, with a stale-data error if refresh fails.
  Stop checks UID and Linux process start time before SIGTERM, and requires confirmation.
- Utility jobs have a 30-second server timeout; polling stops after 60 seconds with a visible error.
  User commands have a 60-minute requested maximum. Disconnections do not resubmit mutations.

## Local/mock validation

`CloudPcClientTest`: HTTP status/exec auth and job chunks; real PNG/raw framebuffer decoding;
pointer down/up; terminal detach/reattach; automatic reconnect with the original session ID;
SSE cursor resume; invalid bounds; credential-safe errors.

`CloudPcNavigationTest`: the production Play component opens the native desktop surface; Exit
returns to the app and leaves retained state and machine lifecycle untouched; failed state is shown verbatim.

`CloudPcToolsTest`: actual local Linux/Python file transfer/edit primitives with shell metacharacters;
size/secret failures; real CPU/RAM/disk/process snapshots; protected-process and PID-reuse guards.

Live machine validation and signed APK evidence are recorded in the PR after CI. A public probe on
2026-12-01 returned HTTP 404 for the default origin's `/cloudpc/status`; no live desktop was available.

## SSH tunnel addendum

`status.ssh` describes `transport:websocket-tunnel`, `endpoint`, `user`, `direct_connect:false`
and a human-readable `note`. It never represents a host/port users can dial. SSH is gated by
`features.ssh`; when unavailable the app explains the tunnel without offering a connect action.

The maintained JSch client negotiates SSH through raw binary WebSocket frames at
`/cloudpc/ssh?session=<id>`. This transport shares the existing validated PocketForge origin and
session bearer; it does not trust an arbitrary advertised URL or open a direct machine socket.
Only public-key authentication is enabled. The app generates an RSA-3072 identity, keeps the
private half as whitespace-safe encoded bytes in the existing AES-GCM vault, and uploads only
`{name,public_key}` to POST `/cloudpc/ssh/keys`. GET lists `{keys:[{id,name,...}]}`; DELETE
`/cloudpc/ssh/keys/<id>` revokes. Private identity entries use the vault's excluded `connection:`
namespace so generic provider-key exports cannot expose them.

First connection asks the user to verify the SHA-256 host fingerprint. The approved host key is
pinned in the vault for that endpoint and machine ID; changed host keys are rejected. The UI never
displays a private key. Disconnecting SSH closes its shell, unlike the durable Cloud PC Terminal;
use the persistent Terminal or tmux for foreground work that must survive disconnects.

`CloudPcSshTest` checks raw binary tunnel/auth frames, key generation/serialization, explicit
first-key approval and changed-key rejection, and public-only registration/list/revocation.
An embedded local SSH server also checks a real public-key SSH handshake through the mock
WebSocket tunnel. These checks do not claim live Cloud PC verification.

### Agent tool provider

`CloudPcToolProvider` registers the same `cloudpc_*` tools for all existing tool-capable harnesses. Claude receives native MCP; Antigravity and DeepSeek receive the existing `mh` executable through their shell tool. These two do not gain native protocol tool slots. Their installed shell bridge discovers/calls the identical MCP registry. No provider-specific API or secondary network/store is introduced. MCP screenshots include a real PNG image content block; shell callers receive base64 PNG JSON.

Enable App tools and the individual harness in Settings → Connections. These runtimes already automatically approve tool use (Claude permission hook, Antigravity skip-permissions, DeepSeek danger-full-access); the switch now explicitly names remote machine actions. This change does not add another approval policy. Child credentials are per-harness HMAC tokens; revoking that harness immediately rejects subsequent HTTP calls by an already-running process. The master token remains for the existing manually authenticated API. No phone/machine secret is returned.

Discovery refreshes status.features off the main thread. Invocation rechecks features, including calls by guessed names. Status/start/stop remain available for recovery; feature-dependent tools disappear when unavailable. Legacy basic dotted Cloud PC operations were replaced to avoid an ungated alternate path. Files use the existing bounded async Python jobs; reads/downloads cap at 512 KiB, tool writes/uploads cap at 32 KiB (use chunk jobs for larger files). Remote paths must start with /data/workspace. Process kill verifies UID and process start identity. cloudpc_exec submits once, then returns cursor/chunks on polls; the harness assembles stdout/stderr. Utility polling is bounded and reports the still-running job ID on timeout. Screenshot waits for complete rectangle coverage, never returns an uninitialized black bitmap; input/viewer detach leaves agents alive.

`CloudPcHarnessTest` launches the installed Node mh script for Antigravity/DeepSeek, uses the generated Claude MCP configuration/HTTP boundary, and reaches a local Cloud PC mock with real PNG framebuffer decoding. It checks multi-chunk exec cursors, write/read payloads, feature rejection and revocation. It does not invoke vendor CLIs or a live model.
