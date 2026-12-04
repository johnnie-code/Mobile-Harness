# Reference audit

Pinned upstream: AFK-surf/Comma b403221fc9d90764606b9c0cbdaa1ec5946e4a16 (AGPL-3.0-only). Read as a visual/interaction reference. Do not copy upstream implementation, fonts, logos or other reference assets into the APK. Independently implement the observed layouts and controls in Compose. Independently sourced fonts require their own redistributable license and attribution.

## Authoritative source locations

All paths below are relative to upstream `clients/`:

- `packages/app/src/index.tsx`: routes.
- `packages/app/src/components/sidebar/SidebarChrome.tsx`, `SidebarPanel.tsx`; `styles/shell-layout.css`, `sidebar.css`: shell, navigation and rail behavior.
- `packages/app/src/components/RouteScreens.tsx`, `components/home/HomeTasksRail.tsx`, `components/HomeLayout.stories.tsx`: real Home composition and fixtures.
- `packages/ui/src/components/home-tasks/{HomeTasks,HomeTaskCard,styles}.tsx` (styles.ts), `task-board/`: status groups and cards. Needs review precedes In progress on Home; Tasks board/list is a distinct composition.
- `packages/app/src/components/chat/conversation/ConversationView.tsx`, `chat/thread/`, `packages/ui/src/components/{chat-panel,ai-input,ai-activity,task-feed}`: conversation, composer and activity.
- `packages/app/src/components/drive/DriveRoute.tsx`, `file-preview/`, `styles/coding-changes.css`, `styles/coding-task.css`, `styles/task-details.css`: files/review/task context.
- `packages/app/src/components/AppSettingsRoute.tsx`, `models/`, `devices/`, `useAboutSettingsCategory.ts`, `onboarding/`; shared `settings`, `settings-panel`, `settings-sidebar`: category definitions, details and setup.
- `packages/ui/src/tokens/{spacing,radius,typography,motion,effects,icons}.ts`, `tokens/colors/modes/`, generated `styles/theme.css`: tokens and mode aliases. Generated CSS is the final semantic color authority; its OKLCH tint transform means raw palette hex values alone are not an exact rendered-color measurement.
- `packages/ui/GUIDE.md`: icon geometry, consistent screen-space strokes and hit-target separation.

## Extracted system

Spacing in source px: 0,2,4,6,8,12,16,20,24,32,40,48,64,80,96,128,160. Mobile container padding 16; paragraph max width 720. Translate source geometry into dp, and type into sp, reflowing at narrow widths and large fonts.

Radii: 0,2,4,6,8,10,12,16,20,24,full. Compact task cards use local component definitions, not one giant app-wide card radius. Prefer flat neutral window/panel hierarchy, fine borders and minimal elevation; menus/dialogs use the stronger elevation roles.

Type: Inter Variable; regular weight 450, medium 500, semibold 600, bold 700. Geist Mono for code. Compact size/line-height pairs: 11/16,12/18,13/20,15/24,18/28,20/30,24/32,36/44. Large titles track -0.01em/-0.02em as defined. Use scalable text and content height; avoid fixed text containers.

Default neutral base colors before the generated tint transform (light/dark): window #f5f5f5/#0f0f10; primary #ffffff/#0f0f10; secondary #fafafa/#18191b; tertiary #f5f5f5/#27282b; primary text #1a1b1e/#f6f6f6; secondary text #4a4c50/#d1d1d1; tertiary text #5b5e63/#a4a5a9; primary border #dfe0e2/#343538; secondary border #f1f1f1/#27282b; brand solid #205bff/#3b7cff. Actual captured computed values will refine the neutral aliases.

Outlined round icons with consistent stroke geometry, filled variants only where the reference uses them. Source visual icon sizes are separate from interaction targets; Android targets remain at least 48dp.

Motion: feedback 120/150/180ms, menus 120ms in/80ms out, dialogs 250ms in/200ms out, task status rotation 2400ms. Respect reduced motion and scale/opacity coherence; do not animate typography scale or hinder interaction.

Component inventory: shell/sidebar/navigation and header; task board/list/card; status/loop/provider badges; grouped activity and tool rows; user/assistant/thread surfaces; expandable task context; composer with attachments/context/model controls; source/file selectors and previews; changes; category index/detail settings; labelled fields/selectors/toggles/sliders; segmented controls; sheets/menus/dialogs; empty/loading/error notices; toasts; progress and download cards.

## Capture policy

Capture only actual upstream components with their own fixtures, and label Storybook captures as component/app-composition references. Do not draw substitute HTML mockups and call them reference screenshots. A full authenticated local web client would additionally require the repository's Docker backend/mail/model stack; it has not been run at this checkpoint. Do not claim device fidelity or pixel identity before direct inspection.

## Captured checkpoint

`reference/home-tasks-light.png`, `reference/chat-light.png`, `reference/composer-light.png` and `reference/navigation-light.png` were captured from the upstream Storybook iframe routes listed in STAGE_1.md at 390×844 CSS pixels and visually inspected. The chat fixture includes a permission card and PDF attachments; the composer fixture is empty. These are genuine upstream component captures, with visible development resize controls. HomeLayout initially rendered blank while Vite processed dependencies; no blank HomeLayout image is offered as evidence. The full authenticated app remains source-derived.

Measured default light semantic values (Chromium CSS resolution converted via an sRGB canvas): primary #ffffff; secondary #fafafa; tertiary/window #f5f5f6; primary text #1a1b1d; secondary #494c50; tertiary #5b5e62; primary border #dfe0e2; secondary border #f0f1f2. Dark aliases remain source-derived at this checkpoint. The reference service was stopped before Gradle/JVM rendering to keep within this sandbox's 4 GB memory limit.
