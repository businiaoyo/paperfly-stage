package cn.paperfly.workbench.model;

/**
 * Capability gate for Bluetooth power toggling from a third-party app.
 *
 * <p>Android 13 (API 33) forbids normal third-party apps from calling
 * BluetoothAdapter.enable()/disable(); only privileged installations (typically
 * granted via ADB or root) can still succeed. The tray must never render a
 * toggle unless this policy supplies one, and a rejected switch collapses the
 * entry for the rest of the session.</p>
 */
public final class DesktopBluetoothTogglePolicy {
    public static final int PRIVILEGED_API = 33;

    private DesktopBluetoothTogglePolicy() {}

    /** True when this host can offer a Bluetooth power switch to the user. */
    public static boolean canOfferToggle(int apiLevel, boolean adminGranted,
                                         boolean privilegedGranted, boolean rejected) {
        if (rejected) return false;
        if (apiLevel < PRIVILEGED_API) return adminGranted;
        return privilegedGranted;
    }
}
