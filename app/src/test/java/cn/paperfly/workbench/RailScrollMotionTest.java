package cn.paperfly.workbench;

import org.junit.Test;
import static org.junit.Assert.*;

public final class RailScrollMotionTest {
    private static final long UP = 9_000_000_000L;

    private static RailScrollMotion drag(float start, float max, float dy, float density) {
        RailScrollMotion m = new RailScrollMotion();
        m.begin(start, max, density);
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
        m.begin(frozen, 900, 1);
        assertTrue(m.browsing());
        assertFalse(m.running());
        m.step(UP + 160_000_000);
        assertEquals(frozen, m.offset(), 0);
        assertFalse(m.release(-4000, UP + 180_000_000));
        m.begin(frozen, 900, 1);
        assertFalse(m.browsing());
    }

    @Test public void regrabCanContinueInReverseWithoutCarryingVelocity() {
        RailScrollMotion m = drag(0, 900, -180, 1);
        m.release(-2200, UP);
        m.step(UP + 100_000_000);
        float frozen = m.offset();
        m.begin(frozen, 900, 1);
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
        m.begin(0, 900, 1);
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
        m.begin(m.offset(), 529.2803f, 1.25f);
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
}
