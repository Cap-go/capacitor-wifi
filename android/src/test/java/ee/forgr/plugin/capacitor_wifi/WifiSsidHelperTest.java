package ee.forgr.plugin.capacitor_wifi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WifiSsidHelperTest {

    @Test
    public void normalizeSsid_stripsQuotesAndRejectsUnknown() {
        assertEquals("MyAP", WifiSsidHelper.normalizeSsid("\"MyAP\""));
        assertNull(WifiSsidHelper.normalizeSsid("<unknown ssid>"));
        assertNull(WifiSsidHelper.normalizeSsid(""));
        assertNull(WifiSsidHelper.normalizeSsid(null));
    }

    @Test
    public void resolveConnectedSsid_fallsBackWhenTransportIsRedacted() {
        assertEquals("MyAP", WifiSsidHelper.resolveConnectedSsid(null, "<unknown ssid>", "\"MyAP\""));
        assertEquals("FromCallback", WifiSsidHelper.resolveConnectedSsid("FromCallback", "<unknown ssid>", "Other"));
        assertNull(WifiSsidHelper.resolveConnectedSsid(null, "<unknown ssid>", "<unknown ssid>"));
    }

    @Test
    public void ssidMatches_rejectsMismatchWhenSsidKnown() {
        assertFalse(WifiSsidHelper.ssidMatches("Target", "Other", true));
        assertTrue(WifiSsidHelper.ssidMatches("Target", "Target", true));
    }

    @Test
    public void ssidMatches_trustsSpecifierWhenSsidUnknownOnModernConnect() {
        assertTrue(WifiSsidHelper.ssidMatches("Target", null, true));
        assertFalse(WifiSsidHelper.ssidMatches("Target", null, false));
    }
}
