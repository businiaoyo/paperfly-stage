package cn.paperfly.workbench;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Pure device representation, classification and display rules for the PC desktop tray. */
final class DesktopDeviceInventory {
    static final int BATTERY_UNKNOWN = -1;
    /** GATT Battery Service read is in flight; never render a fabricated number. */
    static final int BATTERY_PENDING = -2;

    /** Single dynamic tray glyph; priority: stylus > keyboard > mouse > bluetooth. */
    enum TrayIcon { BLUETOOTH, MOUSE, KEYBOARD, STYLUS }

    /** Canonical kind labels shared by deviceKind() and trayIconForKind(). */
    static final String KIND_STYLUS = "手写笔";
    static final String KIND_KEYBOARD = "键盘";
    static final String KIND_MOUSE = "鼠标";
    static final String KIND_HID = "键鼠 / 外设";
    static final String KIND_GENERIC = "蓝牙设备";

    static final class Device {
        final String name;
        final String address;
        final String kind;
        final boolean connected;
        final int battery;
        /** Typed display category derived once at construction; never parsed from display text again. */
        final TrayIcon trayIcon;

        Device(String name, String address, String kind, boolean connected, int battery) {
            this.name = name == null || name.isEmpty() ? "未知设备" : name;
            this.address = address == null ? "" : address;
            this.kind = kind == null ? KIND_GENERIC : kind;
            this.connected = connected;
            this.battery = battery >= 0 && battery <= 100 ? battery
                    : battery == BATTERY_PENDING ? BATTERY_PENDING : BATTERY_UNKNOWN;
            this.trayIcon = trayIconForKind(this.kind);
        }
    }

    private DesktopDeviceInventory() {}

    static String batteryLabel(int battery) {
        if (battery >= 0 && battery <= 100) return battery + "%";
        return battery == BATTERY_PENDING ? "读取中…" : "电量未知";
    }

    /** BLE Battery Level characteristic (0x2A19) is a single unsigned percentage byte. */
    static int batteryFromGatt(byte[] value) {
        if (value == null || value.length < 1) return BATTERY_UNKNOWN;
        int level = value[0] & 0xff;
        return level <= 100 ? level : BATTERY_UNKNOWN;
    }

    static boolean isStylus(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.contains("mouse") || lower.contains("鼠标")) return false;
        return lower.contains("pencil") || lower.contains("stylus") || lower.contains("手写笔");
    }

    /** Single source of truth for device kind: name first, Bluetooth HID class as fallback. */
    static String deviceKind(String name, boolean hid, boolean keyboardClass, boolean pointingClass) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (isStylus(lower)) return KIND_STYLUS;
        if (lower.contains("mouse") || lower.contains("鼠标")) return KIND_MOUSE;
        if (lower.contains("keyboard") || lower.contains("键盘")) return KIND_KEYBOARD;
        if (keyboardClass) return KIND_KEYBOARD;
        if (pointingClass) return KIND_MOUSE;
        if (hid) return KIND_HID;
        return KIND_GENERIC;
    }

    static boolean isInputDevice(String kind) {
        return KIND_KEYBOARD.equals(kind) || KIND_MOUSE.equals(kind)
                || KIND_HID.equals(kind) || KIND_STYLUS.equals(kind);
    }

    static List<Device> sort(List<Device> source) {
        List<Device> out = new ArrayList<>(source);
        out.sort(Comparator.comparing((Device d) -> !d.connected).thenComparing(d -> d.name));
        return out;
    }

    /** First connected device with a system-reported battery, used by the compact tray badge. */
    static int connectedBattery(List<Device> devices) {
        for (Device d : devices) {
            if (d.connected && d.battery >= 0 && d.battery <= 100) return d.battery;
        }
        return BATTERY_UNKNOWN;
    }

    /** Typed mapping from canonical kind to tray glyph; no display-text parsing in priority logic. */
    static TrayIcon trayIconForKind(String kind) {
        if (KIND_STYLUS.equals(kind)) return TrayIcon.STYLUS;
        if (KIND_KEYBOARD.equals(kind)) return TrayIcon.KEYBOARD;
        if (KIND_MOUSE.equals(kind)) return TrayIcon.MOUSE;
        return TrayIcon.BLUETOOTH;
    }

    /** Explicit priority so reordering the enum can never silently change icon precedence. */
    static int priority(TrayIcon icon) {
        if (icon == null) return 0;
        switch (icon) {
            case MOUSE: return 1;
            case KEYBOARD: return 2;
            case STYLUS: return 3;
            default: return 0;
        }
    }

    /**
     * Picks the one dynamic tray glyph from currently connected devices.
     * Nothing connected (or Bluetooth off) shows the plain Bluetooth glyph;
     * stylus wins over all other input devices, then keyboard, then mouse.
     */
    static TrayIcon trayIcon(boolean bluetoothEnabled, List<Device> devices) {
        if (!bluetoothEnabled || devices == null) return TrayIcon.BLUETOOTH;
        TrayIcon best = TrayIcon.BLUETOOTH;
        for (Device d : devices) {
            if (d == null || !d.connected || d.trayIcon == null) continue;
            if (priority(d.trayIcon) > priority(best)) best = d.trayIcon;
        }
        return best;
    }
}
