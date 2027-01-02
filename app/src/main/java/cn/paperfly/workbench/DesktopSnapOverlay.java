package cn.paperfly.workbench;

import android.content.Context;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

/**
 * Transient, non-modal surface for Windows-style snap UI.
 *
 * Unlike WorkbenchDialog/HostModalSurface this never dims the desktop and never
 * steals focus: only the panel itself consumes input, and a tap anywhere outside
 * dismisses it immediately. One instance is shared by the layout picker and
 * Snap Assist, so two snap surfaces can never stack on one gesture.
 */
final class DesktopSnapOverlay extends FrameLayout {
    private static final long GESTURE_GRACE_MS = 250L;
    private final Runnable onDismiss;
    private boolean showing;
    private long shownAtUptimeMs;

    DesktopSnapOverlay(Context context, Runnable onDismiss) {
        super(context);
        this.onDismiss = onDismiss;
        setClickable(true);
        setFocusable(false);
        setBackgroundColor(0);
        setVisibility(View.GONE);
        setTranslationZ(WorkbenchUi.dp(context, 100));
    }

    /** Place a self-contained panel at absolute scene coordinates. */
    void show(View panel, int x, int y, int width, int height) {
        removeAllViews();
        addView(panel, new FrameLayout.LayoutParams(width, height) {
            { leftMargin = x; topMargin = y; }
        });
        showing = true;
        shownAtUptimeMs = SystemClock.uptimeMillis();
        setVisibility(View.VISIBLE);
        bringToFront();
    }

    boolean isShowing() { return showing; }

    /** True only inside the actual picker panel, not the transparent full-scene area. */
    boolean hitsPanel(float x, float y) {
        if (!showing || getChildCount() == 0) return false;
        View panel = getChildAt(0);
        return x >= panel.getLeft() && x < panel.getRight()
                && y >= panel.getTop() && y < panel.getBottom();
    }

    void dismiss() {
        if (!showing) return;
        showing = false;
        setVisibility(View.GONE);
        removeAllViews();
        if (onDismiss != null) onDismiss.run();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!showing) return false;
        // A full-scene non-modal overlay must release the very first down outside
        // the panel. Waiting for ACTION_UP swallowed the next drag gesture, which
        // made repeated picker use feel like a dropped touch.
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            // Snap Assist is shown at the tail of an ACTION_UP. A residual DOWN from
            // that same gesture (or an immediate synthetic touch) must not kill it
            // before the user can even see it.
            if (SystemClock.uptimeMillis() - shownAtUptimeMs < GESTURE_GRACE_MS) return false;
            if (!hitsPanel(event.getX(), event.getY())) dismiss();
            return false;
        }
        return true;
    }
}
