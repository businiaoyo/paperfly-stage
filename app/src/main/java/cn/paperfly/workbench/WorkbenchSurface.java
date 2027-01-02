package cn.paperfly.workbench;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;

/** Native rounded surface with optional hairline outer rim and subtle top edge glint. */
final class WorkbenchSurface extends GradientDrawable {
    private final Paint light;
    private final float radius;

    WorkbenchSurface(Context context, float radiusDp, int top, int bottom, int rim, int highlight) {
        super(Orientation.TOP_BOTTOM, new int[]{top, bottom});
        radius = WorkbenchUi.dp(context, radiusDp);
        setCornerRadius(radius);
        if (rim != 0) setStroke(1, rim);
        if (highlight != 0) {
            light = new Paint();
            light.setColor(highlight);
        } else {
            light = null;
        }
    }

    @Override public void draw(Canvas canvas) {
        super.draw(canvas);
        if (light == null) return;
        Rect bounds = getBounds();
        float inset = Math.min(radius, bounds.height() * .5f);
        if (bounds.width() > 2 * inset) {
            canvas.drawRect(bounds.left + inset, bounds.top, bounds.right - inset, bounds.top + 1, light);
        }
    }
}
