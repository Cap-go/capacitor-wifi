// Local network permission e2e harness (Refs #42). The Maestro flows in ../.maestro assert on the text
// written here, which is always built from the real plugin result or the real plugin error.
import { CapacitorWifi } from '@capgo/capacitor-wifi';

const status = document.getElementById('ln-status');
const ssidInput = document.getElementById('ln-ssid');

const formatStates = (result) =>
  `localNetwork=${result?.localNetwork ?? 'missing'} location=${result?.location ?? 'missing'}`;

async function run(label, action) {
  // Neutral text while the call runs: every asserted label is written only from the plugin outcome.
  status.textContent = 'LN pending';
  try {
    const outcome = await action();
    status.textContent = `${label} ok ${outcome}`;
  } catch (error) {
    status.textContent = `${label} error code=${error?.code ?? 'none'} message=${error?.message ?? String(error)}`;
  }
}

const handlers = {
  'ln-check': () => run('LN check', async () => formatStates(await CapacitorWifi.checkPermissions())),
  'ln-request-local': () =>
    run('LN request localNetwork', async () =>
      formatStates(await CapacitorWifi.requestPermissions({ permissions: ['localNetwork'] })),
    ),
  'ln-request-location': () =>
    run('LN request location', async () =>
      formatStates(await CapacitorWifi.requestPermissions({ permissions: ['location'] })),
    ),
  'ln-connect': () =>
    run('LN connect autoRoute', async () => {
      await CapacitorWifi.connect({ ssid: ssidInput.value, autoRouteTraffic: true, timeoutMs: 60000 });
      return `connected ssid=${ssidInput.value}`;
    }),
};

Object.entries(handlers).forEach(([id, handler]) => {
  document.getElementById(id)?.addEventListener('click', handler);
});
