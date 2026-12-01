# kage 1.0.24 guest evidence

These are **Linux ARM64 processes in the shipped Ubuntu 20.04 rootfs, run under the same PRoot source revision with QEMU on the build host**. They are not physical Android phone sessions. Proxy CA certificates were installed into the proof guest to trust the build network; TLS verification remained enabled. No valid private vendor credentials were supplied.

| Agent | Evidence | App adapter |
|---|---|---|
| Claude Code, Antigravity, DeepSeek, PocketForge | Existing built-in runtime paths; no new authenticated phone session | Retained |
| Pi, Crush, Copilot CLI, Miii | Existing v23 ARM64 startup/authentication checks | Retained |
| OpenCode 2.4.3 | Genuine ARM64 executable, headless run, real Anthropic 401 | Added; native binary, standalone JSON stream |
| Kilo 7.8.40 | Genuine ARM64 executable, headless run, real Anthropic 401 | Added; bypass crashing wrapper, JSON stream |
| Clai 5.10.1 | Headless Node agent, real Anthropic 401 | Added; explicit provider/model, no Bun auto-install |
| Kiro 3.8.0 | Musl ARM64 binary, headless request reaches AWS model-access denial with invalid API key | Added; vendor API key |
| Free-code 0.3.1 | Actual remote free-model reply `Hello! 👋` through headless guest session, no key | Added; pinned uv/Python 3.12 environment |
| AlphaCode 1.1.28 | Musl ARM64 binary, headless run, real Anthropic 401 | Added; avoids incompatible glibc GUI distribution |
| Freebuff 0.2.38 | Download/startup recovered with trusted CA; genuine CLI only exposes interactive TUI/login | Omitted: no verified headless session adapter |
| Clixad beta.55 | Headless startup reaches login, documented headless tools read-only | Omitted: coding/tool parity not verified |
| OB-1 0.3.15 | Genuine Overbrilliant ARM64 binary; stdin task reaches real OpenAI invalid-key response | Omitted pending durable interactive stdin/session adapter |
| Githook | Genuine Open-Githook-Kline CLI source found; public installer connection failed; Bun/Zig source build unverified | Omitted pending real ARM64 installation/session proof |
| Mirror | No identifiable authoritative CLI distribution from catalog name | Omitted; no invented installer |
| Antigravity-CLI | No distinct verified distribution | Omitted; built-in Antigravity retained |

No new agent is claimed to have completed an authenticated app-to-vendor coding task or an app-registry tool call on a physical phone. Real credentials, guest networking on Android, process lifetime and a successful tool-edit cycle remain device validation.

The corrected OpenCode launch uses its ARM64 payload directly. The Kilo wrapper's CA-runtime startup crash is avoided by launching its actual ARM64 payload. Freebuff's previous downloader failure was build-proxy certificate trust; its remaining limitation is the interaction protocol. Clai's earlier failure came from an inherited host SUDO_USER that did not exist in the guest; the app supplies root USER/LOGNAME.

Archive installers verify SHA-256 before extraction. Node distributions are version-pinned. No credentials or proof rootfs are included in this repository.
