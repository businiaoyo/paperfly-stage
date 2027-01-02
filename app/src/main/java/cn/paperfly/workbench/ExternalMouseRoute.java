package cn.paperfly.workbench;

import android.annotation.SuppressLint;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.hardware.input.InputManager;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;
import android.view.Display;
import android.view.InputDevice;
import cn.paperfly.workbench.external.ExternalDisplayPolicy;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

/** Helper-only temporary associations. The client can select an output, never a device or port. */
@SuppressLint({"PrivateApi", "BlockedPrivateApi"})
final class ExternalMouseRoute implements InputManager.InputDeviceListener, DisplayManager.DisplayListener {
    private final Context context;
    private final Executor worker;
    private final Map<Integer, MouseBinding> owned = new HashMap<>();
    // Removing a route can itself emit Changed. Allow one rebind per incarnation.
    private final Set<Integer> retried = new HashSet<>();
    private final Set<Integer> blocked = new HashSet<>();
    private MouseScanPlan scans = new MouseScanPlan();
    private final Handler main = new Handler(Looper.getMainLooper());
    private DisplayManager displays;
    private InputManager inputs;
    private Method add, remove, addByDesc, removeByDesc, associated;
    private int output, generation;
    private String uniqueId;

    ExternalMouseRoute(Context context, Executor worker) {
        this.context = context;
        this.worker = worker;
    }

    synchronized void start(int target) {
        if (target == output && target > 0) return;
        release();
        if (context == null || target <= 0 || Build.VERSION.SDK_INT < 35) return;
        try {
            displays = context.getSystemService(DisplayManager.class);
            inputs = context.getSystemService(InputManager.class);
            if (inputs == null || displays == null) return;
            Display display = displays.getDisplay(target);
            if (display == null || !display.isValid() || display.getState() != Display.STATE_ON) return;
            int type = (int) Display.class.getMethod("getType").invoke(display);
            if (type != Display.class.getField("TYPE_EXTERNAL").getInt(null)
                    && !(BuildConfig.DEBUG && type == Display.class.getField("TYPE_OVERLAY").getInt(null))) return;
            Display.Mode mode = display.getMode();
            if (!ExternalDisplayPolicy.isCandidateDisplay(target, display.getName(), display.getFlags(),
                    mode.getPhysicalWidth(), mode.getPhysicalHeight(), true, Collections.emptySet())
                    || (int) android.app.ActivityManager.class.getMethod("getCurrentUser").invoke(null) != 0) return;
            uniqueId = (String) Display.class.getMethod("getUniqueId").invoke(display);
            if (uniqueId == null || uniqueId.isEmpty()) return;
            // ByPort is preferred for single-port wired/dongle mice. On API 37+, ByDescriptor
            // also takes effect and unbinds immediately, which lets Bluetooth and multi-interface
            // gaming mice bind only their pure CURSOR sub-device without affecting shared BT ports.
            add = InputManager.class.getMethod("addUniqueIdAssociationByPort", String.class, String.class);
            remove = InputManager.class.getMethod("removeUniqueIdAssociationByPort", String.class);
            if (Build.VERSION.SDK_INT >= 37) {
                try {
                    addByDesc = InputManager.class.getMethod(
                            "addUniqueIdAssociationByDescriptor", String.class, String.class);
                    removeByDesc = InputManager.class.getMethod(
                            "removeUniqueIdAssociationByDescriptor", String.class);
                } catch (NoSuchMethodException unsupported) {
                    addByDesc = removeByDesc = null;
                }
            } else {
                addByDesc = removeByDesc = null;
            }
            associated = InputDevice.class.getMethod("getAssociatedDisplayId");
            output = target;
            displays.registerDisplayListener(this, main);
            inputs.registerInputDeviceListener(this, main);
            scheduleScan();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            release();
        }
    }

    private boolean eligibleForPort(InputDevice device) throws ReflectiveOperationException {
        return device != null && device.isExternal() && !device.isVirtual() && device.isEnabled()
                && device.supportsSource(InputDevice.SOURCE_MOUSE)
                && InputPolicy.independentMouse(device.getSources(), PhysicalKeyboard.hasLetters(device),
                        (int) associated.invoke(device));
    }

    private boolean eligibleForDescriptor(InputDevice device) throws ReflectiveOperationException {
        return addByDesc != null && removeByDesc != null && device != null
                && device.isExternal() && !device.isVirtual() && device.isEnabled()
                && device.supportsSource(InputDevice.SOURCE_MOUSE)
                && (int) associated.invoke(device) == -1;
    }

    private void scheduleScan() {
        if (output == 0 || !scans.request()) return;
        int ticket = generation;
        worker.execute(() -> {
            try {
                scan(ticket);
            } finally {
                synchronized (this) {
                    if (ticket == generation && scans.finish()) scheduleScan();
                }
            }
        });
    }

    private void rescan() {
        if (output == 0) return;
        scheduleScan();
        if (scans.restart()) postNextScan(generation);
    }

    private void postNextScan(int ticket) {
        main.postDelayed(() -> {
            synchronized (this) {
                if (ticket != generation || output == 0) return;
                scheduleScan();
                if (scans.advance()) postNextScan(ticket);
            }
        }, scans.delay());
    }

    private boolean validOutput() {
        Display display = displays.getDisplay(output);
        return display != null && display.isValid() && display.getState() == Display.STATE_ON;
    }

    private static void log(int id, int target, String result) {
        android.util.Log.i("WorkbenchExternal", "Mouse id=" + id + " output=" + target + " " + result);
    }

    // Never dump under the session/engine lock or on a motion callback.
    private void scan(int ticket) {
        try {
            Map<Integer, String> candidates = new HashMap<>();
            Map<Integer, Boolean> portCapable = new HashMap<>();
            boolean descriptorCapable;
            String destination;
            synchronized (this) {
                if (ticket != generation || output == 0) return;
                if (!validOutput()) { release(); return; }
                // Added may precede Removed. Reconcile stale owners even if the new ID
                // already inherited the association and is absent from the candidates.
                for (int id : owned.keySet().toArray(new Integer[0])) check(id, false);
                destination = uniqueId;
                descriptorCapable = addByDesc != null && removeByDesc != null;
                for (int id : inputs.getInputDeviceIds()) {
                    InputDevice device = inputs.getInputDevice(id);
                    if (owned.containsKey(id) || blocked.contains(id)) continue;
                    boolean portOk = eligibleForPort(device);
                    if (portOk || eligibleForDescriptor(device)) {
                        candidates.put(id, device.getDescriptor());
                        portCapable.put(id, portOk);
                    }
                }
            }
            if (candidates.isEmpty()) return;
            MousePorts ports = readPorts();
            if (ports == null) return;
            for (Map.Entry<Integer, String> entry : candidates.entrySet()) {
                int id = entry.getKey();
                String descriptor = entry.getValue();
                String port = Boolean.TRUE.equals(portCapable.get(id)) ? ports.forDevice(descriptor) : null;
                boolean byDescriptor = port == null;
                if (byDescriptor && !descriptorCapable) continue;
                String key = byDescriptor ? (ports.hasCursorDescriptor(descriptor) ? descriptor : null) : port;
                if (key == null) continue;
                synchronized (this) {
                    if (ticket != generation) return;
                    if (blocked.contains(id) || MouseBinding.occupied(owned, id, descriptor,
                            key, byDescriptor)) continue;
                }
                MouseRouteGuard guard;
                try {
                    guard = MouseRouteGuard.arm(context, main, key, destination, byDescriptor);
                } catch (Exception | LinkageError unavailable) {
                    android.util.Log.w("WorkbenchExternal", "Mouse guard unavailable for candidate");
                    continue;
                }
                boolean assigned = false;
                try {
                    synchronized (this) {
                        if (ticket != generation || output == 0) return;
                        if (!validOutput()) { release(); return; }
                        if (blocked.contains(id) || MouseBinding.occupied(owned, id, descriptor,
                                key, byDescriptor)) continue;
                        InputDevice device = inputs.getInputDevice(id);
                        boolean stillEligible = byDescriptor ? eligibleForDescriptor(device) : eligibleForPort(device);
                        if (!stillEligible || !descriptor.equals(device.getDescriptor())) continue;
                        (byDescriptor ? addByDesc : add).invoke(inputs, key, destination);
                        owned.put(id, new MouseBinding(guard, descriptor, output));
                        log(id, output, "binding");
                        assigned = true;
                        main.postDelayed(() -> verify(ticket, id, guard), 500L);
                    }
                } catch (Exception | LinkageError unavailable) {
                    android.util.Log.w("WorkbenchExternal", "Mouse remains on the companion route");
                } finally {
                    if (!assigned) guard.disarm();
                }
            }
        } catch (Exception | LinkageError unsupported) {
            android.util.Log.w("WorkbenchExternal", "Mouse remains on the companion route");
        }
    }

    private synchronized void verify(int ticket, int id, MouseRouteGuard guard) {
        if (ticket != generation || !owned.containsKey(id) || owned.get(id).guard != guard) return;
        check(id, true);
    }

    private void check(int id, boolean deadline) {
        MouseBinding binding = owned.get(id);
        if (binding == null || binding.restoring) return;
        boolean stable = binding.stable;
        try {
            InputDevice device = inputs.getInputDevice(id);
            if (!binding.shouldRestore(device == null ? null : device.getDescriptor(),
                    device != null && device.isEnabled(), device == null ? -1 : (int) associated.invoke(device),
                    deadline)) {
                if (!stable && binding.stable) log(id, binding.output, "verified");
                return;
            }
            if (device == null || binding.descriptor.equals(device.getDescriptor())) {
                if (!retried.add(id)) blocked.add(id);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            if (!deadline && !stable) return;
            blocked.add(id);
        }
        log(id, binding.output, "verification failed");
        restore(id, 0);
        rescan();
    }

    private void restore(int id, int attempt) {
        MouseBinding binding = owned.get(id);
        if (binding == null) return;
        binding.restoring = true;
        MouseRouteGuard guard = binding.guard;
        try {
            (guard.byDescriptor ? removeByDesc : remove).invoke(inputs, guard.key);
            guard.disarm();
            log(id, binding.output, "restored");
            binding.restored(owned, id, attempt, this::rescan);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (attempt == 0) log(id, binding.output, "restore pending");
            int ticket = generation;
            if (attempt < 3) main.postDelayed(() -> {
                synchronized (this) {
                    if (ticket == generation && owned.get(id) == binding) restore(id, attempt + 1);
                }
            }, 500L << attempt);
            else log(id, binding.output, "restore failed");
        }
    }

    synchronized void release() {
        long identity = Binder.clearCallingIdentity();
        try {
            generation++;
            scans = new MouseScanPlan();
            retried.clear();
            blocked.clear();
            if (output != 0) {
                output = 0;
                try { inputs.unregisterInputDeviceListener(this); } catch (RuntimeException ignored) {}
                try { displays.unregisterDisplayListener(this); } catch (RuntimeException ignored) {}
            }
            for (int id : owned.keySet().toArray(new Integer[0])) restore(id, 0);
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    @Override public synchronized void onDisplayRemoved(int id) { if (id == output) release(); }
    @Override public void onDisplayAdded(int id) {}
    @Override public synchronized void onDisplayChanged(int id) {
        if (id == output && output > 0 && !validOutput()) release();
    }

    @Override public synchronized void onInputDeviceAdded(int id) {
        if (output == 0) return;
        log(id, output, "added");
        retried.remove(id);
        blocked.remove(id);
        rescan();
    }

    @Override public synchronized void onInputDeviceRemoved(int id) {
        if (output == 0) return;
        log(id, output, "removed");
        // Do not rebind a stale entry still visible in the inventory after Removed.
        retried.remove(id);
        blocked.add(id);
        MouseBinding binding = owned.get(id);
        if (binding != null && !binding.restoring) restore(id, 0);
        rescan();
    }

    @Override public synchronized void onInputDeviceChanged(int id) {
        if (output == 0) return;
        if (owned.containsKey(id)) check(id, false);
        else if (!blocked.contains(id)) scheduleScan();
    }

    // The public device descriptor has no physical port. Use only the bounded EventHub
    // inventory, never retain the dump, and reject ambiguous or truncated records.
    private static MousePorts readPorts() throws Exception {
        IBinder service = (IBinder) Class.forName("android.os.ServiceManager")
                .getMethod("getService", String.class).invoke(null, "input");
        if (service == null) return null;
        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
        try (ParcelFileDescriptor reader = pipe[0]) {
            try (ParcelFileDescriptor writer = pipe[1]) {
                service.dumpAsync(writer.getFileDescriptor(), new String[0]);
            }
            StructPollfd poll = new StructPollfd();
            poll.fd = reader.getFileDescriptor();
            poll.events = (short) OsConstants.POLLIN;
            StructPollfd[] polls = {poll};
            long deadline = SystemClock.uptimeMillis() + 200L;
            byte[] data = new byte[128 * 1024];
            int size = 0;
            while (size < data.length) {
                long wait = deadline - SystemClock.uptimeMillis();
                if (wait <= 0 || Os.poll(polls, (int) wait) <= 0) return null;
                int n = Os.read(poll.fd, data, size, data.length - size);
                if (n <= 0) break;
                size += n;
                if (new String(data, Math.max(0, size - n - 24), Math.min(size, n + 24),
                        StandardCharsets.UTF_8).contains("\nInput Reader State")) break;
            }
            return MousePorts.parse(new String(data, 0, size, StandardCharsets.UTF_8));
        }
    }
}
