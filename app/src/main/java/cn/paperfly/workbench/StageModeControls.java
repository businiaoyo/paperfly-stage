package cn.paperfly.workbench;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import cn.paperfly.workbench.WorkbenchIcon.Kind;
import cn.paperfly.workbench.model.WindowPreferences;
import cn.paperfly.workbench.model.WindowPreferences.Option;
import cn.paperfly.workbench.model.WindowPreferences.TaskbarHeight;
import cn.paperfly.workbench.model.WorkspaceMode;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static cn.paperfly.workbench.WorkbenchUi.dp;

/** Inline workspace controls. The host retains ownership of layout and session mutations. */
final class StageModeControls {
    interface Source {
        ParallelLayout.Preset preset();
        int cards();
        void choosePreset(ParallelLayout.Preset preset);
        HyperArrangePanel.RibbonActions ribbon();
        OpenCanvasSession canvas();
        void canvasChanged(boolean overview);
        SpatialCanvasController board();
        SpatialCanvasSession spatial();
        OneStepModeController oneStep();
        WindowPreferences preferences();
        void desktopAppearance(WindowPreferences value);
        void arrangeDesktop(boolean tile);
        void reloadDesktop();
    }

    private StageModeControls() {}

    static LinearLayout row(LinearLayout parent) {
        return row(parent, 9);
    }

    static LinearLayout row(LinearLayout parent, int topGapDp) {
        LinearLayout row = new LinearLayout(parent.getContext());
        row.setBaselineAligned(false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        if (parent.getChildCount() > 0) lp.topMargin = dp(parent.getContext(), topGapDp);
        parent.addView(row, lp);
        return row;
    }

    private static LinearLayout track(LinearLayout parent, int topGapDp) {
        Context c = parent.getContext();
        LinearLayout strip = row(parent, topGapDp);
        int pad = dp(c, 3);
        strip.setPadding(pad, pad, pad, pad);
        strip.setBackground(WorkbenchUi.segmentedTrack(c, 13));
        return strip;
    }

    private static void cell(LinearLayout row, View item, int gapDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (row.getChildCount() > 0) lp.setMarginStart(dp(row.getContext(), gapDp));
        row.addView(item, lp);
    }

    static LinearLayout button(LinearLayout row, String text, Kind icon, Runnable click) {
        Context c = row.getContext();
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER);
        box.setMinimumHeight(dp(c, 38));
        box.setPadding(dp(c, 8), 0, dp(c, 8), 0);
        box.setBackground(WorkbenchUi.touch(c, WorkbenchTokens.ELEVATED, 12));
        box.setFocusable(true);
        box.setContentDescription(text);
        HostPointerIcons.setHand(box);
        box.setOnClickListener(ignored -> click.run());
        if (icon != null) {
            ImageView iv = WorkbenchUi.icon(c, icon, WorkbenchTokens.SECONDARY);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(c, 15), dp(c, 15));
            ilp.setMarginEnd(dp(c, 5));
            box.addView(iv, ilp);
        }
        TextView v = WorkbenchUi.text(c, text, 13, WorkbenchTokens.INK);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        v.setGravity(Gravity.CENTER);
        v.setSingleLine();
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.addView(v, new LinearLayout.LayoutParams(-2, -2));
        cell(row, box, 6);
        return box;
    }

    static boolean compactToolFitsIcon(float availableWidthPx, float labelWidthPx, float iconAllowancePx) {
        return labelWidthPx + iconAllowancePx <= availableWidthPx;
    }

    static void tool(LinearLayout row, String label, Kind kind, Runnable click) {
        tool(row, label, kind, false, click);
    }

    static void tool(LinearLayout row, String label, Kind kind, boolean compactHorizontal, Runnable click) {
        tool(row, label, kind, compactHorizontal, false, click);
    }

    static void tool(LinearLayout row, String label, Kind kind, boolean compactHorizontal,
                     boolean emphasized, Runnable click) {
        Context c = row.getContext();
        int fg = emphasized ? WorkbenchTokens.INK : WorkbenchTokens.SECONDARY;
        if (compactHorizontal) {
            final ImageView iv = kind == null ? null : WorkbenchUi.icon(c, kind, fg);
            final TextView tv = WorkbenchUi.text(c, label, 12, fg);
            tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            tv.setSingleLine();
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            final int iconAllowance = dp(c, 20);
            LinearLayout tile = new LinearLayout(c) {
                @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    if (iv != null) {
                        int avail = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                                ? Integer.MAX_VALUE
                                : Math.max(0, MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight());
                        int targetVis = compactToolFitsIcon(avail, tv.getPaint().measureText(label), iconAllowance)
                                ? View.VISIBLE : View.GONE;
                        if (iv.getVisibility() != targetVis) iv.setVisibility(targetVis);
                    }
                    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                }
            };
            tile.setOrientation(LinearLayout.HORIZONTAL);
            tile.setGravity(Gravity.CENTER);
            tile.setMinimumHeight(dp(c, 46));
            tile.setPadding(dp(c, 6), dp(c, 7), dp(c, 6), dp(c, 7));
            tile.setBackground(emphasized
                    ? WorkbenchUi.touchBorder(c, WorkbenchTokens.ACTIVE_TILE, WorkbenchTokens.RIM, 13)
                    : WorkbenchUi.touch(c, WorkbenchTokens.GROUP, 13));
            tile.setFocusable(true);
            tile.setContentDescription(label);
            HostPointerIcons.setHand(tile);
            tile.setOnClickListener(ignored -> click.run());
            if (iv != null) {
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(c, 15), dp(c, 15));
                ilp.setMarginEnd(dp(c, 5));
                tile.addView(iv, ilp);
            }
            tile.addView(tv, new LinearLayout.LayoutParams(-2, -2));
            cell(row, tile, 6);
            return;
        }
        TextView tile = WorkbenchUi.text(c, label, 12, fg);
        tile.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tile.setGravity(Gravity.CENTER);
        tile.setSingleLine();
        tile.setEllipsize(TextUtils.TruncateAt.END);
        tile.setMinimumHeight(dp(c, 52));
        tile.setPadding(dp(c, 6), dp(c, 8), dp(c, 6), dp(c, 8));
        tile.setBackground(emphasized
                ? WorkbenchUi.touchBorder(c, WorkbenchTokens.ACTIVE_TILE, WorkbenchTokens.RIM, 14)
                : WorkbenchUi.touch(c, WorkbenchTokens.GROUP, 14));
        tile.setFocusable(true);
        HostPointerIcons.setHand(tile);
        tile.setOnClickListener(ignored -> click.run());
        if (kind != null) {
            Drawable icon = new WorkbenchIcon(kind, fg);
            icon.setBounds(0, 0, dp(c, 16), dp(c, 16));
            tile.setCompoundDrawablesRelative(null, icon, null, null);
            tile.setCompoundDrawablePadding(dp(c, 5));
        }
        cell(row, tile, 6);
    }

    private static void switchRow(LinearLayout parent, String label, Kind icon, BooleanSupplier state,
                                  Consumer<Boolean> set, boolean enabled, int topGapDp) {
        Context c = parent.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(c, 42));
        row.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
        row.setBackground(WorkbenchUi.touch(c, 0x08ffffff, 13));
        row.setFocusable(enabled);
        row.setEnabled(enabled);
        row.setAlpha(enabled ? 1f : .44f);
        HostPointerIcons.setHand(row, enabled);

        ImageView glyph = WorkbenchUi.icon(c, icon, WorkbenchTokens.SECONDARY);
        LinearLayout.LayoutParams icoLp = new LinearLayout.LayoutParams(dp(c, 16), dp(c, 16));
        icoLp.setMarginEnd(dp(c, 9));
        row.addView(glyph, icoLp);

        TextView title = WorkbenchUi.text(c, label, 13, WorkbenchTokens.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

        Switch sw = new Switch(c);
        sw.setShowText(false);
        sw.setClickable(false);
        sw.setFocusable(false);
        sw.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        WorkbenchUi.styleCompactSwitch(sw);
        row.addView(sw, new LinearLayout.LayoutParams(-2, -2));

        Runnable refresh = () -> {
            boolean on = state.getAsBoolean();
            sw.setChecked(on);
            glyph.setImageDrawable(new WorkbenchIcon(icon, on ? WorkbenchTokens.INK : WorkbenchTokens.SECONDARY));
            row.setContentDescription(label + (on ? "，已开" : "，已关"));
        };
        row.setOnClickListener(v -> {
            if (!enabled) return;
            set.accept(!state.getAsBoolean());
            refresh.run();
        });
        refresh.run();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        if (parent.getChildCount() > 0) lp.topMargin = dp(c, topGapDp);
        parent.addView(row, lp);
    }

    private static void markBox(LinearLayout key, Kind icon, boolean checked, boolean enabled) {
        key.setEnabled(enabled);
        key.setSelected(checked);
        key.setAlpha(enabled ? 1 : .44f);
        key.setBackground(WorkbenchUi.touch(key.getContext(),
                checked ? WorkbenchTokens.ACCENT : WorkbenchTokens.ELEVATED, 12));
        int color = checked ? WorkbenchTokens.ON_ACCENT : WorkbenchTokens.SECONDARY;
        for (int i = 0; i < key.getChildCount(); i++) {
            View child = key.getChildAt(i);
            if (child instanceof ImageView iv && icon != null) {
                iv.setImageDrawable(new WorkbenchIcon(icon, color));
            } else if (child instanceof TextView tv) {
                tv.setTextColor(color);
            }
        }
    }

    private static void toggle(LinearLayout row, String label, Kind icon, BooleanSupplier state,
                               Consumer<Boolean> set, boolean enabled) {
        LinearLayout key = button(row, label, icon, () -> {});
        Runnable refresh = () -> {
            boolean on = state.getAsBoolean();
            markBox(key, icon, on, enabled);
            key.setContentDescription(label + (on ? "，已开" : "，已关"));
        };
        key.setOnClickListener(v -> { set.accept(!state.getAsBoolean()); refresh.run(); });
        refresh.run();
    }

    static void populate(WorkbenchDialog dialog, LinearLayout parent, WorkspaceMode mode, StageMenu.Actions actions) {
        Context c = parent.getContext();
        Source source = actions;
        LinearLayout card = WorkbenchUi.column(c);
        int pad = dp(c, 11);
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(WorkbenchUi.groupCard(c, WorkbenchTokens.GROUP_RADIUS));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        if (parent.getChildCount() > 0) cardLp.topMargin = dp(c, 9);
        parent.addView(card, cardLp);

        switch (mode) {
            case PARALLEL -> {
                ParallelLayout.Preset preset = source.preset();
                int count = preset == null ? 2 : Math.max(2, preset.tileCount);
                LinearLayout tabs = row(card, 0);
                LinearLayout choices = track(card, 9);
                tabs.addView(new CapsuleSwitcher(c, new String[]{"双窗", "三窗", "四窗"},
                        new Kind[]{Kind.SPLIT, Kind.MULTITASK, Kind.LAYOUT_GRID}, count - 2,
                        i -> presets(choices, i + 2, source)), new LinearLayout.LayoutParams(-1, -2));
                presets(choices, count, source);
                switchRow(card, "三点常驻", Kind.MORE, actions::parallelMenusPinned,
                        actions::setParallelMenusPinned, true, 9);
            }
            case WORKBENCH_WINDOWS -> {
                var layout = actions.layoutInfo();
                var ribbon = source.ribbon();
                LinearLayout commands = row(card, 0);
                button(commands, "恢复列宽", Kind.RESET, () -> dialog.runAfterDismiss(ribbon::resetUniformColumns));
                button(commands, "平铺适屏", Kind.LAYOUT_GRID, () -> dialog.runAfterDismiss(ribbon::fitEvenly));
                for (int i = 0; i < commands.getChildCount(); i++) {
                    commands.getChildAt(i).setEnabled(layout.count() >= 2);
                    commands.getChildAt(i).setAlpha(layout.count() >= 2 ? 1 : .44f);
                }
                LinearLayout axis = track(card, 8);
                boolean vertical = layout.landscape() && layout.verticalRibbon();
                axis(axis, "左右连排", Kind.SPLIT, !vertical, true, () -> {
                    ribbon.setLandscapeVertical(false);
                    return !actions.layoutInfo().verticalRibbon();
                });
                axis(axis, "上下连排", Kind.SPLIT_HORIZONTAL, vertical, layout.landscape(),
                        () -> {
                            ribbon.setLandscapeVertical(true);
                            return actions.layoutInfo().verticalRibbon();
                        });
                activeRow(card, actions, 8);
            }
            case OPEN_CANVAS -> {
                OpenCanvasSession canvas = source.canvas();
                LinearLayout entries = track(card, 0);
                boolean panorama = canvas.isPanoramicTrio() || canvas.expandedCount() == 3;
                boolean overview = canvas.isOverview();
                axis(entries, "全景三格", Kind.OPEN_CANVAS, panorama, canvas.size() > 0,
                        () -> applyCanvasChange(source, overview, canvas.enterPanoramicTrio()));
                if (canvas.size() == 2) {
                    axis(entries, "双窗 5:5", Kind.SPLIT, !panorama && canvas.expandedCount() == 0
                            && canvas.pair().split() == .5f, true,
                            () -> applyCanvasChange(source, overview, canvas.setSplitRatio(OpenCanvasSession.SplitRatio.EQUAL)));
                } else if (canvas.size() >= 3) {
                    axis(entries, "品字", Kind.MULTITASK, !panorama && canvas.expandedCount() == 1, true,
                            () -> applyCanvasChange(source, overview, canvas.applyExpandedCount(1)));
                    axis(entries, "三窗等分", Kind.LAYOUT_GRID, !panorama && canvas.expandedCount() == 0, true,
                            () -> applyCanvasChange(source, overview, canvas.applyExpandedCount(0)));
                }
                LinearLayout nav = row(card, 8);
                activeToggle(nav, actions);
                button(nav, overview ? "退出总览" : "全景总览", Kind.OPEN_CANVAS,
                        () -> dialog.runAfterDismiss(actions::openCanvasOverview));
            }
            case SPATIAL_CANVAS -> {
                var board = source.board();
                var session = source.spatial();
                LinearLayout nav = row(card, 0);
                button(nav, "鸟瞰", Kind.SPATIAL_CANVAS, () -> dialog.runAfterDismiss(board::fitBoard));
                button(nav, "三列重排", Kind.LAYOUT_GRID, () -> dialog.runAfterDismiss(board::arrangeGrid));
                if (session.focusedId() != null)
                    button(nav, "精读", Kind.RESIZE, () -> dialog.runAfterDismiss(() -> board.align(session.focusedId())));
                LinearLayout switches = row(card, 8);
                activeToggle(switches, actions);
                toggle(switches, "重力体感", Kind.RAIL_TILTED, board::tiltEnabled, board::setTiltEnabled,
                        board.localDisplay() && board.tiltSupported());
                toggle(switches, "小地图", Kind.LOCATION, () -> !board.compact(), on -> board.toggleMap(), true);
                LinearLayout zoom = row(card, 8);
                button(zoom, "缩小", Kind.COLLAPSE, () -> dialog.runAfterDismiss(() -> board.zoom(.8f)));
                button(zoom, "100%", Kind.RESET, () -> dialog.runAfterDismiss(() -> board.zoom(1 / session.zoom())));
                button(zoom, "放大", Kind.RESIZE, () -> dialog.runAfterDismiss(() -> board.zoom(1.25f)));
            }
            case ONE_STEP -> {
                OneStepModeController controller = source.oneStep();
                row(card, 0).addView(new WorkbenchUi.Choices(c, new String[]{"胡桃木", "一步绿", "T1 黑"},
                        controller.preferredTheme().ordinal(), controller::chooseTheme), -1, -2);
                LinearLayout slots = track(card, 8);
                for (int n = OneStepLayout.MIN_SIDE_SLOTS; n <= controller.maxSideSlots(); n++) {
                    int target = n;
                    axis(slots, n + " 窗", Kind.MULTITASK, n == controller.sideSlotCount(), true,
                            () -> {
                                controller.chooseSlots(target);
                                return controller.sideSlotCount() == target;
                            });
                }
                LinearLayout sides = track(card, 8);
                boolean left = source.preferences().enabled(Option.ONE_STEP_LEFT);
                axis(sides, "左侧", Kind.RAIL_LEFT, left, true, () -> {
                    controller.chooseLeft(true);
                    return source.preferences().enabled(Option.ONE_STEP_LEFT);
                });
                axis(sides, "右侧", Kind.RAIL_RIGHT, !left, true, () -> {
                    controller.chooseLeft(false);
                    return !source.preferences().enabled(Option.ONE_STEP_LEFT);
                });
                button(row(card, 8), "精工布局与主题", Kind.SLIDERS,
                        () -> dialog.runAfterDismiss(() -> controller.showOneStepSettings(null)));
            }
            case PC_DESKTOP -> {
                LinearLayout desktop = row(card, 0);
                button(desktop, "重载画面", Kind.REFRESH, () -> dialog.runAfterDismiss(source::reloadDesktop));
                button(desktop, "桌面设置", Kind.PC_DESKTOP, () -> dialog.replaceWith(actions::desktopSettings));
                switchRow(card, "自动隐藏任务栏", Kind.DOCK, () -> source.preferences().enabled(Option.AUTO_HIDE_TASKBAR),
                        on -> source.desktopAppearance(source.preferences().with(Option.AUTO_HIDE_TASKBAR, on)), true, 8);
                row(card, 8).addView(new WorkbenchUi.Choices(c, new String[]{"紧凑", "标准", "加高"},
                        source.preferences().taskbarHeight.ordinal(),
                        i -> source.desktopAppearance(source.preferences().withTaskbarHeight(TaskbarHeight.values()[i]))), -1, -2);
            }
            case STAGE -> throw new IllegalArgumentException("Stage has its own preview binding");
        }
    }

    private static boolean applyCanvasChange(Source source, boolean overview, boolean changed) {
        if (changed) source.canvasChanged(overview);
        return changed;
    }

    private static void activeRow(LinearLayout parent, StageMenu.Actions actions, int topGapDp) {
        switchRow(parent, "全部活跃", Kind.LIVE, actions::isRailActive, on -> actions.railActivity(),
                PlatformCapabilities.supportsRailPause(android.os.Build.VERSION.SDK_INT), topGapDp);
    }

    private static void activeToggle(LinearLayout row, StageMenu.Actions actions) {
        toggle(row, "全部活跃", Kind.LIVE, actions::isRailActive, on -> actions.railActivity(),
                PlatformCapabilities.supportsRailPause(android.os.Build.VERSION.SDK_INT));
    }

    private static void axis(LinearLayout track, String label, Kind kind, boolean selected, boolean enabled, BooleanSupplier apply) {
        Context c = track.getContext();
        LinearLayout key = new LinearLayout(c);
        key.setOrientation(LinearLayout.HORIZONTAL);
        key.setGravity(Gravity.CENTER);
        key.setMinimumHeight(dp(c, 35));
        key.setPadding(dp(c, 6), 0, dp(c, 6), 0);
        key.setSelected(selected);
        key.setEnabled(enabled);
        key.setAlpha(enabled ? 1 : .44f);
        key.setFocusable(true);
        key.setContentDescription(label);
        key.setBackground(WorkbenchUi.segment(c, selected, 10));
        HostPointerIcons.setHand(key, enabled);
        int initColor = selected ? WorkbenchTokens.ON_ACCENT : WorkbenchTokens.SECONDARY;
        if (kind != null) {
            ImageView iv = WorkbenchUi.icon(c, kind, initColor);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(c, 15), dp(c, 15));
            ilp.setMarginEnd(dp(c, 5));
            key.addView(iv, ilp);
        }
        TextView tv = WorkbenchUi.text(c, label, 12.5f, initColor);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine();
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        key.addView(tv, new LinearLayout.LayoutParams(-2, -2));
        key.setTag(kind);
        key.setOnClickListener(v -> {
            if (!apply.getAsBoolean()) return;
            for (int i = 0; i < track.getChildCount(); i++) {
                View child = track.getChildAt(i);
                boolean active = child == v;
                child.setSelected(active);
                child.setBackground(WorkbenchUi.segment(c, active, 10));
                if (child instanceof LinearLayout box) {
                    int color = active ? WorkbenchTokens.ON_ACCENT : WorkbenchTokens.SECONDARY;
                    Kind k = box.getTag() instanceof Kind tagKind ? tagKind : null;
                    for (int j = 0; j < box.getChildCount(); j++) {
                        View inner = box.getChildAt(j);
                        if (inner instanceof ImageView iv && k != null) iv.setImageDrawable(new WorkbenchIcon(k, color));
                        else if (inner instanceof TextView labelView) labelView.setTextColor(color);
                    }
                }
            }
        });
        cell(track, key, 2);
    }

    private static void presets(LinearLayout row, int count, Source source) {
        row.removeAllViews();
        Context c = row.getContext();
        int cards = source.cards();
        ParallelLayout.Preset selected = source.preset();
        for (ParallelLayout.Preset preset : ParallelLayout.Preset.forCount(count)) {
            boolean enabled = StageMenuPresentation.selectable(preset, cards);
            boolean checked = preset == selected;
            View tile = new ParallelLayoutPicker.ThumbnailView(c, preset, checked);
            tile.setMinimumHeight(dp(c, 44));
            tile.setSelected(checked);
            tile.setContentDescription(preset.label + (enabled ? "" : "，窗口不足"));
            tile.setTooltipText(preset.label);
            tile.setBackground(WorkbenchUi.segment(c, checked, 10));
            tile.setFocusable(enabled);
            tile.setEnabled(enabled);
            tile.setAlpha(enabled ? 1 : .4f);
            tile.setOnClickListener(v -> {
                source.choosePreset(preset);
                presets(row, count, source);
            });
            cell(row, tile, 2);
        }
    }
}
