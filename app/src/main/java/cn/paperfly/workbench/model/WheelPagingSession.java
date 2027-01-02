package cn.paperfly.workbench.model;

/**
 * Pure Java state machine that turns discrete vertical mouse wheel ticks into smooth, bounded
 * single-finger page-flip swipes with cooldown throttling, immediate reverse response, strictly
 * increasing event timestamps, and safe cancellation.
 */
public final class WheelPagingSession<T> {
    public interface Sink<T> {
        /** Sends ACTION_DOWN and returns the target displayId (> 0) if accepted, or <= 0 on failure. */
        int onDown(T target, float x, float y, long downTimeMs);
        /** Sends ACTION_MOVE and returns false if the target rejected or failed injection. */
        boolean onMove(T target, float x, float y, long downTimeMs, long eventTimeMs);
        void onUp(T target, float x, float y, long downTimeMs, long eventTimeMs);
        void onCancel(T target, float x, float y, long downTimeMs, long eventTimeMs);
        void scheduleStep(long delayMs);
        void clearScheduledSteps();
        void onFinished(int touchedDisplay, boolean restoreFocus);
    }

    private final Sink<T> sink;
    private boolean active;
    private T activeTarget;
    private T lastTarget;
    private int activeDisplay = -1;
    private int activeDirection = WheelPagingPolicy.DIRECTION_NONE;
    private int lastDirection = WheelPagingPolicy.DIRECTION_NONE;
    private float swipeX;
    private float startY;
    private float endY;
    private float currentY;
    private long downTimeMs;
    private long lastEventTimeMs = -1L;
    private long cooldownUntilMs;
    private int nextStepIndex;

    public WheelPagingSession(Sink<T> sink) {
        this.sink = sink;
    }

    public boolean isActive() {
        return active;
    }

    public T activeTarget() {
        return activeTarget;
    }

    /**
     * Handles an incoming physical mouse wheel event for an app with wheel paging enabled.
     *
     * @return {@code true} if the event was consumed (started a swipe or throttled during active
     *         swipe / same-direction cooldown), {@code false} if the event should pass through as
     *         a normal wheel event.
     */
    public boolean onWheel(T target, float cursorX, int left, int top, int right, int bottom,
                           float horizontalScroll, float verticalScroll, boolean hasBlockingModifier,
                           long nowMs) {
        int direction = WheelPagingPolicy.directionForWheel(horizontalScroll, verticalScroll, hasBlockingModifier);
        if (direction == WheelPagingPolicy.DIRECTION_NONE) return false;
        if (target == null || !WheelPagingPolicy.hasValidBounds(left, top, right, bottom)) return false;

        if (active) {
            if (target == activeTarget && direction == activeDirection) {
                return true;
            }
            // Immediate response on opposite direction or switching to another window.
            cancelInternal(target != activeTarget, nowMs);
        } else if (nowMs < cooldownUntilMs && target == lastTarget && direction == lastDirection) {
            return true;
        }

        float x = WheelPagingPolicy.computeSwipeX(cursorX, left, right);
        float y0 = WheelPagingPolicy.computeStartY(top, bottom, direction);
        float y1 = WheelPagingPolicy.computeEndY(top, bottom, direction);
        long downTime = Math.max(nowMs, lastEventTimeMs + 1L);
        int display = sink.onDown(target, x, y0, downTime);
        if (display <= 0) {
            return false;
        }

        active = true;
        activeTarget = target;
        lastTarget = target;
        activeDisplay = display;
        activeDirection = direction;
        lastDirection = direction;
        cooldownUntilMs = 0L;
        swipeX = x;
        startY = y0;
        endY = y1;
        currentY = y0;
        downTimeMs = downTime;
        lastEventTimeMs = downTime;
        nextStepIndex = 0;
        sink.scheduleStep(WheelPagingPolicy.STEP_INTERVAL_MS);
        return true;
    }

    /** Advances the active swipe by one scheduled step or cancels if the target became invalid. */
    public void onStep(long nowMs, boolean targetStillValid) {
        if (!active) return;
        if (!targetStillValid) {
            cancelInternal(true, nowMs);
            return;
        }
        long eventTime = Math.max(lastEventTimeMs + 1L, nowMs);
        int moveSteps = WheelPagingPolicy.moveStepCount();
        if (nextStepIndex < moveSteps) {
            float progress = WheelPagingPolicy.moveProgress(nextStepIndex);
            float y = startY + (endY - startY) * progress;
            currentY = y;
            lastEventTimeMs = eventTime;
            if (!sink.onMove(activeTarget, swipeX, y, downTimeMs, eventTime)) {
                cancelInternal(true, eventTime);
                return;
            }
            nextStepIndex++;
            long nextDelay = nextStepIndex < moveSteps
                    ? WheelPagingPolicy.STEP_INTERVAL_MS
                    : WheelPagingPolicy.UP_DELAY_MS;
            sink.scheduleStep(nextDelay);
            return;
        }

        T finishedTarget = activeTarget;
        int finishedDisplay = activeDisplay;
        lastEventTimeMs = eventTime;
        active = false;
        activeTarget = null;
        activeDisplay = -1;
        activeDirection = WheelPagingPolicy.DIRECTION_NONE;
        cooldownUntilMs = eventTime + WheelPagingPolicy.COOLDOWN_MS;
        sink.clearScheduledSteps();
        sink.onUp(finishedTarget, swipeX, endY, downTimeMs, eventTime);
        sink.onFinished(finishedDisplay, true);
    }

    /** Cancels any active swipe and clears cooldown state. */
    public void cancel(long nowMs, boolean restoreFocus) {
        cooldownUntilMs = 0L;
        lastDirection = WheelPagingPolicy.DIRECTION_NONE;
        lastTarget = null;
        if (active) {
            cancelInternal(restoreFocus, nowMs);
        } else {
            sink.clearScheduledSteps();
        }
    }

    /** Cancels only when the given target owns the active swipe or cooldown. */
    public void cancelTarget(T target, long nowMs, boolean restoreFocus) {
        if (target == null) return;
        if (lastTarget == target) {
            cooldownUntilMs = 0L;
            lastDirection = WheelPagingPolicy.DIRECTION_NONE;
            lastTarget = null;
        }
        if (active && activeTarget == target) {
            cancelInternal(restoreFocus, nowMs);
        }
    }

    private void cancelInternal(boolean restoreFocus, long nowMs) {
        sink.clearScheduledSteps();
        if (!active) return;
        T cancelledTarget = activeTarget;
        int cancelledDisplay = activeDisplay;
        long eventTime = Math.max(lastEventTimeMs + 1L, nowMs);
        lastEventTimeMs = eventTime;
        active = false;
        activeTarget = null;
        activeDisplay = -1;
        activeDirection = WheelPagingPolicy.DIRECTION_NONE;
        cooldownUntilMs = 0L;
        sink.onCancel(cancelledTarget, swipeX, currentY, downTimeMs, eventTime);
        sink.onFinished(cancelledDisplay, restoreFocus);
    }
}
