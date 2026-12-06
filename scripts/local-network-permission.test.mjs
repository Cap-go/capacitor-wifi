import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';

const androidPluginPath =
  'android/src/main/java/ee/forgr/plugin/capacitor_wifi/CapacitorWifiPlugin.java';

test('PermissionStatus exposes localNetwork', () => {
  const defs = readFileSync('src/definitions.ts', 'utf8');
  assert.match(defs, /localNetwork\?: PermissionState/);
  assert.match(defs, /permissions\?: \('location' \| 'localNetwork'\)\[\]/);
});

test('Android plugin registers localNetwork permission alias', () => {
  const java = readFileSync(androidPluginPath, 'utf8');
  assert.match(java, /alias = "localNetwork"/);
  assert.match(java, /PERMISSION_ACCESS_LOCAL_NETWORK = "android\.permission\.ACCESS_LOCAL_NETWORK"/);
  assert.match(java, /LOCAL_NETWORK_PERMISSION_MIN_SDK = 37/);
});

test('localNetwork permission gate invalidates monitoring before the request', () => {
  const java = readFileSync(androidPluginPath, 'utf8');
  const permissionRequest =
    'requestPermissionForAlias("localNetwork", call, "connectModernAfterLocalNetworkCallback")';
  const requestIndex = java.indexOf(permissionRequest);
  assert.ok(requestIndex > 0, 'expected localNetwork permission request in connectModern');

  const gateStart = java.lastIndexOf('getPermissionState("localNetwork")', requestIndex);
  assert.ok(gateStart >= 0, 'expected localNetwork permission gate');
  const gateBlock = java.slice(gateStart, requestIndex);
  assert.match(
    gateBlock,
    /invalidateStaleConnectMonitoring\(\)/,
    'permission gate must invalidate stale NetworkCallback monitoring before requesting localNetwork',
  );
});

test('ConnectAttemptGeneration retires prior callback generation in unit tests', () => {
  const testSource = readFileSync(
    'android/src/test/java/ee/forgr/plugin/capacitor_wifi/ConnectAttemptGenerationTest.java',
    'utf8',
  );
  assert.match(testSource, /invalidateMonitoring_retiresPriorCallbackGeneration/);
  assert.match(testSource, /assertFalse\(tracker\.isCurrent\(priorAttempt\)\)/);
});

test('iOS requestPermissions skips location when only localNetwork is requested', () => {
  const swift = readFileSync('ios/Sources/CapacitorWifiPlugin/CapacitorWifiPlugin.swift', 'utf8');
  assert.match(swift, /shouldRequestLocationPermission/);
  assert.match(swift, /permissions\.contains\("location"\)/);
  assert.match(
    swift,
    /if !self\.shouldRequestLocationPermission\(for: call\) \{[\s\S]*call\.resolve\(\["location": status, "localNetwork": "granted"\]\)/,
  );
});

test('plugin AndroidManifest declares ACCESS_LOCAL_NETWORK', () => {
  const manifest = readFileSync('android/src/main/AndroidManifest.xml', 'utf8');
  assert.match(manifest, /android\.permission\.ACCESS_LOCAL_NETWORK/);
});