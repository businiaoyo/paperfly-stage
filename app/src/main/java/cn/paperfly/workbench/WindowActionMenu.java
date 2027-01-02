package cn.paperfly.workbench;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import static cn.paperfly.workbench.WorkbenchUi.dp;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import cn.paperfly.workbench.WorkbenchIcon.Kind;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import cn.paperfly.workbench.model.AppDisplayProfile;
import cn.paperfly.workbench.model.WorkspaceMode;
import java.util.List;
import java.util.function.BooleanSupplier;

/** One anchored surface for all window types. Callbacks are bound to the tapped window. */
final class WindowActionMenu {
    interface Callbacks {
        void toggleEnlarge();
        void replaceTile();
        boolean toggleBackgroundActivity();
        void openOnPhysical();
        void closeWindow();
        default void toggleDirectedSwitch() {}
        default void detachPane() {}
        default void merge() {}
        default boolean requiresNativeCanvas() { return false; }
        default AppDisplayProfile.Mode displayMode() { return AppDisplayProfile.Mode.AUTO; }
        default void setDisplayMode(AppDisplayProfile.Mode mode) {}
        default boolean sliceReady() { return false; }
        default void adjustSlice() {}
        default void toggleSlice() {}
        default boolean togglePin() { return false; }
        default void setWidth(float fraction) {}
        default void move(int delta) {}
        default void minimize() {}
        default void reload() {}
        default void toggleSync(PairSync action, Runnable done) { done.run(); }
        default PairSync sync() { return null; }
        default String desktopRatio() { return "自动"; }
        default void desktopRatios(WorkbenchDialog menu, LinearLayout group) {}
        default boolean wheelPagingSupported() { return false; }
        default boolean wheelPagingEnabled() { return false; }
        default boolean setWheelPagingEnabled(boolean enabled) { return false; }
    }

    record Width(float current, boolean previous, boolean next, boolean vertical, boolean pair) {}

    enum AspectOption {
        AUTO(AppDisplayProfile.Mode.AUTO, "自动", R.string.window_mode_auto),
        PORTRAIT(AppDisplayProfile.Mode.PORTRAIT, "9:16", R.string.window_mode_portrait),
        MODERATE(AppDisplayProfile.Mode.MODERATE, "3:4", R.string.window_mode_moderate),
        LANDSCAPE(AppDisplayProfile.Mode.LANDSCAPE, "16:9", R.string.window_mode_landscape),
        FILL(AppDisplayProfile.Mode.FILL, "铺满", R.string.window_mode_fill);

        final AppDisplayProfile.Mode mode;
        final String label;
        final int titleRes;

        AspectOption(AppDisplayProfile.Mode mode, String label, int titleRes) {
            this.mode = mode;
            this.label = label;
            this.titleRes = titleRes;
        }

        boolean fixedRatio() {
            return this != AUTO && this != FILL;
        }

        boolean selected(AppDisplayProfile.Mode current) {
            return current == mode;
        }
    }

    private final WorkbenchDialog dialog;
    private final Context c;
    private final WindowActionSpec spec;
    private final Callbacks actions;
    private final BooleanSupplier valid;
    private final Width width;
    private LinearLayout commonRow;
    private LinearLayout specificRow;
    private LinearLayout specificSwitches;
    private TextView replaceKey;

    static WorkbenchDialog create(Activity activity, View anchor, String name, Drawable icon,
                                  WindowActionSpec spec, Width width, Callbacks actions,
                                  BooleanSupplier valid, WindowDpiSection.DpiControl dpi) {
        return new WindowActionMenu(activity, anchor, name, icon, spec, width, actions, valid, dpi).dialog;
    }

    private WindowActionMenu(Activity activity, View anchor, String name, Drawable icon,
                             WindowActionSpec spec, Width width, Callbacks actions,
                             BooleanSupplier valid, WindowDpiSection.DpiControl dpi) {
        this.spec = spec;
        this.actions = actions;
        this.valid = valid;
        this.width = width;
        dialog = new WorkbenchDialog(activity, name, null, 308).menuSurface();
        if (anchor != null) dialog.anchoredBelowCentered(anchor);
        c = dialog.getContext();

        // Header: original app icon + app title
        LinearLayout header = new LinearLayout(c);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(c, 3), dp(c, 2), dp(c, 3), dp(c, 3));
        ImageView badge = new ImageView(c);
        AppPanel.applyIconClip(badge);
        StageDock.bindIcon(badge, icon);
        header.addView(badge, dp(c, 26), dp(c, 26));
        TextView title = WorkbenchUi.text(c, name, 15.5f, WorkbenchTokens.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(c, 10), 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        dialog.body.addView(header, new LinearLayout.LayoutParams(-1, -2));

        // 4 single-window commands inside one clean borderless group container
        commonRow = row(9);
        int gridPad = dp(c, 5);
        commonRow.setPadding(gridPad, gridPad, gridPad, gridPad);
        commonRow.setBackground(WorkbenchUi.groupCard(c, WorkbenchTokens.GROUP_RADIUS));
        for (var command : spec.common()) add(command, true);

        picture(dpi);

        specificRow = null;
        specificSwitches = null;
        if (width == null || width.previous() || width.next()) {
            for (var command : spec.specific()) add(command, false);
        }
        wheelPagingOption();

        // Destructive close: neutral dark surface + restrained low-saturation muted red text (no red fill)
        WorkbenchUi.space(dialog.body, 9);
        TextView close = text("关闭此窗口", 13.5f);
        close.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        close.setTextColor(WorkbenchTokens.DANGER);
        close.setBackground(WorkbenchUi.touch(c, WorkbenchTokens.ELEVATED, 14));
        close.setOnClickListener(v -> run(actions::closeWindow));
        dialog.body.addView(close, -1, dp(c, 42));
    }

    private void run(Runnable task) {
        dialog.runAfterDismiss(() -> { if (valid.getAsBoolean()) task.run(); });
    }

    private TextView text(String label, float size) {
        TextView view = WorkbenchUi.text(c, label, size, WorkbenchTokens.INK);
        view.setGravity(Gravity.CENTER);
        view.setFocusable(true);
        HostPointerIcons.setHand(view);
        return view;
    }

    private LinearLayout row(int topGapDp) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBaselineAligned(false);
        if (dialog.body.getChildCount() > 0 && topGapDp > 0) WorkbenchUi.space(dialog.body, topGapDp);
        dialog.body.addView(row, -1, -2);
        return row;
    }

    private void styleCommonKey(TextView key, Kind glyph, boolean selected) {
        int color = selected ? WorkbenchTokens.INK : WorkbenchTokens.SECONDARY;
        key.setSelected(selected);
        key.setTextColor(color);
        key.setBackground(WorkbenchUi.touch(c, selected ? WorkbenchTokens.ACTIVE_TILE : 0, 13));
        WorkbenchIcon icon = new WorkbenchIcon(glyph, color);
        icon.setBounds(0, 0, dp(c, 19), dp(c, 19));
        key.setCompoundDrawables(null, icon, null, null);
        key.setCompoundDrawablePadding(dp(c, 6));
    }

    private void styleSpecificKey(LinearLayout key, Kind glyph, boolean selected) {
        int iconColor = selected ? WorkbenchTokens.INK : WorkbenchTokens.SECONDARY;
        key.setSelected(selected);
        key.setBackground(WorkbenchUi.touch(c,
                selected ? WorkbenchTokens.ACTIVE_TILE : WorkbenchTokens.GROUP, 15));
        if (key.getChildAt(0) instanceof ImageView iv) {
            iv.setImageDrawable(new WorkbenchIcon(glyph, iconColor));
        }
        if (key.getChildAt(1) instanceof TextView tv) {
            tv.setTextColor(WorkbenchTokens.INK);
        }
    }

    private TextView commonKey(String label, Kind glyph, boolean selected, boolean enabled, Runnable task) {
        TextView key = text(label, 12);
        key.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        key.setPadding(dp(c, 3), dp(c, 8), dp(c, 3), dp(c, 8));
        styleCommonKey(key, glyph, selected);
        key.setEnabled(enabled);
        key.setAlpha(enabled ? 1 : .42f);
        HostPointerIcons.setHand(key, enabled);
        if (task != null) key.setOnClickListener(v -> run(task));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(c, 58), 1);
        if (commonRow.getChildCount() > 0) lp.setMarginStart(dp(c, 4));
        commonRow.addView(key, lp);
        return key;
    }

    private LinearLayout specificKey(String label, Kind glyph, boolean selected, boolean enabled, Runnable task) {
        specificSwitches = null;
        if (specificRow == null) specificRow = row(9);
        LinearLayout key = new LinearLayout(c);
        key.setOrientation(LinearLayout.HORIZONTAL);
        key.setGravity(Gravity.CENTER);
        key.setPadding(dp(c, 8), 0, dp(c, 8), 0);
        key.setFocusable(true);
        key.setContentDescription(label);
        ImageView icon = WorkbenchUi.icon(c, glyph, selected ? WorkbenchTokens.INK : WorkbenchTokens.SECONDARY);
        key.addView(icon, new LinearLayout.LayoutParams(dp(c, 15), dp(c, 15)));
        TextView tv = WorkbenchUi.text(c, label, 13, WorkbenchTokens.INK);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setSingleLine();
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(-2, -2);
        tvLp.setMarginStart(dp(c, 7));
        key.addView(tv, tvLp);
        styleSpecificKey(key, glyph, selected);
        key.setEnabled(enabled);
        key.setAlpha(enabled ? 1 : .42f);
        HostPointerIcons.setHand(key, enabled);
        if (task != null) key.setOnClickListener(v -> run(task));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(c, 46), 1);
        if (specificRow.getChildCount() > 0) lp.setMarginStart(dp(c, 7));
        specificRow.addView(key, lp);
        return key;
    }

    private Switch specificSwitch(String label, boolean checked) {
        return specificSwitch(label, null, checked);
    }

    private Switch specificSwitch(String label, String subtitle, boolean checked) {
        specificRow = null;
        if (specificSwitches == null) {
            WorkbenchUi.space(dialog.body, 9);
            specificSwitches = WorkbenchUi.column(c);
            specificSwitches.setBackground(WorkbenchUi.groupCard(c, WorkbenchTokens.GROUP_RADIUS));
            specificSwitches.setClipToOutline(true);
            dialog.body.addView(specificSwitches, -1, -2);
        } else {
            View div = new View(c);
            div.setBackgroundColor(WorkbenchTokens.HAIRLINE);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(c, .75f)));
            dlp.setMarginStart(dp(c, 13));
            specificSwitches.addView(div, dlp);
        }
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(c, subtitle == null ? 46 : 52));
        row.setPadding(dp(c, 13), dp(c, subtitle == null ? 0 : 7), dp(c, 13), dp(c, subtitle == null ? 0 : 7));
        row.setBackground(WorkbenchUi.touch(c, 0, 0));
        row.setFocusable(true);
        HostPointerIcons.setHand(row);
        if (subtitle == null || subtitle.isEmpty()) {
            TextView title = WorkbenchUi.text(c, label, 13.5f, WorkbenchTokens.INK);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        } else {
            LinearLayout copy = WorkbenchUi.column(c);
            TextView title = WorkbenchUi.text(c, label, 13.5f, WorkbenchTokens.INK);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            copy.addView(title, -1, -2);
            TextView sub = WorkbenchUi.text(c, subtitle, 11.5f, WorkbenchTokens.TERTIARY);
            sub.setSingleLine();
            sub.setEllipsize(TextUtils.TruncateAt.END);
            sub.setPadding(0, dp(c, 2), 0, 0);
            copy.addView(sub, -1, -2);
            LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(0, -2, 1);
            copyLp.setMarginEnd(dp(c, 8));
            row.addView(copy, copyLp);
        }
        Switch toggle = new Switch(c);
        toggle.setShowText(false);
        toggle.setContentDescription(label);
        toggle.setChecked(checked);
        WorkbenchUi.styleSwitch(toggle);
        row.addView(toggle, new LinearLayout.LayoutParams(-2, -2));
        row.setOnClickListener(v -> { if (toggle.isEnabled()) toggle.setChecked(!toggle.isChecked()); });
        specificSwitches.addView(row, -1, -2);
        return toggle;
    }

    private void wheelPagingOption() {
        if (!actions.wheelPagingSupported()) return;
        Switch toggle = specificSwitch("滚轮切集", "鼠标滚轮一格翻页 · 适合短剧/短视频",
                actions.wheelPagingEnabled());
        boolean[] syncing = {false};
        toggle.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (syncing[0]) return;
            boolean next = valid.getAsBoolean() ? actions.setWheelPagingEnabled(isChecked) : !isChecked;
            if (toggle.isChecked() != next) {
                syncing[0] = true;
                try {
                    toggle.setChecked(next);
                } finally {
                    syncing[0] = false;
                }
            }
        });
    }

    private void add(WindowActionSpec.Command command, boolean inCommon) {
        boolean tile = spec.mode() == WorkspaceMode.PARALLEL;
        switch (command) {
            case ENLARGE -> commonKey(spec.enlarged() ? "还原" : "放大", spec.enlarged() ? Kind.COLLAPSE : Kind.ENLARGE,
                    spec.enlarged(), true, actions::toggleEnlarge);
            case REPLACE -> replaceKey = commonKey("替换", Kind.APPS, false, !tile || !spec.pinned(), actions::replaceTile);
            case ACTIVE -> {
                TextView key = commonKey("后台活跃", Kind.LIVE, spec.keepActive(), true, null);
                key.setOnClickListener(v -> {
                    if (valid.getAsBoolean()) styleCommonKey(key, Kind.LIVE, actions.toggleBackgroundActivity());
                });
            }
            case PHYSICAL -> commonKey("切回原屏", Kind.PHYSICAL_SCREEN, false, spec.physical(), actions::openOnPhysical);
            case PIN -> {
                if (tile) {
                    Switch pin = specificSwitch("固定此格", spec.pinned());
                    boolean[] syncing = {false};
                    pin.setOnCheckedChangeListener((buttonView, isChecked) -> {
                        if (syncing[0]) return;
                        boolean next = valid.getAsBoolean() ? actions.togglePin() : !isChecked;
                        if (pin.isChecked() != next) {
                            syncing[0] = true;
                            try {
                                pin.setChecked(next);
                            } finally {
                                syncing[0] = false;
                            }
                        }
                        if (replaceKey != null) {
                            replaceKey.setEnabled(!next);
                            replaceKey.setAlpha(next ? .42f : 1f);
                            HostPointerIcons.setHand(replaceKey, !next);
                        }
                    });
                } else {
                    LinearLayout key = specificKey("置顶", Kind.PIN, spec.pinned(), true, null);
                    key.setOnClickListener(v -> {
                        if (valid.getAsBoolean()) styleSpecificKey(key, Kind.PIN, actions.togglePin());
                    });
                }
            }
            case SYNC_SCROLL, SYNC_TAP -> {
                boolean scroll = command == WindowActionSpec.Command.SYNC_SCROLL;
                PairSync state = actions.sync();
                Switch toggle = specificSwitch(scroll ? "同步滑动" : "同步点击",
                        state != null && (scroll ? state.scroll : state.tap));
                View row = (View) toggle.getParent();
                boolean available = state != null && (scroll || android.os.Build.VERSION.SDK_INT >= 30);
                row.setEnabled(available);
                row.setAlpha(available ? 1 : .44f);
                toggle.setEnabled(available);
                HostPointerIcons.setHand(row, available);
                HostPointerIcons.setHand(toggle, available);
                boolean[] syncing = {false};
                toggle.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    if (syncing[0]) return;
                    if (!valid.getAsBoolean()) {
                        syncing[0] = true;
                        try {
                            toggle.setChecked(!isChecked);
                        } finally {
                            syncing[0] = false;
                        }
                        return;
                    }
                    row.setEnabled(false);
                    toggle.setEnabled(false);
                    HostPointerIcons.setHand(row, false);
                    HostPointerIcons.setHand(toggle, false);
                    actions.toggleSync(scroll ? PairSync.SCROLL : PairSync.TAP, () -> {
                        if (!valid.getAsBoolean()) return;
                        PairSync current = actions.sync();
                        boolean next = current != null && (scroll ? current.scroll : current.tap);
                        syncing[0] = true;
                        try {
                            toggle.setChecked(next);
                        } finally {
                            syncing[0] = false;
                        }
                        boolean stillAvailable = current != null;
                        toggle.setEnabled(stillAvailable);
                        row.setEnabled(stillAvailable);
                        row.setAlpha(stillAvailable ? 1 : .44f);
                        HostPointerIcons.setHand(row, stillAvailable);
                        HostPointerIcons.setHand(toggle, stillAvailable);
                    });
                });
            }
            case WIDTH -> widthOptions();
            case MOVE -> {
                boolean vertical = width.vertical();
                specificKey(vertical ? "上移" : "左移", Kind.BACK, false, width.previous(), () -> actions.move(-1));
                specificKey(vertical ? "下移" : "右移", Kind.NEXT, false, width.next(), () -> actions.move(1));
            }
            case SLICE -> specificKey(spec.cropped() ? "调整裁切" : "拼装", Kind.CROP_CAPTURE, false, actions.sliceReady(), actions::adjustSlice);
            case RESTORE_SLICE -> specificKey("还原窗口", Kind.RESET, false, true, actions::toggleSlice);
            case MINIMIZE -> specificKey("最小化", Kind.COLLAPSE, false, true, actions::minimize);
            case RELOAD -> specificKey("重载", Kind.REFRESH, false, true, actions::reload);
            case BACK_TO_RAIL, SWAP_SIDE -> specificKey(tileLabel(), Kind.SWAP_SIDE, false, true, actions::detachPane);
            case MERGE -> specificKey(spec.split() ? "分屏管理" : "合并分屏", Kind.SPLIT, false, true, actions::merge);
            case DIRECTED -> specificKey(spec.directed() ? "整组切换" : "定向切换", Kind.SWITCH_MODE,
                    spec.directed(), true, actions::toggleDirectedSwitch);
        }
    }

    private String tileLabel() { return spec.mode() == WorkspaceMode.ONE_STEP ? "调换位置" : "放回侧栏"; }

    private void widthOptions() {
        specificRow = null;
        specificSwitches = null;
        boolean ribbon = spec.mode() == WorkspaceMode.WORKBENCH_WINDOWS;
        WorkbenchUi.space(dialog.body, 9);
        LinearLayout card = WorkbenchUi.column(c);
        card.setBackground(WorkbenchUi.groupCard(c, WorkbenchTokens.GROUP_RADIUS));
        card.setPadding(dp(c, 11), dp(c, 9), dp(c, 11), dp(c, 11));
        TextView label = WorkbenchUi.text(c, ribbon ? "窗宽" : "宽度", 12, WorkbenchTokens.TERTIARY);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setPadding(dp(c, 2), 0, 0, dp(c, 6));
        card.addView(label);
        LinearLayout track = new LinearLayout(c);
        track.setBaselineAligned(false);
        int pad = dp(c, 3);
        track.setPadding(pad, pad, pad, pad);
        track.setBackground(WorkbenchUi.segmentedTrack(c, 12));
        String[] names = ribbon ? new String[]{"半屏", "宽屏", "主窗", "全宽"} :
                width.pair() ? new String[]{"半屏", "宽屏", "满宽"} : new String[]{"标准", "展开"};
        float[] values = ribbon ? new float[]{.5f, 2f / 3f, .8f, HyperRibbonSession.PRESET_FULL} :
                width.pair() ? new float[]{.5f, .67f, 1f} : new float[]{.5f, 1f};
        for (int i = 0; i < values.length; i++) {
            float value = values[i];
            boolean selected = Math.abs(width.current() - value) < .025f;
            TextView cell = text(names[i], 12);
            cell.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            cell.setTextColor(selected ? WorkbenchTokens.ON_ACCENT : WorkbenchTokens.SECONDARY);
            cell.setBackground(WorkbenchUi.segment(c, selected, 9));
            cell.setOnClickListener(v -> run(() -> actions.setWidth(value)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(c, 34), 1);
            if (i > 0) lp.setMarginStart(dp(c, 2));
            track.addView(cell, lp);
        }
        card.addView(track, -1, -2);
        dialog.body.addView(card, -1, -2);
    }

    private void picture(WindowDpiSection.DpiControl dpi) {
        if (actions.requiresNativeCanvas() && dpi == null) return;
        WorkbenchUi.space(dialog.body, 9);
        LinearLayout card = WorkbenchUi.column(c);
        card.setBackground(WorkbenchUi.groupCard(c, WorkbenchTokens.GROUP_RADIUS));
        card.setClipToOutline(true);

        LinearLayout summary = new LinearLayout(c);
        summary.setGravity(Gravity.CENTER_VERTICAL);
        summary.setMinimumHeight(dp(c, 46));
        summary.setPadding(dp(c, 13), 0, dp(c, 12), 0);
        summary.setBackground(WorkbenchUi.touch(c, 0, 0));
        summary.setFocusable(true);
        HostPointerIcons.setHand(summary);

        ImageView picIcon = WorkbenchUi.icon(c, Kind.IMAGE, WorkbenchTokens.SECONDARY);
        LinearLayout.LayoutParams icoLp = new LinearLayout.LayoutParams(dp(c, 17), dp(c, 17));
        icoLp.setMarginEnd(dp(c, 10));
        summary.addView(picIcon, icoLp);

        TextView label = WorkbenchUi.text(c, "画面", 13.5f, WorkbenchTokens.INK);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        summary.addView(label, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout pill = new LinearLayout(c);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(c, 9), dp(c, 4), dp(c, 8), dp(c, 4));
        pill.setBackground(WorkbenchUi.shape(c, 0x12ffffff, 999));
        TextView pillText = WorkbenchUi.text(c, "", 12, WorkbenchTokens.SECONDARY);
        pillText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        pill.addView(pillText);
        ImageView chevron = WorkbenchUi.icon(c, Kind.CHEVRON_DOWN, WorkbenchTokens.SECONDARY);
        LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(dp(c, 13), dp(c, 13));
        chevLp.setMarginStart(dp(c, 4));
        pill.addView(chevron, chevLp);
        summary.addView(pill, -2, -2);
        card.addView(summary, -1, -2);

        LinearLayout detail = WorkbenchUi.column(c);
        detail.setPadding(dp(c, 11), dp(c, 2), dp(c, 11), dp(c, 11));
        detail.setVisibility(View.GONE);
        card.addView(detail, -1, -2);

        final String[] ratioRef = {"自动"};
        if (!actions.requiresNativeCanvas()) {
            TextView ratioLabel = WorkbenchUi.text(c, "画面比例", 12, WorkbenchTokens.TERTIARY);
            ratioLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            ratioLabel.setPadding(dp(c, 2), 0, 0, dp(c, 5));
            detail.addView(ratioLabel, -1, -2);
            if (spec.mode() == WorkspaceMode.PC_DESKTOP) {
                ratioRef[0] = actions.desktopRatio();
                actions.desktopRatios(dialog, detail);
            } else {
                LinearLayout strip = new LinearLayout(c);
                strip.setBaselineAligned(false);
                int pad = dp(c, 3);
                strip.setPadding(pad, pad, pad, pad);
                strip.setBackground(WorkbenchUi.segmentedTrack(c, 12));
                for (AspectOption option : AspectOption.values()) {
                    TextView choice = text(option.label, 12);
                    choice.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                    boolean selected = option.selected(actions.displayMode());
                    if (selected) ratioRef[0] = option.label;
                    choice.setTextColor(selected ? WorkbenchTokens.ON_ACCENT : WorkbenchTokens.SECONDARY);
                    choice.setBackground(WorkbenchUi.segment(c, selected, 9));
                    choice.setOnClickListener(v -> run(() -> actions.setDisplayMode(option.mode)));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(c, 34), 1);
                    if (strip.getChildCount() > 0) lp.setMarginStart(dp(c, 2));
                    strip.addView(choice, lp);
                }
                detail.addView(strip, -1, -2);
            }
        }
        Runnable refreshSummary = () -> pillText.setText(ratioRef[0] + " · " + WindowDpiSection.summary(dpi));
        if (dpi != null) {
            if (!actions.requiresNativeCanvas()) WorkbenchUi.space(detail, 9);
            LinearLayout dpiWrap = WorkbenchUi.column(c);
            WindowDpiSection.addToGroupCard(dpiWrap, c, valid, dpi, false, refreshSummary);
            detail.addView(dpiWrap, -1, -2);
        }
        refreshSummary.run();
        summary.setOnClickListener(v -> {
            boolean expand = detail.getVisibility() != View.VISIBLE;
            detail.setVisibility(expand ? View.VISIBLE : View.GONE);
            chevron.setImageDrawable(new WorkbenchIcon(expand ? Kind.CHEVRON_UP : Kind.CHEVRON_DOWN, WorkbenchTokens.SECONDARY));
            if (dialog.isShowing()) dialog.fit();
        });
        dialog.body.addView(card, -1, -2);
    }
}
