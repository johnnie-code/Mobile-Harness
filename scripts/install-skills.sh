#!/usr/bin/env bash
# Install the bundled Mobile Harness agent skills into the Ubuntu guest.
#
# Works two ways:
#   bash scripts/install-skills.sh                       # from a repo checkout
#   curl -fsSL .../scripts/install-skills.sh | bash      # from anywhere in the guest
#
# It only ever writes into the skill directories it manages, and it remembers which
# skills it installed so --uninstall cannot delete a skill the user wrote themselves.

set -euo pipefail

REPO="${MH_SKILLS_REPO:-johnnie-code/Mobile-Harness}"
REF="${MH_SKILLS_REF:-main}"
TARGETS_DEFAULT="/root/.claude/skills /root/.agents/skills"

ONLY=""
UNINSTALL=0
LIST=0
TARGETS="$TARGETS_DEFAULT"
MARKER=".mh-skills.json"

usage() {
  cat <<'EOF'
Usage: install-skills.sh [options]

  --list                 show the skills in the bundle and exit
  --only a,b,c           install only these slugs
  --target DIR           install into DIR (repeatable, default /root/.claude/skills and /root/.agents/skills)
  --uninstall            remove the skills this script installed
  --repo OWNER/NAME      source repo (default johnnie-code/Mobile-Harness)
  --ref REF              git ref to fetch when running without a checkout (default main)
  -h, --help             this text
EOF
}

while [ $# -gt 0 ]; do
  case "$1" in
    --list) LIST=1 ;;
    --only) ONLY="${2:?--only needs a value}"; shift ;;
    --target) TARGETS="${2:?--target needs a value}"; shift ;;
    --uninstall) UNINSTALL=1 ;;
    --repo) REPO="${2:?--repo needs a value}"; shift ;;
    --ref) REF="${2:?--ref needs a value}"; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown option: $1" >&2; usage >&2; exit 2 ;;
  esac
  shift
done

need() { command -v "$1" >/dev/null 2>&1 || { echo "Missing required command: $1" >&2; exit 1; }; }
need tar

TMP=""
cleanup() { [ -n "$TMP" ] && rm -rf "$TMP"; }
trap cleanup EXIT

# 1. Find the bundle: a checkout next to this script, otherwise the repo tarball.
SRC=""
if [ -n "${BASH_SOURCE[0]:-}" ] && [ -f "${BASH_SOURCE[0]}" ]; then
  here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
  if [ -d "$here/../skills" ] && [ -f "$here/../skills/manifest.json" ]; then
    SRC="$(cd "$here/../skills" && pwd)"
  fi
fi

if [ -z "$SRC" ]; then
  need curl
  TMP="$(mktemp -d)"
  url="https://codeload.github.com/$REPO/tar.gz/$REF"
  echo "Fetching skills from $REPO@$REF ..."
  curl -fsSL "$url" | tar -xz -C "$TMP" --wildcards '*/skills/*' 2>/dev/null || {
    echo "Could not download $url" >&2
    echo "Check the ref, or run this from a checkout of the repo." >&2
    exit 1
  }
  SRC="$(find "$TMP" -maxdepth 3 -type d -name skills | head -n 1)"
  [ -n "$SRC" ] || { echo "Downloaded archive had no skills/ directory" >&2; exit 1; }
fi

# 2. Build the slug list.
slugs() {
  find "$SRC" -mindepth 2 -maxdepth 2 -name SKILL.md -printf '%h\n' 2>/dev/null \
    | xargs -r -n1 basename | sort
}

ALL_SLUGS="$(slugs)"
[ -n "$ALL_SLUGS" ] || { echo "No skills found in $SRC" >&2; exit 1; }

if [ "$LIST" -eq 1 ]; then
  count="$(printf '%s\n' "$ALL_SLUGS" | wc -l | tr -d ' ')"
  echo "$count skills in the bundle:"
  printf '%s\n' "$ALL_SLUGS" | sed 's/^/  /'
  exit 0
fi

WANTED="$ALL_SLUGS"
if [ -n "$ONLY" ]; then
  WANTED=""
  IFS=',' read -r -a requested <<< "$ONLY"
  for want in "${requested[@]}"; do
    want="$(echo "$want" | tr -d '[:space:]')"
    [ -z "$want" ] && continue
    if printf '%s\n' "$ALL_SLUGS" | grep -qx "$want"; then
      WANTED="$WANTED$want"$'\n'
    else
      echo "Not in the bundle, skipping: $want" >&2
    fi
  done
  WANTED="$(printf '%s' "$WANTED" | sed '/^$/d')"
  [ -n "$WANTED" ] || { echo "Nothing matched --only" >&2; exit 1; }
fi

# 3. Install or uninstall per target.
for target in $TARGETS; do
  mkdir -p "$target"
  manifest="$target/$MARKER"

  if [ "$UNINSTALL" -eq 1 ]; then
    if [ ! -f "$manifest" ]; then
      echo "Nothing installed by this script in $target"
      continue
    fi
    removed=0
    while IFS= read -r slug; do
      [ -z "$slug" ] && continue
      if [ -d "$target/$slug" ]; then
        rm -rf "${target:?}/$slug"
        removed=$((removed + 1))
      fi
    done < <(python3 -c 'import json,sys;print("\n".join(json.load(open(sys.argv[1])).get("skills",[])))' "$manifest" 2>/dev/null || true)
    rm -f "$manifest"
    echo "Removed $removed skill(s) from $target"
    continue
  fi

  installed=0
  while IFS= read -r slug; do
    [ -z "$slug" ] && continue
    rm -rf "${target:?}/$slug"
    cp -R "$SRC/$slug" "$target/$slug"
    installed=$((installed + 1))
  done <<< "$WANTED"

  if [ -f "$manifest" ]; then
    python3 - "$manifest" "$WANTED" <<'PY'
import json, sys
path, wanted = sys.argv[1], sys.argv[2]
try:
    data = json.load(open(path))
except Exception:
    data = {}
have = set(data.get("skills", []))
have.update([w for w in wanted.split("\n") if w])
data["skills"] = sorted(have)
data["source"] = "mobile-harness"
json.dump(data, open(path, "w"), indent=2)
PY
  else
    python3 -c 'import json,sys;json.dump({"source":"mobile-harness","skills":sorted([s for s in sys.argv[2].split("\n") if s])},open(sys.argv[1],"w"),indent=2)' "$manifest" "$WANTED"
  fi

  echo "Installed $installed skill(s) into $target"
done

cat <<EOF

Done. Ask the agent to use one by name, for example:
  "use the design-taste-frontend skill for this landing page"
Skills are read from the directory the agent already looks in; nothing restarts.
EOF
