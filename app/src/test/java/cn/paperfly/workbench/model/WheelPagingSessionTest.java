package cn.paperfly.workbench.model;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class WheelPagingSessionTest {
    private record Event(String target, String action, float x, float y, long downTime, long eventTime) {}

    private static final class Trace implements WheelPagingSession.Sink<String> {
        final List<Event> events = new ArrayList<>();
        final List<Integer> finishedDisplays = new ArrayList<>();
        final List<Boolean> finishedRestoreFocus = new ArrayList<>();
        int displayForDown = 11;
        boolean failMove;
        boolean stepScheduled;
        long lastScheduledDelay = -1L;
        int clearCalls;

        @Override public int onDown(String target, float x, float y, long downTimeMs) {
            if (displayForDown <= 0) return -1;
            events.add(new Event(target, "D", x, y, downTimeMs, downTimeMs));
            return displayForDown;
        }

        @Override public boolean onMove(String target, float x, float y, long downTimeMs, long eventTimeMs) {
            events.add(new Event(target, "M", x, y, downTimeMs, eventTimeMs));
            return !failMove;
        }

        @Override public void onUp(String target, float x, float y, long downTimeMs, long eventTimeMs) {
            events.add(new Event(target, "U", x, y, downTimeMs, eventTimeMs));
        }

        @Override public void onCancel(String target, float x, float y, long downTimeMs, long eventTimeMs) {
            events.add(new Event(target, "C", x, y, downTimeMs, eventTimeMs));
        }

        @Override public void scheduleStep(long delayMs) {
            stepScheduled = true;
            lastScheduledDelay = delayMs;
        }

        @Override public void clearScheduledSteps() {
            stepScheduled = false;
            clearCalls++;
        }

        @Override public void onFinished(int touchedDisplay, boolean restoreFocus) {
            finishedDisplays.add(touchedDisplay);
            finishedRestoreFocus.add(restoreFocus);
        }

        String actions() {
            StringBuilder sb = new StringBuilder();
            for (Event e : events) sb.append(e.action);
            return sb.toString();
        }
    }

    private long runFullSwipe(WheelPagingSession<String> session, Trace trace, long startTimeMs) {
        long now = startTimeMs;
        int guard = 0;
        while (trace.stepScheduled) {
            assertTrue("Infinite loop in swipe steps", ++guard < 32);
            now += trace.lastScheduledDelay;
            trace.stepScheduled = false;
            session.onStep(now, true);
        }
        return now;
    }

    @Test public void downwardWheelSwipesUpwardWithStrictlyIncreasingTimestampsAndSafeCoords() {
        Trace trace = new Trace();
        WheelPagingSession<String> session = new WheelPagingSession<>(trace);

        assertTrue(session.onWheel("drama", 980f, 0, 100, 1000, 2100, 0f, -1f, false, 1000L));
        assertTrue(session.isActive());
        long end = runFullSwipe(session, trace, 1000L);
        assertFalse(session.isActive());

        // Expect DOWN + 6 MOVEs + UP
        assertEquals("DMMMMMMU", trace.actions());
        assertEquals(1000L + WheelPagingPolicy.totalDurationMs(), end);
        assertEquals(List.of(11), trace.finishedDisplays);
        assertEquals(List.of(true), trace.finishedRestoreFocus);

        Event first = trace.events.get(0);
        Event last = trace.events.get(trace.events.size() - 1);
        assertEquals(700f, first.x, 0.01f); // Clamped from 980f into 70% right safe edge
        assertTrue("Downward wheel must swipe upward (endY < startY)", last.y < first.y);
        for (int i = 0; i < trace.events.size(); i++) {
            Event e = trace.events.get(i);
            assertEquals(first.downTime, e.downTime);
            assertEquals(first.x, e.x, 0.01f);
            assertTrue(e.y > 100f && e.y < 2100f);
            if (i > 0) {
                Event prev = trace.events.get(i - 1);
                assertTrue("Timestamps must strictly increase", e.eventTime > prev.eventTime);
                if (!e.action.equals("U")) {
                    assertTrue("Upward swipe Y must monotonically decrease", e.y < prev.y);
                } else {
                    assertEquals(prev.y, e.y, 0.01f);
                }
            }
        }
    }

    @Test public void upwardWheelSwipesDownward() {
        Trace trace = new Trace();
        WheelPagingSession<String> session = new WheelPagingSession<>(trace);

        assertTrue(session.onWheel("drama", 20f, 0, 0, 1000, 2000, 0f, 1f, false, 500L));
        runFullSwipe(session, trace, 500L);

        assertEquals("DMMMMMMU", trace.actions());
        Event first = trace.events.get(0);
        Event last = trace.events.get(trace.events.size() - 1);
        assertEquals(300f, first.x, 0.01f); // Clamped from 20f into 30% left safe edge
        assertTrue("Upward wheel must swipe downward (endY > startY)", last.y > first.y);
    }

    @Test public void sameDirectionTicksAreThrottledDuringSwipeAndCooldownThenAcceptedAfterCooldown() {
        Trace trace = new Trace();
        WheelPagingSession<String> session = new WheelPagingSession<>(trace);

        assertTrue(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, -1f, false, 1000L));
        // Duplicate same-direction tick while swipe is active is consumed without starting a second DOWN.
        assertTrue(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, -1f, false, 1020L));
        assertEquals("D", trace.actions());

        long completedAt = runFullSwipe(session, trace, 1000L);
        assertEquals("DMMMMMMU", trace.actions());

        // Same-direction ticks during cooldown are consumed & ignored (never leak raw wheel).
        assertTrue(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, -1f, false, completedAt + 50L));
        assertTrue(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, -1f, false,
                completedAt + WheelPagingPolicy.COOLDOWN_MS - 1L));
        assertEquals("DMMMMMMU", trace.actions());

        // Once cooldown elapses, the next same-direction tick starts a fresh swipe immediately.
        assertTrue(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, -1f, false,
                completedAt + WheelPagingPolicy.COOLDOWN_MS));
        assertEquals("DMMMMMMUD", trace.actions());
        assertTrue(session.isActive());
    }

    @Test public void oppositeDirectionRespondsImmediatelyDuringSwipeAndDuringCooldown() {
        Trace trace = new Trace();
        WheelPagingSession<String> session = new WheelPagingSession<>(trace);

        // Start downward wheel (next episode), run 2 MOVE steps, then immediately reverse upward.
        assertTrue(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, -1f, false, 1000L));
        trace.stepScheduled = false;
        session.onStep(1016L, true);
        trace.stepScheduled = false;
        session.onStep(1032L, true);
        assertEquals("DMM", trace.actions());

        assertTrue(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, 1f, false, 1032L));
        assertEquals("DMMCD", trace.actions());
        // Timestamps remain strictly increasing even across immediate CANCEL -> DOWN at same wall ms.
        Event cancelEvt = trace.events.get(3);
        Event newDown = trace.events.get(4);
        assertTrue(newDown.downTime > cancelEvt.eventTime);
        assertEquals(List.of(false), trace.finishedRestoreFocus); // Same target: no redundant focus restore

        long completedAt = runFullSwipe(session, trace, newDown.downTime);
        assertEquals("DMMCDMMMMMMU", trace.actions());

        // Immediately reverse again during cooldown (before COOLDOWN_MS elapsed).
        assertTrue(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, -1f, false, completedAt + 10L));
        assertEquals("DMMCDMMMMMMUD", trace.actions());
    }

    @Test public void interruptionInvalidationAndFailedMoveEmitCancelAndClearCallbacks() {
        Trace trace = new Trace();
        WheelPagingSession<String> session = new WheelPagingSession<>(trace);

        // 1. Target invalidated (resize/hide/display change) mid-swipe
        assertTrue(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, -1f, false, 1000L));
        trace.stepScheduled = false;
        session.onStep(1016L, false);
        assertEquals("DC", trace.actions());
        assertFalse(session.isActive());
        assertFalse(trace.stepScheduled);

        // 2. Real touch / lifecycle cancellation
        assertTrue(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, -1f, false, 2000L));
        session.cancel(2010L, false);
        assertEquals("DCDC", trace.actions());
        assertFalse(session.isActive());
        assertFalse(trace.stepScheduled);
        assertEquals(Boolean.FALSE, trace.finishedRestoreFocus.get(trace.finishedRestoreFocus.size() - 1));

        // 3. Target-specific cancellation ignores unrelated targets
        assertTrue(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, -1f, false, 3000L));
        session.cancelTarget("other", 3005L, true);
        assertTrue(session.isActive());
        session.cancelTarget("drama", 3010L, true);
        assertFalse(session.isActive());
        assertEquals("DCDCDC", trace.actions());

        // 4. Failed MOVE cancels immediately without leaving pressed state
        trace.failMove = true;
        assertTrue(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, -1f, false, 4000L));
        trace.stepScheduled = false;
        session.onStep(4016L, true);
        assertEquals("DCDCDCDMC", trace.actions());
        assertFalse(session.isActive());
        assertFalse(trace.stepScheduled);
    }

    @Test public void modifiersHorizontalZeroTinyBoundsAndFailedDownPassThrough() {
        Trace trace = new Trace();
        WheelPagingSession<String> session = new WheelPagingSession<>(trace);

        assertFalse(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, -1f, true, 100L));
        assertFalse(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 2f, -1f, false, 100L));
        assertFalse(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, 0f, false, 100L));
        assertFalse(session.onWheel("drama", 5f, 0, 0, 10, 40, 0f, -1f, false, 100L));
        assertFalse(session.onWheel(null, 500f, 0, 0, 1000, 2000, 0f, -1f, false, 100L));

        trace.displayForDown = -1;
        assertFalse(session.onWheel("drama", 500f, 0, 0, 1000, 2000, 0f, -1f, false, 100L));
        assertEquals("", trace.actions());
        assertFalse(session.isActive());
        assertFalse(trace.stepScheduled);
    }

    @Test public void switchingWindowMidSwipeCancelsOldWindowAndStartsNewWindow() {
        Trace trace = new Trace();
        WheelPagingSession<String> session = new WheelPagingSession<>(trace);

        trace.displayForDown = 11;
        assertTrue(session.onWheel("dramaA", 500f, 0, 0, 1000, 2000, 0f, -1f, false, 1000L));
        trace.displayForDown = 22;
        assertTrue(session.onWheel("dramaB", 500f, 0, 0, 1000, 2000, 0f, -1f, false, 1020L));

        assertEquals("DCD", trace.actions());
        assertEquals("dramaA", trace.events.get(0).target);
        assertEquals("dramaA", trace.events.get(1).target);
        assertEquals("dramaB", trace.events.get(2).target);
        assertEquals(List.of(11), trace.finishedDisplays);
        assertEquals(List.of(true), trace.finishedRestoreFocus);
    }
}
