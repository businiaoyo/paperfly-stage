package cn.paperfly.workbench;

import android.content.Context;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.widget.FrameLayout;

/** Fades a preview in scene coordinates, including live textures and tilted side cards. */
class RailFadeLayout extends FrameLayout {
    static final class Edges {
        private boolean horizontal;
        private float start, end, ramp;
        private Shader shader;

        void update(boolean horizontal, float firstEdge, float lastEdge, float overlap, float inset) {
            float start = firstEdge - overlap;
            float end = Math.max(start + 1, lastEdge + overlap);
            float ramp = Math.min(overlap + inset, (end - start) * .5f);
            if (shader != null && this.horizontal == horizontal && this.start == start
                    && this.end == end && this.ramp == ramp) return;
            this.horizontal = horizontal;
            this.start = start;
            this.end = end;
            this.ramp = ramp;
            float f = ramp / (end - start);
            int[] colors = {0x00ffffff, 0x28ffffff, 0xd7ffffff, 0xffffffff,
                    0xffffffff, 0xd7ffffff, 0x28ffffff, 0x00ffffff};
            float[] stops = {0, f*.25f, f*.75f, f, 1-f, 1-f*.75f, 1-f*.25f, 1};
            shader = new LinearGradient(horizontal ? start : 0, horizontal ? 0 : start,
                    horizontal ? end : 0, horizontal ? 0 : end, colors, stops, Shader.TileMode.CLAMP);
        }
    }

    private final Paint mask = new Paint(Paint.DITHER_FLAG);
    private final Matrix localToScene = new Matrix(), sceneToLocal = new Matrix(), inverse = new Matrix();
    private final RectF visible = new RectF();
    private final Rect clip = new Rect(), lastClip = new Rect();
    private boolean clipped;
    private Edges edges;

    RailFadeLayout(Context context) {
        super(context);
        setWillNotDraw(false);
        mask.setBlendMode(BlendMode.DST_IN);
    }

    void setRailFade(Edges value) {
        edges = value;
        if (value == null || getWidth() == 0 || getHeight() == 0) {
            updateMask(null, false);
            return;
        }
        localToScene.set(getMatrix());
        localToScene.postTranslate(getLeft(), getTop());
        visible.set(0, 0, getWidth(), getHeight());
        localToScene.mapRect(visible);
        float first = value.horizontal ? visible.left : visible.top;
        float last = value.horizontal ? visible.right : visible.bottom;
        if (first >= value.start + value.ramp && last <= value.end - value.ramp) {
            updateMask(null, false);
            return;
        }
        if (last <= value.start || first >= value.end || !localToScene.invert(inverse)) {
            clip.setEmpty();
            updateMask(null, true);
            return;
        }
        if (value.horizontal) {
            visible.left = Math.max(visible.left, value.start);
            visible.right = Math.min(visible.right, value.end);
        } else {
            visible.top = Math.max(visible.top, value.start);
            visible.bottom = Math.min(visible.bottom, value.end);
        }
        inverse.mapRect(visible);
        visible.roundOut(clip);
        if (!clip.intersect(0, 0, getWidth(), getHeight())) {
            clip.setEmpty();
            updateMask(null, true);
            return;
        }
        if (!sceneToLocal.equals(inverse)) {
            sceneToLocal.set(inverse);
            invalidate();
        }
        updateMask(value.shader, true);
    }

    private void updateMask(Shader shader, boolean useClip) {
        if (clipped != useClip || (useClip && !clip.equals(lastClip))) {
            lastClip.set(clip);
            setClipBounds(useClip ? clip : null);
            clipped = useClip;
        }
        if (mask.getShader() != shader) {
            mask.setShader(shader);
            invalidate();
        }
    }

    boolean visibleInRail() { return !clipped || !lastClip.isEmpty(); }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (edges != null) setRailFade(edges);
    }

    @Override public void draw(Canvas canvas) {
        if (mask.getShader() == null) {
            super.draw(canvas);
            return;
        }
        // Compositing on this local layer preserves the actual wallpaper behind the preview.
        int save = canvas.saveLayer(clip.left, clip.top, clip.right, clip.bottom, null);
        super.draw(canvas);
        canvas.concat(sceneToLocal);
        canvas.drawPaint(mask);
        canvas.restoreToCount(save);
    }
}
