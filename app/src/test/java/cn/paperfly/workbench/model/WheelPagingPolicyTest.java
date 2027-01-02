package cn.paperfly.workbench.model;

import org.junit.Test;
import static org.junit.Assert.*;

public final class WheelPagingPolicyTest {
    @Test public void defaultAllowlistCoversShortDramaAppsWithoutBreakingNativeWheelOrNormalApps() {
        assertTrue(WheelPagingPolicy.isDefaultEnabled("com.phoenix.read"));
        assertTrue(WheelPagingPolicy.isDefaultEnabled("com.phoenix.read.oversea.gp"));
        assertTrue(WheelPagingPolicy.isDefaultEnabled("com.dz.hmjc"));
        assertTrue(WheelPagingPolicy.isDefaultEnabled("com.jz.xydj"));

        // Native wheel-paging apps and normal reading/scrolling apps must stay off by default.
        assertFalse(WheelPagingPolicy.isDefaultEnabled("com.ss.android.ugc.aweme"));
        assertFalse(WheelPagingPolicy.isDefaultEnabled("com.ss.android.ugc.aweme.lite"));
        assertFalse(WheelPagingPolicy.isDefaultEnabled("com.ss.android.ugc.live"));
        assertFalse(WheelPagingPolicy.isDefaultEnabled("tv.danmaku.bili"));
        assertFalse(WheelPagingPolicy.isDefaultEnabled("tv.danmaku.bilibilihd"));
        assertFalse(WheelPagingPolicy.isDefaultEnabled("com.xingin.xhs"));
        assertFalse(WheelPagingPolicy.isDefaultEnabled("com.dragon.read"));
        assertFalse(WheelPagingPolicy.isDefaultEnabled("com.android.chrome"));
        assertFalse(WheelPagingPolicy.isDefaultEnabled("com.tencent.mm"));
        assertFalse(WheelPagingPolicy.isDefaultEnabled("com.phoenix.read.other"));
        assertFalse(WheelPagingPolicy.isDefaultEnabled(""));
        assertFalse(WheelPagingPolicy.isDefaultEnabled(null));
    }

    @Test public void wheelClassificationRespectsDirectionModifiersHorizontalAndZeroTicks() {
        // Scroll down (v < 0) -> next episode; scroll up (v > 0) -> previous episode.
        assertEquals(WheelPagingPolicy.DIRECTION_NEXT, WheelPagingPolicy.directionForWheel(0f, -1f, false));
        assertEquals(WheelPagingPolicy.DIRECTION_PREVIOUS, WheelPagingPolicy.directionForWheel(0f, 1f, false));
        assertEquals(WheelPagingPolicy.DIRECTION_NEXT, WheelPagingPolicy.directionForWheel(0.3f, -1f, false));
        assertEquals(WheelPagingPolicy.DIRECTION_PREVIOUS, WheelPagingPolicy.directionForWheel(-0.5f, 0.5f, false));

        // Blocking modifiers (Ctrl/Meta/Alt/Shift) must always pass through.
        assertEquals(WheelPagingPolicy.DIRECTION_NONE, WheelPagingPolicy.directionForWheel(0f, -1f, true));
        assertEquals(WheelPagingPolicy.DIRECTION_NONE, WheelPagingPolicy.directionForWheel(0f, 1f, true));

        // Horizontal-dominant, zero, and non-finite samples must pass through.
        assertEquals(WheelPagingPolicy.DIRECTION_NONE, WheelPagingPolicy.directionForWheel(1f, -0.5f, false));
        assertEquals(WheelPagingPolicy.DIRECTION_NONE, WheelPagingPolicy.directionForWheel(-1f, 0f, false));
        assertEquals(WheelPagingPolicy.DIRECTION_NONE, WheelPagingPolicy.directionForWheel(0f, 0f, false));
        assertEquals(WheelPagingPolicy.DIRECTION_NONE, WheelPagingPolicy.directionForWheel(0f, Float.NaN, false));
        assertEquals(WheelPagingPolicy.DIRECTION_NONE, WheelPagingPolicy.directionForWheel(Float.POSITIVE_INFINITY, -1f, false));
        assertEquals(WheelPagingPolicy.DIRECTION_NONE, WheelPagingPolicy.directionForWheel(0f, Float.NEGATIVE_INFINITY, false));
    }

    @Test public void swipeGeometryStaysInsideSafeInteriorWithExpectedTravelAndDuration() {
        int left = 100, top = 200, right = 1100, bottom = 2200; // 1000x2000 visible window
        assertTrue(WheelPagingPolicy.hasValidBounds(left, top, right, bottom));
        assertFalse(WheelPagingPolicy.hasValidBounds(0, 0, 20, 500));
        assertFalse(WheelPagingPolicy.hasValidBounds(0, 0, 500, 50));

        // Cursor near left or right edge is clamped safely into central [30%, 70%] horizontal band.
        assertEquals(400f, WheelPagingPolicy.computeSwipeX(105f, left, right), 0.01f);
        assertEquals(800f, WheelPagingPolicy.computeSwipeX(1095f, left, right), 0.01f);
        assertEquals(620f, WheelPagingPolicy.computeSwipeX(620f, left, right), 0.01f);
        assertEquals(600f, WheelPagingPolicy.computeSwipeX(Float.NaN, left, right), 0.01f);

        // Next episode: swipe upward from 68% to 28% (40% travel, strictly inside safe zone).
        float nextStart = WheelPagingPolicy.computeStartY(top, bottom, WheelPagingPolicy.DIRECTION_NEXT);
        float nextEnd = WheelPagingPolicy.computeEndY(top, bottom, WheelPagingPolicy.DIRECTION_NEXT);
        assertTrue(nextStart > nextEnd);
        float nextTravelRatio = (nextStart - nextEnd) / (bottom - top);
        assertTrue(nextTravelRatio >= 0.35f && nextTravelRatio <= 0.45f);
        assertTrue(nextEnd >= top + (bottom - top) * 0.20f);
        assertTrue(nextStart <= bottom - (bottom - top) * 0.20f);

        // Previous episode: swipe downward from 28% to 68%.
        float prevStart = WheelPagingPolicy.computeStartY(top, bottom, WheelPagingPolicy.DIRECTION_PREVIOUS);
        float prevEnd = WheelPagingPolicy.computeEndY(top, bottom, WheelPagingPolicy.DIRECTION_PREVIOUS);
        assertEquals(nextEnd, prevStart, 0.01f);
        assertEquals(nextStart, prevEnd, 0.01f);

        // Total duration sits cleanly in 90-120ms range and cooldown in 220-260ms range.
        assertTrue(WheelPagingPolicy.totalDurationMs() >= 90L && WheelPagingPolicy.totalDurationMs() <= 120L);
        assertTrue(WheelPagingPolicy.COOLDOWN_MS >= 220L && WheelPagingPolicy.COOLDOWN_MS <= 260L);
    }
}
