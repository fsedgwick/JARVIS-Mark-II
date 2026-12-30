#!/usr/bin/env bash
set -euo pipefail
expected=1ed5ec75b111ada5331dfe6a26f60a0bd0ce0bf6b6b4e1d0dcf4899d63cedf14
details=$(apksigner verify --print-certs "$1")
actual=$(sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p' <<<"$details")
[[ "$actual" == "$expected" ]] || { echo "Wrong update certificate" >&2; exit 1; }
package=$(aapt dump badging "$1" | head -n1 || true)
[[ "$package" == "package: name='com.jarvis.markii' versionCode='"* ]] || exit 1
echo "$package"
echo "Verified JARVIS update certificate $actual"
