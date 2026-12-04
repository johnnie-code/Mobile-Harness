# Mobile Harness 1.0.22 / versionCode 22

[Download the signed APK](https://gofile.io/d/aM6fFJse)

- Exact size: **111,950,290 bytes**.
- APK SHA-256: `17f57ad274fc7dd137749fdda6870f68bca75d7a01c399e9140f2df1ed2c36a9`.
- APK MD5: `a4181af65c4dcaa9e342c1c8a8814fed`.
- Measured signer SHA-256: `47371fc43feaf1439e9d8bd98f0422e5a2d22c8da508d39a26c3f8f6b2c8b28a`.
- Measured manifest: `com.jarves.mh`, versionCode `22`, versionName `1.0.22`.
- Gofile returned status `ok`; its size and MD5 exactly matched this downloaded CI artifact. No premium contents-API claim is made.
- [Successful CI run](https://github.com/johnnie-code/Mobile-Harness/actions/runs/46622758894): full unit-test task and signed APK build passed. **224 tests: 213 existing + 11 new**.
- Branch `comma/3340749824`, APK source commit `d71c2294c1ca62ddfe1b06915cd2ca3d2e28a451`. Later documentation-only commits preserve this delivery evidence without changing the APK source.
- Commits: `015475e` bridge/session implementation; `0cb866e` lifecycle/catalog handling; `505466a` framing/session recovery; `59251f9` Android JSON assertions/unverified setup; `6811c31` transient-status resilience; `d71c229` streamed-response tests/concurrency/OB-1 status.

The APK was downloaded from that CI run, then locally verified with `apksigner verify --print-certs` and `aapt dump badging` before upload.

## What ships

NEX and Connections catalog entries open a dedicated in-app session screen. It provides streaming text/tool/log/error/done events, Start, Resume, Stop, persistent local history, paged machine history, machine session recovery, NEX project selection, Cloud PC working directory, and a model-ID field (blank uses agent default). The existing Cloud PC CLI screen remains available for installation and one-time login. Existing phone-native harness screens remain separate.

All agents in this new catalog surface execute on the **Cloud PC machine**. The phone owns UI, local records, and the shared capability registry. This is not a claim that every vendor agent has been integrated or exercised: the machine adapter must implement the v1 session methods and inject its tool transport into each actual vendor process.

The table in the app derives readiness from catalog verification, authenticated live `features.mcp_bridge`, attached machine peer, and `mh/health` reporting that agent installed. Even then it says “Full registry offered · agent use unproved”. Without those conditions it says “None connected”. Server proof is not treated as per-agent tool-use proof. No real phone-to-server execution has been confirmed.

The session channel defaults to the app's existing PocketForge session ID; a valid Cloud PC session UUID can be entered. An explicit proof-connection checkbox allows authenticated attach while server proof is false, so initial durable proof can be bootstrapped. It warns that this exposes the full registry, including real writes and dangerous actions. Normal connection refuses an unproved server. Keep the app active; Android background suspension is not covered by a foreground-service bridge.

## Per-agent surface

Every row has its own setup/history screen. “Enabled” means Start/Resume become available only with an attached machine that reports the agent installed. It does not establish login, headless compatibility, or real tool use. All rows have **None connected / unproved** tools until live conditions are met; thereafter verified rows offer the full visible registry. Model IDs and NEX IDs are sent verbatim to the machine adapter.

| ID | Agent | Session controls | Tool access without live proof | Execution | One-time setup |
|---|---|---|---|---|---|
| `antigravity` | Antigravity | Enabled | None connected / agent use unproved | Cloud PC machine | Provider OAuth |
| `claude-code` | Claude Code | Enabled | None connected / agent use unproved | Cloud PC machine | Account login |
| `deepseek` | DeepSeek | Enabled | None connected / agent use unproved | Cloud PC machine | Provider API key/login |
| `freebuff` | Freebuff | Enabled | None connected / agent use unproved | Cloud PC machine | browser url |
| `clixad` | Clixad | Enabled | None connected / agent use unproved | Cloud PC machine | browser url |
| `opencode` | OpenCode | Enabled | None connected / agent use unproved | Cloud PC machine | provider login |
| `kilo` | Kilo CLI | Enabled | None connected / agent use unproved | Cloud PC machine | browser url |
| `copilot` | GitHub Copilot CLI | Enabled | None connected / agent use unproved | Cloud PC machine | device code |
| `ob1` | OB-1 | Unverified; start disabled | None connected / agent use unproved | Cloud PC machine | none |
| `mirror` | Mirror CLI | Unverified; start disabled | None connected / agent use unproved | Cloud PC machine | unverified |
| `pi` | Pi | Enabled | None connected / agent use unproved | Cloud PC machine | provider login |
| `crush` | Crush | Enabled | None connected / agent use unproved | Cloud PC machine | provider login |
| `kiro` | Kiro CLI | Enabled | None connected / agent use unproved | Cloud PC machine | browser url |
| `clai` | Clai | Enabled | None connected / agent use unproved | Cloud PC machine | none |
| `alphacode` | AlphaCode | Enabled | None connected / agent use unproved | Cloud PC machine | none |
| `githook` | Githook | Unverified; start disabled | None connected / agent use unproved | Cloud PC machine | wallet sign in |
| `free-code` | Free-code | Enabled | None connected / agent use unproved | Cloud PC machine | none |
| `miii` | Miii CLI | Enabled | None connected / agent use unproved | Cloud PC machine | local or api key |
| `antigravity-cli` | Antigravity-CLI | Unverified; start disabled | None connected / agent use unproved | Cloud PC machine | Unverified |

Githook was already unverified in the supplied catalog: it has no install command or binary, and its installer previously timed out. OB-1 is marked unverified in both the underlying catalog and the harness table, as requested. Mirror and Antigravity-CLI remain unverified. No installer or protocol was invented for any of these.

## Exact reverse-MCP wire shapes

Authenticated WebSocket: `/cloudpc/mcp?session=<uuid>` on the configured PocketForge origin, header `Authorization: Bearer <existing saved token>`. No token is put into the URL. JSON object text frames, UTF-8 maximum 1,048,576 bytes. Binary frames close with 1003; oversize closes with 1009. Server-advertised limits can reduce the local cap below 32 concurrent requests and the 60-second deadline.

App sends:

```json
{"v":1,"type":"attach","role":"app","capabilities":["mh/session.start","tools/host"],"client":{"name":"mobile-harness","version":"1.0.22"}}
```

App expects:

```json
{"v":1,"type":"attached","role":"app","session":"<uuid>","contract":1,"peer":{"role":"machine","present":true},"limits":{"frame_bytes":1048576,"inflight":32,"request_timeout_ms":60000,"ping_ms":15000}}
```

`peer.present:false` attaches the phone while keeping session controls unavailable. Fresh attached messages update readiness on machine reattachment.

Server heartbeat and app response:

```json
{"v":1,"type":"ping","id":"p-17","ts":1796118000123}
{"v":1,"type":"pong","id":"p-17"}
```

All RPC messages use this envelope:

```json
{"v":1,"type":"jrpc","msg":{"jsonrpc":"2.0","id":"app-1","method":"mh/health","params":{}}}
```

App requests and expected results (each inside that envelope):

```json
{"jsonrpc":"2.0","id":"app-1","method":"mh/health","params":{}}
{"jsonrpc":"2.0","id":"app-1","result":{"machine_id":"m","version":"1","bridge":"ready","agents":[{"id":"opencode","installed":true,"version":"v","path":"/bin/opencode"}]}}
{"jsonrpc":"2.0","id":"app-2","method":"mh/session.start","params":{"agent_id":"opencode","model":"chosen-model","cwd":"/data/workspace","prompt":"user prompt","project_id":"nex-id","resume_session":"previous-id"}}
{"jsonrpc":"2.0","id":"app-2","result":{"session_id":"s","agent_id":"opencode","model":"chosen-model"}}
{"jsonrpc":"2.0","id":"app-3","method":"mh/session.stop","params":{"session_id":"s"}}
{"jsonrpc":"2.0","id":"app-3","result":{"stopped":true}}
{"jsonrpc":"2.0","id":"app-4","method":"mh/session.history","params":{"session_id":"s","limit":100,"cursor":"next"}}
{"jsonrpc":"2.0","id":"app-4","result":{"events":[],"next_cursor":""}}
{"jsonrpc":"2.0","id":"app-5","method":"mh/session.list","params":{}}
{"jsonrpc":"2.0","id":"app-5","result":{"sessions":[{"session_id":"s","agent_id":"opencode","state":"done","started_at":"timestamp","last_seq":1}]}}
```

Start omits blank model/cwd/project/resume fields; new sessions omit resume_session. First history request omits cursor. Local request IDs increase for the lifetime of a bridge instance.

Machine event accepted without a response, deduplicated by session_id/seq and persisted in bounded app-private records:

```json
{"v":1,"type":"jrpc","msg":{"jsonrpc":"2.0","method":"notifications/mh.session.event","params":{"session_id":"s","seq":1,"agent_id":"opencode","kind":"delta","text":"hello","ts":1796118000123}}}
```

App serves initialize:

```json
{"v":1,"type":"jrpc","msg":{"jsonrpc":"2.0","id":7,"result":{"protocolVersion":"2025-06-18","serverInfo":{"name":"mobile-harness","version":"1.0.22"},"capabilities":{"tools":{"listChanged":true}}}}}
```

`tools/list` returns the **entire currently visible AppCapabilities registry**, shared with existing phone harness transports. No machine round trip occurs during list handling; the feature snapshot refreshes independently. Every entry contains name, description, inputSchema, and annotations. Risk is conservatively `dangerous`; `cloudpc_*` entries execute on `machine`, other entries dispatch through `app`. Feature-dependent tools remain hidden when the saved/live feature snapshot does not authorize them. The app emits `notifications/tools/list_changed` when the visible registry changes.

Tool call example:

```json
{"v":1,"type":"jrpc","msg":{"jsonrpc":"2.0","id":8,"method":"tools/call","params":{"name":"nex.projects.list","arguments":{},"_meta":{"progressToken":"p"}}}}
{"v":1,"type":"jrpc","msg":{"jsonrpc":"2.0","method":"notifications/progress","params":{"progressToken":"p","progress":0,"total":100}}}
{"v":1,"type":"jrpc","msg":{"jsonrpc":"2.0","id":8,"result":{"content":[{"type":"text","text":"<serialized registry output>"}],"isError":false,"structuredContent":{"ok":true,"result":[]}}}}
```

Progress is initial 0, periodic elapsed-heartbeat progress capped at 99 (not a measured percentage of tool completion), then 100. Failure from a known tool is a result with isError:true. Unknown tools/methods return -32601; malformed parameters -32602; over-concurrency -32002 bridge_busy; tool deadline -32001 bridge_timeout with data.method. String and numeric peer request IDs are echoed unchanged.

`resources/list` and `prompts/list` return empty arrays. With no resources/prompts registered, reads/gets return -32602. `ping` returns `{}`. Optional `sampling/createMessage` is not offered and returns -32601.

Detach handling:

```json
{"v":1,"type":"detach","reason":"user_closed"}
{"v":1,"type":"bridge_detached","reason":"peer_detached","peer":"machine"}
```

A missing peer disables controls and fails outstanding requests. Socket loss retries with exponential backoff and jitter (1s to 30s base). Replaced, auth_revoked, policy, and 4401 stop automatic reconnection. Peer detach leaves the channel available for fresh attached messages. Unknown version/type returns a nonfatal error frame.

## First real run still required

1. Deploy the parallel server/machine adapter and provision actual vendor binaries; this Task does not modify pocketforge.
2. Use the phone's saved token and an owned Cloud PC session UUID. For initial proof, explicitly enable the proof connection; pair a machine bridge.
3. Machine performs initialize + complete tools/list + one real authorized tools/call through the phone; server records durable proof and status becomes true.
4. Start a real installed agent from the new screen. Verify streamed delta/tool/result/done, model choice, NEX binding, Stop, Resume, history, and reconnect. Verify Claude Code uses mh-mcp stdio MCP; Antigravity/DeepSeek use the machine mh tool bridge. A relay proof by itself does not prove these vendor integrations.
5. Repeat for each catalog agent, perform required login/configuration on the machine, and record actual per-agent tool-use evidence. No vendor execution, account login, or phone installation is claimed here.

Only mock/Compose tests exercise the new app-side wire handler and screens. No phone-to-live-server end-to-end run has occurred. The existing signing workflow was retained unchanged after GitHub rejected a workflow edit for missing workflow OAuth scope; its env-fed key path and signer normalization/verification are preserved. No keystore was committed; no data was cleared or app uninstalled.
