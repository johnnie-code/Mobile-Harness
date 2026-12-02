# Agent skills

Twenty curated `SKILL.md` skills that the coding agents running inside Mobile Harness can load:
design taste, Apple-style interface and motion, accessibility, animation performance, frontend
design, code review, TDD, debugging, planning, MCP building, browser testing and static analysis.

A skill is a directory with a `SKILL.md` file: YAML front matter (`name`, `description`) plus
instructions the agent reads when the task matches. Nothing here is executed by the app; the agent
reads the file.

## Install into the Ubuntu guest

From the Mobile Harness terminal (the Ubuntu session, not the Android shell):

```bash
curl -fsSL https://raw.githubusercontent.com/johnnie-code/Mobile-Harness/main/scripts/install-skills.sh | bash
```

That copies the bundle into `/root/.claude/skills` and `/root/.agents/skills`, where Claude Code
and any agent following the Agent Skills convention will find it. Re-running is safe: it replaces
each skill directory in place and never touches anything it did not install.

Useful flags:

```bash
bash scripts/install-skills.sh --list          # show what is bundled
bash scripts/install-skills.sh --only apple-design,design-taste-frontend
bash scripts/install-skills.sh --uninstall     # remove the bundled skills only
```

## What is in the bundle

| Skill | What it is for |
| --- | --- |
| `design-taste-frontend` | The "taste skill": art-direction brief, real references, browser finish gate, anti-slop landing pages |
| `apple-design` | Apple's interface and physical-motion approach: gestures, springs, sheets, momentum |
| `apple-design-hig` | Human Interface Guidelines as working rules for layout, type, colour and controls |
| `learn-taste` | Extracts a design taste profile from references before building |
| `visual-design-foundations` | Type scale, spacing, colour, contrast and hierarchy fundamentals |
| `frontend-design` | Building and reviewing frontend UI to a professional standard |
| `emil-design-eng` | Design engineering judgement for interaction detail |
| `animation-performance` | Keeping motion at 60fps: compositor-only properties, budgets, measurement |
| `accessibility-compliance` | WCAG and ARIA review of real components |
| `code-review-excellence` | Reviewing a diff for correctness, risk and maintainability |
| `requesting-code-review` | Preparing a change so a review is possible at all |
| `systematic-debugging` | Reproduce, isolate, prove cause, then fix |
| `test-driven-development` | Red, green, refactor with tests that fail for the right reason |
| `verification-before-completion` | Checking the actual output before claiming done |
| `writing-plans` | Turning a request into an ordered, checkable plan |
| `brainstorming` | Diverging on options before committing to one |
| `canvas-design` | Designing static visual artefacts (posters, cards, diagrams) |
| `mcp-builder` | Building MCP servers and tools |
| `webapp-testing` | Driving a real browser to test a web app |
| `sast-configuration` | Static analysis configuration and triage |

## Provenance and licences

Every skill is a verbatim upstream copy, fetched 2026-12-02, with its source repo, path, licence and
`SKILL.md` checksum recorded in `manifest.json`. See `ATTRIBUTIONS.md` for the table. These files
are third-party work and keep their own licences.

## Adding a skill

1. Create `skills/<slug>/SKILL.md` with `name` and `description` front matter.
2. Add the entry to `manifest.json` with its source and licence, or mark it as first-party.
3. Run `bash scripts/install-skills.sh --list` to confirm it is picked up.
