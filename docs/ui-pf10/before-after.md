# Mobile Harness pf10 — UI review guide

This is an annotated description of the actual Compose changes, not rendered screenshots. The project has no Paparazzi/Roborazzi or other screenshot-test setup. A device/emulator interaction review remains valuable for keyboard, gesture insets, large fonts and accessibility. No screenshots have been fabricated.

## Primary navigation
Before: three edge-attached destinations (Projects, Agent, Settings); worker history and artifacts were buried in Settings → PocketForge → Device tools.

After: Projects, Agents, Activity, Vault, Settings in a centered floating pill, with 20dp horizontal margins, a 64dp shell, 12dp vertical breathing room and a 52dp active indicator. The indicator slides in 200ms; tint animates in 180ms. Only the selected label appears. Material selected semantics and ripple remain active, and destination changes give a light haptic. A 440dp width ceiling keeps the control comfortable on larger displays. Scaffold reserves the pill's complete height plus gesture navigation inset, so it does not cover content. It hides when the IME is visible. Root destinations fade over 150–180ms.

## Projects
Before: compact flat cards, dense metadata, a passive empty state.

After: 24dp corners, low container surfaces, 16dp vertical padding inside each row, theme-derived folder/Android accents and consistent body metadata. The whole card uses Material's clickable Card with ripple, and opening a project gives a light haptic. Empty state has an icon, a single explanation and Create project action. Rename, import, clone, build state and project actions are preserved. Project deletion remains confirmed and adds a short Undo opportunity before deletion starts.

## Agents
Before: a small 17sp heading and fixed orange accents across providers and configuration controls.

After: the shared 22/28 title treatment and theme primary color throughout agent selectors, provider panels, account controls, model selection and buttons. Provider discovery, credentials, native installation/update and Google sign-in behavior remain connected to the original callbacks. No provider behavior was replaced by a mock.

## Activity / Checkpoints
Before: two buttons in the four-button Device tools menu inside PocketForge settings; dense lines separated by dividers.

After: Activity opens directly from the pill with Feed and Checkpoints chips. Both share a title, short purpose statement, search, expandable project/agent filters and sorting. Entries use 16dp rounded cards with 16dp internal padding and 8dp vertical rhythm. The empty state has a history icon and one Clear filters action. Checkpoints retain task pause/resume, cancellation, restore confirmation, worker-running protection, before-image paths and interruption explanations. No jobs are automatically replayed.

## Vault
Before: another button buried in Device tools, with an unstructured list of output lines.

After: direct primary destination, clear explanatory header, artifact usage, search/filter/sort, per-artifact rounded panels and original thumbnails/text previews. Share, Save, Open and Delete still invoke the original artifact/file-provider actions. Delete retains confirmation and now offers Undo before the file is removed.

## Settings
Before: a long mixture of appearance, backup, tools, connections, PocketForge and runtime accordions.

After: six horizontally scrollable category chips: Agents, Connections, Device & Worker, Automation, Appearance, About. Agents leads to the existing Agents destination. Connections contains providers, Marketplace, Router/API and PocketForge connection/session details. Device & Worker owns worker start/stop, capability/dispatch controls, runtime, diagnostics, development stacks and backup. Automation owns Skills/agents, Memory, Scheduled jobs, Browser and Search. Appearance owns theme and language. About owns app version, update channel and app information. Reliability help stays with runtime controls. Backup deep linking selects the correct category before expanding its section.

## Connections / Marketplace
Before: a two-column set of text buttons with literal brackets marking selection; Marketplace was a grid of text buttons.

After: Material filter chips show the active subsection, and the Marketplace is a list of clickable adapter cards with a consistent Hub icon, name, kind and Add affordance. Empty connections has one Browse marketplace action. Configured providers retain credential editing, scopes, enable/disable, test, disconnect and remove. Remove offers Undo before credentials/metadata are deleted. Git, Cloud, Device bridge and Channels remain inside their configured connection cards; all 17 adapters retain their implementation. Automation tools have a dedicated Settings home instead of sharing the integration navigation menu.

## Project workspace
Before: a second full-width navigation bar, with four visible workspace tabs.

After: the same floating pill component for Chat, Files, Terminal, Changes and Preview. Opening Files still refreshes the file list; opening Terminal still runs its existing callback. Changes now has an explicit workspace destination; its previous hidden enum entry had no selectable tab. Root and workspace screens remain mutually exclusive, so they do not stack top bars or navigation bars.

## Design tokens
- Spacing: 4/8/12dp rhythm; main content 16–20dp; cards 16dp; empty states 24dp.
- Corners: 8, 12, 16, 24, 32dp, plus fully rounded navigation.
- Type: display 32/40 bold; heading 28/36 bold; title 22/28 semibold and 16/24 semibold; body 16/24, 14/20, 12/16; label 14/20 and 11/16 semibold.
- Color: existing warm primary, blue secondary and green tertiary; explicit blue-gray container levels in both themes. Selected navigation uses primaryContainer/onPrimaryContainer. Unselected uses onSurfaceVariant. No fixed white or black was added to UI controls.
- Motion: 150–200ms transitions, with ongoing touch input and Material ripples.

## Deliberately retained
Existing terminal/editor/preview content, system splash/launcher icon, package, permissions, build flavors, network and worker protocols, data schemas, safety confirmations and integration limitations. Loading progress remains visible for operations; operation errors continue to show their original diagnostic messages and existing retry/test/refresh controls. This is a navigation and shared component pass, not a rewrite of the editor or individual integration protocols.

## Contrast check
Using the explicit sRGB theme token values, the pill's selected text/icon contrast is 10.60:1 dark / 12.00:1 light against the highlight. Unselected contrast against the pill surface is 5.20:1 dark / 5.23:1 light. The light-theme primary and tertiary were also deepened to give white button labels 5.41:1 and 5.72:1 respectively. These are token calculations, not a claim that an emulator/device screenshot or accessibility audit was performed.
