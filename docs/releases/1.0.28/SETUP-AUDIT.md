# v29 setup audit

This update repairs setup after the v28 owner review. It does not add authentication methods that the shipped adapters cannot consume. All agents need the shared ARM64 phone runtime, their own installed CLI where applicable, and network access to their model service.

## Adapter requirements, from executable paths

Paths below are relative to `app/src/main/java/com/jarves/mh/`.

| Agent | Account required by this adapter | Model / endpoint contract | Code evidence |
|---|---|---|---|
| Claude Code | Claude subscription OAuth token, or chosen provider's API key; Custom API can be keyless | Provider catalog; URL for API providers; subscription has no URL field | `model/AgentSetup.kt:33`, `runtime/RuntimeBridge.kt:73` |
| DeepSeek Harness | Chosen API provider's key; Custom API can be keyless; no Claude subscription | Model, URL and supported wire protocol | `model/Models.kt:103`, `model/Models.kt:132`, `model/AgentSetup.kt:38` |
| Antigravity | Google OAuth account; no Gemini API key | Optional override from installed `agy models`; reasoning effort; official CLI stores/refreshes token | `runtime/AntigravityAuthController.kt:52`, `runtime/AntigravityRuntimeBridge.kt:206` |
| PocketForge phone chat | Same provider setup as Claude Code | Phone execution uses Claude Code. Server/worker settings are separate | `ui/MainViewModel.kt:496`, `ui/MainViewModel.kt:2555` |
| Pi | Anthropic API key via `ANTHROPIC_API_KEY` | `--provider anthropic --model <id>` | `runtime/PhoneCliRuntime.kt:28`, `runtime/PhoneCliRuntime.kt:40` |
| Crush | Anthropic API key | CLI default model; launcher has no model argument | `runtime/PhoneCliRuntime.kt:27`, `runtime/PhoneCliRuntime.kt:62` |
| Copilot CLI | GitHub token via `GH_TOKEN`, Copilot access; fine-grained token with Copilot Requests permission | CLI default model; no model argument in this launcher | `runtime/PhoneCliRuntime.kt:29`, `runtime/PhoneCliRuntime.kt:40` |
| OpenCode | Anthropic API key | `--model anthropic/<id>` | `runtime/PhoneCliRuntime.kt:31`, `runtime/PhoneCliRuntime.kt:64` |
| Kilo | Anthropic API key | `--model anthropic/<id>` | `runtime/PhoneCliRuntime.kt:32`, `runtime/PhoneCliRuntime.kt:65` |
| AlphaCode | Anthropic API key | `--provider anthropic-api --model <id>` | `runtime/PhoneCliRuntime.kt:36`, `runtime/PhoneCliRuntime.kt:66` |
| Clai | Anthropic API key | `--provider anthropic --model <id>` | `runtime/PhoneCliRuntime.kt:33`, `runtime/PhoneCliRuntime.kt:67` |
| Kiro | `KIRO_API_KEY`, eligible paid Kiro subscription | Headless CLI default model. Browser sessions supported upstream are not integrated by this adapter | `runtime/PhoneCliRuntime.kt:34`, `runtime/PhoneCliRuntime.kt:40`, `runtime/PhoneCliRuntime.kt:68` |
| Free-code | None | Free.ai network service; CLI default model | `runtime/PhoneCliRuntime.kt:35`, `runtime/PhoneCliRuntime.kt:69` |
| Miii | Anthropic API key | `--provider anthropic --model <id>` | `runtime/PhoneCliRuntime.kt:30`, `runtime/PhoneCliRuntime.kt:70` |
| MiMo Code | Anthropic API key | Native server's connected catalog; provider/model selection. Blank preserves account-default behavior | `runtime/PhoneAgentRuntime.kt:34`, `runtime/MimoRuntimeBridge.kt:79`, `runtime/MimoRuntimeBridge.kt:115` |

`SetupField.error` and `AgentSetupSchema.errors` (`model/AgentSetup.kt:9,23`) drive missing requirements. `ui/MainViewModel.kt:2539` validates before saving; `startPromptChecked` gates runs with the same saved configuration. Syntactic completeness is not a successful network test. Connection testing is explicit and sends a small real inference request; provider charges may apply.

The statement that every agent needs credentials re-entered was incorrect. Existing saved credentials remain usable. Antigravity uses Google sign-in; Free-code needs no key; Custom API can be keyless. The other guest adapters currently consume their own provider credentials as listed above, even where their upstream products have additional login methods.

## What failed in v28

`AgentSetupRoute` only rendered `AgentSessionAccess` when the setup agent was already the selected chat agent. This hid Antigravity's actual authorization-code entry when opening its card normally. The schema model field was a plain text input, bypassing the discovery and testing implementations elsewhere in the app. Saving a syntactically complete form gave no evidence that the provider/model worked.

There were also controller failure gaps: a failed process launch could leave STARTING, early exit after code submission could leave COMPLETING, cancellation could become an error, and UNKNOWN from the headless sign-in check was accepted as success. The controller now bounds phases, serializes login sessions, validates one-line codes, handles OAuth rejection, preserves cancellation, and requires a positive headless verification before declaring a new login signed in. Existing token files are not migrated or copied.

## OAuth provenance

The app reuses `AntigravityAuthController`, which drives the official **agy 1.1.27** PTY. It opens the authorize URL emitted by that CLI; it does not synthesize a parallel OAuth flow. The code is passed back to the same CLI process for token exchange. The official file remains app-private at `files/runtime/ubuntu/root/.gemini/antigravity-cli/antigravity-oauth-token`.

Public client configuration was observed by running the official Linux x64 1.1.27 CLI in a fresh temporary HOME with `SSH_CONNECTION`, a 40x120 PTY and terminal handshake replies, stopping before authorization. The same client ID is present in the downloaded shipped ARM64 binary:

- Client ID: `1071006060591-tmhssin2h21lcre235vtolojh4g403ep.apps.googleusercontent.com`
- Redirect: `https://antigravity.google/oauth-callback`
- Response type: `code`; PKCE: `S256`.
- Token endpoint present in the official binary: `https://oauth2.googleapis.com/token`.
- Scopes emitted: cloud-platform, userinfo.email, userinfo.profile, cclog, experimentsandconfigs, aicode and openid (full scope URIs in attached evidence).
- Client configuration/any client secret is owned by the official CLI. The app adds no client secret or per-user OAuth registration. Users supply only their Google account and one-time code.

This proves URL generation by the official version on x64, not successful Google authorization or ARM64 device execution. No Google account was signed in during sandbox validation.

## Researched behavior and UI decisions

Sources checked 2026-12-03:

- [Cursor API-key setup](https://cursor.com/docs/settings/api-keys): provider-specific key entry followed by Verify. The older docs.cursor.com URL redirected to unrelated content and was not used as design evidence.
- [Claude authentication](https://code.claude.com/docs/en/authentication) and [model configuration](https://code.claude.com/docs/en/model-config): subscription versus API credentials and model aliases differ.
- [OpenRouter model catalog](https://openrouter.ai/models) inspected in browser: searchable name/id list with context and token pricing. [API schema](https://openrouter.ai/docs/api-reference/models/get-models) supplies metadata.
- [OpenAI Models API](https://platform.openai.com/docs/api-reference/models/list): bearer-authenticated catalog; no fabricated pricing/context for basic model objects. Playground redirects to login without an account; no claim to have inspected authenticated controls.
- [Google AI Studio key management](https://ai.google.dev/gemini-api/docs/api-key): account/project key lifecycle. A Gemini key does not replace Antigravity's Google login.
- [Anthropic Models API](https://docs.anthropic.com/en/api/models-list): `display_name`, optional limits, `has_more`/`last_id` pagination.
- [DeepSeek models](https://api-docs.deepseek.com/api/list-models): names, `context_window`, input modalities when returned.
- [Kimi](https://platform.moonshot.ai/docs/api/models), [NVIDIA](https://docs.api.nvidia.com/nim/reference/llm-apis), [OpenCode Console](https://opencode.ai/docs/zen/): provider-specific catalogs and API access.
- [Copilot authentication](https://docs.github.com/en/copilot/how-tos/copilot-cli/set-up-copilot-cli/authenticate-copilot-cli), [Kiro authentication](https://kiro.dev/docs/getting-started/authentication/), [Antigravity CLI](https://antigravity.google/docs/getting-started?tab=cli): distinguish headless credentials from interactive browser flows.

Design implements these patterns using existing Material 3 tokens: identity and setup status first; actionable missing-item links; Google account controls independent of selection; grouped credentials/model sections; URL/protocol and typed IDs behind Advanced; secure input, paste, console links; explicit test results with copyable diagnostics. Controls use at least 48dp targets, scrolling and IME insets. First-run now uses the same setup route; Settings links directly to each agent. Existing integration-provider model fields also use the searchable picker.

Catalogs are fetched with the entered credential and the setup agent's protocol, never the selected chat's credential. Names, IDs, context, pricing and input modalities are shown only if returned. Antigravity and MiMo use their native catalogs. Subscription catalog access can be rejected by Anthropic; that rejection is displayed with Retry and the advanced-ID fallback, rather than substituting a made-up catalog. Native default-only adapters do not get fake model switches.

## Priorities and deliberate limits

1. Repair usable Google code sign-in and truthful failures; preserve official credentials.
2. Add live catalog selection and real per-adapter probes using unsaved entries.
3. Make per-adapter prerequisites understandable and reachable from hub, Settings and first run.
4. Render phone states and test fixture-driven interactions before signing v29.

Deliberately unchanged: the fifteen adapters' provider support and CLI versions; existing saved-key isolation/migration; PocketForge server architecture; unrelated automation settings. Kiro/Copilot interactive OAuth is not newly implemented. Subscription catalogs have no guaranteed public CLI enumeration endpoint. Live Google authorization, account entitlements, provider billing and every ARM64 guest's actual inference cannot be proven without a device and user-owned accounts; fixture tests are labeled as such in delivery evidence.
