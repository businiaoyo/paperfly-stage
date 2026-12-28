package cn.paperfly.workbench.model;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class DesktopBluetoothTogglePolicyTest {
    @Test public void modernAndroidWithoutPrivilegeNeverOffersToggle() {
        assertFalse(DesktopBluetoothTogglePolicy.canOfferToggle(33, true, false, false));
        assertFalse(DesktopBluetoothTogglePolicy.canOfferToggle(37, true, false, false));
        assertFalse(DesktopBluetoothTogglePolicy.canOfferToggle(37, false, false, false));
    }

    @Test public void privilegedHostMayOfferToggleOnModernAndroid() {
        assertTrue(DesktopBluetoothTogglePolicy.canOfferToggle(33, false, true, false));
        assertTrue(DesktopBluetoothTogglePolicy.canOfferToggle(37, true, true, false));
    }

    @Test public void legacyAndroidUsesAdminPermission() {
        assertTrue(DesktopBluetoothTogglePolicy.canOfferToggle(29, true, false, false));
        assertFalse(DesktopBluetoothTogglePolicy.canOfferToggle(29, false, false, false));
        assertFalse(DesktopBluetoothTogglePolicy.canOfferToggle(32, false, true, false));
    }

    @Test public void rejectedSwitchCollapsesToggleForTheSession() {
        assertFalse(DesktopBluetoothTogglePolicy.canOfferToggle(29, true, false, true));
        assertFalse(DesktopBluetoothTogglePolicy.canOfferToggle(37, true, true, true));
    }
}
