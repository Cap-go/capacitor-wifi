#!/usr/bin/env bash
# Refs #42: run the local network permission Maestro flows in .maestro and collect logs and screenshots.
#   scripts/run-local-network-maestro.sh android <apk-dir>
#     <apk-dir> holds target37.apk (default build), target36.apk (-PexampleTargetSdk=36) and
#     undeclared.apk (-PexampleOmitLocalNetwork=true). Needs an Android 17 (API 37) emulator on adb.
#   scripts/run-local-network-maestro.sh ios
#     Needs the default example app installed on the booted iOS simulator.
#   Set MAESTRO_DEVICE to a simulator UDID or adb serial when more than one device is connected.
set -uo pipefail

platform="${1:?usage: run-local-network-maestro.sh android <apk-dir> | ios}"
root="$(cd "$(dirname "$0")/.." && pwd)"
out="${MAESTRO_OUT:-$root/maestro-artifacts/local-network-$platform}"
mkdir -p "$out"
out="$(cd "$out" && pwd)"
status=0

run_flow() {
  local name="$1"
  local flow="$root/.maestro/$2"
  if (cd "$out" && maestro ${MAESTRO_DEVICE:+--device "$MAESTRO_DEVICE"} test "$flow" --format junit --output "$out/$name.xml" --debug-output "$out/$name-debug" >"$out/$name.log" 2>&1); then
    echo "PASS $name"
  else
    echo "FAIL $name (see $out/$name.log)"
    status=1
  fi
}

case "$platform" in
  android)
    apk_dir="${2:?apk dir required}"
    sdk="$(adb ${MAESTRO_DEVICE:+-s "$MAESTRO_DEVICE"} shell getprop ro.build.version.sdk | tr -d '\r')"
    echo "Android emulator API level: $sdk"
    if [ "$sdk" -ge 37 ]; then
      # Run deny before grant so a prior grant cannot leave ACCESS_LOCAL_NETWORK granted on API 37.
      entries="deny:target37 grant:target37 target36:target36 undeclared:undeclared"
    else
      echo "Below API 37: running the not-enforced flows only (grant/deny/undeclared need Android 17)"
      entries="below-api37:target37 below-api37:undeclared target36:target36"
    fi
    for entry in $entries; do
      flow_name="${entry%%:*}"
      apk_name="${entry##*:}"
      name="$flow_name-$apk_name"
      apk="$apk_dir/$apk_name.apk"
      adb ${MAESTRO_DEVICE:+-s "$MAESTRO_DEVICE"} uninstall app.capgo.plugin.Wifi >/dev/null 2>&1 || true
      # Plain install on purpose: -g would pre-grant the runtime permissions under test.
      adb ${MAESTRO_DEVICE:+-s "$MAESTRO_DEVICE"} install "$apk" >"$out/android-$name-install.log" 2>&1 || { echo "FAIL install $apk"; status=1; continue; }
      if [ "$sdk" -ge 37 ]; then
        # Uninstall does not always clear runtime grants; revoke so each flow starts clean.
        adb ${MAESTRO_DEVICE:+-s "$MAESTRO_DEVICE"} shell pm revoke app.capgo.plugin.Wifi android.permission.ACCESS_LOCAL_NETWORK >/dev/null 2>&1 || true
        adb ${MAESTRO_DEVICE:+-s "$MAESTRO_DEVICE"} shell pm revoke app.capgo.plugin.Wifi android.permission.ACCESS_FINE_LOCATION >/dev/null 2>&1 || true
        adb ${MAESTRO_DEVICE:+-s "$MAESTRO_DEVICE"} shell pm revoke app.capgo.plugin.Wifi android.permission.ACCESS_COARSE_LOCATION >/dev/null 2>&1 || true
      fi
      run_flow "android-$name" "android-local-network-$flow_name.yaml"
    done
    ;;
  ios)
    device="${MAESTRO_DEVICE:-booted}"
    xcrun simctl privacy "$device" reset location app.capgo.wifi >/dev/null 2>&1 || true
    name="ios-local-network"
    if (
      cd "$out" &&
        maestro ${MAESTRO_DEVICE:+--device "$MAESTRO_DEVICE"} test \
          "$root/.maestro/ios-local-network-grant.yaml" \
          "$root/.maestro/ios-local-network-deny.yaml" \
          --format junit --output "$out/$name.xml" \
          --debug-output "$out/$name-debug" >"$out/$name.log" 2>&1
    ); then
      echo "PASS $name"
    else
      echo "FAIL $name (see $out/$name.log)"
      status=1
    fi
    ;;
  *)
    echo "unknown platform: $platform"
    exit 2
    ;;
esac

exit "$status"
