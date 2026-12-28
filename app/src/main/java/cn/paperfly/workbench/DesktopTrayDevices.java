package cn.paperfly.workbench;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads bonded/connected Bluetooth devices and their battery level when the
 * system exposes it. Battery reporting is device-dependent: unknown stays unknown
 * rather than inventing a percentage.
 */
/** BLUETOOTH_CONNECT is checked in query(); every Bluetooth call guards SecurityException. */
@SuppressLint("MissingPermission")
final class DesktopTrayDevices {
    static final class Snapshot {
        final boolean supported;
        final boolean permissionMissing;
        final boolean enabled;
        final List<DesktopDeviceInventory.Device> devices;
        /** Stylus addresses whose GATT Battery Service should be read on demand. */
        final List<String> pendingGatt;

        Snapshot(boolean supported, boolean permissionMissing, boolean enabled,
                 List<DesktopDeviceInventory.Device> devices, List<String> pendingGatt) {
            this.supported = supported;
            this.permissionMissing = permissionMissing;
            this.enabled = enabled;
            this.devices = Collections.unmodifiableList(devices);
            this.pendingGatt = Collections.unmodifiableList(pendingGatt);
        }
    }

    private static final int[] PROFILES = {
            BluetoothProfile.HEADSET, BluetoothProfile.A2DP, BluetoothProfile.HID_DEVICE,
            BluetoothProfile.GATT, BluetoothProfile.LE_AUDIO
    };

    /** Resolved once per process instead of repeating hidden-API reflection for every device. */
    private static final Method BATTERY_LEVEL_METHOD;
    static {
        Method method = null;
        try {
            method = BluetoothDevice.class.getMethod("getBatteryLevel");
        } catch (Throwable ignored) {
            // ROM does not expose the hidden API; keep unknown rather than fabricating a value.
        }
        BATTERY_LEVEL_METHOD = method;
    }

    private DesktopTrayDevices() {}

    static Snapshot query(Context context) {
        BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) return new Snapshot(false, false, false, Collections.emptyList(), Collections.emptyList());
        boolean enabled = adapter.isEnabled();
        boolean permitted = context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
        if (!permitted) return new Snapshot(true, true, enabled, Collections.emptyList(), Collections.emptyList());

        Map<String, Boolean> connected = new HashMap<>();
        Set<String> inputProfiles = new HashSet<>();
        for (int profile : PROFILES) {
            try {
                List<BluetoothDevice> list = manager.getConnectedDevices(profile);
                if (list == null) continue;
                for (BluetoothDevice device : list) {
                    String address = safeAddress(device);
                    if (address.isEmpty()) continue;
                    connected.put(address, Boolean.TRUE);
                    if (profile == BluetoothProfile.HID_DEVICE) {
                        inputProfiles.add(address);
                    }
                }
            } catch (RuntimeException ignored) {
            }
        }

        Set<BluetoothDevice> all = new HashSet<>();
        try {
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded != null) all.addAll(bonded);
        } catch (RuntimeException ignored) {
        }
        for (String address : connected.keySet()) {
            try {
                all.add(adapter.getRemoteDevice(address));
            } catch (RuntimeException ignored) {
            }
        }

        List<DesktopDeviceInventory.Device> devices = new ArrayList<>();
        List<String> pendingGatt = new ArrayList<>();
        for (BluetoothDevice device : all) {
            String address = safeAddress(device);
            String name = safeName(device);
            String kind = describe(device, address, inputProfiles);
            boolean isConnected = Boolean.TRUE.equals(connected.get(address));
            // Battery (and on-demand GATT) is only meaningful for connected devices;
            // querying bonded-but-disconnected styluses would waste 3s per menu open.
            int battery = isConnected
                    ? batteryLevel(device, name, address, pendingGatt)
                    : DesktopDeviceInventory.BATTERY_UNKNOWN;
            devices.add(new DesktopDeviceInventory.Device(
                    name, address, kind, isConnected, battery));
        }
        return new Snapshot(true, false, enabled, DesktopDeviceInventory.sort(devices), pendingGatt);
    }

    private static String describe(BluetoothDevice device, String address, Set<String> inputProfiles) {
        String name = safeName(device);
        boolean keyboardClass = false, pointingClass = false, peripheral = false;
        try {
            BluetoothClass clazz = device.getBluetoothClass();
            if (clazz != null) {
                int cls = clazz.getDeviceClass();
                keyboardClass = cls == BluetoothClass.Device.PERIPHERAL_KEYBOARD
                        || cls == BluetoothClass.Device.PERIPHERAL_KEYBOARD_POINTING;
                pointingClass = cls == BluetoothClass.Device.PERIPHERAL_POINTING;
                peripheral = clazz.getMajorDeviceClass() == BluetoothClass.Device.Major.PERIPHERAL;
            }
        } catch (RuntimeException ignored) {
        }
        String kind = DesktopDeviceInventory.deviceKind(name,
                inputProfiles.contains(address) || peripheral, keyboardClass, pointingClass);
        if (!DesktopDeviceInventory.KIND_GENERIC.equals(kind)) return kind;
        try {
            BluetoothClass clazz = device.getBluetoothClass();
            int major = clazz == null ? -1 : clazz.getMajorDeviceClass();
            if (major == BluetoothClass.Device.Major.AUDIO_VIDEO) return "音频设备";
            if (major == BluetoothClass.Device.Major.PHONE) return "手机";
        } catch (RuntimeException ignored) {
        }
        return "蓝牙设备";
    }

    /**
     * Prefer the system battery cache; styluses that the ROM withholds are read
     * from the standard BLE Battery Service on demand instead of showing "unknown".
     */
    private static int batteryLevel(BluetoothDevice device, String name,
                                    String address, List<String> pendingGatt) {
        int system = systemBatteryLevel(device);
        if (system >= 0) return system;
        if (DesktopDeviceInventory.isStylus(name) && !address.isEmpty()) {
            int cached = DesktopPencilBattery.cached(address);
            if (cached >= 0) return cached;
            pendingGatt.add(address);
            return DesktopDeviceInventory.BATTERY_PENDING;
        }
        return DesktopDeviceInventory.BATTERY_UNKNOWN;
    }

    /** getBatteryLevel() is a hidden SystemApi; return unknown whenever the ROM withholds it. */
    private static int systemBatteryLevel(BluetoothDevice device) {
        Method method = BATTERY_LEVEL_METHOD;
        if (method == null) return DesktopDeviceInventory.BATTERY_UNKNOWN;
        try {
            Object value = method.invoke(device);
            if (value instanceof Integer) return (Integer) value;
        } catch (Exception ignored) {
        }
        return DesktopDeviceInventory.BATTERY_UNKNOWN;
    }

    private static String safeAddress(BluetoothDevice device) {
        try {
            String value = device.getAddress();
            return value == null ? "" : value;
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static String safeName(BluetoothDevice device) {
        try {
            String value = device.getName();
            return value == null ? "" : value;
        } catch (RuntimeException ignored) {
            return "";
        }
    }
}
