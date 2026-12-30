#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
build_dir="$(mktemp -d)"
trap 'rm -rf "$build_dir"' EXIT
"${SWIFTC:-swiftc}" "$root/ios/BetterHRBUST/App/Localization.swift" "$root/ios/BetterHRBUST/Core/Models.swift" "$root/ios/BetterHRBUST/Core/GpaCalculator.swift" "$root/ios/scripts/RecommendSharedChecks.swift" -o "$build_dir/recommend-shared"
"$build_dir/recommend-shared" "$root/shared/recommend-status-vectors.json"
