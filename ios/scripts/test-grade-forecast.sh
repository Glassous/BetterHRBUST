#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
build_dir="$(mktemp -d)"
trap 'rm -rf "$build_dir"' EXIT
"${SWIFTC:-swiftc}" "$root/ios/BetterHRBUST/App/Localization.swift" "$root/ios/BetterHRBUST/Core/Models.swift" "$root/ios/BetterHRBUST/Core/GpaCalculator.swift" "$root/ios/BetterHRBUST/Core/GradeForecast.swift" "$root/ios/scripts/GradeForecastChecks.swift" -o "$build_dir/grade-forecast-checks"
"$build_dir/grade-forecast-checks" "$root/shared/grade-forecast-vectors.json"
