#!/usr/bin/env bash
# Pick an available iPhone simulator UDID for Maestro CI (lighter devices boot faster).
set -euo pipefail

list="$(xcrun simctl list devices available)"
for model in 'iPhone 16e' 'iPhone 16' 'iPhone 15' 'iPhone SE (3rd generation)'; do
  udid="$(printf '%s\n' "$list" | awk -F '[()]' -v m="$model" '$0 ~ m" \\(" { print $2; exit }')"
  if [ -n "${udid:-}" ]; then
    printf '%s' "$udid"
    exit 0
  fi
done
udid="$(printf '%s\n' "$list" | awk -F '[()]' '/iPhone/ { print $2; exit }')"
if [ -z "${udid:-}" ]; then
  echo "no available iPhone simulator" >&2
  exit 1
fi
printf '%s' "$udid"