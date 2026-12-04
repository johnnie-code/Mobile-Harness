# Cloud CLI catalog verification — 2026-12-01

`available` means the identity and installation source resolved; no live Cloud PC account/model was exercised. Exact commands, pins, login methods and sources are in `app/src/main/assets/agents/cloud-cli.json`.

| Entry | Verification | Login |
| --- | --- | --- |
| Freebuff | upstream README, CLI args/login source; npm freebuff 0.2.38 | Browser URL, no API key |
| Clixad | upstream repo; npm 0.0.1-beta.55 installed in scratch prefix; actual `clixad --help` exit 0 | GitHub login |
| OpenCode | upstream dev README; npm @opencode/cli 2.4.3 binary `opencode` | Selected provider |
| Kilo CLI | upstream README; npm @kilocode/cli 7.8.40 binary `kilo` | Kilo/provider account |
| GitHub Copilot CLI | GitHub install docs; npm @github/copilot 1.0.117 | GitHub device authorization; account access required |
| OB-1 | Overbrilliant/ob-1 README and install script; npm @overbrilliant/ob1 0.3.13 also resolves (needs Bun, so native installer used) | None for free models; maintenance mode |
| Mirror CLI | npm mirror-cli 1.0.1 is a GitHub cloning utility; GitHub coding-agent search found no matching vendor | **Unverified; disabled** |
| Pi | upstream repo now earendil-works/pi; npm @earendil-works/pi-coding-agent 1.7.0 | `/login`, selected provider |
| Crush | upstream README; npm @charmland/crush 0.104.0 | Selected provider |
| Kiro CLI | vendor CLI docs and install script HTTP 200; inspected persistent HOME installation flags | Kiro account/browser |
| Clai | upstream README/release v5.10.1 and npm @pentoshi/clai 5.10.1; native installer returned HTTP 403, npm alternative used | None for free tier |
| AlphaCode | upstream README and install script HTTP 200; release v1.1.28, explicit ALPHACODE_BIN_DIR inspected | None for built-in free AI |
| Githook | upstream README confirms wallet sign-in; installer timed out twice (15/20 seconds) | **Wallet required; install unverified and disabled** |
| Free-code | vendor docs and installer HTTP 200; PyPI freeai-code 0.3.1; installer supports version/venv under persistent HOME | None for daily allowance, optional account |
| Miii CLI | upstream README; npm miii-agent 3.14.1 binary `miii` | None with local model; hosted API keys otherwise |

Clixad scratch install used `--ignore-scripts`; its package has no dependency lifecycle installation requirement and `--help` ran. No vendor account, credit purchase, wallet or model inference was used. npm registry metadata checks verify names/binaries, not future vendor uptime. Mirror and Githook remain visible with the specific failure instead of invented commands.

Existing Antigravity CLI, Claude Code and DeepSeek are not re-added. Remote catalog agents use their own tools on the Cloud PC; they are not claimed to use the phone-only loopback MCP endpoint.
