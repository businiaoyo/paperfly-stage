package cn.paperfly.workbench;

/** Non-modal popovers anchored to PC desktop tray icons. */
final class DesktopTrayMenu {
    enum Kind {
        /** Single merged dynamic tray button: Bluetooth toggle + all paired devices. */
        DEVICES("蓝牙与外设");

        final String label;
        Kind(String label) { this.label = label; }
    }

    private DesktopTrayMenu() {}
}
