# Third-party agent skills

These skills are not written by Mobile Harness. Each one is a verbatim copy of the upstream
`SKILL.md` (and, where useful, its reference files) taken on 2026-12-02. Every entry keeps its
original licence; nothing here is relicensed.

| Skill | Licence | Source repo | Path in source |
| --- | --- | --- | --- |
| `accessibility-compliance` | MIT | https://github.com/wshobson/agents | plugins/ui-design/skills/accessibility-compliance/SKILL.md |
| `animation-performance` | MIT | https://github.com/emilkowalski/skills | skills/animation-performance/SKILL.md |
| `apple-design` | MIT | https://github.com/emilkowalski/skills | skills/apple-design/SKILL.md |
| `apple-design-hig` | MIT | https://github.com/dickwu/apple-design-skill | SKILL.md |
| `brainstorming` | MIT | https://github.com/obra/superpowers | skills/brainstorming/SKILL.md |
| `canvas-design` | Apache-2.0 | https://github.com/anthropics/skills | skills/canvas-design/SKILL.md |
| `code-review-excellence` | MIT | https://github.com/wshobson/agents | plugins/developer-essentials/skills/code-review-excellence/SKILL.md |
| `design-taste-frontend` | MIT | https://github.com/Leonxlnx/taste-skill | skills/taste-skill/SKILL.md |
| `emil-design-eng` | MIT | https://github.com/emilkowalski/skills | skills/emil-design-eng/SKILL.md |
| `frontend-design` | Apache-2.0 | https://github.com/anthropics/skills | skills/frontend-design/SKILL.md |
| `learn-taste` | MIT | https://github.com/emilkowalski/skills | skills/learn-taste/SKILL.md |
| `mcp-builder` | Apache-2.0 | https://github.com/anthropics/skills | skills/mcp-builder/SKILL.md |
| `requesting-code-review` | MIT | https://github.com/obra/superpowers | skills/requesting-code-review/SKILL.md |
| `sast-configuration` | MIT | https://github.com/wshobson/agents | plugins/security-scanning/skills/sast-configuration/SKILL.md |
| `systematic-debugging` | MIT | https://github.com/obra/superpowers | skills/systematic-debugging/SKILL.md |
| `test-driven-development` | MIT | https://github.com/obra/superpowers | skills/test-driven-development/SKILL.md |
| `verification-before-completion` | MIT | https://github.com/obra/superpowers | skills/verification-before-completion/SKILL.md |
| `visual-design-foundations` | MIT | https://github.com/wshobson/agents | plugins/ui-design/skills/visual-design-foundations/SKILL.md |
| `webapp-testing` | Apache-2.0 | https://github.com/anthropics/skills | skills/webapp-testing/SKILL.md |
| `writing-plans` | MIT | https://github.com/obra/superpowers | skills/writing-plans/SKILL.md |

## Removing a skill

Delete its directory under `skills/`. The installer rebuilds from whatever is present, so a
removal ships with the next release.

## If an upstream licence changes

Check the `license` and `license_url` fields in `skills/manifest.json` before publishing a build.
Any skill whose licence is not permissive must be removed rather than bundled.
