package cn.paperfly.workbench;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;
import android.view.ViewConfiguration;
import cn.paperfly.workbench.external.ExternalPointerTarget;
import cn.paperfly.workbench.model.ResizeHandlePlacement;
import cn.paperfly.workbench.model.WorkspaceStyle;
import java.util.List;
import java.util.function.Predicate;

/** Non-modal corner affordances. Observe DOWN in normal Z order, claim only a drag. */
@SuppressLint("ViewConstructor") // Always created with the owning Stage, never inflated.
final class StageCornerGrips extends View implements ExternalPointerTarget {
    interface Host {
        StageCornerGesture begin(boolean right, float widthDp, float heightDp);
        boolean valid();
        void preview(WorkspaceStyle style);
        void finish(WorkspaceStyle result, boolean toScreen);
        void holdDock();
        void exclusionsChanged();
    }

    private final Host host;
    private final StageLayout.CornerHandles handles = new StageLayout.CornerHandles();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arc = new Path();
    private final int slop;
    private StageCornerGesture gesture;
    private boolean rightPressed, claimed, swallow, previewPosted;
    private float startX, startY;
    private long downTime;
    private int shown;
    private String label;
    private final Runnable previewFrame = this::applyPreview;

    private void applyPreview() {
        previewPosted = false;
        if (gesture == null) return;
        if (host.valid()) host.preview(gesture.result());
        else cancel();
    }

    StageCornerGrips(Context context, Host host) {
        super(context);
        this.host = host;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setTextAlign(Paint.Align.CENTER);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setVisibility(INVISIBLE);
    }

    static Shape pointerShapeFor(StageLayout.CornerSide side) {
        if (side == null) return null;
        return switch (side) {
            case LEFT -> Shape.DIAGONAL_UP;
            case RIGHT -> Shape.DIAGONAL_DOWN;
            case NONE -> null;
        };
    }

    @Override public Shape pointerShape(float x, float y) {
        if (getVisibility() != VISIBLE || !handles.visible) return null;
        if (claimed) return pointerShapeFor(rightPressed ? StageLayout.CornerSide.RIGHT : StageLayout.CornerSide.LEFT);
        return pointerShapeFor(handles.hitCorner(x, y));
    }

    @Override public PointerIcon onResolvePointerIcon(MotionEvent event, int pointerIndex) {
        if (getVisibility() != VISIBLE || !handles.visible) return null;
        Shape shape = pointerShape(event.getX(pointerIndex), event.getY(pointerIndex));
        return shape == null ? null : HostPointerIcons.forShape(getContext(), shape);
    }

    void place(float[] bounds, StageLayout layout, float density, View dock, ResizeHandlePlacement placement) {
        boolean dockVisible = dock != null && dock.getVisibility() == VISIBLE;
        float dl = dockVisible ? dock.getX() : 0f;
        float dr = dockVisible ? dl + dock.getWidth() : 0f;
        float dt = dockVisible ? dock.getY() : 0f;

        boolean wasVisible = getVisibility() == VISIBLE && handles.visible;
        ResizeHandlePlacement prevPlacement = handles.placement;
        float prevLeftX = handles.left.x, prevRightX = handles.right.x;
        float prevY = handles.left.y, prevDensity = handles.density(), prevCenterY = handles.centerY();
        float prevLeftOutside = handles.left.outside, prevLeftBelow = handles.left.below;
        float prevRightOutside = handles.right.outside, prevRightBelow = handles.right.below;

        if (!handles.place(bounds[0], bounds[1], bounds[2], bounds[3], layout, density,
                dockVisible, dl, dr, dt, placement)) {
            hide();
            return;
        }
        boolean changed = !wasVisible || prevPlacement != handles.placement
                || prevLeftX != handles.left.x || prevRightX != handles.right.x
                || prevY != handles.left.y || prevDensity != handles.density()
                || prevCenterY != handles.centerY()
                || prevLeftOutside != handles.left.outside || prevLeftBelow != handles.left.below
                || prevRightOutside != handles.right.outside || prevRightBelow != handles.right.below;
        if (changed) {
            // The Stage survives density changes. Keep the handles above the primary
            // card (40 dp) and below banners, dividers and the Dock.
            setTranslationZ(Math.round(46 * density));
            arc.rewind();
            // Use the card's circle center, keeping a uniform inset throughout the bend.
            float center = StagePresentation.PRIMARY_CORNER_DP;
            float inset = 6, far = 2 * center - inset;
            float reach = handles.reachDp();
            arc.moveTo(inset, -reach);
            arc.arcTo(inset, -far, far, -inset, 180, -90, false);
            arc.lineTo(reach, -inset);
            setVisibility(VISIBLE);
            invalidate();
            if (!tracking()) host.exclusionsChanged();
        }
    }

    void hide() {
        handles.clear();
        if (getVisibility() == VISIBLE) {
            setVisibility(INVISIBLE);
            host.exclusionsChanged();
        }
    }

    void addExclusions(List<Rect> scene, List<Rect> touch, int ox, int oy) {
        if (getVisibility() != VISIBLE || !handles.visible) return;
        addEdge(handles.left, scene, touch, ox, oy);
        addEdge(handles.right, scene, touch, ox, oy);
    }

    private void addEdge(StageLayout.CornerHandle c, List<Rect> scene, List<Rect> touch, int ox, int oy) {
        if (!c.active) return;
        int band = Math.round(24 * c.density);
        int l = Math.max(0, Math.round(c.left())), r = Math.min(getWidth(), Math.round(c.right()));
        if (l >= band && r <= getWidth() - band) return;
        int t = Math.round(c.top()), b = Math.round(c.bottom());
        if (r <= l || b <= t) return;
        scene.add(new Rect(l, t, r, b));
        touch.add(new Rect(l + ox, t + oy, r + ox, b + oy));
    }

    boolean tracking() { return gesture != null; }
    boolean dragging() { return claimed; }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN || tracking() || !handles.visible || e.getPointerCount() != 1
                || StylusInputPolicy.isStylusOrPalmPointer(e.getToolType(0), e.getSource())
                || e.isButtonPressed(MotionEvent.BUTTON_SECONDARY)) return false;
        float x = e.getX(), y = e.getY();
        StageLayout.CornerSide hit = handles.hitCorner(x, y);
        if (hit == StageLayout.CornerSide.NONE) return false;
        rightPressed = hit == StageLayout.CornerSide.RIGHT;
        gesture = host.begin(rightPressed, handles.cardWidthDp(), handles.cardHeightDp());
        if (gesture == null) return false;
        startX = e.getRawX();
        startY = e.getRawY();
        downTime = e.getDownTime();
        shown = gesture.size;
        // On the visible grip never press a control underneath. In the padding only
        // a real drag cancels the app, leaving normal taps and long presses intact.
        return handles.consumesDown(hit, x, y);
    }

    boolean intercept(MotionEvent e, Predicate<MotionEvent> downstream) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cancel();
            swallow = false;
            return false;
        }
        if (swallow) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) swallow = false;
            return true;
        }
        if (!tracking()) return false;
        boolean up = action == MotionEvent.ACTION_UP;
        if (action == MotionEvent.ACTION_CANCEL || e.getPointerCount() != 1 || e.getDownTime() != downTime
                || !host.valid() || (!claimed && e.getEventTime() - downTime >= ViewConfiguration.getLongPressTimeout())) {
            cancel();
            return swallow;
        }
        float dx = e.getRawX() - startX, dy = e.getRawY() - startY;
        if (!claimed) {
            if (dx * dx + dy * dy < slop * slop) {
                if (up) gesture = null;
                return false;
            }
            MotionEvent cancel = MotionEvent.obtain(e);
            try {
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                downstream.test(cancel);
            } finally { cancel.recycle(); }
            if (gesture == null) return true;
            claimed = true;
            host.holdDock();
        }
        boolean armed = gesture.armed;
        float density = handles.density();
        gesture.move(dx / density, dy / density);
        if (up) {
            boolean handoff = gesture.armed && armed;
            finish(!handoff && gesture.changed() ? gesture.result() : null, handoff);
        } else {
            if (armed != gesture.armed && gesture.armed) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (shown != gesture.size && !previewPosted) {
                previewPosted = true;
                postOnAnimation(previewFrame);
            }
            if (label == null || shown != gesture.size || armed != gesture.armed) {
                shown = gesture.size;
                label = gesture.armed ? "松手切回原屏" : gesture.rail ? "应用栏  " + shown + " dp" : "主窗  " + shown + "%";
                invalidate();
            }
        }
        return true;
    }

    void cancel() {
        if (claimed) {
            swallow = true;
            finish(null, false);
        } else gesture = null;
    }

    private void finish(WorkspaceStyle result, boolean handoff) {
        if (previewPosted) removeCallbacks(previewFrame);
        gesture = null;
        label = null;
        claimed = previewPosted = false;
        invalidate();
        host.finish(result, handoff);
        host.holdDock();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!handles.visible) return;
        if (handles.left.active) drawCorner(canvas, handles.left, claimed && !rightPressed);
        if (handles.right.active) drawCorner(canvas, handles.right, claimed && rightPressed);
        if (label == null) return;
        float d = handles.density(), x = handles.centerX(), cy = handles.centerY();
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(16 * d);
        float half = paint.measureText(label) * .5f + 16 * d;
        paint.setColor(gesture.armed ? 0xf506705e : 0xe319202c);
        canvas.drawRoundRect(x - half, cy - 21 * d, x + half, cy + 21 * d, 21 * d, 21 * d, paint);
        paint.setColor(0xffffffff);
        canvas.drawText(label, x, cy - (paint.descent() + paint.ascent()) * .5f, paint);
    }

    private void drawCorner(Canvas canvas, StageLayout.CornerHandle c, boolean active) {
        int save = canvas.save();
        canvas.translate(c.x, c.y);
        canvas.scale(c.sign * c.density, c.density);
        paint.setStyle(Paint.Style.STROKE);
        // Two tones stay legible over both dark and light apps without reading their pixels.
        paint.setStrokeWidth(active ? 7 : 4.5f);
        paint.setColor(active ? 0xb5ffffff : 0x50ffffff);
        canvas.drawPath(arc, paint);
        paint.setStrokeWidth(active ? 5.5f : 3);
        paint.setColor(active ? 0xff099c82 : 0x66666c76);
        canvas.drawPath(arc, paint);
        canvas.restoreToCount(save);
    }
}
