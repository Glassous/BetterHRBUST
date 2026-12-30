#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
build_dir="$(mktemp -d)"
trap 'rm -rf "$build_dir"' EXIT
"${SWIFTC:-swiftc}" "$root/ios/BetterHRBUST/Core/RevisionPlanner.swift" "$root/ios/scripts/RevisionPlannerChecks.swift" -o "$build_dir/revision-checks"
"$build_dir/revision-checks" "$root/shared/revision-planner-vectors.json" "$root/ios/BetterHRBUST/Resources/school-calendar.json"
