package cn.paperfly.workbench;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public final class MouseReconnectTest {
    private final Map<Integer, MouseBinding> owned = new HashMap<>();
    private final MouseBinding old = new MouseBinding(null, "mouse", 4);
    private int scans;

    @Test public void addedBeforeRemovedWaitsForOldKeyAndLateRemovalCannotDropReplacement() {
        owned.put(16, old);
        assertTrue(MouseBinding.occupied(owned, 17, "mouse", "mouse", true));
        old.restored(owned, 16, 0, () -> scans++);
        assertFalse(MouseBinding.occupied(owned, 17, "mouse", "mouse", true));
        MouseBinding replacement = new MouseBinding(null, "mouse", 4);
        owned.put(17, replacement);
        old.restored(owned, 16, 1, () -> scans++);
        assertSame(replacement, owned.get(17));
        assertEquals(0, scans);
    }

    @Test public void removedBeforeAddedRescansExactlyOnceWhenRetryFreesKey() {
        owned.put(16, old);
        old.restoring = true;
        assertTrue(MouseBinding.occupied(owned, 17, "mouse", "mouse", true));
        Runnable scan = () -> {
            assertFalse(MouseBinding.occupied(owned, 17, "mouse", "mouse", true));
            scans++;
        };
        old.restored(owned, 16, 2, scan);
        old.restored(owned, 16, 3, scan);
        assertEquals(1, scans);
    }

    @Test public void changedWaitsForConfirmationButStableLossIsImmediate() {
        assertFalse(old.shouldRestore("mouse", true, -1, false));
        assertFalse(old.shouldRestore(null, false, -1, false));
        assertFalse(old.shouldRestore("mouse", true, 4, false));
        assertTrue(old.stable);
        assertTrue(old.shouldRestore("mouse", true, -1, false));
        assertTrue(old.shouldRestore(null, false, -1, false));
    }

    @Test public void deadlineOrReusedDeviceIdEndsTransition() {
        assertTrue(old.shouldRestore("mouse", true, -1, true));
        assertTrue(old.shouldRestore("other", true, 4, false));
        old.restoring = true;
        assertFalse(old.shouldRestore("mouse", true, -1, true));
    }

    @Test public void scanBurstCoalescesWorkerAndExpiresAfterThreeSteps() {
        MouseScanPlan plan = new MouseScanPlan();
        assertTrue(plan.request());
        assertFalse(plan.request());
        assertFalse(plan.request());
        assertTrue(plan.finish());
        assertTrue(plan.request());
        assertFalse(plan.finish());
        assertTrue(plan.restart());
        assertFalse(plan.restart());
        assertEquals(100, plan.delay());
        assertTrue(plan.advance());
        assertEquals(250, plan.delay());
        assertTrue(plan.advance());
        assertEquals(650, plan.delay());
        assertFalse(plan.advance());
        assertTrue(plan.restart());
    }
}
