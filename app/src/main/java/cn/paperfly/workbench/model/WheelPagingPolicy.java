package cn.paperfly.workbench.model;

/**
 * Pure Java policy for converting physical mouse vertical wheel ticks into crisp single-page
 * finger swipes for vertical short-drama / short-video apps that do not natively handle wheel
 * paging. Independent of Android, UI, and storage.
 */
public final class WheelPagingPolicy {
    public static final int DIRECTION_NONE = 0;
    /** Wheel rolled downward (AXIS_VSCROLL < 0) -> swipe finger upward to go to the next episode. */
    public static final int DIRECTION_NEXT = 1;
    /** Wheel rolled upward (AXIS_VSCROLL > 0) -> swipe finger downward to go to the previous episode. */
    public static final int DIRECTION_PREVIOUS = -1;

    public static final int MIN_WINDOW_WIDTH_PX = 24;
    public static final int MIN_WINDOW_HEIGHT_PX = 64;

    /** Keep horizontal touch inside the central 40% to avoid edge back gestures and side action columns. */
    public static final float HORIZONTAL_SAFE_MARGIN_RATIO = 0.30f;
    /** Swipe strictly inside [28%, 68%] of effective height (40% travel), clear of top/bottom UI & edge zones. */
    public static final float TOP_SAFE_RATIO = 0.28f;
    public static final float BOTTOM_SAFE_RATIO = 0.68f;

    /** 6 MOVE steps * 16ms + 8ms UP = 104ms total swipe duration. */
    public static final long STEP_INTERVAL_MS = 16L;
    public static final long UP_DELAY_MS = 8L;
    /**
     * Hard upper bound on a single synthetic swipe's lifetime (< Android's 400ms long-press
     * timeout) so main-thread stalls cancel cleanly instead of triggering accidental long-presses.
     */
    public static final long MAX_SWIPE_DURATION_MS = 320L;
    /** Ignore duplicate same-direction ticks for 240ms after swipe completion to prevent double-skip. */
    public static final long COOLDOWN_MS = 240L;

    private static final float MIN_VERTICAL_SCROLL = 1e-4f;
    // Steady crisp velocity through the final MOVE samples so VelocityTracker reliably triggers a 1-page fling.
    private static final float[] MOVE_PROGRESS = { 0.14f, 0.30f, 0.48f, 0.66f, 0.84f, 1.00f };

    private WheelPagingPolicy() {}

    /**
     * Conservative default allowlist of vertical short-drama apps whose players treat raw mouse
     * wheel events as sluggish scrolling rather than episode flips.
     * Deliberately excludes apps with native wheel paging (e.g. Douyin) and normal scroll/reading apps.
     */
    public static boolean isDefaultEnabled(String packageName) {
        if (packageName == null || packageName.isEmpty()) return false;
        switch (packageName) {
            case "com.phoenix.read":            // 红果免费短剧 / 红果短剧
            case "com.phoenix.read.oversea.gp": // 红果短剧海外版
            case "com.dz.hmjc":                 // 河马剧场
            case "com.jz.xydj":                 // 星芽免费短剧
                return true;
            default:
                return false;
        }
    }

    /**
     * Classifies a physical mouse wheel sample.
     * Returns {@link #DIRECTION_NONE} when modified, non-finite, zero, or horizontal-dominant so
     * zoom, horizontal scroll, and shortcuts pass straight through untouched.
     */
    public static int directionForWheel(float horizontalScroll, float verticalScroll, boolean hasBlockingModifier) {
        if (hasBlockingModifier || !Float.isFinite(horizontalScroll) || !Float.isFinite(verticalScroll)) {
            return DIRECTION_NONE;
        }
        float absV = Math.abs(verticalScroll);
        if (absV < MIN_VERTICAL_SCROLL) return DIRECTION_NONE;
        if (Math.abs(horizontalScroll) > absV) return DIRECTION_NONE;
        return verticalScroll < 0f ? DIRECTION_NEXT : DIRECTION_PREVIOUS;
    }

    public static boolean hasValidBounds(int left, int top, int right, int bottom) {
        return (right - left) >= MIN_WINDOW_WIDTH_PX && (bottom - top) >= MIN_WINDOW_HEIGHT_PX;
    }

    public static float computeSwipeX(float cursorX, int left, int right) {
        float width = right - left;
        float minSafe = left + width * HORIZONTAL_SAFE_MARGIN_RATIO;
        float maxSafe = right - width * HORIZONTAL_SAFE_MARGIN_RATIO;
        float x = Float.isFinite(cursorX) ? clamp(cursorX, minSafe, maxSafe) : (left + width * 0.5f);
        return clamp(x, left + 1f, right - 2f);
    }

    public static float computeStartY(int top, int bottom, int direction) {
        float height = bottom - top;
        float y = direction == DIRECTION_NEXT
                ? top + height * BOTTOM_SAFE_RATIO
                : top + height * TOP_SAFE_RATIO;
        return clamp(y, top + 1f, bottom - 2f);
    }

    public static float computeEndY(int top, int bottom, int direction) {
        float height = bottom - top;
        float y = direction == DIRECTION_NEXT
                ? top + height * TOP_SAFE_RATIO
                : top + height * BOTTOM_SAFE_RATIO;
        return clamp(y, top + 1f, bottom - 2f);
    }

    public static int moveStepCount() {
        return MOVE_PROGRESS.length;
    }

    public static float moveProgress(int stepIndex) {
        return MOVE_PROGRESS[stepIndex];
    }

    public static long totalDurationMs() {
        return MOVE_PROGRESS.length * STEP_INTERVAL_MS + UP_DELAY_MS;
    }

    private static float clamp(float value, float min, float max) {
        if (min > max) return (min + max) * 0.5f;
        return Math.max(min, Math.min(max, value));
    }
}
