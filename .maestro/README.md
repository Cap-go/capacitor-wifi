# Maestro e2e: local network permission (Refs #42)

Flows drive the example app harness in `example-app/src/local-network-e2e.js`. Every assertion reads text
built from the real plugin result or plugin error, so the flows fail if the plugin behavior regresses or the
plugin is missing.

| Flow | Platform | Build | Case |
| --- | --- | --- | --- |
| `android-local-network-grant.yaml` | Android 17 (API 37) emulator | default (targetSdk 37, declares `ACCESS_LOCAL_NETWORK`) | prompt, allow, state `granted`, connect gets past the permission gate |
| `android-local-network-deny.yaml` | Android 17 (API 37) emulator | default | launch with `ACCESS_LOCAL_NETWORK` denied, connect rejects `PERMISSION_DENIED` |
| `android-local-network-target36.yaml` | Android 17 (API 37) emulator | `-PexampleTargetSdk=36` | no prompt, `granted`, connect does not reject with `PERMISSION_DENIED` |
| `android-local-network-below-api37.yaml` | Android 16 (API 36) or lower | default and `-PexampleOmitLocalNetwork=true` | no prompt, `granted`, connect works (API 26-28: legacy connect, no Wi-Fi dialog, runner passes `-e LEGACY_CONNECT=true`) |
| `android-local-network-undeclared.yaml` | Android 17 (API 37) emulator | `-PexampleOmitLocalNetwork=true` | no prompt, `denied`, connect rejects naming the missing manifest entry |
| `ios-local-network-grant.yaml` | iOS simulator | default | `localNetwork` alone never prompts, location allow gives `granted` |
| `ios-local-network-deny.yaml` | iOS simulator | default | location deny gives `denied`, `localNetwork` stays `granted` |

Build the example app (`bun run example:build`, then `bunx cap sync` in `example-app`), install it on a fresh
emulator or simulator, then run for example `maestro test .maestro/android-local-network-grant.yaml`.
`scripts/run-local-network-maestro.sh android <apk-dir>` installs each APK fresh and picks the flows for the
emulator API level (the four Android 17 flows on API 37+, the below-API-37 and targetSdk 36 flows otherwise).
