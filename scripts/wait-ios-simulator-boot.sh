#!/usr/bin/env bash
# Boot the simulator and wait for bootstatus with a hard ceiling so CI jobs do not hang.
set -euo pipefail

UDID="${1:?simulator udid}"
BOOTSTATUS_DEADLINE="${2:-240}"

xcrun simctl boot "$UDID" 2>/dev/null || true

python3 - "$UDID" "$BOOTSTATUS_DEADLINE" <<'PY'
import subprocess
import sys

udid = sys.argv[1]
deadline = int(sys.argv[2])
proc = subprocess.Popen(["xcrun", "simctl", "bootstatus", udid, "-b"])
try:
    rc = proc.wait(timeout=deadline)
except subprocess.TimeoutExpired:
    proc.kill()
    proc.wait(timeout=30)
    booted = subprocess.check_output(
        ["xcrun", "simctl", "list", "devices", "booted"],
        text=True,
    )
    if udid not in booted:
        print(
            f"simulator {udid} not booted after bootstatus waited {deadline}s",
            file=sys.stderr,
        )
        sys.exit(1)
    print(
        f"bootstatus exceeded {deadline}s but simulator {udid} is booted; continuing",
        file=sys.stderr,
    )
    sys.exit(0)
if rc not in (0, None):
    sys.exit(rc)
PY