#!/usr/bin/env bash
# Pick an available iPhone simulator UDID for Maestro CI (lighter devices boot faster).
# Reads `simctl list devices available --json`, so device names containing parentheses
# (for example "iPhone SE (3rd generation)") never affect how the UDID is extracted.
set -euo pipefail

json="$(xcrun simctl list devices available --json)"
udid="$(
  printf '%s' "$json" | python3 -c '
import json
import sys

preferred = ["iPhone 16e", "iPhone 16", "iPhone 15", "iPhone SE (3rd generation)"]
devices = [
    d
    for group in json.load(sys.stdin).get("devices", {}).values()
    for d in group
    if d.get("isAvailable", True) and d.get("udid")
]
for model in preferred:
    for d in devices:
        if d.get("name") == model:
            print(d["udid"])
            sys.exit(0)
for d in devices:
    if d.get("name", "").startswith("iPhone"):
        print(d["udid"])
        sys.exit(0)
'
)"
if [ -z "${udid:-}" ]; then
  echo "no available iPhone simulator" >&2
  exit 1
fi
printf '%s' "$udid"
