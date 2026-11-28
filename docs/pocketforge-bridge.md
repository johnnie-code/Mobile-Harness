# Pocketforge ↔ Mobile Harness

Two directions, and they are not symmetric. `Pocketforge inside Mobile Harness` needs no changes
anywhere else and ships in this branch. `Mobile Harness inside Pocketforge` needs a bridge on the
phone and a client on the Pocketforge side, so it is specified here before it is built.

## 1. Pocketforge as a provider in the app (shipped)

`com.jarves.mh.pocketforge`

| File | What it does |
| --- | --- |
| `PocketforgeClient.kt` | MCP over HTTP: `tools/list`, `tools/call`, SSE or plain-JSON responses, one retry on 502/503/504 because that host sleeps, `HttpURLConnection` only — no new dependency. |
| `PocketforgeSettings.kt` | Endpoint + last repository/session in a plain preference file; the bearer token in `ApiKeyVault` (Android Keystore, AES-256-GCM), the same store the model keys use. |
| `PocketForgeScreen.kt` | Connect and test, list sessions, open one on a base ref/branch, run a shell command and read its output, read a file, open a PR. |

Wiring: `RootScreen.POCKETFORGE` and one branch in `PocketDevApp`. Nothing in the Claude, DeepSeek or
Antigravity path was touched.

What the phone can do once a token is saved: the same things this repo's Router does from a
desktop — open a session on a branch, run `npm ci`, patch a file, push, open a PR — from the phone,
with the container doing the work.

Deliberate limits:

- A command runs only when the Run button is tapped; there is no agent in the loop yet.
- Pushing and opening a PR is a separate card that requires a title, and the branch is shown on the
  screen. Nothing pushes in the background.
- Output is capped (2 000 characters in the status line, 4 000 shown) so a runaway command cannot
  fill memory.

## 2. Mobile Harness as a tool source for Pocketforge (design)

Pocketforge is a cloud MCP server; the phone is the only thing that can build and install an APK
for *this* device, read its screen, or reach its PRoot workspace. So the phone runs a second, tiny
MCP server and Pocketforge connects to it as a remote tool source.

### Transport and pairing

- `PocketforgeBridgeServer` in the app: `ServerSocket`-based HTTP on `127.0.0.1:8787` by default,
  JSON-RPC 2.0 at `/mcp`, same envelope as Pocketforge's own endpoint.
- Off-device access goes through an existing tunnel the user already trusts (adb over Wi-Fi,
  Tailscale, or a Cloudflare tunnel the app prints as a QR code). The app never opens a public
  port on its own.
- Auth: the app generates a 32-byte token at first enable, shows it once as a QR code and stores it
  in `ApiKeyVault` under `pocketforge_bridge`. Every request must send
  `Authorization: Bearer <token>`; wrong token gets 401 and is rate-limited to 5 failures/minute.
- Each tool call is appended to an in-app audit list (time, tool, arguments digest, result), which
  the Pocketforge screen shows. A user can revoke the token at any time.

### Tool surface

| Tool | Arguments | Returns |
| --- | --- | --- |
| `mh_list_projects` | — | `[{id, name, path, lastOpenedAt}]` |
| `mh_build_apk` | `projectId`, optional `variant` (`debug`/`release`) | `{status, apkPath, durationMs, logTail}` |
| `mh_install_apk` | `apkPath` | `{installed, packageName, launched}` — uses the system package installer, so the user still confirms the install prompt |
| `mh_device_screenshot` | optional `maxWidth` | `{pngBase64, width, height, capturedAt}` |
| `mh_shell` | `projectId`, `command`, optional `timeoutMs` | `{stdout, stderr, exitCode, timedOut}` in the project's PRoot workspace |
| `mh_read_file` / `mh_write_file` | `projectId`, `path`, (`content`) | file text, or `{written, bytes}` |

Schemas follow MCP's `inputSchema` (JSON Schema draft-07, all properties declared, `additionalProperties: false`).

### Why install stays interactive

Android requires a user confirmation for APK installs from a non-store source. The bridge can open
the installer and report what happens, but it must not pretend the install succeeded without the
tap — `mh_install_apk` returns `{installed: false, reason: "user declined"}` in that case.

### Failure modes worth designing for

- App backgrounded mid-build: the foreground runtime service keeps the build alive; the bridge
  returns `{status: "running", jobId}` and `mh_build_apk` can be polled with the same `jobId`.
- Phone offline / tunnel down: Pocketforge sees a connection error, not a hung call; the bridge sets
  a 90-second ceiling per request.
- Token rotation: revoking on the phone immediately invalidates every Pocketforge call, and the
  audit list keeps the history.

### What Pocketforge needs on its side

Nothing in this repo. Pocketforge registers the tunnel URL as a remote MCP endpoint with the token,
and its agent calls `mh_*` like any other tool. That is the half that still needs Pocketforge's own
codebase — the phone side is buildable today.
