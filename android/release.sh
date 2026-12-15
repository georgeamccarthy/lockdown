#!/bin/bash
# Publish the phone app: build the signed APK, make a GitHub release (lockdown.apk + version.txt), and tell
# paired phones, which install it straight away (or once a running lockdown/lockout ends; they also check
# every 6 hours). If the current version is already released, bumps it first and commits that.
#   android/release.sh ["what changed"]
# Needs gh, a clean git tree, and keystore.properties (updates must be signed with the release key).
set -euo pipefail
cd "$(dirname "$0")"
[[ -z $(git status --porcelain) ]] || { echo "Commit your changes first."; exit 1; }
[[ -e keystore.properties ]] || { echo "No keystore.properties: releases must be signed with the release key."; exit 1; }
g=app/build.gradle.kts
code=$(grep -oP 'versionCode = \K\d+' $g); name=$(grep -oP 'versionName = "\K[^"]+' $g)
if gh release view "v$name" >/dev/null 2>&1; then
  code=$((code + 1)); name="${name%.*}.$((${name##*.} + 1))"
  sed -i -E "s/versionCode = [0-9]+/versionCode = $code/; s/versionName = \"[^\"]+\"/versionName = \"$name\"/" $g
  git commit -qm "Phone app $name" $g
fi
echo "==> Building $name ($code)"
./gradlew -q assembleRelease
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
cp app/build/outputs/apk/release/app-release.apk "$out/lockdown.apk"; echo "$code" > "$out/version.txt"
git push -q
gh release create "v$name" "$out/lockdown.apk" "$out/version.txt" --title "Lockdown $name" --notes "${1:-Phone app $name.}" --latest
cfg=~/.config/lockdown/config.json
if topic=$(jq -er .topic "$cfg" 2>/dev/null); then
  curl -fsS -o /dev/null -d "UPDATE $code release" "$(jq -r '.server // "https://ntfy.sh"' "$cfg")/$topic" && echo "==> Told the phone to update"
fi
