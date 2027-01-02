#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
temp="$(mktemp -d)"
trap 'rm -rf "$temp"' EXIT
swiftc "$root/ios/BetterHRBUST/App/Localization.swift" "$root/ios/BetterHRBUST/Core/ICalendar.swift" "$root/ios/BetterHRBUST/Core/ExamCalendarExport.swift" "$root/ios/scripts/ExamCalendarParity.swift" -o "$temp/check"
for zone in UTC Asia/Shanghai Asia/Tokyo America/Los_Angeles; do
  TZ="$zone" "$temp/check" "$root/shared/testdata/exam-ics.json"
done
