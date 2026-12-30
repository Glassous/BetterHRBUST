#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
# Pass a SwiftPM SwiftSoup build path containing Modules and SwiftSoup.build.
build="${SWIFTSOUP_BUILD:?Set SWIFTSOUP_BUILD to the SwiftSoup SwiftPM build directory}"
work="$(mktemp -d "${TMPDIR:-/tmp}/bth-profile-status.XXXXXX")"
trap 'rm -rf "$work"' EXIT
swiftc -I "$build/Modules" ios/BetterHRBUST/App/Localization.swift ios/BetterHRBUST/Core/Models.swift ios/BetterHRBUST/Core/AcademicParsers.swift ios/BetterHRBUST/Core/GpaCalculator.swift \
  ios/scripts/ProfileStatusParity.swift "$build"/SwiftSoup.build/*.swift.o "$build"/Modules/SwiftSoup.o -o "$work/test-profile-status"
"$work/test-profile-status" shared/testdata/profile-status.json android/app/src/test/resources/fixtures/0015-student.myInfo.html
