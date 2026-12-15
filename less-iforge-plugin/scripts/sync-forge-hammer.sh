#!/bin/bash
# Builds forge-hammer's single-file embed bundle (iflow-elements) and copies it into the plugin resources.
# Usage: less-iforge-plugin/scripts/sync-forge-hammer.sh   (IFLOW_ELEMENTS overrides the iflow-elements path)
set -euo pipefail
cd "$(dirname "$0")/.."
ELEMENTS="${IFLOW_ELEMENTS:-../../iflow/iflow-elements}"
[ -d "$ELEMENTS/forge-hammer" ] || { echo "forge-hammer not found under $ELEMENTS (set IFLOW_ELEMENTS)"; exit 1; }

# The global pnpm shim is broken on this machine; prefer the managed pnpm, fall back to npx.
PNPM="$HOME/Library/pnpm/.tools/pnpm/11.6.0/bin/pnpm"
if [ -x "$PNPM" ]; then (cd "$ELEMENTS" && "$PNPM" --filter @iflow/forge-hammer build:embed)
else (cd "$ELEMENTS" && npx -y pnpm@11 --filter @iflow/forge-hammer build:embed); fi

mkdir -p src/main/resources/iforge
cp "$ELEMENTS/forge-hammer/dist-embed/index.html" src/main/resources/iforge/forge-hammer.html
echo "Copied $(wc -c < src/main/resources/iforge/forge-hammer.html) bytes to src/main/resources/iforge/forge-hammer.html"
