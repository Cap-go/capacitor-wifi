#!/usr/bin/env bash
set -euo pipefail

UDID="$(bash "$(cd "$(dirname "$0")" && pwd)/resolve-ios-maestro-simulator-udid.sh")"
xcodebuild test \
  -scheme CapgoCapacitorWifi \
  -destination "platform=iOS Simulator,id=${UDID}" \
  -only-testing:CapacitorWifiPluginTests