package cn.paperfly.workbench;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class SystemPointerSpeedTest {
    @Test public void clampsBothEndsAndPreservesEachSystemStep() {
        assertEquals(-7, SystemPointerSpeed.clamp(Integer.MIN_VALUE));
        assertEquals(7, SystemPointerSpeed.clamp(Integer.MAX_VALUE));
        for (int i = -7; i <= 7; i++) assertEquals(i, SystemPointerSpeed.clamp(i));
    }

    @Test public void offlineDeniedLegacyAndIgnoredWritesKeepActualValue() {
        for (SystemPointerSpeed.Writer writer : new SystemPointerSpeed.Writer[] {
                null, v -> false, v -> { throw new AbstractMethodError(); },
                v -> { throw new SecurityException(); }, v -> true }) {
            var speed = new SystemPointerSpeed(Runnable::run, Runnable::run, () -> -3, writer);
            speed.request(4, state -> {
                assertEquals(Integer.valueOf(-3), state.value());
                assertEquals(writer != null, state.editable());
                assertNotNull(state.error());
            });
        }
    }

    @Test public void cannotReadDoesNotShowFakeDefault() {
        new SystemPointerSpeed(Runnable::run, Runnable::run,
                () -> { throw new SecurityException(); }, v -> true).request(null, state -> {
            assertNull(state.value());
            assertFalse(state.editable());
            assertNotNull(state.error());
        });
    }

    @Test public void timeoutRollsBackAndAllowsRetryOnSameRow() {
        var actual = new AtomicInteger(-2);
        var attempts = new AtomicInteger();
        var speed = new SystemPointerSpeed(Runnable::run, Runnable::run, actual::get, value -> {
            if (attempts.getAndIncrement() == 0) throw new java.util.concurrent.TimeoutException();
            actual.set(value);
            return true;
        });
        speed.request(5, state -> {
            assertEquals(Integer.valueOf(-2), state.value());
            assertTrue(state.editable());
            assertNotNull(state.error());
        });
        speed.request(5, state -> {
            assertEquals(Integer.valueOf(5), state.value());
            assertTrue(state.editable());
            assertNull(state.error());
        });
    }

    @Test public void dragSkipsSupersededWritesAndStaleReplies() {
        var worker = new ArrayDeque<Runnable>();
        var ui = new ArrayDeque<Runnable>();
        var writes = new ArrayList<Integer>();
        var actual = new AtomicInteger();
        var speed = new SystemPointerSpeed(worker::add, ui::add, actual::get, value -> {
            writes.add(value);
            actual.set(value);
            return true;
        });
        speed.request(null, state -> fail());
        worker.remove().run();
        speed.request(-2, state -> fail());
        speed.request(10, state -> {
            assertEquals(Integer.valueOf(7), state.value());
            assertNull(state.error());
        });
        worker.forEach(Runnable::run);
        ui.forEach(Runnable::run);
        assertEquals(java.util.List.of(7), writes);
    }
}
