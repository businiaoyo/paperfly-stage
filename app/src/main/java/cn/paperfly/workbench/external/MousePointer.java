package cn.paperfly.workbench.external;

import android.view.MotionEvent;
import cn.paperfly.workbench.model.MouseSpeed;

/** Mouse travel is already accelerated by Android. Apply one gain, never a second velocity curve. */
final class MousePointer {
    private static final int NONE = Integer.MIN_VALUE;
    private int device = NONE;
    private boolean hoverExited;
    private long lastEnter = -1;
    private float lastX, lastY;
    private float edgeX, edgeY, gain;
    private final CoordinateAxis horizontal = new CoordinateAxis();
    private final CoordinateAxis vertical = new CoordinateAxis();
    float x, y;

    void configure(float width, float height, int speedPercent) {
        float nextGain = MouseSpeed.gain(speedPercent);
        if (edgeX != width - 1 || edgeY != height - 1 || gain != nextGain) {
            horizontal.rebase(lastX, x);
            vertical.rebase(lastY, y);
        }
        edgeX = width - 1;
        edgeY = height - 1;
        gain = nextGain;
    }

    void reset() {
        device = NONE;
        horizontal.relative = vertical.relative = false;
        hoverExited = false;
        horizontal.limit = vertical.limit = 0;
        lastEnter = -1;
    }

    /** Re-anchor host coordinates on hover exit or mode switch without losing relative-axis capability. */
    void hoverExit() {
        hoverExited = true;
        lastEnter = -1;
    }

    void start(int id, float cursorX, float cursorY) {
        if (device != id) reset();
        else {
            if (!horizontal.relative && cursorX != x) horizontal.rebase(lastX, cursorX);
            if (!vertical.relative && cursorY != y) vertical.rebase(lastY, cursorY);
        }
        x = cursorX;
        y = cursorY;
    }

    boolean duplicateHover(int action, long time, float px, float py) {
        // ViewGroup may synthesize ENTER and then dispatch the original MOVE.
        boolean duplicate = action == MotionEvent.ACTION_HOVER_MOVE && lastEnter == time
                && px == lastX && py == lastY;
        lastEnter = action == MotionEvent.ACTION_HOVER_ENTER ? time : -1;
        return duplicate;
    }

    void sample(int id, float px, float py, float dx, float dy, int width, int height, int action) {
        if (width < 2 || height < 2 || !Float.isFinite(px) || !Float.isFinite(py)) return;
        boolean hoverEnter = action == MotionEvent.ACTION_HOVER_ENTER;
        boolean moving = action == MotionEvent.ACTION_HOVER_MOVE || hoverEnter
                || action == MotionEvent.ACTION_MOVE;
        if (!Float.isFinite(dx) || !Float.isFinite(dy)) dx = dy = 0;
        // A bridge may supply relative motion on only one axis. Keep the other
        // axis on its own coordinate curve, even during diagonal hover and drag.
        if (moving && (dx != 0 || dy != 0)) {
            horizontal.relative |= dx != 0 || id <= 0;
            vertical.relative |= dy != 0 || id <= 0;
        }
        if (id <= 0 && !horizontal.relative) {
            // Accessibility/test input keeps its original all-or-nothing mapping.
            x = clamp(px / (width - 1) * edgeX, edgeX);
            y = clamp(py / (height - 1) * edgeY, edgeY);
        } else {
            boolean anchor = device != id || hoverExited || hoverEnter;
            // Android can interpolate drag coordinates while repeating the last relative
            // axes. Never count a coordinate jump across a hover exit or re-entry.
            if (moving && !anchor && (action == MotionEvent.ACTION_MOVE || (dx == 0 && dy == 0))) {
                if (horizontal.relative) dx = dragDelta(lastX, px, dx, width);
                if (vertical.relative) dy = dragDelta(lastY, py, dy, height);
            }
            x = horizontal.sample(x, lastX, px, dx, width - 1, edgeX, gain, moving, anchor);
            y = vertical.sample(y, lastY, py, dy, height - 1, edgeY, gain, moving, anchor);
        }
        device = id;
        hoverExited = false;
        lastX = px;
        lastY = py;
    }

    private static float dragDelta(float before, float now, float relative, int size) {
        if (now == before && ((now <= 0 && relative < 0) || (now >= size - 1 && relative > 0))) return relative;
        return now - before;
    }

    private static final class CoordinateAxis {
        private static final float MIN_EDGE_COMPENSATION_FRACTION = .05f;
        private boolean relative;
        private int limit;
        private float origin, cursor;

        void rebase(float phone, float display) {
            origin = clamp(phone, limit);
            cursor = display;
        }

        void rebaseForLimit(float phone, float display, int max) {
            limit = max;
            rebase(phone, display);
        }

        float sample(float position, float before, float now, float relativeDelta, int max,
                     float edge, float gain, boolean moving, boolean anchor) {
            if (relative) return moving ? clamp(position + relativeDelta * gain, edge) : position;
            // Keep a reversible coordinate curve until this axis reports real travel.
            if (anchor || limit != max) {
                rebaseForLimit(now, position, max);
                return position;
            }
            // Button and wheel coordinates can jitter. They neither move the
            // cursor nor replace the curve used for the return stroke.
            if (!moving || now == before) return position;
            // If acquired at or right beside a phone boundary with the cursor mid-display,
            // wait for the pointer to move away and reverse before stretching to that edge.
            float minEdgeRoom = limit * MIN_EDGE_COMPENSATION_FRACTION;
            if ((origin < minEdgeRoom && cursor != 0 && now < before && before > origin)
                    || (limit - origin < minEdgeRoom && cursor != edge && now > before && before < origin)) {
                rebase(before, position);
            }
            float phone = clamp(now, limit);
            float delta = phone - origin;
            if (delta == 0) return cursor;
            float room = delta > 0 ? limit - origin : origin;
            float remaining = delta > 0 ? edge - cursor : cursor;
            float distance = Math.abs(delta);
            boolean compensateEdge = room >= minEdgeRoom;
            float extra = compensateEdge ? remaining - room * gain : 0f;
            float travel = distance * gain;
            // Blend in only the missing range when the stroke has enough room away from
            // the phone edge. Re-entering beside a boundary keeps base gain instead of
            // teleporting across the display in a single pixel.
            float band = Math.min(room, limit * .35f);
            if (extra > 0 && room - distance < band) {
                float t = 1 - (room - distance) / band;
                travel += extra * t * t * (3 - 2 * t);
            }
            float result = compensateEdge && distance >= room ? (delta > 0 ? edge : 0)
                    : clamp(cursor + Math.copySign(travel, delta), edge);
            // Drop excess travel after an early clamp (with or without edge compensation),
            // so reversal responds immediately on the first pixel.
            if ((!compensateEdge || extra < 0) && travel >= remaining) rebase(phone, result);
            return result;
        }
    }

    private static float clamp(float value, float edge) {
        return Math.max(0, Math.min(edge, value));
    }
}
