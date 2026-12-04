# kage 1.0.23

**APK: https://gofile.io/d/ivv2g3q2**

Upload response size and MD5 match the local artifact exactly. Gofile contents API requires premium; no downloaded-file rehash is claimed.

Source commit: `5bca1090790bab88e1339f31c0c10a5e03bdb52f`.

Agents now share the bottom-navigation list and the existing local Chat runtime path. Each row opens a durable local workspace/session, with streamed process output, Stop, conversation history supplied to subsequent prompts, and change review. Catalog subprocesses install into the existing ARM64 PRoot guest. No Cloud PC session, machine identifier, proof flag or model form is required. Settings contains server URL, access key, device name and appearance.

PocketForge's phone row deliberately uses the local Claude Code workflow and is labelled that way. It is not a claim that the remote PocketForge service executes locally.

## Agent availability

| Agent | Phone path | Login / evidence |
| --- | --- | --- |
| Claude Code | Existing local `claude` runtime; MCP tools | Anthropic credential; existing integration, no new authenticated phone run |
| Antigravity | Existing local `agy` runtime; mh tools | Google sign-in; existing integration, no new authenticated phone run |
| DeepSeek | Existing local `dsh` runtime; mh tools | DeepSeek credential; existing integration, no new authenticated phone run |
| PocketForge | Local Claude Code workflow | Shares Claude credential; existing integration, no new authenticated phone run |
| Pi | PRoot `@earendil-works/pi-coding-agent@1.7.0`; incremental JSON decoder | Anthropic credential; ARM64 startup and headless launch reach real 401 using deliberately invalid test credential |
| Crush | PRoot native ARM64 v0.104.0 | Anthropic credential; ARM64 startup and headless launch reach real 401 using deliberately invalid test credential |
| Copilot CLI | PRoot `@github/copilot@1.0.117` | GitHub Copilot token; ARM64 startup verified, headless launch reaches token validation then network fetch fails |
| Miii | PRoot `miii-agent@3.14.1` with first-use Anthropic defaults | Anthropic credential; ARM64 startup and headless launch reach real key rejection using deliberately invalid test credential |
| Freebuff | Unavailable | Runtime downloader did not complete in ARM64 guest check |
| OpenCode | Unavailable | Actual ARM64 binary failed startup in guest check |
| Kiro | Unavailable | Phone installer and inline login adapter unverified |
| Kilo | Unavailable | ARM64 runtime crashed under emulation |
| Clixad | Unavailable | Headless mode exposes read-only tools; full app tools unverified |
| Clai | Unavailable | Guest startup/session adapter unverified |
| Free-code | Unavailable | Python runtime/phone guest launcher unverified |
| AlphaCode | Unavailable | Phone binary/session protocol unverified |
| Githook | Unavailable | No verified installer/executable |
| Mirror | Unavailable | No verified installer/executable |
| OB-1 | Unavailable | No verified phone guest executable |
| Antigravity-CLI | Unavailable | No separately verified binary; built-in Antigravity remains |

The four new adapters receive scoped access to the complete app registry through `AgentToolAccess`, `mh tools` and `mh call` into `AppCapabilities.get`. This integration is tested with a mock launcher; a vendor-driven registry call on an Android phone is not yet proved. CLI-native read/edit/shell tools also remain available. Pi/Miii default to Sonnet; Crush/Copilot use vendor defaults. Saved Anthropic credentials are reused across relevant agents.

## Evidence limits

Guest checks used the exact shipped Ubuntu ARM64 core archive (`df0cf7251c74f82d424231e3804114a4ca66b16130eea9abab11e220dc7ac012`), QEMU ARM64, and a host build of the shipped PRoot source (`61681c6481197e3c0cec6726075053adb740f235`). ARM64 npm dependencies were installed with explicit target flags on the build host, then executed in that guest. These are guest launch checks, not Android installation or authenticated inference checks. Selected raw outputs are in `evidence/`.

No actual phone run, successful authenticated vendor turn, live app-to-server bridge exchange, or full vendor-to-app tool call is claimed. First-use download, Android process lifecycle, vendor entitlement/login and actual inference still need a real device run. Existing built-in runtime integrations were retained; they were not newly authenticated here.

Cloud PC Start now sends the request even without a key and displays actual HTTP status/body or network error. The connection line shows the effective origin and reachable/unauthorized/unreachable state. MockWebServer and Compose tests cover these paths; no authenticated live Cloud PC start is claimed. No deployed server was modified.

## Branding and update identity

Visible name is lowercase `kage`. Internal identifiers and package remain unchanged. The supplied 1254×1254 JPEG is centred on black without cropping. Legacy square/round mipmaps: 48/72/96/144/192 pixels; adaptive foreground/monochrome: 108/162/216/324/432 pixels; store artwork: 512 pixels. No upscaling was necessary. No uninstall or data clear was performed.

## Validation

`testOnlineDebugUnitTest assembleRelease` completed successfully in 8m47s with single-worker Gradle, JDK17 and SDK36. The complete existing online-debug suite plus new regressions totals **235 tests, zero failures/errors/skips**. Coverage includes the one-list screen, scoped guest launcher/event/file changes, Pi JSON streaming/errors, Miii first-use provider defaults, missing-key HTTP requests and inline HTTP/network outcomes.

CI also passed on the source commit: [run 46651369159](https://github.com/johnnie-code/Mobile-Harness/actions/runs/46651369159). Its debug artifact was downloaded and independently measured (see `evidence/ci-artifact.json`). The delivered artifact below is the local **online release**, not the CI debug or partial offline package.

Measured release APK:

- Package: `com.jarves.mh`; label: `kage`
- Manifest: versionCode **23**, versionName **1.0.23**
- Size: **93,720,315 bytes**
- SHA-256: `90651783f9246437f2bec6ac3e2eafe0559d2033f20de7c0173edd3d7c3482f2`
- MD5: `3cecfb6278264cf62be254c77b91f6aa`
- Verified certificate SHA-256: `47371fc43feaf1439e9d8bd98f0422e5a2d22c8da508d39a26c3f8f6b2c8b28a`

The unchanged package and measured signer, with a versionCode above 22, preserve the in-place update identity. No device installation was performed here.
