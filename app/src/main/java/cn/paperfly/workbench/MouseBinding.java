package cn.paperfly.workbench;

import java.util.Map;

/** One association belongs to a device incarnation, even if its key survives reconnect. */
final class MouseBinding {
    final MouseRouteGuard guard;
    final String descriptor;
    final int output;
    boolean stable, restoring;

    MouseBinding(MouseRouteGuard guard, String descriptor, int output) {
        this.guard = guard;
        this.descriptor = descriptor;
        this.output = output;
    }

    static boolean occupied(Map<Integer, MouseBinding> owned, int id, String descriptor,
                            String key, boolean byDescriptor) {
        if (owned.containsKey(id)) return true;
        for (MouseBinding binding : owned.values()) {
            if (descriptor.equals(binding.descriptor) || (!byDescriptor && !binding.guard.byDescriptor
                    && key.equals(binding.guard.key))) return true;
        }
        return false;
    }

    void restored(Map<Integer, MouseBinding> owned, int id, int attempt, Runnable rescan) {
        if (owned.remove(id, this) && attempt > 0) rescan.run();
    }

    boolean shouldRestore(String currentDescriptor, boolean enabled, int display, boolean deadline) {
        if (restoring) return false;
        if (currentDescriptor == null || !enabled) return stable || deadline;
        if (!descriptor.equals(currentDescriptor)) return true;
        if (display == output) {
            stable = true;
            return false;
        }
        return stable || deadline;
    }
}
