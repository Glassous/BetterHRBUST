#!/usr/bin/env bash
# Usage: SWIFTSOUP_PATH=/path/to/SwiftSoup-2.15.1 bash ios/scripts/test-timetable-calendar.sh
set -euo pipefail
ios="$(cd "$(dirname "$0")/.." && pwd)"
: "${SWIFTSOUP_PATH:?Set SWIFTSOUP_PATH to a local SwiftSoup 2.15.1 checkout}"
export SWIFTSOUP_PATH="$(cd "$SWIFTSOUP_PATH" && pwd)"
temp="$(mktemp -d)"
trap 'rm -rf "$temp"' EXIT
src="$temp/Sources/TimetableCalendarChecks"
mkdir -p "$src"
cat > "$temp/Package.swift" <<'SWIFT'
// swift-tools-version:5.9
import PackageDescription
import Foundation
let package = Package(
    name: "TimetableCalendarChecks",
    platforms: [.macOS(.v13)],
    dependencies: [.package(name: "SwiftSoup", path: ProcessInfo.processInfo.environment["SWIFTSOUP_PATH"]!)],
    targets: [.executableTarget(name: "TimetableCalendarChecks", dependencies: [.product(name: "SwiftSoup", package: "SwiftSoup")])]
)
SWIFT
cp "$ios/BetterHRBUST/App/Localization.swift" "$ios/Tests/TimetableCalendarChecks.swift" "$src/"
for file in AcademicParsers Models GpaCalculator TimetableLogic ICalendar TimetableCalendarExport; do
    cp "$ios/BetterHRBUST/Core/$file.swift" "$src/"
done
swift build --package-path "$temp" --jobs 2 --product TimetableCalendarChecks
bin="$(swift build --package-path "$temp" --show-bin-path)"
for zone in UTC Asia/Shanghai Asia/Tokyo America/Los_Angeles; do
    TZ="$zone" "$bin/TimetableCalendarChecks"
done
