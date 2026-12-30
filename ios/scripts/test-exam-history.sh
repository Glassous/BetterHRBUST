#!/usr/bin/env bash
# Usage: SWIFTSOUP_PATH=/path/to/SwiftSoup-2.15.1 bash ios/scripts/test-exam-history.sh
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
: "${SWIFTSOUP_PATH:?Please point SWIFTSOUP_PATH at the SwiftSoup 2.15.1 source checkout}"
SWIFTSOUP_PATH="$(cd "$SWIFTSOUP_PATH" && pwd)"
export SWIFTSOUP_PATH
temp="$(mktemp -d)"
trap 'rm -rf "$temp"' EXIT
mkdir -p "$temp/Sources/ExamHistoryParity"
cat > "$temp/Package.swift" <<'SWIFT'
// swift-tools-version:5.9
import PackageDescription
import Foundation
let package = Package(
    name: "ExamHistoryParity",
    dependencies: [.package(name: "SwiftSoup", path: ProcessInfo.processInfo.environment["SWIFTSOUP_PATH"]!)],
    targets: [.executableTarget(name: "ExamHistoryParity", dependencies: [.product(name: "SwiftSoup", package: "SwiftSoup")])]
)
SWIFT
cp "$root/ios/BetterHRBUST/App/Localization.swift" "$temp/Sources/ExamHistoryParity/Localization.swift"
for f in AcademicParsers Models GpaCalculator TimetableLogic; do
    cp "$root/ios/BetterHRBUST/Core/$f.swift" "$temp/Sources/ExamHistoryParity/$f.swift"
done
cp "$root/ios/scripts/ExamHistoryParity.swift" "$temp/Sources/ExamHistoryParity/ExamHistoryParity.swift"
swift run --package-path "$temp" --jobs 2 ExamHistoryParity "$root/shared/testdata/exam-history.json" "$root/android/app/src/test/resources/fixtures/0038-exam.all.html"
