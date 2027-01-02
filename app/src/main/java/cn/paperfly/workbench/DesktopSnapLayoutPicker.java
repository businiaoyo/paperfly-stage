package cn.paperfly.workbench;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.View.MeasureSpec;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import cn.paperfly.workbench.DesktopSession.Snap;
import cn.paperfly.workbench.DesktopSession.Window;
import cn.paperfly.workbench.model.SnapTemplate;
import cn.paperfly.workbench.model.SnapTemplate.Slot;
import cn.paperfly.workbench.model.SnapTemplate.Template;

import static cn.paperfly.workbench.WorkbenchUi.dp;

/**
 * Windows 11 style snap layout picker (Snap bar and Snap flyout).
 *
 * Both surfaces share {@link SnapTemplate} and render live slot occupancy. Each
 * tile is its own click target, so tapping a specific zone of a layout snaps to
 * that exact slot instead of guessing a primary slot. Rendered inside the
 * non-modal {@link DesktopSnapOverlay}; never a blocking dialog.
 */
final class DesktopSnapLayoutPicker {
    // Occupancy uses diagonal hatch shading, not a dark solid fill: on the dark
    // picker panel a low-contrast solid is indistinguishable from an empty slot.
    // Empty slots stay clean with a crisp outline; hatched slots read as "taken"
    // regardless of panel brightness or color vision. No slot is auto-highlighted
    // (Windows 11 only highlights on hover/press).
    private static final int OCCUPIED_FILL = 0x10ffffff;
    private static final int OCCUPIED_HATCH = 0x9fc4d8f0;
    private static final int OCCUPIED_STROKE = 0x44ffffff;
    private static final int CURRENT_FILL = 0x0cffffff;
    private static final int CURRENT_HATCH = 0x9f8ce0ff;
    private static final int CURRENT_STROKE = 0x77ffffff;
    private static final int VACANT_FILL = 0x08ffffff;
    private static final int VACANT_STROKE = 0x77ffffff;
    private static final int GAP_DP = 3;
    private static final int CELL_W_DP = 88;
    private static final int CELL_H_DP = 56;

    private DesktopSnapLayoutPicker() {}

    /** Resolve the enum index for a template slot; templates are the single geometry source. */
    static Snap snapFor(Slot slot) {
        for (Snap snap : Snap.values()) {
            if (snap.slot == slot) return snap;
        }
        return Snap.NONE;
    }

    /** Show either the top Snap bar (horizontal) or the maximize-button Snap flyout (grid).
     *  anchorRight/anchorBottom locate the maximize button in overlay coordinates. */
    static void show(DesktopSnapOverlay overlay, DesktopSession session, Window target,
                     float anchorRight, float anchorBottom, boolean horizontal,
                     boolean preferVertical,
                     java.util.function.BiConsumer<Template, Slot> onPick) {
        // The overlay is GONE until its first show, so on first use after a cold
        // start it has never been laid out and reads 0x0. A GONE view is skipped
        // by every layout pass, so deferring "until laid out" would defer forever;
        // fall back to the window root, then to display metrics, instead.
        Context c = overlay.getContext();
        int availW = overlay.getWidth();
        if (availW <= 0) availW = overlay.getRootView().getWidth();
        if (availW <= 0) availW = c.getResources().getDisplayMetrics().widthPixels;
        int availH = overlay.getHeight();
        if (availH <= 0) availH = overlay.getRootView().getHeight();
        if (availH <= 0) availH = c.getResources().getDisplayMetrics().heightPixels;
        // Portrait work areas lead with vertically-stacked layouts; the template
        // set itself is unchanged (see SnapTemplate.ordered).
        float[] workArea = session.slotBounds(SnapTemplate.FULL);
        boolean portrait = (workArea[2] - workArea[0]) < (workArea[3] - workArea[1]);
        Template[] ordered = orderedFor(session, portrait, preferVertical);
        float density = c.getResources().getDisplayMetrics().density;
        int availDp = Math.round(availW / density);
        // All nine templates stay visible; geometry-unavailable ones are sorted
        // to the tail and rendered as grey, disabled cards (alpha .45, no tile
        // taps). That makes the disabled state explicit on narrow portrait phones
        // instead of silently hiding thirds / quadrants. Both surfaces read the
        // same policy as DesktopSession.snapEntryEnabled(), so the menu, drag
        // gates and picker can never disagree about what is available.
        Template[] shown = ordered;
        if (shown.length == 0) return;
        int stripLimit = (!portrait && availDp >= 1000) ? 6 : 4;
        int gridCols = 3;
        int visibleCols = horizontal ? Math.min(stripLimit, shown.length) : gridCols;
        List<Window> windows = session.snapshot();
        LinearLayout panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(WorkbenchUi.menuPanel(c, 22));
        panel.setPadding(dp(c, 8), dp(c, 8), dp(c, 8), dp(c, 8));
        // Scale preview cells with the available width: compact on narrow screens,
        // larger (more legible) previews on tablets and external displays. Clamped
        // so neither extreme gets silly; gaps and paddings stay fixed.
        float cellScale = Math.max(0.75f, Math.min(1.20f, availDp / 900f));
        int cellW = Math.round(dp(c, CELL_W_DP) * cellScale);
        int cellH = Math.round(dp(c, CELL_H_DP) * cellScale);
        int cellFootprint = cellW + dp(c, 16);
        int cols = visibleCols;
        if (horizontal) {
            HorizontalScrollView strip = new HorizontalScrollView(c);
            strip.setHorizontalScrollBarEnabled(false);
            strip.setOverScrollMode(View.OVER_SCROLL_NEVER);
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            for (Template template : shown) {
                row.addView(templateCell(c, session, template, windows, target, cellW, cellH,
                        (tpl, slot) -> onPick.accept(tpl, slot)), new LinearLayout.LayoutParams(-2, -2));
            }
            strip.addView(row);
            FrameLayout scroller = new FrameLayout(c);
            scroller.addView(strip, new FrameLayout.LayoutParams(-1, -2));
            if (shown.length > visibleCols) {
                int page = Math.max(dp(c, 140), cellFootprint * Math.max(1, visibleCols - 1));
                TextView left = new TextView(c);
                TextView right = new TextView(c);
                configureArrow(left, "‹", Gravity.START);
                configureArrow(right, "›", Gravity.END);
                left.setOnClickListener(v -> strip.scrollBy(-page, 0));
                right.setOnClickListener(v -> strip.scrollBy(page, 0));
                scroller.addView(left, arrowParams(c, Gravity.START));
                scroller.addView(right, arrowParams(c, Gravity.END));
            }
            panel.addView(scroller, new LinearLayout.LayoutParams(-1, -2));
        } else {
            LinearLayout grid = new LinearLayout(c);
            grid.setOrientation(LinearLayout.VERTICAL);
            grid.setGravity(Gravity.CENTER);
            int rows = (shown.length + gridCols - 1) / gridCols;
            for (int r = 0; r < rows; r++) {
                LinearLayout line = new LinearLayout(c);
                line.setGravity(Gravity.CENTER);
                int start = r * gridCols;
                int end = Math.min(start + gridCols, shown.length);
                for (int i = start; i < end; i++) {
                    Template template = shown[i];
                    line.addView(templateCell(c, session, template, windows, target, cellW, cellH,
                            (tpl, slot) -> onPick.accept(tpl, slot)), new LinearLayout.LayoutParams(-2, -2));
                }
                grid.addView(line, new LinearLayout.LayoutParams(-1, -2));
                if (r < rows - 1) WorkbenchUi.space(grid, 6);
            }
            panel.addView(grid, new LinearLayout.LayoutParams(-1, -2));
        }
        // The horizontal Snap bar caps at ~60% of the screen width: centred,
        // leaving both side regions visible; the other templates scroll inside.
        int cap = horizontal ? Math.round(availW * 0.6f) : availW - dp(c, 24);
        int w = Math.min(cols * cellFootprint + dp(c, 16), cap);
        w = Math.max(dp(c, 240), w);
        panel.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(availH, MeasureSpec.AT_MOST));
        int h = panel.getMeasuredHeight();
        int x, y;
        if (horizontal) {
            // Horizontally centred, anchored to the top of the work area (Snap bar).
            float[] work = session.slotBounds(SnapTemplate.FULL);
            int[] origin = DesktopSnapTrigger.topBarOrigin(availW, w,
                    Math.round(work[1]), dp(c, 8), dp(c, 12));
            x = origin[0];
            y = origin[1];
        } else {
            // Snap flyout drops just below the maximize button that launched it,
            // right-aligned to that button, clamped inside the overlay.
            x = Math.round(anchorRight) - w;
            y = Math.round(anchorBottom + dp(c, 8));
            x = Math.max(dp(c, 12), Math.min(x, availW - w - dp(c, 12)));
            y = Math.max(dp(c, 12), Math.min(y, availH - h - dp(c, 12)));
        }
        overlay.show(panel, x, y, w, h);
    }

    private static void configureArrow(TextView arrow, String glyph, int gravity) {
        arrow.setText(glyph);
        arrow.setTextSize(22);
        arrow.setTextColor(0xddffffff);
        arrow.setGravity(Gravity.CENTER);
        arrow.setBackground(WorkbenchUi.shape(arrow.getContext(), 0x990c0c10, 8));
        arrow.setContentDescription(gravity == Gravity.START ? "上一组布局" : "下一组布局");
    }

    private static FrameLayout.LayoutParams arrowParams(Context c, int gravity) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(c, 26), dp(c, 64),
                gravity | Gravity.CENTER_VERTICAL);
        return lp;
    }

    /** Single source of truth for a slot's visual and semantic state in the picker.
     *  CURRENT is the slot held by the window that opened this picker — it must
     *  never look like a vacancy, nor count as a replacement candidate. */
    enum SlotState { VACANT, CURRENT, OCCUPIED }

    static SlotState slotState(DesktopSession session, Slot slot, List<Window> windows, Window target) {
        if (target != null && session.occupiesSlot(target, slot)) return SlotState.CURRENT;
        for (Window w : windows) {
            if (w != target && session.occupiesSlot(w, slot)) return SlotState.OCCUPIED;
        }
        return SlotState.VACANT;
    }

    /** First genuinely vacant, sufficiently large slot; used only when the card
     *  itself is tapped. The CURRENT window's own slot is skipped. */
    static Slot primarySlot(DesktopSession session, Template template, List<Window> windows, Window target) {
        for (Slot slot : template.slots) {
            if (slotState(session, slot, windows, target) == SlotState.VACANT
                    && session.slotFits(slot)) return slot;
        }
        return null;
    }

    /** When every slot of a liked template is taken, tapping the card replaces
     *  the occupied slot closest in size to the newcomer instead of doing nothing.
     *  CURRENT is excluded: the user cannot displace the window being placed. */
    static Slot replaceSlot(DesktopSession session, Template template, List<Window> windows, Window target) {
        Slot best = null;
        float bestDiff = Float.MAX_VALUE;
        float targetArea = Math.max(1f, target.width * target.height);
        for (Slot slot : template.slots) {
            if (!session.slotFits(slot)
                    || slotState(session, slot, windows, target) != SlotState.OCCUPIED) continue;
            float area = Math.max(1f, (slot.x1 - slot.x0) * (slot.y1 - slot.y0));
            float diff = Math.abs(area - targetArea);
            if (diff < bestDiff) { bestDiff = diff; best = slot; }
        }
        return best;
    }

    private static boolean isOccupied(DesktopSession session, Slot slot, List<Window> windows, Window target) {
        return slotState(session, slot, windows, target) == SlotState.OCCUPIED;
    }

    /** One-template card used when an obscured floating window is offered a
     *  replacement slot. Reuses the exact three-state visuals and tile taps of
     *  the picker; the snapped window's own slot cannot be its own target. */
    static View replacementCard(Context c, DesktopSession session, Template template,
                                List<Window> windows, Window current,
                                java.util.function.Consumer<Slot> onPick) {
        int cellW = Math.round(dp(c, 220));
        int cellH = Math.round(dp(c, 130));
        return templateCell(c, session, template, windows, current, cellW, cellH,
                (tpl, slot) -> {
                    DesktopSession.Snap cur = session.snapped(current);
                    if (cur != null && cur.slot != null && session.sameSlot(slot, cur.slot)) return;
                    onPick.accept(slot);
                });
    }

    private static View templateCell(Context c, DesktopSession session, Template template,
                                     List<Window> windows, Window target,
                                     int cellW, int cellH,
                                     java.util.function.BiConsumer<Template, Slot> onPick) {
        int w = cellW, h = cellH;
        FrameLayout icon = new FrameLayout(c);
        boolean unavailable = unavailableTemplate(session, template);
        Slot firstFree = unavailable ? null : primarySlot(session, template, windows, target);
        final Slot fallback = unavailable ? null
                : (firstFree != null ? firstFree : replaceSlot(session, template, windows, target));
        int gap = dp(c, GAP_DP);
        for (Slot slot : template.slots) {
            SlotState state = slotState(session, slot, windows, target);
            int fill = state == SlotState.OCCUPIED ? OCCUPIED_FILL
                    : state == SlotState.CURRENT ? CURRENT_FILL : VACANT_FILL;
            int stroke = state == SlotState.OCCUPIED ? OCCUPIED_STROKE
                    : state == SlotState.CURRENT ? CURRENT_STROKE : VACANT_STROKE;
            GradientDrawable shape = WorkbenchUi.shape(c, fill, 3);
            shape.setStroke(Math.max(1, dp(c, state == SlotState.VACANT ? .9f : .6f)), stroke);
            Drawable tileBg = shape;
            if (state != SlotState.VACANT) {
                int hatch = state == SlotState.CURRENT ? CURRENT_HATCH : OCCUPIED_HATCH;
                // CURRENT uses reverse 45° (\); another window's slot uses forward
                // 45° (/). Both stay legible on the dark panel without a solid shadow.
                int dir = state == SlotState.CURRENT ? -1 : 1;
                LayerDrawable layers = new LayerDrawable(new Drawable[]{
                        shape, new HatchDrawable(hatch, dp(c, 7), dir)
                });
                layers.setLayerInset(1, 1, 1, 1, 1);
                tileBg = layers;
            }
            View tile = new View(c);
            tile.setBackground(tileBg);
            int left = Math.round(slot.x0 * w) + (slot.x0 > 0 ? gap / 2 : 0);
            int top = Math.round(slot.y0 * h) + (slot.y0 > 0 ? gap / 2 : 0);
            int right = Math.round(slot.x1 * w) - (slot.x1 < 1 ? gap / 2 : 0);
            int bottom = Math.round(slot.y1 * h) - (slot.y1 < 1 ? gap / 2 : 0);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(right - left, bottom - top);
            lp.leftMargin = left;
            lp.topMargin = top;
            // A filled tile replaces its occupant rather than stacking on top;
            // unreadably narrow tiles stay display-only.
            if (session.slotFits(slot) && !unavailable) {
                tile.setContentDescription(state == SlotState.OCCUPIED ? "替换该位置的窗口"
                        : state == SlotState.CURRENT ? "当前窗口所在位置" : "填入空位");
                tile.setOnClickListener(v -> {
                    onPick.accept(template, slot);
                });
            } else {
                tile.setEnabled(false);
            }
            icon.addView(tile, lp);
        }
        FrameLayout cell = new FrameLayout(c);
        cell.setPadding(dp(c, 8), dp(c, 7), dp(c, 8), dp(c, 7));
        cell.setFocusable(!unavailable);
        cell.setEnabled(!unavailable);
        if (unavailable) cell.setAlpha(.45f);
        cell.setBackground(WorkbenchUi.touch(c, 0, 11));
        cell.setContentDescription(unavailable
                ? "贴靠布局 " + template.id + "（当前屏幕尺寸不可用）"
                : "贴靠布局 " + template.id);
        cell.setOnClickListener(v -> {
            if (fallback != null) onPick.accept(template, fallback);
        });
        cell.addView(icon, new FrameLayout.LayoutParams(w, h, Gravity.CENTER));
        return cell;
    }

    /** Human-readable slot name. Full-height 3/4-column templates must NOT use
     *  x0 < 0.5 to decide left vs right: THIRD_MID (1/3..2/3) and HALF_MID
     *  (1/4..3/4) both start left of centre, so they used to be labelled "左半屏"
     *  and the one-tap fill button showed the same name twice. */
    static String slotLabel(Slot s) {
        float w = s.x1 - s.x0, h = s.y1 - s.y0;
        if (w >= 0.9f && h >= 0.9f) return "整个屏幕";
        if (w > 0.6f && h <= 0.6f) return s.y0 < 0.5f ? "上半屏" : "下半屏";
        if (h > 0.6f && w <= 0.6f) {
            if (s.x0 <= .001f) return "左侧" + (w >= .45f ? "半屏" : "窄栏");
            if (s.x1 >= .999f) return "右侧" + (w >= .45f ? "半屏" : "窄栏");
            return "中间" + (w >= .45f ? "大栏" : "栏");
        }
        StringBuilder b = new StringBuilder();
        if (s.x1 <= 0.5f) b.append("左"); else if (s.x0 >= 0.5f) b.append("右");
        if (s.y1 <= 0.5f) b.append("上"); else if (s.y0 >= 0.5f) b.append("下");
        return b.length() == 0 ? "空位" : b.toString();
    }

    /** Order templates by what the newcomer actually needs: the locked template
     *  while it still has a usable vacancy, otherwise the count of floating
     *  windows (all of which are waiting for a slot). Counting every snapped
     *  window used to push 3-slot templates off the first strip once 4 apps were
     *  open, even though the user was in the middle of filling a 3-slot layout. */
    static Template[] orderedFor(DesktopSession session, boolean portrait) {
        return orderedFor(session, portrait, false);
    }

    static Template[] orderedFor(DesktopSession session, boolean portrait, boolean preferVertical) {
        List<Window> windows = session.snapshot();
        Template[] ordered = SnapTemplate.ordered(portrait, targetSlots(session, windows));
        if (preferVertical) ordered = preferTallSlots(session, ordered);
        Template locked = session.lastSnapTemplate();
        if (locked != null && session.activeTemplateInUse() && hasFreeSlot(session, locked, windows)
                && !unavailableTemplate(session, locked)) {
            Template[] out = new Template[ordered.length];
            out[0] = locked;
            int k = 1;
            for (Template t : ordered) {
                if (t != locked && k < out.length) out[k++] = t;
            }
            ordered = out;
        }
        // Keep all nine templates in order here; show() renders unavailable ones
        // as grey disabled cards at the tail, so the first 4/6 cards are always
        // usable while the disabled state remains visible to the user.
        Template[] out = new Template[ordered.length];
        int k = 0;
        for (Template t : ordered) if (!unavailableTemplate(session, t)) out[k++] = t;
        for (Template t : ordered) if (unavailableTemplate(session, t)) out[k++] = t;
        return out;
    }

    /** For a fixed-portrait app on a landscape work area, lead with templates
     *  whose narrowest usable slot is tallest (smallest width/height ratio). A
     *  portrait-locked virtual display is a vertical strip; dropping it into a
     *  wide, flat quadrant leaves blank margins on both sides. Ordering only —
     *  every fitting template stays selectable. */
    static Template[] preferTallSlots(DesktopSession session, Template[] ordered) {
        Template[] out = ordered.clone();
        java.util.Arrays.sort(out, java.util.Comparator.comparingDouble(
                t -> tallestSlotRatio(session, t)));
        return out;
    }

    private static double tallestSlotRatio(DesktopSession session, Template t) {
        double best = Double.MAX_VALUE;
        for (Slot slot : t.slots) {
            if (!session.slotFits(slot)) continue;
            float[] b = session.slotBounds(slot);
            float w = Math.max(1f, b[2] - b[0]);
            float h = Math.max(1f, b[3] - b[1]);
            best = Math.min(best, (double) w / h);
        }
        return best;
    }

    static boolean unavailableTemplate(DesktopSession session, Template template) {
        return !session.templateAvailable(template);
    }

    /** Drop templates that cannot be snapped in the current work area. */
    static Template[] availableOnly(DesktopSession session, Template[] ordered) {
        java.util.ArrayList<Template> usable = new java.util.ArrayList<>();
        for (Template t : ordered) {
            if (!unavailableTemplate(session, t)) usable.add(t);
        }
        return usable.toArray(new Template[0]);
    }

    /** Target slot count for dynamic ordering. A locked template with a usable
     *  vacancy wins outright; otherwise all floating (non-minimized) windows
     *  need slots, including the newcomer that opened the picker. */
    static int targetSlots(DesktopSession session, List<Window> windows) {
        Template locked = session.lastSnapTemplate();
        if (locked != null && session.activeTemplateInUse() && hasFreeSlot(session, locked, windows)) {
            return locked.slots.length;
        }
        int floating = 0;
        for (Window w : windows) {
            if (!w.minimized && session.snapped(w) == DesktopSession.Snap.NONE) floating++;
        }
        return Math.max(2, floating);
    }

    private static boolean hasFreeSlot(DesktopSession session, Template template, List<Window> windows) {
        for (Slot slot : template.slots) {
            if (!isOccupied(session, slot, windows, null) && session.slotFits(slot)) return true;
        }
        return false;
    }

    /** Number of visible (non-minimized) windows; kept for diagnostics. */
    private static int liveWindows(DesktopSession session) {
        int n = 0;
        for (Window w : session.snapshot()) if (!w.minimized) n++;
        return n;
    }

    /** Diagonal hatch shading for taken slots — the "阴影" semantics without
     *  relying on luminance contrast against a dark picker panel. dir=+1 draws
     *  forward 45° (/) for another window, dir=-1 reverse 45° (\) for CURRENT. */
    private static final class HatchDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float step;
        private final int dir;
        HatchDrawable(int color, float stepPx, int dir) {
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, stepPx * 0.22f));
            step = Math.max(3f, stepPx);
            this.dir = dir;
        }
        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            for (int d = -h; d < w; d += Math.round(step)) {
                if (dir < 0) canvas.drawLine(b.left + d, b.top, b.left + d + h, b.bottom, paint);
                else canvas.drawLine(b.left + d, b.bottom, b.left + d + h, b.top, paint);
            }
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
