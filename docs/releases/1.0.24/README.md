## Chat becomes home

Opening kage resumes the last conversation. A history drawer owns chats and projects; the separate floating Chat button sits beside Agents, Cloud PC and Settings. The composer switches agents, remembers drafts, and keeps the existing local guest runtime, streaming, Stop, attachments and workspace tools.

The Agents surface uses compact marked cards, useful status and one selection path. Six ARM64 adapters have been recovered: OpenCode, Kilo, Clai, Kiro, Free-code and AlphaCode. Unsupported entries are absent from the working list. [Guest evidence](docs/releases/1.0.24/guest-evidence.md) distinguishes a real free-model response, invalid-credential vendor responses and startup-only checks. No authenticated physical-phone run is claimed.

Shared theme/surface/list/sheet components carry the same spacing, borders and typography through Chat, Projects, Agents, Settings and Cloud PC. Cloud PC keeps real HTTP/network outcomes, connection identity, request/response stages and a logs sheet. It does not block phone agents.

History metadata is additive: rename, pin, archive, soft delete/undo, draft, agent choice and last-opened target leave existing chat indexes and messages intact. Presentation metadata is scoped by a SHA-256 fingerprint of the configured server/credential profile; the app has no separate account ID. No package, signing identity or server deployment changes.

## Validation

- Download: https://gofile.io/d/uTJ0LG5p
- `testOnlineDebugUnitTest assembleRelease`: **246 passed**, zero failures/errors/skips; both release flavors assembled. Branch CI passed at `a5a91e5`.
- Delivered online release: **94,013,523 bytes**, SHA-256 `484fc01f257acc0628e385975a744ff69718d850c30c484ee983c0fc8dc8aaaf`.
- Measured `apksigner verify --print-certs`: `47371fc43feaf1439e9d8bd98f0422e5a2d22c8da508d39a26c3f8f6b2c8b28a`.
- Measured manifest: `com.jarves.mh`, versionCode **24**, versionName **1.0.24**. Same package and signer support an in-place update; no uninstall/data clear.
- Gofile response size and MD5 matched locally; contents API requires premium, so no downloaded-content rehash is claimed.
- Built app source `13c61d6`; later commits contain evidence only. [Measurements](docs/releases/1.0.24/artifact-measurements.json).
- Six [screenshots](docs/releases/1.0.24/screenshots) are actual production Compose routes rendered by Robolectric with sample state, **not authenticated phone screenshots**.
- Still unproved: an authenticated physical-phone vendor session making an app-registry file edit, Stop/resume/background restoration on that phone, and authenticated Cloud PC Start. Build-host live status returned real HTTP 401 without credentials; no server deployment.

## Screenshots

![01-drawer](docs/releases/1.0.24/screenshots/01-drawer.png)

![02-chat-empty](docs/releases/1.0.24/screenshots/02-chat-empty.png)

![03-agent-picker](docs/releases/1.0.24/screenshots/03-agent-picker.png)

![04-agents-bubble](docs/releases/1.0.24/screenshots/04-agents-bubble.png)

![05-chat](docs/releases/1.0.24/screenshots/05-chat.png)

![06-settings](docs/releases/1.0.24/screenshots/06-settings.png)
