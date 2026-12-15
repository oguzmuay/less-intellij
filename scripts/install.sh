#!/bin/bash
# Builds both plugins and installs them (plus the LESS keymap) into the newest IntelliJ IDEA config.
# Usage: scripts/install.sh   (close IntelliJ first, then reopen it)
set -euo pipefail
cd "$(dirname "$0")/.."

IDEA_APP="${IDEA_HOME:-}"
for c in "$HOME/Applications/IntelliJ IDEA.app" "/Applications/IntelliJ IDEA.app"; do
  [ -z "$IDEA_APP" ] && [ -d "$c" ] && IDEA_APP="$c"
done
[ -d "$IDEA_APP" ] || { echo "IntelliJ IDEA not found. Set IDEA_HOME."; exit 1; }
export JAVA_HOME="$IDEA_APP/Contents/jbr/Contents/Home"

CONFIG=$(ls -d "$HOME"/Library/Application\ Support/JetBrains/IntelliJIdea* 2>/dev/null | sort | tail -1)
[ -d "$CONFIG" ] || { echo "No IntelliJ config dir found. Start the IDE once first."; exit 1; }
if pgrep -f "$IDEA_APP/Contents/MacOS/idea" >/dev/null; then
  echo "IntelliJ is running. Quit it first (it rewrites its config on exit)."; exit 1
fi

# iforge-core is a Maven build in the sibling repo; the iForge plugin reads it from ~/.m2.
if [ -d ../iforge ]; then ../iforge/mvnw -q -f ../iforge/pom.xml -pl iforge-core -am install; fi
./gradlew buildPlugin --no-daemon -q
for dir in less-*-plugin; do
  ls "$dir"/build/distributions/*.zip >/dev/null 2>&1 || continue   # module skipped by settings.gradle.kts (e.g. iForge without ../iforge)
  z=$(ls -t "$dir"/build/distributions/*.zip | head -1)   # newest zip only
  echo "Installing $z"
  rm -rf "$CONFIG/plugins/$dir"                             # drop old jars of previous versions
  unzip -q -o "$z" -d "$CONFIG/plugins"
done

mkdir -p "$CONFIG/keymaps"
cp ide-config/LESS-keymap.xml "$CONFIG/keymaps/LESS.xml"
if [ -f "$HOME/.ideavimrc" ] && ! cmp -s ide-config/ideavimrc "$HOME/.ideavimrc"; then
  cp "$HOME/.ideavimrc" "$HOME/.ideavimrc.bak"       # keep the previous config once
fi
cp ide-config/ideavimrc "$HOME/.ideavimrc"

# View components live in this repo so ones agents add are versioned; the plugin reads ~/.less/components.
mkdir -p "$HOME/.less"
if [ -e "$HOME/.less/components" ] && [ ! -L "$HOME/.less/components" ]; then
  echo "~/.less/components exists and is not a link; leaving it alone."
else
  ln -sfn "$PWD/components" "$HOME/.less/components"
fi
echo "Done. Start IntelliJ and pick the LESS keymap in Settings > Keymap."
