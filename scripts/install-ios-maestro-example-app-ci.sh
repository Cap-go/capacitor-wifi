#!/usr/bin/env bash
# Boot the selected simulator and install a prebuilt App.app for Maestro.
set -euo pipefail

if [ -z "${IOS_SIMULATOR_UDID:-}" ]; then
  echo "IOS_SIMULATOR_UDID is not set"
  exit 1
fi

artifact_dir="${IOS_MAESTRO_APP_DIR:-maestro-artifacts}"
app_bundle="${1:-}"

resolve_bundled_app_dir() {
  local dir="$1"
  if [ ! -d "$dir" ] || [ ! -f "$dir/Info.plist" ] || [ ! -f "$dir/App" ]; then
    return 1
  fi
  if [ "${dir##*/}" = "App.app" ]; then
    echo "$dir"
    return 0
  fi
  local bundled="${dir%/}/App.app"
  if [ -d "$bundled" ]; then
    echo "$bundled"
    return 0
  fi
  mkdir -p "$bundled"
  shopt -s dotglob nullglob
  for entry in "$dir"/*; do
    base="$(basename "$entry")"
    [ "$base" = "App.app" ] && continue
    mv "$entry" "$bundled/"
  done
  echo "$bundled"
}

if [ -z "$app_bundle" ]; then
  if [ -d example-app/ios/DerivedData/Build/Products/Debug-iphonesimulator/App.app ]; then
    app_bundle="example-app/ios/DerivedData/Build/Products/Debug-iphonesimulator/App.app"
  elif bundled="$(resolve_bundled_app_dir "$artifact_dir" 2>/dev/null || true)" && [ -n "$bundled" ]; then
    app_bundle="$bundled"
  elif [ -d "$artifact_dir/App.app" ]; then
    app_bundle="$artifact_dir/App.app"
  else
    app_bundle="$(find "$artifact_dir" -maxdepth 4 -type d -name 'App.app' 2>/dev/null | head -n 1 || true)"
  fi
fi

if [ -z "$app_bundle" ] || [ ! -d "$app_bundle" ]; then
  echo "Simulator app bundle not found (searched ${artifact_dir} and example-app DerivedData)"
  ls -la "$artifact_dir" 2>/dev/null || true
  exit 1
fi

chmod +x "$app_bundle/App" 2>/dev/null || true

(
  maestro_bin="${HOME}/.maestro/bin/maestro"
  [ -x "$maestro_bin" ] || maestro_bin="$(command -v maestro || true)"
  if [ -n "$maestro_bin" ]; then
    "$maestro_bin" --version >/dev/null 2>&1 || true
  fi
) &

xcrun simctl boot "$IOS_SIMULATOR_UDID" 2>/dev/null || true
if ! perl -e 'alarm shift; exec @ARGV' 75 xcrun simctl bootstatus "$IOS_SIMULATOR_UDID" -b; then
  echo "Simulator bootstatus capped at 75s; continuing for Maestro."
fi
xcrun simctl install "$IOS_SIMULATOR_UDID" "$app_bundle"