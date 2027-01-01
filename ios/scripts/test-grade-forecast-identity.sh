#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
temp="$(mktemp -d)"
trap 'rm -rf "$temp"' EXIT
source_root="${FORECAST_SOURCE_ROOT:-$root}"
python3 "$root/ios/scripts/extract-grade-forecast-identity.py" "$source_root/ios/BetterHRBUST/App/AppState.swift" "$source_root/ios/BetterHRBUST/Core/KeychainStore.swift" "$root/ios/scripts/GradeForecastIdentityAppFixture.swift" "$temp/AppFixture.swift"
src=("$source_root/ios/BetterHRBUST/App/Localization.swift")
for f in AcademicParsers Models GpaCalculator TimetableLogic TimetableScope GradeForecast;do
    src+=("$source_root/ios/BetterHRBUST/Core/$f.swift")
done
flags=()
if [[ "${FORECAST_LEGACY:-0}" = 1 ]]; then flags+=("-D" "LEGACY_FORECAST"); fi
if [[ -n "${SWIFTSOUP_BUILD_DIR:-}" ]]; then
    module="$SWIFTSOUP_BUILD_DIR"
    "${SWIFTC:-swiftc}" "${flags[@]}" -I "$module/Modules" "${src[@]}" "$temp/AppFixture.swift" "$module"/SwiftSoup.build/*.swift.o "$module/Modules/SwiftSoup.o" -o "$temp/identity"
    "$temp/identity" "$temp/cache"
else
    : "${SWIFTSOUP_PATH:?Set SWIFTSOUP_PATH to local SwiftSoup checkout or SWIFTSOUP_BUILD_DIR to prebuilt module}"
    export SWIFTSOUP_PATH="$(cd "$SWIFTSOUP_PATH" && pwd)"
    mkdir -p "$temp/Sources/ForecastIdentity"
    cp "${src[@]}" "$temp/AppFixture.swift" "$temp/Sources/ForecastIdentity/"
    cat > "$temp/Package.swift" <<'SWIFT'
// swift-tools-version:5.9
import PackageDescription
import Foundation
let package = Package(name: "ForecastIdentity", dependencies: [.package(name:"SwiftSoup",path:ProcessInfo.processInfo.environment["SWIFTSOUP_PATH"]!)],
    targets:[.executableTarget(name:"ForecastIdentity",dependencies:[.product(name:"SwiftSoup",package:"SwiftSoup")])])
SWIFT
    swift run --package-path "$temp" --jobs 2 ForecastIdentity "$temp/cache"
fi
