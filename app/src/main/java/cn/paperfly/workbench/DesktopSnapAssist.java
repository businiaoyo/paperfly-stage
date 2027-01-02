package cn.paperfly.workbench;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.View.MeasureSpec;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;

import cn.paperfly.workbench.DesktopSession.Snap;
import cn.paperfly.workbench.DesktopSession.Window;
import cn.paperfly.workbench.model.SnapTemplate;
import cn.paperfly.workbench.model.SnapTemplate.Slot;
import cn.paperfly.workbench.model.SnapTemplate.Template;

import static cn.paperfly.workbench.WorkbenchUi.dp;

/**
 * Snap Assist: offers vacant slots adjacent to a newly snapped window, with
 * window thumbnails rendered inside the empty slot itself (Windows 11 style).
 * Pure table query for vacancies; UI lives in the non-modal DesktopSnapOverlay.
 */
final class DesktopSnapAssist {
    private DesktopSnapAssist() {}

    static final class Candidate {
        final String id;
        final String name;
        final Drawable icon;

        Candidate(String id, String name, Drawable icon) {
            this.id = id;
            this.name = name;
            this.icon = icon;
        }
    }

    /** Windows that still have no slot in the currently locked template.
     *  Floating windows always qualify; a window snapped to a different layout
     *  (or to a slot this template does not contain) is also unplaced for this
     *  template and may be offered a slot. Windows already occupying a slot of
     *  the locked template are placed and never re-offered, and maximized or
     *  minimized windows are excluded. Focus changes never call this. */
    static boolean assistCandidate(DesktopSession session, Window peer, Window target) {
        if (session == null || peer == null || target == null) return false;
        if (peer == target || peer.minimized) return false;
        Snap snap = session.snapped(peer);
        if (snap == null || snap == Snap.NONE) return true;
        if (snap == Snap.FULL) return false;
        Template tpl = session.lastSnapTemplate();
        if (tpl == null || !session.activeTemplateInUse()) return false;
        for (Slot slot : tpl.slots) {
            if (session.sameSlot(slot, snap.slot)) return false;
        }
        return true;
    }

    /** Fraction of a floating window covered by the live snapped template.
     *  Pure geometry so visibility-driven assist can be unit-tested on the JVM. */
    static float occlusionRatio(DesktopSession session, Window floating, Window snapped) {
        if (!assistCandidate(session, floating, snapped)) return 0f;
        Template tpl = session.lastSnapTemplate();
        if (tpl == null || !session.activeTemplateInUse()) return 0f;
        float area = Math.max(1f, floating.width * floating.height);
        float covered = 0f;
        for (Slot slot : tpl.slots) {
            float[] b = session.slotBounds(slot);
            float ix = Math.max(0f, Math.min(floating.left + floating.width, b[2])
                    - Math.max(floating.left, b[0]));
            float iy = Math.max(0f, Math.min(floating.top + floating.height, b[3])
                    - Math.max(floating.top, b[1]));
            covered += ix * iy;
        }
        return Math.min(1f, covered / area);
    }

    /** A floating window counts as obscured once a third of it sits behind the
     *  snapped layout — the case where the user actually needs a way to place it. */
    static boolean obscured(DesktopSession session, Window floating, Window snapped) {
        return occlusionRatio(session, floating, snapped) >= 0.35f;
    }

    /** Offer an obscured floating window a slot in the full locked template.
     *  Skipping or tapping outside keeps it floating — never forced. */
    static void showReplacement(DesktopSnapOverlay overlay, DesktopSession session,
                                Window snapped, Candidate candidate,
                                Consumer<Slot> onPick, Runnable onSkip) {
        Template tpl = session.lastSnapTemplate();
        if (tpl == null || !session.activeTemplateInUse() || overlay == null) return;
        Context c = overlay.getContext();
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int availW = dm.widthPixels, availH = dm.heightPixels;
        int w = Math.max(dp(c, 240), Math.min(availW - dp(c, 24), Math.round(availW * 0.66f)));
        int x = Math.max(dp(c, 12), (availW - w) / 2);
        int y = Math.max(dp(c, 12), availH / 6);
        int maxH = Math.max(dp(c, 180), availH - y - dp(c, 12));

        LinearLayout panel = WorkbenchUi.column(c);
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 14));
        panel.setBackground(WorkbenchUi.shape(c, 0xd911141b, 18));
        panel.setClickable(true);

        TextView heading = WorkbenchUi.text(c, "把「" + candidate.name + "」放进哪个位置？",
                12.5f, WorkbenchUi.MUTED_READABLE);
        heading.setPadding(0, 0, 0, dp(c, 10));
        panel.addView(heading, new LinearLayout.LayoutParams(-2, -2));

        View card = DesktopSnapLayoutPicker.replacementCard(c, session, tpl,
                session.snapshot(), snapped, slot -> {
                    overlay.dismiss();
                    onPick.accept(slot);
                });
        panel.addView(card, new LinearLayout.LayoutParams(-2, -2));

        WorkbenchUi.space(panel, 8);
        TextView skip = WorkbenchUi.text(c, "暂不填入，保持浮动", 11f, WorkbenchUi.MUTED_READABLE);
        skip.setGravity(Gravity.CENTER);
        skip.setPadding(dp(c, 8), dp(c, 4), dp(c, 8), dp(c, 4));
        skip.setClickable(true);
        skip.setBackground(WorkbenchUi.shape(c, 0x18ffffff, 8));
        skip.setOnClickListener(v -> {
            overlay.dismiss();
            if (onSkip != null) onSkip.run();
        });
        panel.addView(skip, new LinearLayout.LayoutParams(-2, -2));

        panel.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST));
        overlay.show(panel, x, y, w, Math.min(panel.getMeasuredHeight(), maxH));
    }

    static final class Vacancy {
        final String templateId;
        final int group;
        final Slot slot;

        Vacancy(String templateId, int group, Slot slot) {
            this.templateId = templateId;
            this.group = group;
            this.slot = slot;
        }
    }

    /** Pure table query: which vacancy groups should get their own candidate strip. */
    static ArrayList<Vacancy> vacancies(DesktopSession session, Window snapped) {
        ArrayList<Vacancy> out = new ArrayList<>();
        Snap current = session.snapped(snapped);
        if (current == null || current == Snap.NONE || current.slot == null) return out;
        List<Window> windows = session.snapshot();
        // Template is locked once when the window snaps (picker choice or single
        // edge inference). Assist only reads it, so fill rounds never re-guess.
        Template best = session.lastSnapTemplate();
        if (best == null || !session.activeTemplateInUse()) return out;
        boolean contains = false;
        if (best != null) {
            for (Slot slot : best.slots) {
                if (session.sameSlot(slot, current.slot)) { contains = true; break; }
            }
        }
        if (!contains) return out;
        LinkedHashMap<Integer, Slot> groups = new LinkedHashMap<>();
        for (int i = 0; i < best.slots.length; i++) {
            Slot slot = best.slots[i];
            if (occupied(slot, session, windows)) continue;
            // Never recommend a vacancy narrower than the screen can show readably.
            if (current.slot != slot && !session.slotFits(slot)) continue;
            groups.putIfAbsent(best.assistGroups[i], slot);
        }
        for (java.util.Map.Entry<Integer, Slot> e : groups.entrySet()) {
            out.add(new Vacancy(best.id, e.getKey(), e.getValue()));
        }
        return out;
    }

    private static boolean occupied(Slot slot, DesktopSession session, List<Window> windows) {
        for (Window w : windows) {
            if (session.occupiesSlot(w, slot)) return true;
        }
        return false;
    }

    /** Show candidate thumbnails inside the first vacant slot; callers re-invoke to fill further groups. */
    static void show(DesktopSnapOverlay overlay, DesktopSession session, Window snapped,
                     List<Candidate> candidates, Consumer<Candidate> onPick, Runnable onSkip) {
        if (candidates == null || candidates.isEmpty()) return;
        ArrayList<Vacancy> vacancies = vacancies(session, snapped);
        if (vacancies.isEmpty()) return;
        Context c = overlay.getContext();
        float[] bounds = session.slotBounds(vacancies.get(0).slot);
        int availW = overlay.getWidth() > 0 ? overlay.getWidth() : c.getResources().getDisplayMetrics().widthPixels;
        // Match the layout picker's discipline: never let a wide vacancy turn the
        // candidate strip into a full-screen sheet that blocks both sides.
        int w = Math.max(dp(c, 80), Math.round(bounds[2] - bounds[0]));
        w = Math.min(w, Math.max(dp(c, 240), Math.round(availW * 0.6f)));
        int x = Math.round(bounds[0] + (bounds[2] - bounds[0] - w) / 2);
        x = Math.max(dp(c, 12), Math.min(x, availW - w - dp(c, 12)));
        int y = Math.round(bounds[1]);
        int h = Math.max(dp(c, 80), Math.round(bounds[3] - bounds[1]));

        LinearLayout panel = WorkbenchUi.column(c);
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
        panel.setBackground(WorkbenchUi.shape(c, 0xd911141b, 18));
        panel.setClickable(true);

        TextView heading = WorkbenchUi.text(c, "选择窗口填入空位",
                12.5f, WorkbenchUi.MUTED_READABLE);
        heading.setPadding(0, 0, 0, dp(c, 10));
        panel.addView(heading, new LinearLayout.LayoutParams(-2, -2));

        int maxCols = Math.max(1, Math.min(4, (w - dp(c, 24)) / dp(c, 130)));
        int limit = maxCols * 2;
        int cardW = Math.min(dp(c, 148), (w - dp(c, 24) - dp(c, 8) * (maxCols - 1)) / maxCols);
        int cardH = Math.min(dp(c, 108), Math.max(dp(c, 76), h - dp(c, 64)));
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER);
        int shown = 0;
        for (Candidate candidate : candidates) {
            if (shown >= limit) break;
            View card = thumbnailCard(c, candidate, cardW, cardH);
            card.setOnClickListener(v -> {
                overlay.dismiss();
                onPick.accept(candidate);
            });
            row.addView(card, new LinearLayout.LayoutParams(cardW, cardH));
            shown++;
            if (shown % maxCols == 0 && shown < Math.min(candidates.size(), limit)) {
                panel.addView(row, new LinearLayout.LayoutParams(-2, -2));
                WorkbenchUi.space(panel, 8);
                row = new LinearLayout(c);
                row.setGravity(Gravity.CENTER);
            }
        }
        panel.addView(row, new LinearLayout.LayoutParams(-2, -2));

        int omitted = candidates.size() - Math.min(candidates.size(), limit);
        if (omitted > 0) {
            WorkbenchUi.space(panel, 5);
            TextView more = WorkbenchUi.text(c,
                    "另有 " + omitted + " 个窗口未显示，可在布局选择器中调整",
                    10.5f, WorkbenchUi.MUTED_READABLE);
            more.setGravity(Gravity.CENTER);
            panel.addView(more, new LinearLayout.LayoutParams(-2, -2));
        }

        // The user may deliberately keep the vacancy empty: an explicit skip keeps
        // that choice one tap away instead of only the outside-tap dismissal.
        WorkbenchUi.space(panel, 6);
        TextView skip = WorkbenchUi.text(c, "暂不填入，保持空位", 11f, WorkbenchUi.MUTED_READABLE);
        skip.setGravity(Gravity.CENTER);
        skip.setPadding(dp(c, 8), dp(c, 4), dp(c, 8), dp(c, 4));
        skip.setClickable(true);
        skip.setBackground(WorkbenchUi.shape(c, 0x18ffffff, 8));
        skip.setOnClickListener(v -> {
            overlay.dismiss();
            if (onSkip != null) onSkip.run();
        });
        panel.addView(skip, new LinearLayout.LayoutParams(-2, -2));

        panel.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST));
        overlay.show(panel, x, y, w, Math.min(h, panel.getMeasuredHeight()));
    }

    private static View thumbnailCard(Context c, Candidate candidate, int w, int h) {
        LinearLayout card = WorkbenchUi.column(c);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(c, 6), dp(c, 6), dp(c, 6), dp(c, 6));
        card.setBackground(WorkbenchUi.shape(c, 0x24ffffff, 10));
        card.setContentDescription("填入 " + candidate.name);

        LinearLayout titleBar = new LinearLayout(c);
        titleBar.setGravity(Gravity.CENTER_VERTICAL);
        titleBar.setPadding(dp(c, 6), 0, dp(c, 6), 0);
        titleBar.setBackground(WorkbenchUi.shape(c, 0xcc232834, 7));
        titleBar.addView(WorkbenchUi.text(c, "...", 10f, 0xaa9aa4b2), new LinearLayout.LayoutParams(-2, -2));
        card.addView(titleBar, new LinearLayout.LayoutParams(-1, dp(c, 15)));
        WorkbenchUi.space(card, 6);

        ImageView icon = new ImageView(c);
        Drawable drawable = candidate.icon;
        if (drawable != null) {
            icon.setImageDrawable(drawable.getConstantState() == null
                    ? drawable : drawable.getConstantState().newDrawable(c.getResources()).mutate());
        } else {
            icon.setImageDrawable(new WorkbenchIcon(WorkbenchIcon.Kind.APPS, WorkbenchUi.INK));
        }
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int iconSize = Math.max(dp(c, 24), Math.min(dp(c, 40), h / 3));
        card.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
        WorkbenchUi.space(card, 5);

        TextView label = WorkbenchUi.text(c, candidate.name, 11.5f, WorkbenchUi.INK);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(1);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(label, new LinearLayout.LayoutParams(-1, -2));
        return card;
    }
}
