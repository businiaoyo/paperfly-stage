package cn.paperfly.workbench;

import android.graphics.Rect;
import android.os.Handler;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import cn.paperfly.workbench.data.WheelPagingPreferences;
import cn.paperfly.workbench.model.WheelPagingPolicy;
import cn.paperfly.workbench.model.WheelPagingSession;

/**
 * Converts physical mouse vertical wheel ticks into crisp, bounded single-finger page-flip swipes
 * for apps with wheel paging enabled (e.g. vertical short-drama players). Covers local stage,
 * external display direct mouse, and companion-forwarded mouse while leaving companion touchpad
 * scroll, modified zoom/horizontal scroll, and non-enabled apps completely untouched.
 */
final class MouseWheelPager implements WheelPagingSession.Sink<MouseWheelPager.Target> {
    interface Target {
        /**
         * Returns a non-negative generation token encoding {@code (display << 32) | (canvasRevision & 0xffffffffL)}
         * and writes the visible app-local bounds into {@code bounds} when non-null, or {@code -1}
         * when this window cannot accept wheel paging.
         */
        long wheelPagingGeneration(Rect bounds);

        boolean sendWheelPagingTouch(int expectedDisplay, MotionEvent event);
    }

    interface FocusRestorer {
        void restoreFocusIfNeeded(int touchedDisplay);
    }

    private static final int BLOCKING_MODIFIERS =
            KeyEvent.META_CTRL_MASK | KeyEvent.META_META_MASK
                    | KeyEvent.META_ALT_MASK | KeyEvent.META_SHIFT_MASK;

    private final Handler main;
    private final WheelPagingPreferences preferences;
    private final FocusRestorer focusRestorer;
    private final WheelPagingSession<Target> session = new WheelPagingSession<>(this);
    private final Rect startBounds = new Rect();
    private final Rect pendingBounds = new Rect();
    private final Rect checkBounds = new Rect();
    private final MotionEvent.PointerProperties[] props = { new MotionEvent.PointerProperties() };
    private final MotionEvent.PointerCoords[] coords = { new MotionEvent.PointerCoords() };
    private final Runnable stepTask = this::onStep;

    private long activeGeneration = -1L;
    private long pendingGeneration = -1L;

    MouseWheelPager(Handler main, WheelPagingPreferences preferences, FocusRestorer focusRestorer) {
        this.main = main;
        this.preferences = preferences;
        this.focusRestorer = focusRestorer;
        props[0].id = 0;
        props[0].toolType = MotionEvent.TOOL_TYPE_FINGER;
        coords[0].size = 1f;
    }

    /**
     * Handles a physical mouse {@link MotionEvent#ACTION_SCROLL} event.
     * Fast-exits with zero allocations when the target package does not have wheel paging enabled.
     */
    boolean handleScroll(Target target, String packageName, MotionEvent event) {
        if (target == null || event == null || event.getActionMasked() != MotionEvent.ACTION_SCROLL) {
            return false;
        }
        if (!preferences.enabled(packageName)) {
            return false;
        }
        boolean hasBlockingModifier = (event.getMetaState() & BLOCKING_MODIFIERS) != 0;
        float hScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL);
        float vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
        if (WheelPagingPolicy.directionForWheel(hScroll, vScroll, hasBlockingModifier)
                == WheelPagingPolicy.DIRECTION_NONE) {
            return false;
        }
        long generation = target.wheelPagingGeneration(pendingBounds);
        if (generation < 0L) return false;
        float cursorX = event.getX();
        float cursorY = event.getY();
        if (cursorX < pendingBounds.left || cursorX >= pendingBounds.right
                || cursorY < pendingBounds.top || cursorY >= pendingBounds.bottom) {
            return false;
        }
        pendingGeneration = generation;
        return session.onWheel(target, cursorX,
                pendingBounds.left, pendingBounds.top, pendingBounds.right, pendingBounds.bottom,
                hScroll, vScroll, hasBlockingModifier, SystemClock.uptimeMillis());
    }

    void cancel() {
        session.cancel(SystemClock.uptimeMillis(), true);
    }

    /** Cancels without immediately restoring focus when a real touch/click is taking ownership. */
    int cancelForTouch() {
        return session.cancelForTouch(SystemClock.uptimeMillis());
    }

    /** Restores keyboard focus if a real ACTION_DOWN did not land on any app window. */
    void finishTouchDown(boolean touchForwardedDown) {
        session.finishTouchDown(touchForwardedDown);
    }

    /** Cancels any active swipe on another window when input focus explicitly switches target. */
    void cancelForTargetSwitch(Target newTarget) {
        session.cancelOtherTarget(newTarget, SystemClock.uptimeMillis());
    }

    /** Cancels without focus restoration during host pause, stop, or destroy. */
    void cancelForLifecycle() {
        session.cancel(SystemClock.uptimeMillis(), false);
    }

    void cancel(Target target) {
        session.cancelTarget(target, SystemClock.uptimeMillis(), true);
    }

    private void onStep() {
        Target target = session.activeTarget();
        boolean valid = false;
        if (target != null && activeGeneration >= 0L) {
            long currentGen = target.wheelPagingGeneration(checkBounds);
            valid = currentGen == activeGeneration && checkBounds.equals(startBounds);
        }
        session.onStep(SystemClock.uptimeMillis(), valid);
    }

    @Override
    public int onDown(Target target, float x, float y, long downTimeMs) {
        int display = (int) (pendingGeneration >>> 32);
        if (display <= 0) return -1;
        if (!send(target, display, MotionEvent.ACTION_DOWN, x, y, downTimeMs, downTimeMs)) {
            return -1;
        }
        activeGeneration = pendingGeneration;
        startBounds.set(pendingBounds);
        return display;
    }

    @Override
    public boolean onMove(Target target, float x, float y, long downTimeMs, long eventTimeMs) {
        int display = (int) (activeGeneration >>> 32);
        return display > 0 && send(target, display, MotionEvent.ACTION_MOVE, x, y, downTimeMs, eventTimeMs);
    }

    @Override
    public void onUp(Target target, float x, float y, long downTimeMs, long eventTimeMs) {
        int display = (int) (activeGeneration >>> 32);
        if (display > 0) {
            send(target, display, MotionEvent.ACTION_UP, x, y, downTimeMs, eventTimeMs);
        }
    }

    @Override
    public void onCancel(Target target, float x, float y, long downTimeMs, long eventTimeMs) {
        int display = (int) (activeGeneration >>> 32);
        if (display > 0) {
            send(target, display, MotionEvent.ACTION_CANCEL, x, y, downTimeMs, eventTimeMs);
        }
    }

    @Override
    public void scheduleStep(long delayMs) {
        main.removeCallbacks(stepTask);
        main.postDelayed(stepTask, Math.max(1L, delayMs));
    }

    @Override
    public void clearScheduledSteps() {
        main.removeCallbacks(stepTask);
    }

    @Override
    public void onFinished(int touchedDisplay, boolean restoreFocus) {
        activeGeneration = -1L;
        if (restoreFocus && touchedDisplay > 0 && focusRestorer != null) {
            focusRestorer.restoreFocusIfNeeded(touchedDisplay);
        }
    }

    private boolean send(Target target, int display, int action, float x, float y,
                         long downTimeMs, long eventTimeMs) {
        coords[0].x = x;
        coords[0].y = y;
        coords[0].pressure = (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) ? 0f : 1f;
        MotionEvent event = MotionEvent.obtain(downTimeMs, eventTimeMs, action, 1,
                props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        try {
            return target.sendWheelPagingTouch(display, event);
        } finally {
            event.recycle();
        }
    }
}
