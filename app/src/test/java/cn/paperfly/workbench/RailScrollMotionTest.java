package cn.paperfly.workbench;

import cn.paperfly.workbench.model.WorkspaceStyle;
import java.util.ArrayDeque;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RailScrollMotionTest {
    private static final long UP = 9_000_000_000L;

    private static RailScrollMotion drag(float start, float max, float dy, float density) {
        RailScrollMotion m = new RailScrollMotion();
        m.begin(start, max, density, 0);
        m.drag(dy);
        return m;
    }

    @Test public void sameTimeSameTravelAcrossFrameRatesAndDensities() {
        for (float scale : new float[]{1f, 1.25f, 3f}) {
            for (int hz : new int[]{60, 90, 120, 165}) {
                RailScrollMotion m = drag(0, 2000 * scale, -80 * scale, scale);
                assertTrue(m.release(-1200 * scale, UP));
                assertEquals(80 * scale, m.offset(), 0);
                float previous = 80, step = Float.MAX_VALUE;
                for (int frame = 1; frame <= hz; ++frame) {
                    m.step(UP + Math.round(frame * 1e9 / hz));
                    float position = m.offset() / scale;
                    assertTrue(position >= previous && position - previous <= step + .001f);
                    assertEquals(0, m.shift(), 0);
                    step = position - previous;
                    previous = position;
                    if (frame == hz / 5) assertEquals(231.71f, position, .02f);
                }
                assertFalse(m.running());
                assertEquals(316.4f, previous, .01f);
            }
        }
    }

    @Test public void fasterFlickGoesFurtherButSpeedIsCapped() {
        float last = 0;
        for (int speed : new int[]{400, 1200, 4500, 50000}) {
            RailScrollMotion m = drag(0, 5000, -60, 1);
            assertTrue(m.release(-speed, UP));
            m.step(UP + 100_000_000);
            if (speed == 50000) assertEquals(last, m.offset(), 0);
            else assertTrue(m.offset() > last);
            last = m.offset();
        }
    }

    @Test public void shortAndEmptyRailsAndSlowReleasesStayStill() {
        for (float max : new float[]{0, .5f}) {
            RailScrollMotion m = drag(0, max, -300, 1);
            assertEquals(0, m.offset(), 0);
            assertEquals(0, m.shift(), 0);
            assertFalse(m.release(-4000, UP));
        }
        RailScrollMotion m = drag(170, 600, 45, 2);
        assertFalse(m.release(160, UP));
        assertEquals(125, m.offset(), 0);
    }

    @Test public void beginDropsReboundOnShortRailOrAwayFromPulledEdge() {
        for (int sign : new int[]{-1, 1}) {
            for (float max : new float[]{0, .5f, 600}) {
                RailScrollMotion m = drag(sign > 0 ? 0 : 600, 600, sign * 80, 1);
                assertTrue(m.release(0, UP));
                assertTrue(sign * m.shift() > 0);
                float current = max <= .5f ? (sign > 0 ? 0 : max) : 300;
                m.begin(current, max, 1, UP + 10_000_000);
                assertEquals(0, m.shift(), 0);
                assertFalse(m.browsing());
            }
        }
    }

    @Test public void bothEdgesResistThenReturnExactlyWithoutAddingRange() {
        for (int sign : new int[]{-1, 1}) {
            float edge = sign < 0 ? 0 : 600;
            RailScrollMotion m = drag(edge, 600, -sign * 40, 2);
            float first = Math.abs(m.shift());
            assertTrue(first > 0 && first < 40);
            m.drag(-sign * 80);
            assertTrue(Math.abs(m.shift()) > first && Math.abs(m.shift()) < 2 * first);
            m.drag(-sign * 5000);
            assertTrue(m.shift() * sign < 0 && Math.abs(m.shift()) <= 64);
            assertEquals(edge, m.offset(), 0);
            assertTrue(m.release(-sign * 1500, UP));
            float distance = Math.abs(m.shift());
            for (int i = 1; i <= 60; ++i) {
                m.step(UP + i * 10_000_000L);
                assertEquals(edge, m.offset(), 0);
                assertTrue(Math.abs(m.shift()) <= distance && m.shift() * sign <= 0);
                distance = Math.abs(m.shift());
            }
            assertFalse(m.running());
            assertEquals(0, m.shift(), 0);
        }
    }

    @Test public void reverseFromHeavyPullDoesNotHaveToRetraceHiddenTravel() {
        RailScrollMotion m = drag(0, 600, 1000, 1);
        float y = m.shift();
        m.drag(995);
        assertTrue(m.shift() < y);
        m.drag(940);
        assertEquals(60 - y, m.offset(), .001f);
        assertEquals(0, m.shift(), 0);
    }

    @Test public void impactAndReturnAreIndependentOfSkippedFrames() {
        for (int sign : new int[]{-1, 1}) {
            for (int hz : new int[]{60, 90, 120, 165}) {
                float edge = sign < 0 ? 0 : 800;
                RailScrollMotion m = drag(400, 800, -sign * 300, 1);
                assertTrue(m.release(-sign * 3200, UP));
                for (int i = 1; i <= hz; ++i) {
                    m.step(UP + Math.round(i * 1e9 / hz));
                    assertTrue(m.offset() >= 0 && m.offset() <= 800);
                    assertTrue(Math.abs(m.shift()) <= 32);
                    if (m.shift() != 0) assertEquals(edge, m.offset(), 0);
                    if (i == hz / 15) {
                        RailScrollMotion skipped = drag(400, 800, -sign * 300, 1);
                        skipped.release(-sign * 3200, UP);
                        skipped.step(UP + 66_666_667);
                        assertEquals(skipped.shift(), m.shift(), .001f);
                        assertTrue(m.shift() * sign < 0);
                    }
                }
                assertEquals(edge, m.offset(), 0);
                assertEquals(0, m.shift(), 0);
                assertFalse(m.running());
            }
        }
    }

    @Test public void grabFreezesLastPresentedPositionAndNextTapIsOrdinary() {
        RailScrollMotion m = drag(0, 900, -50, 1);
        m.release(-1800, UP);
        m.step(UP + 100_000_000);
        float frozen = m.offset();
        m.begin(frozen, 900, 1, UP + 100_000_000);
        assertTrue(m.browsing());
        assertFalse(m.running());
        m.step(UP + 160_000_000);
        assertEquals(frozen, m.offset(), 0);
        assertFalse(m.release(-4000, UP + 180_000_000));
        m.begin(frozen, 900, 1, UP + 190_000_000);
        assertFalse(m.browsing());
    }

    @Test public void catchThresholdIncludesEqualityAndClampsEarlyDownToReleaseTime() {
        for (int speed : new int[]{259, 260, 261}) {
            for (long down : new long[]{UP - 10_000_000, UP}) {
                RailScrollMotion m = drag(0, 900, -50, 2);
                assertTrue(m.release(-speed * 2, UP));
                m.begin(m.offset(), 900, 2, down);
                assertEquals(speed >= 260, m.browsing());
            }
        }
    }

    @Test public void slowTailAcceptsTapEvenWhenLastFrameWasFast() {
        for (float scale : new float[]{1f, 3f}) {
            RailScrollMotion m = drag(0, 900 * scale, -50 * scale, scale);
            assertTrue(m.release(-1800 * scale, UP));
            m.step(UP + 100_000_000);
            float presented = m.offset();
            // 1800 * exp(-5 * .4) = 244 dp/s, still well above the 18 dp/s stop.
            m.begin(presented, 900 * scale, scale, UP + 400_000_000);
            assertFalse(m.browsing());
            assertFalse(m.running());
            assertEquals(presented, m.offset(), 0);
        }
    }

    @Test public void eitherEdgeAcceptsTapAtImpactAndDuringRebound() {
        for (int sign : new int[]{-1, 1}) {
            for (long elapsed : new long[]{0, 100_000, 60_000_000}) {
                RailScrollMotion m = drag(400, 800, sign * 400, 1);
                assertTrue(m.release(sign * 2000, UP));
                m.step(UP + elapsed);
                assertTrue(m.running());
                float pose = m.shift();
                if (elapsed > 0) assertTrue(sign * pose > 0);
                m.begin(m.offset(), 800, 1, UP + elapsed);
                assertFalse(m.browsing());
                assertEquals(pose, m.shift(), 0);
                m.cancel();
                assertEquals(0, m.shift(), 0);
            }
        }
    }

    @Test public void impactOnlySettlesBelowHalfPixelAfterPeak() {
        RailScrollMotion m = drag(400, 800, 400, 1);
        assertTrue(m.release(2000, UP));
        m.step(UP + 100_000);
        assertTrue(m.shift() > 0 && m.shift() < .5f);
        assertTrue(m.running());
        m.step(UP + 35_000_000);
        assertTrue(m.shift() > 20);
        m.step(UP + 250_000_000);
        assertFalse(m.running());
        assertEquals(0, m.shift(), 0);
    }

    @Test public void untargetedLiftResumesHeldPullAndSettlesEarly() {
        RailScrollMotion m = drag(0, 900, 130, 1);
        assertTrue(m.release(0, UP));
        m.step(UP + 50_000_000);
        float pose = m.shift();
        m.begin(0, 900, 1, UP + 50_000_000);
        assertFalse(m.browsing());
        assertTrue(m.release(0, UP + 100_000_000));
        assertEquals(pose, m.shift(), 0);
        m.step(UP + 300_000_000);
        assertFalse(m.running());
        assertEquals(0, m.shift(), 0);
    }

    @Test public void regrabCanContinueInReverseWithoutCarryingVelocity() {
        RailScrollMotion m = drag(0, 900, -180, 1);
        m.release(-2200, UP);
        m.step(UP + 100_000_000);
        float frozen = m.offset();
        m.begin(frozen, 900, 1, UP + 100_000_000);
        m.drag(50);
        assertEquals(frozen - 50, m.offset(), .001f);
        assertTrue(m.release(800, UP + 200_000_000));
        m.step(UP + 250_000_000);
        assertTrue(m.offset() < frozen - 50);
    }

    @Test public void grabbingBouncePreservesPoseAndCancelClearsAllMotion() {
        RailScrollMotion m = drag(0, 900, 130, 1);
        m.release(0, UP);
        m.step(UP + 50_000_000);
        float shift = m.shift();
        assertTrue(shift > 0);
        m.begin(0, 900, 1, UP + 50_000_000);
        m.drag(0);
        assertEquals(shift, m.shift(), .001f);
        assertTrue(m.release(0, UP + 100_000_000));
        m.cancel();
        m.step(UP + 150_000_000);
        assertFalse(m.running());
        assertFalse(m.browsing());
        assertEquals(0, m.shift(), 0);
        assertEquals(0, m.offset(), 0);
    }

    @Test public void sparseLiftKeepsDirectionWithoutRevivingAStoppedDrag() {
        RailGesture g = new RailGesture(10);
        g.begin(120, 700, 0);
        g.move(120, 590, 110, true, false);
        g.move(120, 563, 137, true, false);
        // A delayed UP 18 px further along the same path; do not move the release anchor.
        assertEquals(-240, g.releaseVelocityY(212, 545), .01f);
        assertEquals(-127, g.dragDy(), 0);
        assertEquals(0, g.releaseVelocityY(212, 563), 0);
        assertEquals(0, g.releaseVelocityY(212, 575), 0);
        assertEquals(0, g.releaseVelocityY(251, 500), 0);
        assertEquals(-1000, g.releaseVelocityY(148, 608), .01f);
    }

    @Test public void rapidRegrabAtTheLastEdgeDoesNotInventTravel() {
        RailScrollMotion m = drag(40, 529.2803f, -710, 1.25f);
        assertTrue(m.release(-800, UP));
        m.step(UP + 65_000_000);
        float held = m.shift();
        m.begin(m.offset(), 529.2803f, 1.25f, UP + 65_000_000);
        m.drag(0);
        assertEquals(held, m.shift(), 0);
        assertTrue(m.release(900, UP + 110_000_000));
        m.step(UP + 780_000_000);
        assertEquals(529.2803f, m.offset(), 0);
        assertEquals(0, m.shift(), 0);
    }

    @Test public void velocityUsesLastMoveHistoryAndExpiresOnHold() {
        RailGesture g = new RailGesture(8);
        g.begin(100, 300, 0);
        g.sample(100, 230, 35);
        g.move(100, 170, 65, true, false);
        assertEquals(-2000, g.releaseVelocityY(75, 170), .01f);
        g.move(100, 200, 80, true, false);
        assertTrue(g.releaseVelocityY(82, 200) > 0);
        assertEquals(0, g.releaseVelocityY(170, 200), 0);
        g.begin(100, 300, 200);
        assertEquals(0, g.releaseVelocityY(201, 300), 0);
    }

    @Test public void cardRemovalMidGestureUpdatesMaxAndReverseDragDoesNotJump() {
        // 1920x1080 density=2: 9 cards -> 8 cards shrinks max from 1190 to 952 px.
        RailScrollMotion m = new RailScrollMotion();
        m.begin(800f, 1190f, 2f, 0);
        m.drag(-142f);
        assertEquals(942f, m.offset(), .001f);

        // Card A finishes exiting and is removed before B is released.
        m.syncBounds(952f);
        assertEquals(942f, m.offset(), .001f);
        assertEquals(0f, m.shift(), 0f);

        // Releasing at -1400 px/s must stop at the new 952 px edge, never 1190 px.
        assertTrue(m.release(-1400f, UP));
        boolean bounced = false;
        for (int i = 1; i <= 120; ++i) {
            m.step(UP + i * 10_000_000L);
            assertTrue("offset exceeded new max: " + m.offset(), m.offset() <= 952f + .001f);
            assertTrue(Math.abs(m.shift()) <= 64f + .001f);
            if (m.shift() < 0f) bounced = true;
        }
        assertTrue(bounced);
        assertFalse(m.running());
        assertEquals(952f, m.offset(), .001f);
        assertEquals(0f, m.shift(), 0f);

        // After settling at 952, gently dragging 8 px in reverse must move directly to 944 without jumping.
        m.begin(m.offset(), 952f, 2f, UP + 1_200_000_000);
        m.drag(8f);
        assertEquals(944f, m.offset(), .001f);
        assertEquals(0f, m.shift(), 0f);

        // Also cover offset already past the shrunken max when a card is removed mid-drag.
        RailScrollMotion clamped = new RailScrollMotion();
        clamped.begin(900f, 1190f, 2f, 0);
        clamped.drag(-150f);
        assertEquals(1050f, clamped.offset(), .001f);
        clamped.syncBounds(952f);
        assertEquals(952f, clamped.offset(), .001f);
        assertEquals(0f, clamped.shift(), 0f);
        // Continuing 8 px in reverse without lifting must step smoothly from 952 to 944.
        clamped.drag(-142f);
        assertEquals(944f, clamped.offset(), .001f);
        assertEquals(0f, clamped.shift(), 0f);

        // Shrinking to a non-scrollable short rail must not launch inertia or bounce on release.
        clamped.syncBounds(0f);
        assertFalse(clamped.release(-1400f, UP + 1_000_000_000L));
        assertEquals(0f, clamped.offset(), 0f);
        assertEquals(0f, clamped.shift(), 0f);
    }

    @Test public void reboundHitTestSyncsVisualShiftAndAvoidsNeighborInGap() {
        StageLayout layout = new StageLayout(1920, 1080, 2f, false, 9, WorkspaceStyle.DEFAULT);
        float pad = Math.min(8f, layout.railGap() * .35f);

        for (float shift : new float[]{40f, -40f}) {
            float offset = shift > 0 ? 0f : layout.clampOffset(Float.MAX_VALUE);
            StageLayout.Bounds card1 = layout.target(1, offset, true);
            StageLayout.Bounds card2 = layout.target(2, offset, true);
            float shiftedGapMidY = ((card1.bottom + shift) + (card2.top + shift)) * .5f;

            // Without shift compensation, this visual gap point falls inside an adjacent unshifted card.
            boolean unshiftedMisHit = RailScrollMotion.hitsVerticalBounds(card1, 0f, shiftedGapMidY, pad)
                    || RailScrollMotion.hitsVerticalBounds(card2, 0f, shiftedGapMidY, pad);
            assertTrue(unshiftedMisHit);

            // With shift synced, tapping/long-pressing/dragging from the gap hits no side card.
            for (int slot = 1; slot < 9; slot++) {
                StageLayout.Bounds b = layout.target(slot, offset, true);
                assertFalse("gap mis-hit slot " + slot + " at shift=" + shift,
                        RailScrollMotion.hitsVerticalBounds(b, shift, shiftedGapMidY, pad));
            }

            // Touching inside a visually shifted card hits that exact card.
            float card1CenterY = (card1.top + card1.bottom) * .5f + shift;
            assertTrue(RailScrollMotion.hitsVerticalBounds(card1, shift, card1CenterY, pad));
            assertFalse(RailScrollMotion.hitsVerticalBounds(card2, shift, card1CenterY, pad));
        }

        // Empty overscroll margin above the first card during top rebound hits no card.
        StageLayout.Bounds first = layout.target(1, 0f, true);
        float aboveFirstY = first.top + 10f;
        assertFalse(RailScrollMotion.hitsVerticalBounds(first, 40f, aboveFirstY, pad));
    }

    @Test public void coalescedFrameMatchesPerMoveMotionIncludingBoundaryReversalAndShiftOnlyRefresh() {
        // Exact boundary pull-and-reverse in one frame: 0 -> 160 px -> 80 px at density 2.
        float max = 952f, density = 2f;
        RailScrollMotion reference = new RailScrollMotion();
        reference.begin(0f, max, density, 0);
        reference.drag(160f);
        reference.drag(80f);
        assertEquals(34.34f, reference.offset(), .01f);
        assertEquals(0f, reference.shift(), 0f);

        // Coalesced pipeline: advance motion on every MOVE, coalesce commits via RailScrollFrame.
        ArrayDeque<Runnable> frames = new ArrayDeque<>();
        RailScrollMotion motion = new RailScrollMotion();
        motion.begin(0f, max, density, 0);
        float[] railOffset = {0f};
        float[] presentedShift = {0f};
        int[] arrangeCalls = {0};
        int[] applyFrameCalls = {0};
        RailScrollFrame frame = new RailScrollFrame(frames::add, frames::remove, offset -> {
            if (offset != railOffset[0]) {
                railOffset[0] = offset;
                arrangeCalls[0]++;
                presentedShift[0] = motion.shift();
                applyFrameCalls[0]++;
            } else if (motion.shift() != presentedShift[0]) {
                presentedShift[0] = motion.shift();
                applyFrameCalls[0]++;
            }
        });
        java.util.function.Consumer<Float> dragMove = dy -> {
            motion.drag(dy);
            float next = motion.offset();
            if (next == railOffset[0] && motion.shift() == presentedShift[0]) {
                frame.cancel();
                return;
            }
            frame.move(next);
        };

        // Frame 1: pull outward to 160 px then reverse to 80 px before display frame ticks.
        dragMove.accept(160f);
        dragMove.accept(80f);
        assertEquals(1, frames.size());
        frames.remove().run();
        assertEquals(1, arrangeCalls[0]);
        assertEquals(1, applyFrameCalls[0]);
        assertEquals(reference.offset(), railOffset[0], .0001f);
        assertEquals(reference.shift(), presentedShift[0], .0001f);

        // Frame 2: return to boundary and pull outward -> offset changes to 0 and shift > 0.
        reference.drag(140f);
        dragMove.accept(140f);
        frames.remove().run();
        assertEquals(0f, railOffset[0], .0001f);
        assertEquals(reference.shift(), presentedShift[0], .0001f);
        assertTrue(presentedShift[0] > 0f);

        // Frame 3: shift-only update while offset remains 0 (must still trigger applyFrame, no arrange).
        int arrangeBeforeShiftOnly = arrangeCalls[0];
        int applyBeforeShiftOnly = applyFrameCalls[0];
        reference.drag(180f);
        reference.drag(220f);
        dragMove.accept(180f);
        dragMove.accept(220f);
        assertEquals(1, frames.size());
        frames.remove().run();
        assertEquals(arrangeBeforeShiftOnly, arrangeCalls[0]);
        assertEquals(applyBeforeShiftOnly + 1, applyFrameCalls[0]);
        assertEquals(0f, railOffset[0], .0001f);
        assertEquals(reference.shift(), presentedShift[0], .0001f);

        // Frame 4: partially relax boundary pull while offset stays 0 -> still triggers applyFrame only.
        reference.drag(200f);
        dragMove.accept(200f);
        assertEquals(1, frames.size());
        frames.remove().run();
        assertEquals(arrangeBeforeShiftOnly, arrangeCalls[0]);
        assertEquals(applyBeforeShiftOnly + 2, applyFrameCalls[0]);
        assertEquals(0f, railOffset[0], .0001f);
        assertEquals(reference.shift(), presentedShift[0], .0001f);
        assertTrue(presentedShift[0] > 0f && presentedShift[0] < 64f);

        // Frame 5: mid-rail same-frame excursion returning to the exact presented offset cancels redraw.
        reference.drag(100f);
        dragMove.accept(100f);
        frames.remove().run();
        assertEquals(reference.offset(), railOffset[0], .0001f);
        assertEquals(0f, presentedShift[0], 0f);
        int arrangeBeforeCancel = arrangeCalls[0];
        int applyBeforeCancel = applyFrameCalls[0];
        reference.drag(60f);
        reference.drag(100f);
        dragMove.accept(60f);
        dragMove.accept(100f);
        assertTrue(frames.isEmpty());
        assertEquals(arrangeBeforeCancel, arrangeCalls[0]);
        assertEquals(applyBeforeCancel, applyFrameCalls[0]);
        assertEquals(reference.offset(), railOffset[0], .0001f);
        assertEquals(reference.shift(), presentedShift[0], .0001f);
    }
}
