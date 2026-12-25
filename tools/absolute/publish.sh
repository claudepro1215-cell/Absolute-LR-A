#!/usr/bin/env bash
# Leaves the given files in the ci-starling branch, readable without opening Actions. Each job owns its own files.
set -euo pipefail
W=$(mktemp -d); URL="https://x-access-token:${GH_TOKEN}@github.com/${GITHUB_REPOSITORY}.git"
git clone -q --depth 1 --branch ci-starling "$URL" "$W" 2>/dev/null || git -C "$W" init -q -b ci-starling
DEST="$W/${PUBLISH_AS:-$GITHUB_JOB}"; rm -rf "$DEST"; mkdir -p "$DEST"
for f in "$@"; do [ -f "$f" ] && cp "$f" "$DEST/"; done
cd "$W"; git add -A
git -c user.name=lr-ci -c user.email=lr-ci@users.noreply.github.com commit -qm "Corrida ${GITHUB_RUN_NUMBER}: ${GITHUB_JOB}" || exit 0
for i in 1 2 3; do git push -q "$URL" ci-starling && exit 0; sleep 3; git pull -q --rebase "$URL" ci-starling || true; done
exit 1
