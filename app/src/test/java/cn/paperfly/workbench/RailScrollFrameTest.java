package cn.paperfly.workbench;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RailScrollFrameTest {
    private final ArrayDeque<Runnable> frames = new ArrayDeque<>();
    private final List<Float> commits = new ArrayList<>();
    private final RailScrollFrame scroll = new RailScrollFrame(frames::add, frames::remove, commits::add);

    @Test public void eachFrameUsesOnlyTheLatestMoveIncludingReversals() {
        scroll.move(14);
        scroll.move(77);
        scroll.move(31);
        assertTrue(commits.isEmpty());
        assertEquals(1, frames.size());
        frames.remove().run();
        assertEquals(List.of(31f), commits);
        scroll.move(8);
        frames.remove().run();
        assertEquals(List.of(31f, 8f), commits);
        assertTrue(frames.isEmpty());
    }

    @Test public void endBeforeFrameFlushesLastMoveNotLiftCoordinates() {
        RailGesture gesture = new RailGesture(8);
        gesture.begin(100, 300, 0);
        gesture.move(100, 260, 10, true, false);
        scroll.move(50 - gesture.dragDy());
        gesture.sample(100, 250, 14);
        gesture.move(100, 220, 20, true, false);
        scroll.move(50 - gesture.dragDy());
        gesture.move(100, 235, 22, true, false);
        assertTrue(scroll.flush());
        assertFalse(scroll.flush());
        assertTrue(frames.isEmpty());
        assertEquals(List.of(122f), commits);
    }

    @Test public void callbackAlreadyDequeuedCannotConsumeANewGesture() {
        scroll.move(42);
        Runnable stale = frames.remove();
        scroll.flush();
        scroll.move(16);
        stale.run();
        assertEquals(List.of(42f), commits);
        frames.remove().run();
        scroll.flush();
        assertEquals(List.of(42f, 16f), commits);
    }

    @Test public void anotherLayoutConsumesThePositionOnceWithoutSchedulingAnExtraLayout() {
        scroll.move(12);
        scroll.move(38);
        assertEquals(38f, scroll.takeOr(0), 0f);
        assertEquals(6f, scroll.takeOr(6), 0f);
        assertTrue(frames.isEmpty());
        scroll.flush();
        assertTrue(commits.isEmpty());
    }

    @Test public void teardownDropsQueuedAndAlreadyDequeuedWork() {
        scroll.move(80);
        scroll.cancel();
        assertTrue(frames.isEmpty());
        scroll.move(60);
        Runnable stale = frames.remove();
        scroll.cancel();
        stale.run();
        scroll.flush();
        assertTrue(commits.isEmpty());
    }
}
