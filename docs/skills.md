# Agent skills in Mobile Harness

Mobile Harness runs real coding agents (Claude Code, DeepSeek, Antigravity) inside an Ubuntu guest.
Those agents support the Agent Skills convention: a directory holding `SKILL.md`, with `name` and
`description` front matter, that the agent reads when a task matches it.

This repo now ships twenty of them in `skills/`.

## Why a bundle instead of an endpoint

There is no skills API to push to. Mobile Harness has no HTTP endpoint for skills, so the bundle is
the delivery mechanism: it lives in the repo, it is versioned with the app, and it installs into the
guest with one command. If an endpoint is added later, `skills/manifest.json` is already the
payload shape to serve.

## Install

Inside the Ubuntu session:

```bash
curl -fsSL https://raw.githubusercontent.com/johnnie-code/Mobile-Harness/main/scripts/install-skills.sh | bash
```

It writes to `/root/.claude/skills` and `/root/.agents/skills`, which is where the guest agents
already look. Flags:

```bash
bash scripts/install-skills.sh --list
bash scripts/install-skills.sh --only apple-design,design-taste-frontend
bash scripts/install-skills.sh --target /root/.config/some-agent/skills
bash scripts/install-skills.sh --uninstall
```

Re-running is safe. The script records what it installed in `.mh-skills.json` inside each target, so
`--uninstall` removes only those directories and never a skill the user wrote.

## What is included

Twenty skills, chosen for the work people actually do on a phone: design taste, Apple interface and
motion, accessibility, animation performance, frontend design, code review, TDD, systematic
debugging, verification, planning, brainstorming, canvas design, MCP building, browser testing and
SAST. The full table is in `skills/README.md`.

`design-taste-frontend` is the "taste skill" (tasteskill 2.5.1) and `apple-design` plus
`apple-design-hig` cover Apple's design language, which is what most people ask for first.

## Licences

Every skill is a verbatim upstream copy fetched on 2026-12-02. Source repo, path, licence and the
`SKILL.md` sha256 are in `skills/manifest.json`; the table is in `skills/ATTRIBUTIONS.md`. Nothing
is relicensed, and a non-permissive licence must be removed before a release build.

## Not done yet

The installer is a manual step. Wiring it into `RuntimeInstaller` so a fresh guest gets the skills
on first run needs a Kotlin change plus a device build to verify, which cannot be compiled in this
environment. The script is written to be callable from that hook unchanged.
