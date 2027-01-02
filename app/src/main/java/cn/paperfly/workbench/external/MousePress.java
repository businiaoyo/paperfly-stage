package cn.paperfly.workbench.external;

import android.view.MotionEvent;

/** The phone may lose the terminal event when a dialog or another device takes over. */
final class MousePress {
    private static final int NONE = Integer.MIN_VALUE;
    private int owner = NONE;
    private final Runnable cancel;

    MousePress(Runnable cancel) { this.cancel = cancel; }

    void down(int id) { owner = id; }
    void clear() { owner = NONE; }
    boolean active() { return owner != NONE; }
    boolean owns(int id) { return active() && owner == id; }

    void generic(int id, int action, int buttons) {
        if (active() && (action == MotionEvent.ACTION_HOVER_MOVE || action == MotionEvent.ACTION_HOVER_ENTER)
                && (buttons == 0 || id != owner)) interrupt();
    }

    void removed(int id) { if (owns(id)) interrupt(); }

    void interrupt() {
        if (!active()) return;
        clear();
        cancel.run();
    }
}
