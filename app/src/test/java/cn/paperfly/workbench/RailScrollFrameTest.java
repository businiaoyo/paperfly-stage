package cn.paperfly.workbench;

import cn.paperfly.workbench.model.WorkspaceStyle;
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

    @Test public void staleFrameCallbackAfterPrimarySwapDoesNotJumpBack() {
        float[] railOffset = {40f};
        RailScrollFrame frame = new RailScrollFrame(frames::add, frames::remove,
                next -> { railOffset[0] = next; commits.add(next); });

        // Last MOVE is queued, next display frame has not run yet.
        frame.move(180f);
        Runnable stale = frames.remove();

        // Primary swap triggers arrange(true), consuming pending and clamping for the new layout.
        railOffset[0] = Math.min(120f, frame.takeOr(railOffset[0]));
        assertEquals(120f, railOffset[0], 0f);

        // Stale already-dequeued callback running after the new layout must not jump back.
        stale.run();
        assertEquals(120f, railOffset[0], 0f);
        assertTrue(commits.isEmpty());
    }

    @Test public void staleFrameCallbackAfterSplitDetachOrWorkspaceResetDoesNotJumpBack() {
        float[] railOffset = {90f};
        RailScrollFrame frame = new RailScrollFrame(frames::add, frames::remove,
                next -> { railOffset[0] = next; commits.add(next); });

        // Last MOVE is queued, next display frame has not run yet.
        frame.move(210f);
        Runnable stale = frames.remove();

        // Split detach or workspace replacement cancels pending work and resets offset to 0.
        frame.cancel();
        railOffset[0] = 0f;
        railOffset[0] = frame.takeOr(railOffset[0]);
        assertEquals(0f, railOffset[0], 0f);

        // Stale callback executing after the reset layout must not restore the old offset.
        stale.run();
        assertEquals(0f, railOffset[0], 0f);
        assertTrue(commits.isEmpty());
    }

    @Test public void reversingBackToOriginCancelsPendingWhenStationaryButKeepsActiveCommit() {
        StageLayout layout = new StageLayout(1920, 1080, 2f, false, 9, WorkspaceStyle.DEFAULT);
        float[] railOffset = {80f};
        boolean[] animating = {false};
        long[] lastFrameNanos = {0L};
        boolean[] layoutDirty = {false};
        boolean[] resizing = {false};
        RailScrollFrame frame = new RailScrollFrame(frames::add, frames::remove, next -> {
            railOffset[0] = next;
            animating[0] = false;
            lastFrameNanos[0] = 0L;
            commits.add(next);
        });
        java.util.function.Consumer<Float> scrollVerticalRailTo = target -> {
            float next = layout.clampOffset(target);
            if (next == railOffset[0] && !animating[0] && lastFrameNanos[0] == 0L
                    && !layoutDirty[0] && !resizing[0]) {
                frame.cancel();
                return;
            }
            frame.move(next);
        };

        // Stationary reversal back to the committed offset drops the pending frame completely.
        scrollVerticalRailTo.accept(140f);
        assertEquals(1, frames.size());
        scrollVerticalRailTo.accept(80f);
        assertTrue(frames.isEmpty());
        assertTrue(commits.isEmpty());

        // Non-stationary flags preserve the take-over commit even when target == railOffset.
        for (int state = 0; state < 4; state++) {
            commits.clear();
            animating[0] = state == 0;
            lastFrameNanos[0] = state == 1 ? 123L : 0L;
            layoutDirty[0] = state == 2;
            resizing[0] = state == 3;
            scrollVerticalRailTo.accept(80f);
            assertEquals(1, frames.size());
            frames.remove().run();
            assertEquals(List.of(80f), commits);
            layoutDirty[0] = false;
            resizing[0] = false;
        }
    }
}
