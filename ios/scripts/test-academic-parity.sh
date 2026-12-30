#!/usr/bin/env bash
# Foundation-only regression runner; works with Swift on Linux or macOS.
set -euo pipefail

repo="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
core="$repo/ios/BetterHRBUST/Core"
temp="$(mktemp -d "${TMPDIR:-/tmp}/bth-ios-parity.XXXXXXXX")"
trap 'rm -rf "$temp"' EXIT

# Use the exact calendar shipped in the iOS bundle, and guard against
# divergence from the shared cross-platform source.
cmp "$repo/shared/school-calendar.json" "$repo/ios/BetterHRBUST/Resources/school-calendar.json"
cp "$repo/ios/BetterHRBUST/Resources/school-calendar.json" "$temp/"
cp "$repo/ios/scripts/academic-parity-main.swift" "$temp/main.swift"
"${SWIFTC:-swiftc}" -module-cache-path "$temp/module-cache" -o "$temp/probe" \
  "$repo/ios/BetterHRBUST/App/Localization.swift" \
  "$core/Models.swift" "$core/GpaCalculator.swift" "$core/TimetableLogic.swift" "$temp/main.swift"
TZ=Asia/Shanghai "$temp/probe" "$repo/shared/parity"
