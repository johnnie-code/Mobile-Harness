# UX and data decisions

- Chat is home; its 56dp bubble is a separate touch target beside a three-destination navigation bar. It never covers a navigation item. Keyboard insets hide the navigation while writing.
- History and Projects share one drawer. Project files, terminal, previews and Android build tools remain in the chat/project overflow rather than competing with primary destinations. NEX and Activity remain in the drawer.
- New conversations reuse the current project's workspace. First use creates a regular `Chats` workspace; existing project IDs, files, chat indexes and message archives remain untouched.
- Agent selection from the Agents destination also selects the current conversation's agent. The composer picker uses the same registry and records a system note for a change. New chats inherit the project default, then the last-used choice.
- Drafts are written locally as they change. Rename/pin/archive/delete are additive presentation metadata. Delete is soft, with Undo; no original message files are destroyed by these actions. Archived chats have a drawer toggle.
- There is no separate identity API in this Android app. New history metadata uses a SHA-256 namespace of the configured server/credential profile, avoiding cleartext credentials in metadata. Credential rotation creates a fresh presentation profile; original project/chat content remains available. This is not a server account migration.
- Monogram marks use restrained per-agent tints. The kage accent owns selection and the floating Chat entry point; semantic status does not imply successful vendor authentication.
- Missing guest packages have an actionable install path, not an unavailable placeholder. Unsupported adapters have no row in either picker. Real failure details remain visible inline.
- Cloud PC progress represents actual request/response stages, not fabricated boot percentages. The response text and connection line retain HTTP/network evidence. Unknown machine specs stay unknown.
- Screenshots are native Compose/Robolectric renderings at 412 × 915 dp, 2× (824 × 1830 px), using explicit sample conversations. They are UI evidence, not screenshots of an authenticated physical Android session. No browser mockups were used.

## Device checks still required

On the user's existing install, update in place; open a real chat, complete the selected vendor's sign-in and send a prompt that reads and edits a file through `mh`/the app registry. Stop and resume it, background/restore the app, and verify the draft and selected conversation survive. Cloud PC still needs an authenticated Start from the actual phone against the configured live endpoint; no server deployment was performed here.
