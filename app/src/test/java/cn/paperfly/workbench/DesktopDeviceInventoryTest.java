package cn.paperfly.workbench;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public final class DesktopDeviceInventoryTest {
    @Test public void batteryLabelNeverInventsPercentages() {
        assertEquals("0%", DesktopDeviceInventory.batteryLabel(0));
        assertEquals("100%", DesktopDeviceInventory.batteryLabel(100));
        assertEquals("电量未知", DesktopDeviceInventory.batteryLabel(-1));
        assertEquals("电量未知", DesktopDeviceInventory.batteryLabel(101));
        assertEquals("电量未知", DesktopDeviceInventory.batteryLabel(-100));
        assertEquals("读取中…", DesktopDeviceInventory.batteryLabel(DesktopDeviceInventory.BATTERY_PENDING));
    }

    @Test public void gattBatteryLevelParsesUnsignedByteAndRejectsInvalid() {
        assertEquals(71, DesktopDeviceInventory.batteryFromGatt(new byte[]{0x47}));
        assertEquals(0, DesktopDeviceInventory.batteryFromGatt(new byte[]{0}));
        assertEquals(100, DesktopDeviceInventory.batteryFromGatt(new byte[]{(byte) 100}));
        assertEquals(DesktopDeviceInventory.BATTERY_UNKNOWN,
                DesktopDeviceInventory.batteryFromGatt(new byte[]{(byte) 101}));
        assertEquals(DesktopDeviceInventory.BATTERY_UNKNOWN,
                DesktopDeviceInventory.batteryFromGatt(new byte[0]));
        assertEquals(DesktopDeviceInventory.BATTERY_UNKNOWN,
                DesktopDeviceInventory.batteryFromGatt(null));
        assertTrue(DesktopDeviceInventory.isStylus("HONOR Magic-Pencil 3"));
        assertTrue(DesktopDeviceInventory.isStylus("Magic-Pencil 2"));
        assertFalse(DesktopDeviceInventory.isStylus("Magic-Pencil 2 Mouse"));
    }

    @Test public void pendingReadIsNeverReportedAsConnectedBattery() {
        DesktopDeviceInventory.Device pending = new DesktopDeviceInventory.Device(
                "HONOR Magic-Pencil 3", "C0:28:0B:20:D0:B0", "手写笔", true,
                DesktopDeviceInventory.BATTERY_PENDING);
        assertEquals(DesktopDeviceInventory.BATTERY_PENDING, pending.battery);
        assertEquals("读取中…", DesktopDeviceInventory.batteryLabel(pending.battery));
        assertEquals(DesktopDeviceInventory.BATTERY_UNKNOWN,
                DesktopDeviceInventory.connectedBattery(Arrays.asList(pending)));
    }

    @Test public void inputDevicesRecogniseKeyboardMouseAndStylus() {
        assertTrue(DesktopDeviceInventory.isInputDevice("键盘"));
        assertTrue(DesktopDeviceInventory.isInputDevice("鼠标"));
        assertTrue(DesktopDeviceInventory.isInputDevice("键鼠 / 外设"));
        assertTrue(DesktopDeviceInventory.isInputDevice("手写笔"));
        assertFalse(DesktopDeviceInventory.isInputDevice("音频设备"));
        assertFalse(DesktopDeviceInventory.isInputDevice("手机"));
    }

    @Test public void connectedDevicesSortFirstAndExposeBattery() {
        DesktopDeviceInventory.Device off = new DesktopDeviceInventory.Device(
                "蓝牙耳机", "AA:01", "音频设备", false, 80);
        DesktopDeviceInventory.Device mouse = new DesktopDeviceInventory.Device(
                "Mouse", "AA:02", "鼠标", true, 67);
        DesktopDeviceInventory.Device pen = new DesktopDeviceInventory.Device(
                "Magic-Pencil 3", "AA:03", "手写笔", true, -1);
        List<DesktopDeviceInventory.Device> sorted =
                DesktopDeviceInventory.sort(Arrays.asList(off, mouse, pen));
        assertEquals("Magic-Pencil 3", sorted.get(0).name);
        assertEquals("Mouse", sorted.get(1).name);
        assertEquals("蓝牙耳机", sorted.get(2).name);
        assertEquals(67, DesktopDeviceInventory.connectedBattery(sorted));
        assertEquals("未知设备", new DesktopDeviceInventory.Device(null, "", null, false, -1).name);
        assertEquals(DesktopDeviceInventory.BATTERY_UNKNOWN, sorted.get(0).battery);
    }

    @Test public void dynamicTrayIconFollowsConnectedDevicePriority() {
        DesktopDeviceInventory.Device mouse = new DesktopDeviceInventory.Device("Mouse", "AA:02", "鼠标", true, -1);
        DesktopDeviceInventory.Device keyboard = new DesktopDeviceInventory.Device("Keyboard", "AA:03", "键盘", true, -1);
        DesktopDeviceInventory.Device stylus = new DesktopDeviceInventory.Device("Magic-Pencil 3", "AA:04", "手写笔", true, -1);
        DesktopDeviceInventory.Device headset = new DesktopDeviceInventory.Device("Headset", "AA:05", "音频设备", false, -1);

        assertEquals(DesktopDeviceInventory.TrayIcon.BLUETOOTH,
                DesktopDeviceInventory.trayIcon(true, Arrays.asList(headset)));
        assertEquals(DesktopDeviceInventory.TrayIcon.BLUETOOTH,
                DesktopDeviceInventory.trayIcon(false, Arrays.asList(mouse, stylus)));
        assertEquals(DesktopDeviceInventory.TrayIcon.BLUETOOTH,
                DesktopDeviceInventory.trayIcon(true, null));
        assertEquals(DesktopDeviceInventory.TrayIcon.MOUSE,
                DesktopDeviceInventory.trayIcon(true, Arrays.asList(headset, mouse)));
        assertEquals(DesktopDeviceInventory.TrayIcon.KEYBOARD,
                DesktopDeviceInventory.trayIcon(true, Arrays.asList(mouse, keyboard)));
        assertEquals(DesktopDeviceInventory.TrayIcon.STYLUS,
                DesktopDeviceInventory.trayIcon(true, Arrays.asList(mouse, keyboard, stylus)));
        assertEquals(DesktopDeviceInventory.TrayIcon.BLUETOOTH,
                DesktopDeviceInventory.trayIcon(true, Arrays.asList(
                        new DesktopDeviceInventory.Device("Mouse", "AA:06", "鼠标", false, -1))));
    }

    @Test public void deviceKindClassifiesByNameThenBluetoothClass() {
        assertEquals("手写笔", DesktopDeviceInventory.deviceKind("HONOR Magic-Pencil 3", true, false, false));
        assertEquals("鼠标", DesktopDeviceInventory.deviceKind("Magic-Pencil 2 Mouse", true, false, false));
        assertEquals("键盘", DesktopDeviceInventory.deviceKind("BT Keyboard", true, false, false));
        assertEquals("鼠标", DesktopDeviceInventory.deviceKind("Metoo BT5.0", true, false, true));
        assertEquals("键盘", DesktopDeviceInventory.deviceKind("Unknown HID", true, true, false));
        assertEquals("键鼠 / 外设", DesktopDeviceInventory.deviceKind("Unknown HID", true, false, false));
        assertEquals("蓝牙设备", DesktopDeviceInventory.deviceKind("Headset", false, false, false));
    }

    @Test public void trayIconMapsToDistinctGlyphsAndLabels() {
        assertEquals(WorkbenchIcon.Kind.BLUETOOTH, DesktopTaskbar.iconForTray(DesktopDeviceInventory.TrayIcon.BLUETOOTH));
        assertEquals(WorkbenchIcon.Kind.MOUSE, DesktopTaskbar.iconForTray(DesktopDeviceInventory.TrayIcon.MOUSE));
        assertEquals(WorkbenchIcon.Kind.BLUETOOTH_KEYBOARD, DesktopTaskbar.iconForTray(DesktopDeviceInventory.TrayIcon.KEYBOARD));
        assertEquals(WorkbenchIcon.Kind.STYLUS, DesktopTaskbar.iconForTray(DesktopDeviceInventory.TrayIcon.STYLUS));
        assertEquals("手写笔与外设", DesktopTaskbar.labelForTray(DesktopDeviceInventory.TrayIcon.STYLUS));
        assertEquals("蓝牙键盘与外设", DesktopTaskbar.labelForTray(DesktopDeviceInventory.TrayIcon.KEYBOARD));
        assertEquals("鼠标与外设", DesktopTaskbar.labelForTray(DesktopDeviceInventory.TrayIcon.MOUSE));
        assertEquals("蓝牙与外设", DesktopTaskbar.labelForTray(DesktopDeviceInventory.TrayIcon.BLUETOOTH));
    }
}
