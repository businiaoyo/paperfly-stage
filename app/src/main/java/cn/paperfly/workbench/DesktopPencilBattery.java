package cn.paperfly.workbench;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * On-demand reader for the standard BLE Battery Service (0x180F / 0x2A19).
 *
 * Honor styluses publish their battery over GATT while the system Bluetooth
 * stack neither displays it nor exposes it through BluetoothDevice.getBatteryLevel().
 * We connect only when the user opens the tray menu, read one characteristic,
 * close the GATT client immediately and cache the result so repeated menu opens
 * do not keep stealing the stylus from the system HID connection.
 */
/** BLUETOOTH_CONNECT is checked before connecting; async GATT calls also guard SecurityException. */
@SuppressLint("MissingPermission")
final class DesktopPencilBattery {
    static final UUID BATTERY_SERVICE = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    static final UUID BATTERY_LEVEL = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");
    private static final long HIT_CACHE_MS = 60_000L;
    private static final long MISS_CACHE_MS = 15_000L;
    private static final long TIMEOUT_MS = 3_000L;

    interface Listener {
        void onBattery(String address, int battery);
    }

    private static final class Entry {
        final int level;
        final long atMs;
        Entry(int level, long atMs) { this.level = level; this.atMs = atMs; }
    }

    private static final Map<String, Entry> CACHE = new HashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private BluetoothGatt active;
    private String activeAddress;
    private Listener pendingListener;
    private Runnable timeout;

    /** Pure cache-window decision so the real timeline can be tested without Android runtime. */
    static boolean isCacheFresh(long atMs, long nowMs) {
        return nowMs - atMs <= HIT_CACHE_MS;
    }

    /** Backs off failed GATT reads for MISS_CACHE_MS to avoid stealing the stylus repeatedly. */
    static boolean shouldRetryRead(String address, long nowMs) {
        if (address == null || address.isEmpty()) return false;
        synchronized (CACHE) {
            Entry entry = CACHE.get(address);
            return entry == null || nowMs - entry.atMs >= MISS_CACHE_MS;
        }
    }

    /** Last known good battery within the cache window, else BATTERY_UNKNOWN. */
    static int cached(String address) {
        if (address == null || address.isEmpty()) return DesktopDeviceInventory.BATTERY_UNKNOWN;
        synchronized (CACHE) {
            Entry entry = CACHE.get(address);
            if (entry == null || entry.level < 0) return DesktopDeviceInventory.BATTERY_UNKNOWN;
            if (!isCacheFresh(entry.atMs, System.currentTimeMillis())) {
                CACHE.remove(address);
                return DesktopDeviceInventory.BATTERY_UNKNOWN;
            }
            return entry.level;
        }
    }

    private static void remember(String address, int level) {
        if (address == null || address.isEmpty()) return;
        synchronized (CACHE) {
            CACHE.put(address, new Entry(level, System.currentTimeMillis()));
        }
    }

    void read(Context context, String address, Listener listener) {
        if (address == null || address.isEmpty() || listener == null) return;
        int cached = cached(address);
        if (cached >= 0) {
            main.post(() -> listener.onBattery(address, cached));
            return;
        }
        if (!shouldRetryRead(address, System.currentTimeMillis())) return;
        if (active != null) return;
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) return;
        BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) return;
        BluetoothDevice device;
        try {
            device = adapter.getRemoteDevice(address);
        } catch (IllegalArgumentException ignored) {
            return;
        }
        activeAddress = address;
        pendingListener = listener;
        timeout = () -> finish(DesktopDeviceInventory.BATTERY_UNKNOWN);
        main.postDelayed(timeout, TIMEOUT_MS);
        try {
            active = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE);
        } catch (RuntimeException ignored) {
            finish(DesktopDeviceInventory.BATTERY_UNKNOWN);
        }
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
            if (gatt != active) return;
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                try {
                    gatt.discoverServices();
                } catch (SecurityException ignored) {
                    finish(DesktopDeviceInventory.BATTERY_UNKNOWN);
                }
            } else {
                finish(DesktopDeviceInventory.BATTERY_UNKNOWN);
            }
        }

        @Override public void onServicesDiscovered(BluetoothGatt gatt, int status) {
            if (gatt != active) return;
            if (status != BluetoothGatt.GATT_SUCCESS) {
                finish(DesktopDeviceInventory.BATTERY_UNKNOWN);
                return;
            }
            BluetoothGattService battery = gatt.getService(BATTERY_SERVICE);
            BluetoothGattCharacteristic level = battery == null ? null : battery.getCharacteristic(BATTERY_LEVEL);
            try {
                if (level == null || !gatt.readCharacteristic(level)) {
                    finish(DesktopDeviceInventory.BATTERY_UNKNOWN);
                }
            } catch (SecurityException ignored) {
                finish(DesktopDeviceInventory.BATTERY_UNKNOWN);
            }
        }

        @SuppressWarnings("deprecation")
        @Override public void onCharacteristicRead(BluetoothGatt gatt, BluetoothGattCharacteristic ch, int status) {
            if (gatt != active) return;
            int level = status == BluetoothGatt.GATT_SUCCESS
                    ? DesktopDeviceInventory.batteryFromGatt(ch.getValue())
                    : DesktopDeviceInventory.BATTERY_UNKNOWN;
            finish(level);
        }
    };

    private void finish(int level) {
        BluetoothGatt gatt = active;
        String address = activeAddress;
        active = null;
        activeAddress = null;
        if (timeout != null) {
            main.removeCallbacks(timeout);
            timeout = null;
        }
        if (gatt != null) {
            try {
                gatt.disconnect();
                gatt.close();
            } catch (RuntimeException ignored) {
            }
        }
        if (address != null) remember(address, level);
        Listener listener = pendingListener;
        pendingListener = null;
        if (listener != null) {
            final String target = address;
            final int result = level;
            main.post(() -> listener.onBattery(target, result));
        }
    }
}
