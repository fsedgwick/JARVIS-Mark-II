#!/usr/bin/env bash
# Re-sign the locally tested APK without exposing the private key to Gradle.
set -euo pipefail
umask 077
root="$(cd "$(dirname "$0")/.." && pwd)"
directory="${JARVIS_SIGNING_DIR:-/workspace/.jarvis-signing}"
apk="$root/Android/src/app/build/outputs/apk/debug/app-debug.apk"
out="${1:?Supply an output APK path outside the repository}"
test -s "$directory/updates.p12" && test -s "$directory/password" || {
  echo "Update key missing. Restore the original signing directory. Never generate a replacement." >&2
  exit 1
}
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
apksigner sign --ks "$directory/updates.p12" --ks-key-alias jarvis \
  --ks-pass "file:$directory/password" --v4-signing-enabled false --out "$tmp/update.apk" "$apk"
"$root/scripts/verify-update.sh" "$tmp/update.apk"
mv "$tmp/update.apk" "$out"
