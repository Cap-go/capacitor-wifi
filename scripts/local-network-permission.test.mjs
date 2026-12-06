import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';

test('PermissionStatus exposes localNetwork', () => {
  const defs = readFileSync('src/definitions.ts', 'utf8');
  assert.match(defs, /localNetwork\?: PermissionState/);
  assert.match(defs, /permissions\?: \('location' \| 'localNetwork'\)\[\]/);
});

test('Android plugin registers localNetwork permission alias', () => {
  const java = readFileSync(
    'android/src/main/java/ee/forgr/plugin/capacitor_wifi/CapacitorWifiPlugin.java',
    'utf8',
  );
  assert.match(java, /alias = "localNetwork"/);
  assert.match(java, /PERMISSION_ACCESS_LOCAL_NETWORK = "android\.permission\.ACCESS_LOCAL_NETWORK"/);
  assert.match(java, /LOCAL_NETWORK_PERMISSION_MIN_SDK = 37/);
  assert.match(java, /invalidateStaleConnectMonitoring/);
});

test('plugin AndroidManifest declares ACCESS_LOCAL_NETWORK', () => {
  const manifest = readFileSync('android/src/main/AndroidManifest.xml', 'utf8');
  assert.match(manifest, /android\.permission\.ACCESS_LOCAL_NETWORK/);
});