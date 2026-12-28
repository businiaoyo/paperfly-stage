package cn.paperfly.workbench;

import org.junit.Test;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

/**
 * Real-device-shaped evidence for the PC desktop tray: permission degradation,
 * privileged Binder whitelist, GATT cache/backoff timeline and hot-path budget.
 */
public final class DesktopTrayEvidenceTest {

    private static String source(String relative) throws IOException {
        Path fromApp = Paths.get("src/main", relative);
        if (Files.isRegularFile(fromApp)) return new String(Files.readAllBytes(fromApp), StandardCharsets.UTF_8);
        Path fromRoot = Paths.get("app/src/main", relative);
        return new String(Files.readAllBytes(fromRoot), StandardCharsets.UTF_8);
    }

    @Test public void realDeviceNamesResolveToExpectedTrayGlyph() {
        // Names and HID classes observed on MagicPad 3 (HONOR CGA-W00, Android 17).
        DesktopDeviceInventory.Device stylus = new DesktopDeviceInventory.Device(
                "HONOR Magic-Pencil 3", "C0:28:0B:20:D0:B0",
                DesktopDeviceInventory.deviceKind("HONOR Magic-Pencil 3", true, false, false), true, 71);
        DesktopDeviceInventory.Device pencilMouse = new DesktopDeviceInventory.Device(
                "Magic-Pencil 2 Mouse", "C0:28:0B:20:D0:B1",
                DesktopDeviceInventory.deviceKind("Magic-Pencil 2 Mouse", true, false, true), true, -1);
        DesktopDeviceInventory.Device btMouse = new DesktopDeviceInventory.Device(
                "Metoo BT5.0", "C0:28:0B:20:D0:B2",
                DesktopDeviceInventory.deviceKind("Metoo BT5.0", true, false, true), true, -1);
        DesktopDeviceInventory.Device keyboard = new DesktopDeviceInventory.Device(
                "HONOR Smart Touch", "C0:28:0B:20:D0:B3",
                DesktopDeviceInventory.deviceKind("HONOR Smart Touch", true, true, false), true, -1);
        DesktopDeviceInventory.Device headphones = new DesktopDeviceInventory.Device(
                "BT Headset", "C0:28:0B:20:D0:B4", "音频设备", false, 80);

        assertEquals(DesktopDeviceInventory.KIND_STYLUS, stylus.kind);
        assertEquals(DesktopDeviceInventory.KIND_MOUSE, pencilMouse.kind);
        assertEquals(DesktopDeviceInventory.KIND_MOUSE, btMouse.kind);
        assertEquals(DesktopDeviceInventory.KIND_KEYBOARD, keyboard.kind);

        assertEquals(DesktopDeviceInventory.TrayIcon.STYLUS,
                DesktopDeviceInventory.trayIcon(true, Arrays.asList(headphones, btMouse, keyboard, stylus)));
        assertEquals(DesktopDeviceInventory.TrayIcon.KEYBOARD,
                DesktopDeviceInventory.trayIcon(true, Arrays.asList(headphones, btMouse, keyboard, pencilMouse)));
        assertEquals(DesktopDeviceInventory.TrayIcon.MOUSE,
                DesktopDeviceInventory.trayIcon(true, Arrays.asList(headphones, btMouse)));
        assertEquals(DesktopDeviceInventory.TrayIcon.BLUETOOTH,
                DesktopDeviceInventory.trayIcon(true, Arrays.asList(headphones)));
        assertEquals(DesktopDeviceInventory.TrayIcon.BLUETOOTH,
                DesktopDeviceInventory.trayIcon(false, Arrays.asList(btMouse, keyboard, stylus)));
    }

    @Test public void permissionMissingDegradesWithoutFabricatingBattery() {
        // DesktopTrayDevices.query() returns this exact snapshot when BLUETOOTH_CONNECT is denied.
        List<DesktopDeviceInventory.Device> noDevices = Collections.emptyList();
        assertEquals(DesktopDeviceInventory.TrayIcon.BLUETOOTH,
                DesktopDeviceInventory.trayIcon(true, noDevices));
        assertEquals(DesktopDeviceInventory.BATTERY_UNKNOWN,
                DesktopDeviceInventory.connectedBattery(noDevices));
        assertEquals("电量未知", DesktopDeviceInventory.batteryLabel(
                DesktopDeviceInventory.connectedBattery(noDevices)));
    }

    @Test public void trayKindIsTypedOnceAndPriorityIsExplicitlyOrdered() {
        assertEquals(0, DesktopDeviceInventory.priority(DesktopDeviceInventory.TrayIcon.BLUETOOTH));
        assertEquals(1, DesktopDeviceInventory.priority(DesktopDeviceInventory.TrayIcon.MOUSE));
        assertEquals(2, DesktopDeviceInventory.priority(DesktopDeviceInventory.TrayIcon.KEYBOARD));
        assertEquals(3, DesktopDeviceInventory.priority(DesktopDeviceInventory.TrayIcon.STYLUS));
        assertEquals(0, DesktopDeviceInventory.priority(null));

        for (String kind : new String[]{
                DesktopDeviceInventory.KIND_GENERIC, "音频设备", "手机",
                DesktopDeviceInventory.KIND_HID, DesktopDeviceInventory.KIND_MOUSE,
                DesktopDeviceInventory.KIND_KEYBOARD, DesktopDeviceInventory.KIND_STYLUS}) {
            DesktopDeviceInventory.Device d = new DesktopDeviceInventory.Device("N", "AA", kind, true, -1);
            assertEquals(DesktopDeviceInventory.trayIconForKind(kind), d.trayIcon);
        }
        assertEquals(DesktopDeviceInventory.TrayIcon.BLUETOOTH,
                DesktopDeviceInventory.trayIconForKind(null));
    }

    @Test public void gattCacheWindowFollowsRealTimeline() {
        long t0 = 1_000_000L;
        assertTrue(DesktopPencilBattery.isCacheFresh(t0, t0));
        assertTrue(DesktopPencilBattery.isCacheFresh(t0, t0 + 59_000L));
        assertTrue(DesktopPencilBattery.isCacheFresh(t0, t0 + 60_000L));
        assertFalse(DesktopPencilBattery.isCacheFresh(t0, t0 + 60_001L));
    }

    @Test public void failedGattReadBacksOffBeforeRetrying() throws Exception {
        Field cacheField = DesktopPencilBattery.class.getDeclaredField("CACHE");
        cacheField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, Object> cache = (Map<String, Object>) cacheField.get(null);
        Class<?> entryClass = Class.forName("cn.paperfly.workbench.DesktopPencilBattery$Entry");
        Constructor<?> ctor = entryClass.getDeclaredConstructor(int.class, long.class);
        ctor.setAccessible(true);
        String address = "C0:28:0B:20:D0:B0";
        long failedAt = 1_000_000L;
        cache.clear();
        try {
            cache.put(address, ctor.newInstance(-1, failedAt));
            assertFalse(DesktopPencilBattery.shouldRetryRead(address, failedAt + 14_999L));
            assertTrue(DesktopPencilBattery.shouldRetryRead(address, failedAt + 15_000L));
            assertFalse(DesktopPencilBattery.shouldRetryRead("", failedAt + 60_000L));
            assertFalse(DesktopPencilBattery.shouldRetryRead(null, failedAt + 60_000L));
            assertTrue(DesktopPencilBattery.shouldRetryRead("C0:28:0B:20:D0:FF", failedAt));
        } finally {
            cache.clear();
        }
    }


    @Test public void hotPathsStayOffBluetoothAndPrivilegedSampling() throws IOException {
        String trayDevices = source("java/cn/paperfly/workbench/DesktopTrayDevices.java");
        assertTrue(trayDevices.contains("checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)"));
        assertTrue(trayDevices.contains("BATTERY_LEVEL_METHOD"));
        assertTrue(trayDevices.matches("(?s).*isConnected\\s*\\?\\s*batteryLevel\\(.*"));

        String stage = source("java/cn/paperfly/workbench/StageActivity.java");
        assertTrue(stage.contains("未授予蓝牙权限，无法读取外设状态"));
        assertTrue(stage.contains("refreshDesktopTrayDevices()"));
        String menu = stage.substring(stage.indexOf("private void showDesktopTrayMenu("));
        String menuBody = menu.substring(0, menu.indexOf("\n    }", menu.indexOf("pendingGatt")));
        assertFalse("GATT callback must not write back a stale snapshot",
                menuBody.substring(menuBody.indexOf("pendingGatt")).contains("snapshot.devices"));
    }
}
