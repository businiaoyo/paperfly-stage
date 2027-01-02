package cn.paperfly.workbench;

/** Session-local. Coalesce worker requests and keep at most one delayed wakeup. */
final class MouseScanPlan {
    private static final int[] DELAYS = {100, 250, 650};
    private int step = -1;
    private boolean busy, dirty;

    boolean request() {
        if (busy) { dirty = true; return false; }
        busy = true;
        return true;
    }

    boolean finish() {
        busy = false;
        boolean again = dirty;
        dirty = false;
        return again;
    }

    boolean restart() {
        boolean post = step < 0;
        step = 0;
        return post;
    }

    int delay() { return DELAYS[step]; }

    boolean advance() {
        if (++step < DELAYS.length) return true;
        step = -1;
        return false;
    }
}
