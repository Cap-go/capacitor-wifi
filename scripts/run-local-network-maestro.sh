#!/usr/bin/env bash
# Refs #42: run local network permission Maestro flows; Android retries once after emulator cold start.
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

maestro_test_args() {
  local name="$1"
  MAESTRO_TEST_ARGS=(--format junit --output "$out/$name.xml")
  # API 26-28 connect() uses connectLegacy(): no Wi-Fi network request dialog to wait for.
  if [ "${LEGACY_CONNECT:-false}" = "true" ]; then
    MAESTRO_TEST_ARGS+=(-e LEGACY_CONNECT=true)
  fi
  if [ "${GITHUB_ACTIONS:-}" != "true" ]; then
    MAESTRO_TEST_ARGS+=(--debug-output "$out/$name-debug")
  elif [ -n "${MAESTRO_IOS_DEBUG_DIR:-}" ]; then
    mkdir -p "$MAESTRO_IOS_DEBUG_DIR"
    MAESTRO_TEST_ARGS+=(--debug-output "$MAESTRO_IOS_DEBUG_DIR")
  fi
}

run_flow() {
  local name="$1"
  local flow="$root/.maestro/$2"
  maestro_test_args "$name"
  if (cd "$out" && maestro ${MAESTRO_DEVICE:+--device "$MAESTRO_DEVICE"} test "$flow" "${MAESTRO_TEST_ARGS[@]}" >"$out/$name.log" 2>&1); then
    echo "PASS $name"
    return 0
  fi
  echo "FAIL $name (see $out/$name.log)"
  return 1
}

case "$platform" in
  android)
    apk_dir="${2:?apk dir required}"
    adb_pkg=(adb)
    [ -n "${MAESTRO_DEVICE:-}" ] && adb_pkg+=(-s "$MAESTRO_DEVICE")
    timeout 300 bash -c 'until "${@}" shell service check package 2>/dev/null | grep -q found; do sleep 2; done' _ "${adb_pkg[@]}"
    sdk="$(adb ${MAESTRO_DEVICE:+-s "$MAESTRO_DEVICE"} shell getprop ro.build.version.sdk | tr -d '\r')"
    echo "Android emulator API level: $sdk"
    LEGACY_CONNECT=false
    if [ "$sdk" -lt 29 ]; then
      LEGACY_CONNECT=true
    fi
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
      sleep 3
      if [ "$sdk" -ge 37 ]; then
        # Uninstall does not always clear runtime grants; revoke so each flow starts clean.
        adb ${MAESTRO_DEVICE:+-s "$MAESTRO_DEVICE"} shell pm revoke app.capgo.plugin.Wifi android.permission.ACCESS_LOCAL_NETWORK >/dev/null 2>&1 || true
        adb ${MAESTRO_DEVICE:+-s "$MAESTRO_DEVICE"} shell pm revoke app.capgo.plugin.Wifi android.permission.ACCESS_FINE_LOCATION >/dev/null 2>&1 || true
        adb ${MAESTRO_DEVICE:+-s "$MAESTRO_DEVICE"} shell pm revoke app.capgo.plugin.Wifi android.permission.ACCESS_COARSE_LOCATION >/dev/null 2>&1 || true
      fi
      if ! run_flow "android-$name" "android-local-network-$flow_name.yaml"; then
        sleep 8
        run_flow "android-$name-retry" "android-local-network-$flow_name.yaml" || status=1
      fi
    done
    ;;
  ios)
    device="${MAESTRO_DEVICE:-booted}"
    if [ "$device" != "booted" ] && [ "${MAESTRO_SKIP_IOS_BOOT_WAIT:-0}" != "1" ]; then
      bash "$root/scripts/wait-ios-simulator-boot.sh" "$device" "${IOS_BOOTSTATUS_DEADLINE:-90}"
    fi
    xcrun simctl privacy "$device" reset location app.capgo.wifi >/dev/null 2>&1 || true
    name="ios-local-network"
    maestro_test_args "$name"
    run_ios_flows() {
      cd "$out" || return 1
      local -a mcmd=(maestro)
      [ -n "${MAESTRO_DEVICE:-}" ] && mcmd+=(--device "$MAESTRO_DEVICE")
      mcmd+=(test
        "$root/.maestro/ios-local-network-grant.yaml"
        "$root/.maestro/ios-local-network-deny.yaml"
        "${MAESTRO_TEST_ARGS[@]}")
      if [ "${GITHUB_ACTIONS:-}" = "true" ]; then
        "${mcmd[@]}" 2>&1 | tee "$out/$name.log"
        local m_status=${PIPESTATUS[0]} t_status=${PIPESTATUS[1]}
        [ "$m_status" -ne 0 ] && return "$m_status"
        return "$t_status"
      fi
      "${mcmd[@]}" >"$out/$name.log" 2>&1
    }
    if run_ios_flows; then
      echo "PASS $name"
    else
      sleep 5
      xcrun simctl privacy "$device" reset location app.capgo.wifi >/dev/null 2>&1 || true
      if run_ios_flows; then
        echo "PASS $name (retry)"
      else
        echo "FAIL $name (see $out/$name.log)"
        status=1
      fi
    fi
    ;;
  *)
    echo "unknown platform: $platform"
    exit 2
    ;;
esac

exit "$status"
