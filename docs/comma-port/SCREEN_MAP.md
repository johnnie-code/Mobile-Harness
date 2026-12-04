# Comma screen map for Kage

Reference: AFK-surf/Comma b403221fc9d90764606b9c0cbdaa1ec5946e4a16. Kage base: dev 731c83c0c418162a24d276350eb67e57ae2ce4a4. Branch: comma/port-1796366739. This document records the approved direction and the source audit before implementation. It does not claim implementation or visual verification.

## Screen graph and existing features

The reference route inventory is `clients/packages/app/src/index.tsx`. Its primary destinations are Home `/`, Inbox `/inbox`, conversations `/inbox/$workspaceId/$groupId/$conversationId`, Tasks `/tasks`, task details `/tasks/$workspaceId/$groupId/$conversationId`, Drive `/drive`, People `/people`, Plugins `/plugins`, Apps `/apps`, and Settings `/settings`. Other routes handle inbox requests/invitations, app links/run/windows, document windows, collaboration app windows, IM claims and a development workbench.

Home contains conversation plus task and routines rails. `HomeTasks.tsx` orders Needs review, In progress, Loops, Done; the independent Tasks board can show status columns or a list. Models, Devices and About are Settings categories, not primary routes. Loops are task sections/filters; routines are home/recommendation sections. The phone port uses one content column and a navigation sheet, preserving destination identity and context rather than shrinking all rails together.

| Reference composition | Existing Kage feature and honest home |
| --- | --- |
| Shell/sidebar/header | Home, Inbox, Tasks, Drive, Plugins; Settings below. Remove the Work/Library/Tools/You bar and numbered landing. |
| Home + task groups | Existing current project/session, approvals, pending review, running and completed activity. Status derives from actual state. An idle saved chat is not automatically Done. |
| Inbox/conversation | Existing project/chat history, pin/archive/search/rename/delete, read-only history, normal messages, drafts and attachments. |
| Tasks/task detail | Project/session work plus existing NEX task records. Workspace selector and New action retain quick/new projects, Android templates, ZIP/Git/GitHub imports and all project actions. Existing task/project persistence remains authoritative. |
| Conversation composer and activity | Provider/model/context controls, prompts, voice, camera/gallery/files, commands, skills/plugins, plans, approvals, queue/steer, pause/stop, tool/activity rows and terminal output. |
| Drive/file preview | Project/source selector, file tree and loaded-path search, editor, selection/export, upload/download/share/rename/delete and preview. NEX note/collection forms remain identified as collections, not misrepresented as filesystem paths. |
| Coding changes | Existing file diffs, per-file and whole-task keep/undo, chat hunk feedback. |
| Task context/activity/output | Terminal sessions, command input/history/helper keys/search/filter/interrupt/stop/follow; Android tools/build/health/logcat/APK install/run/share/details; checkpoints and artifacts. |
| Plugins/integrations | Plugins, MCP servers, connected accounts, GitHub authentication and repositories, marketplace, connection tests; skills/prompt management linked from composer and settings. |
| Settings: Models | Claude Code, DeepSeek, Antigravity, provider accounts/keys/subscriptions/endpoints/protocols/models/testing, local agent install/update and auth. |
| Settings: Devices/computer detail | Local runtime setup/recovery, Cloud PC/SSH/desktop, phone access/consent and permissions. |
| Settings index/category/detail | General/instructions, appearance/language, notifications, access/security, automation, backup/restore, runtime/development stacks, diagnostics and About/update channel. |
| Routines/task automation | Existing scheduled jobs, reusable recipes, memory and multi-agent analysis. No invented autonomous watch-loop backend. |
| Apps/preview context | Existing PocketForge and project preview/install/run. No fabricated hosted app-sharing service. |
| Onboarding/connect a computer | Language/provider/runtime first run and recovery; actual local-phone and remote-computer choices. |
| Global update prompt + About | Non-blocking cold-launch manifest check after first frame; version/size offer; explicit download with actual byte/Content-Length progress and cancellation; verified ready-to-install state; install permission return, cancellation and retry. Manual About check opens the same surface. Later suppresses only until the next cold launch. |

## Unsupported reference surfaces

Do not add empty screens for meetings/calls/recording, People/team invitations and collaboration, billing/purchases, hosted mini-app sharing, Comma account switching, or autonomous watch-loop creation. Existing Kage schedules, integrations, NEX collections, PocketForge and previews remain available. Reference-only account/server capabilities are not UI equivalents of Kage features.

## Delivery boundaries

Stage 1: shell + Home + chat/composer + requested update flow, installable as 1.0.33/code 34. Secondary destinations remain reachable during staged work and are reported honestly as not yet ported. Later stages rebuild every remaining surface in the same task using the existing controllers and state. No domain/repository/service/persistence/project/provider architecture changes. The explicit new update-flow request permits necessary orchestration/progress/prompt changes while retaining hosting, URL restrictions, SHA-256, package/version and signer verification, signing configuration and release pipeline.

Stop at a PR targeting dev for merge authorization. Do not merge, tag or publish stage 1 before the parent provides the authorized merge pin. Keep com.jarves.mh and the installed signing certificate. Verify public metadata, APK bytes/hash and signer only after publication.

## Evidence plan and current status

At the map checkpoint, references are source-derived, not screenshots. Reference dependencies installed successfully. The unmodified reference Storybook is starting to capture real shared components and app compositions. Component stories must be labelled separately from a running end-to-end web client. Any source-derived target without a captured counterpart will be identified explicitly.

Compare the Compose port to Comma references, not to Kage 1.0.32. Record per-surface matching hierarchy, control placement, density, states and deliberate phone reflow. Test 360dp and 200% font with production Compose fixtures. These are JVM fixtures, not actual device/TalkBack/upgrade evidence.
