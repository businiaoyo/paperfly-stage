package cn.paperfly.workbench.data;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import static org.junit.Assert.*;

public final class WheelPagingPreferencesTest {
    private static final String HONGGUO = "com.phoenix.read";
    private static final String HEMA = "com.dz.hmjc";
    private static final String XINGYA = "com.jz.xydj";
    private static final String DOUYIN = "com.ss.android.ugc.aweme";
    private static final String CHROME = "com.android.chrome";

    @Test public void defaultsEnableShortDramaAndExcludeDouyinAndNormalApps() {
        AtomicReference<String> disk = new AtomicReference<>(null);
        WheelPagingPreferences prefs = new WheelPagingPreferences(disk::get, disk::set);

        assertTrue(prefs.enabled(HONGGUO));
        assertTrue(prefs.enabled("com.phoenix.read.oversea.gp"));
        assertTrue(prefs.enabled(HEMA));
        assertTrue(prefs.enabled(XINGYA));

        assertFalse(prefs.enabled(DOUYIN));
        assertFalse(prefs.enabled("com.ss.android.ugc.aweme.lite"));
        assertFalse(prefs.enabled(CHROME));
        assertFalse(prefs.enabled("com.tencent.mm"));
        assertFalse(prefs.enabled(""));
        assertFalse(prefs.enabled(null));
        assertFalse(prefs.isOverridden(HONGGUO));
        assertFalse(prefs.isOverridden(DOUYIN));
        assertFalse(prefs.set("", true));
        assertFalse(prefs.set(null, true));
        assertNull(disk.get());
    }

    @Test public void overridesPersistSurviveRestartAndResetCleanly() {
        AtomicReference<String> disk = new AtomicReference<>(null);
        WheelPagingPreferences prefs = new WheelPagingPreferences(disk::get, disk::set);

        assertTrue(prefs.set(HONGGUO, false));
        assertTrue(prefs.set("com.custom.drama", true));
        assertTrue(prefs.isOverridden(HONGGUO));
        assertTrue(prefs.isOverridden("com.custom.drama"));

        WheelPagingPreferences reloaded = new WheelPagingPreferences(disk::get, disk::set);
        assertFalse(reloaded.enabled(HONGGUO));
        assertTrue(reloaded.enabled("com.custom.drama"));
        assertTrue(reloaded.enabled(HEMA));
        assertFalse(reloaded.enabled(DOUYIN));

        // Resetting back to default removes redundant entries from disk JSON.
        assertTrue(reloaded.reset(HONGGUO));
        assertTrue(reloaded.enabled(HONGGUO));
        assertFalse(reloaded.isOverridden(HONGGUO));
        assertFalse(disk.get().contains(HONGGUO));

        assertTrue(reloaded.resetAll());
        assertFalse(reloaded.enabled("com.custom.drama"));
        assertTrue(reloaded.enabled(HONGGUO));
        assertFalse(disk.get().contains("com.custom.drama"));
    }

    @Test public void damagedOrFutureSchemaPreservesDiskDataWhileApplyingSessionChanges() {
        String[] badPayloads = {
                "not-json",
                "{\"version\":2,\"apps\":{\"com.example.a\":true}}",
                "{\"version\":1,\"apps\":{\"com.example.a\":true}} trailing",
                "{\"version\":1,\"apps\":{\"com.example.a\":123}}",
                "{\"version\":1,\"apps\":[]}",
                "{\"version\":1}",
                "{\"version\":1,\"apps\":{\"\":true}}"
        };
        for (String payload : badPayloads) {
            AtomicReference<String> disk = new AtomicReference<>(payload);
            WheelPagingPreferences prefs = new WheelPagingPreferences(disk::get, disk::set);
            assertTrue("Should protect payload: " + payload, prefs.isProtectedData());
            assertTrue(prefs.enabled(HONGGUO));
            assertFalse(prefs.enabled(DOUYIN));

            // Session changes work in memory, never overwrite protected disk data.
            assertFalse(prefs.set(HONGGUO, false));
            assertFalse(prefs.enabled(HONGGUO));
            assertFalse(prefs.set("com.custom.app", true));
            assertTrue(prefs.enabled("com.custom.app"));
            assertEquals(payload, disk.get());

            assertFalse(prefs.resetAll());
            assertTrue(prefs.enabled(HONGGUO));
            assertFalse(prefs.enabled("com.custom.app"));
            assertEquals(payload, disk.get());
        }
    }

    @Test public void wrongPreferenceTypeAndWriteFailureStaySafeWithoutLeakingFailedEdits() {
        // ClassCastException from SharedPreferences type mismatch protects data.
        WheelPagingPreferences wrongType = new WheelPagingPreferences(
                () -> { throw new ClassCastException("int cannot be cast to String"); },
                value -> fail("Must not write over wrong-type key"));
        assertTrue(wrongType.isProtectedData());
        assertTrue(wrongType.enabled(HONGGUO));
        assertFalse(wrongType.set(HONGGUO, false));
        assertFalse(wrongType.enabled(HONGGUO));

        // Transient write failure keeps session state without polluting subsequent persisted writes.
        AtomicReference<String> disk = new AtomicReference<>(null);
        boolean[] failWrite = { false };
        WheelPagingPreferences flaky = new WheelPagingPreferences(disk::get, value -> {
            if (failWrite[0]) throw new RuntimeException("disk full");
            disk.set(value);
        });
        assertTrue(flaky.set("com.first.app", true));
        failWrite[0] = true;
        assertFalse(flaky.set("com.failed.app", true));
        assertTrue(flaky.enabled("com.failed.app"));
        failWrite[0] = false;
        assertTrue(flaky.set("com.third.app", true));
        assertTrue(disk.get().contains("com.first.app"));
        assertTrue(disk.get().contains("com.third.app"));
        assertFalse("Failed edit must not leak into later save", disk.get().contains("com.failed.app"));
    }

    @Test public void deferredPreloadReturnsFalseUntilLoadedAndMergesEditsWithoutUiThreadDiskRead() {
        AtomicReference<String> disk = new AtomicReference<>(
                "{\"version\":1,\"apps\":{\"com.phoenix.read\":false,\"com.existing.app\":true}}");
        AtomicInteger readCount = new AtomicInteger();
        AtomicInteger writeCount = new AtomicInteger();
        Queue<Runnable> ioQueue = new ArrayDeque<>();

        WheelPagingPreferences prefs = new WheelPagingPreferences(
                () -> {
                    readCount.incrementAndGet();
                    return disk.get();
                },
                value -> {
                    writeCount.incrementAndGet();
                    disk.set(value);
                },
                false,
                ioQueue::add);

        prefs.preload(null);
        assertFalse(prefs.isLoaded());
        assertEquals("Preload must not read disk synchronously", 0, readCount.get());

        // Before preload finishes, default-enabled short drama apps conservatively pass through (false).
        assertFalse(prefs.enabled(HONGGUO));
        assertFalse(prefs.enabled(HEMA));
        assertFalse(prefs.enabled("com.existing.app"));
        assertFalse(prefs.isOverridden(HONGGUO));

        // Toggling on UI thread before load finishes must take effect in memory without reading disk.
        assertTrue(prefs.set("com.new.drama", true));
        assertTrue(prefs.set(HEMA, false));
        assertEquals("UI set() must not read disk synchronously", 0, readCount.get());
        assertEquals("UI set() must not write disk synchronously", 0, writeCount.get());
        assertTrue(prefs.enabled("com.new.drama"));
        assertFalse(prefs.enabled(HEMA));

        // Run background serial tasks: preload + merged async save.
        while (!ioQueue.isEmpty()) {
            ioQueue.poll().run();
        }
        assertTrue(prefs.isLoaded());
        assertEquals(1, readCount.get());
        assertEquals(1, writeCount.get());

        // Existing disk entries are preserved and merged with edits made during cold start.
        assertFalse(prefs.enabled(HONGGUO));
        assertTrue(prefs.enabled("com.existing.app"));
        assertTrue(prefs.enabled("com.new.drama"));
        assertFalse(prefs.enabled(HEMA));
        assertTrue(prefs.enabled(XINGYA));

        // Reloading from disk confirms all merged overrides were persisted cleanly.
        WheelPagingPreferences reloaded = new WheelPagingPreferences(disk::get, disk::set);
        assertFalse(reloaded.enabled(HONGGUO));
        assertTrue(reloaded.enabled("com.existing.app"));
        assertTrue(reloaded.enabled("com.new.drama"));
        assertFalse(reloaded.enabled(HEMA));
        assertTrue(reloaded.enabled(XINGYA));
    }

    @Test public void deferredEditAgainstDamagedDiskPreservesDiskPayloadAndAppliesInSession() {
        String damaged = "{\"version\":2,\"apps\":{\"com.future.app\":true}}";
        AtomicReference<String> disk = new AtomicReference<>(damaged);
        Queue<Runnable> ioQueue = new ArrayDeque<>();

        WheelPagingPreferences prefs = new WheelPagingPreferences(
                disk::get,
                value -> fail("Must not overwrite protected disk payload"),
                false,
                ioQueue::add);

        assertTrue(prefs.set("com.session.only", true));
        assertTrue(prefs.enabled("com.session.only"));
        while (!ioQueue.isEmpty()) {
            ioQueue.poll().run();
        }

        assertTrue(prefs.isLoaded());
        assertTrue(prefs.isProtectedData());
        assertEquals(damaged, disk.get());
        assertTrue(prefs.enabled("com.session.only"));
        assertTrue(prefs.enabled(HONGGUO));
        assertFalse(prefs.set(HONGGUO, false));
        assertFalse(prefs.enabled(HONGGUO));
    }
}
