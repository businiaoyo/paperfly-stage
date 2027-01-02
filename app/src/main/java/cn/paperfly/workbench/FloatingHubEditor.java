package cn.paperfly.workbench;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import cn.paperfly.workbench.model.FloatingHubConfig;
import cn.paperfly.workbench.model.FloatingHubConfig.Action;
import cn.paperfly.workbench.model.FloatingHubConfig.IdleStyle;
import cn.paperfly.workbench.model.FloatingHubConfig.Placement;
import cn.paperfly.workbench.model.FloatingHubConfig.SwitchModeBehavior;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static cn.paperfly.workbench.WorkbenchUi.dp;

/**
 * Compact, zero-fluff Floating Control Capsule customizer.
 * Reused both inline inside "全部设置 → 控件菜单" and as a standalone dialog when long-pressing the capsule.
 */
final class FloatingHubEditor {
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Action[] PICKABLE_ACTIONS = {
            Action.SWITCH_MODE, Action.DOCK, Action.ADD_APP, Action.FULLSCREEN,
            Action.ENLARGE, Action.RAIL_ACTIVE, Action.TRANSFER_SHELF,
            Action.OPEN_ON_PHYSICAL, Action.BACK_APP, Action.HOME
    };

    private FloatingHubEditor() {}

    static WorkbenchDialog create(Activity activity, View anchor,
                                  Supplier<FloatingHubConfig> current, Supplier<String> liveLocation,
                                  Consumer<FloatingHubConfig> onChange, Runnable onBack,
                                  Supplier<Boolean> horizontal, Consumer<Boolean> setHorizontal) {
        WorkbenchDialog dialog = new WorkbenchDialog(activity, "悬浮控制胶囊", null, 412)
                .panelSurface();
        if (anchor != null) dialog.anchoredTo(anchor);
        if (onBack != null) dialog.backAction("全部设置", onBack);
        LinearLayout card = dialog.settingsCard();
        card.addView(buildStudio(dialog.getContext(), current, liveLocation, onChange, horizontal, setHorizontal, null),
                new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        return dialog;
    }

    /** Builds the live interactive capsule studio (preview + 1..4 slots + placement + idle style + direction). */
    static View buildStudio(Context c, Supplier<FloatingHubConfig> current, Supplier<String> liveLocation,
                            Consumer<FloatingHubConfig> onChange,
                            Supplier<Boolean> horizontal, Consumer<Boolean> setHorizontal,
                            Runnable onSummaryChanged) {
        LinearLayout root = WorkbenchUi.column(c);
        int pad = dp(c, 12);
        root.setPadding(pad, pad, pad, pad);

        final int[] selectedSlot = {1};
        final boolean[] choosingCorner = {false};

        final Runnable[] renderRef = new Runnable[1];
        Runnable apply = () -> {
            if (renderRef[0] != null) renderRef[0].run();
            if (onSummaryChanged != null) onSummaryChanged.run();
        };

        renderRef[0] = () -> {
            root.removeAllViews();
            FloatingHubConfig cfg = current.get() == null ? FloatingHubConfig.DEFAULT : current.get();
            List<Action> actions = cfg.verticalOrderedActions();
            int maxIdx = actions.size() >= FloatingHubConfig.MAX_ACTIONS
                    ? FloatingHubConfig.MAX_ACTIONS - 1 : actions.size();
            if (selectedSlot[0] > maxIdx) selectedSlot[0] = maxIdx;
            if (selectedSlot[0] < 0) selectedSlot[0] = 0;
            int selIdx = selectedSlot[0];
            Action selAction = selIdx < actions.size() ? actions.get(selIdx) : null;

            // 1. Compact live preview strip + Reset pill
            LinearLayout previewBar = new LinearLayout(c);
            previewBar.setGravity(Gravity.CENTER_VERTICAL);
            previewBar.setPadding(dp(c, 10), dp(c, 8), dp(c, 10), dp(c, 8));
            previewBar.setBackground(WorkbenchUi.sliderWell(c, 14));

            LinearLayout previewLeft = new LinearLayout(c);
            previewLeft.setGravity(Gravity.CENTER_VERTICAL);
            if (cfg.idleStyle == IdleStyle.EDGE_BAR) {
                View slim = new View(c);
                slim.setBackground(WorkbenchUi.shape(c, WorkbenchTokens.ACCENT, 99));
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(c, 4), dp(c, 26));
                slp.setMarginEnd(dp(c, 6));
                previewLeft.addView(slim, slp);
                TextView arrow = WorkbenchUi.text(c, "→", 12, WorkbenchTokens.TERTIARY);
                LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-2, -2);
                alp.setMarginEnd(dp(c, 6));
                previewLeft.addView(arrow, alp);
            }
            LinearLayout pill = new LinearLayout(c);
            pill.setGravity(Gravity.CENTER_VERTICAL);
            pill.setPadding(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 4));
            pill.setBackground(WorkbenchUi.touchBorder(c, 0xd81c2028, WorkbenchTokens.RIM, 999));
            for (int i = 0; i < actions.size(); i++) {
                int slotIdx = i;
                Action act = actions.get(i);
                boolean active = slotIdx == selIdx;
                FrameLayout iconBtn = new FrameLayout(c);
                iconBtn.setBackground(WorkbenchUi.touch(c, active ? WorkbenchTokens.ACCENT : 0, 999));
                iconBtn.setContentDescription(act.label);
                iconBtn.setFocusable(true);
                HostPointerIcons.setHand(iconBtn);
                iconBtn.addView(WorkbenchUi.icon(c, WorkbenchFloatingHub.iconFor(act),
                        active ? WorkbenchTokens.ON_ACCENT : WorkbenchTokens.INK),
                        new FrameLayout.LayoutParams(dp(c, 15), dp(c, 15), Gravity.CENTER));
                iconBtn.setOnClickListener(v -> {
                    selectedSlot[0] = slotIdx;
                    renderRef[0].run();
                });
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(c, 30), dp(c, 30));
                if (i > 0) ilp.setMarginStart(dp(c, 2));
                pill.addView(iconBtn, ilp);
            }
            previewLeft.addView(pill, new LinearLayout.LayoutParams(-2, -2));
            previewBar.addView(previewLeft, new LinearLayout.LayoutParams(0, -2, 1));

            TextView resetBtn = WorkbenchUi.text(c, "恢复默认", 12, WorkbenchTokens.SECONDARY);
            resetBtn.setTypeface(MEDIUM);
            resetBtn.setPadding(dp(c, 9), dp(c, 5), dp(c, 9), dp(c, 5));
            resetBtn.setBackground(WorkbenchUi.touchBorder(c, WorkbenchTokens.GROUP, WorkbenchTokens.HAIRLINE, 999));
            resetBtn.setFocusable(true);
            HostPointerIcons.setHand(resetBtn);
            resetBtn.setOnClickListener(v -> {
                selectedSlot[0] = 1;
                choosingCorner[0] = false;
                setHorizontal.accept(false);
                onChange.accept(FloatingHubConfig.DEFAULT);
                apply.run();
            });
            previewBar.addView(resetBtn, new LinearLayout.LayoutParams(-2, -2));
            root.addView(previewBar, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

            // 2. 1..4 Action Slots (Promoted above the fold!)
            root.addView(sectionHeader(c, "快捷按钮", actions.size() + " / " + FloatingHubConfig.MAX_ACTIONS), topGap(c, 10));
            LinearLayout slotBar = new LinearLayout(c);
            slotBar.setBaselineAligned(false);
            for (int i = 0; i < FloatingHubConfig.MAX_ACTIONS; i++) {
                int idx = i;
                Action act = i < actions.size() ? actions.get(i) : null;
                boolean canAdd = act == null && i == actions.size();
                boolean selected = idx == selIdx && (act != null || canAdd);
                LinearLayout chip = WorkbenchUi.column(c);
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(dp(c, 4), dp(c, 7), dp(c, 4), dp(c, 7));
                if (act != null || canAdd) {
                    chip.setFocusable(true);
                    HostPointerIcons.setHand(chip);
                    chip.setBackground(selected
                            ? WorkbenchUi.touchBorder(c, WorkbenchTokens.ACTIVE_TILE, WorkbenchTokens.ACCENT, 11)
                            : WorkbenchUi.touchBorder(c, WorkbenchTokens.GROUP, WorkbenchTokens.HAIRLINE, 11));
                    WorkbenchIcon.Kind kind = act != null ? WorkbenchFloatingHub.iconFor(act) : WorkbenchIcon.Kind.PLUS;
                    chip.addView(WorkbenchUi.icon(c, kind, selected ? WorkbenchTokens.INK : WorkbenchTokens.SECONDARY),
                            new LinearLayout.LayoutParams(dp(c, 15), dp(c, 15)));
                    TextView lbl = WorkbenchUi.text(c, act != null ? act.label : "添加", 12,
                            selected ? WorkbenchTokens.INK : WorkbenchTokens.SECONDARY);
                    lbl.setTypeface(MEDIUM);
                    lbl.setSingleLine();
                    lbl.setEllipsize(TextUtils.TruncateAt.END);
                    lbl.setGravity(Gravity.CENTER);
                    LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
                    llp.topMargin = dp(c, 3);
                    chip.addView(lbl, llp);
                    TextView tag = WorkbenchUi.text(c, act == Action.MENU ? "必留" : (canAdd ? "最多 4 键" : "键位 " + (i + 1)),
                            12, WorkbenchTokens.TERTIARY);
                    tag.setTextSize(10.5f);
                    tag.setSingleLine();
                    tag.setGravity(Gravity.CENTER);
                    chip.addView(tag, new LinearLayout.LayoutParams(-1, -2));
                    chip.setOnClickListener(v -> {
                        selectedSlot[0] = idx;
                        renderRef[0].run();
                    });
                } else {
                    chip.setAlpha(.35f);
                    chip.setBackground(WorkbenchUi.shape(c, WorkbenchTokens.GROUP, 11));
                    TextView empty = WorkbenchUi.text(c, "空槽", 12, WorkbenchTokens.TERTIARY);
                    empty.setGravity(Gravity.CENTER);
                    chip.addView(empty, new LinearLayout.LayoutParams(-1, dp(c, 40)));
                }
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
                if (i > 0) clp.setMarginStart(dp(c, 6));
                slotBar.addView(chip, clp);
            }
            root.addView(slotBar, topGap(c, 5));

            // 3. Slot Detail / Action Picker Grid
            if (selAction == Action.MENU) {
                LinearLayout locked = new LinearLayout(c);
                locked.setGravity(Gravity.CENTER_VERTICAL);
                locked.setPadding(dp(c, 10), dp(c, 8), dp(c, 10), dp(c, 8));
                locked.setBackground(WorkbenchUi.sliderWell(c, 12));
                TextView txt = WorkbenchUi.text(c, "主菜单 · 必留入口", 12.5f, WorkbenchTokens.INK);
                txt.setTypeface(MEDIUM);
                locked.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
                TextView badge = WorkbenchUi.text(c, "固定", 12, WorkbenchTokens.SUCCESS);
                badge.setPadding(dp(c, 7), dp(c, 2), dp(c, 7), dp(c, 2));
                badge.setBackground(WorkbenchUi.shape(c, WorkbenchTokens.SUCCESS_BG, 999));
                locked.addView(badge, new LinearLayout.LayoutParams(-2, -2));
                root.addView(locked, topGap(c, 7));
            } else {
                LinearLayout detailHead = new LinearLayout(c);
                detailHead.setGravity(Gravity.CENTER_VERTICAL);
                TextView dt = WorkbenchUi.text(c, selAction == null ? "新增快捷按钮" : "替换「" + selAction.label + "」",
                        12, WorkbenchTokens.TERTIARY);
                detailHead.addView(dt, new LinearLayout.LayoutParams(0, -2, 1));
                if (selAction != null) {
                    TextView rem = WorkbenchUi.text(c, "移出", 12, WorkbenchTokens.WARN);
                    rem.setTypeface(MEDIUM);
                    rem.setPadding(dp(c, 8), dp(c, 2), dp(c, 8), dp(c, 2));
                    rem.setBackground(WorkbenchUi.touch(c, WorkbenchTokens.WARN_BG, 999));
                    rem.setFocusable(true);
                    HostPointerIcons.setHand(rem);
                    rem.setOnClickListener(v -> {
                        FloatingHubConfig next = cfg.toggleAction(selAction);
                        onChange.accept(next);
                        selectedSlot[0] = Math.max(0, selIdx - 1);
                        apply.run();
                    });
                    detailHead.addView(rem, new LinearLayout.LayoutParams(-2, -2));
                }
                root.addView(detailHead, topGap(c, 8));

                // 2-column compact action picker grid (fits cleanly on phones & tablets)
                LinearLayout grid = WorkbenchUi.column(c);
                grid.setPadding(dp(c, 7), dp(c, 7), dp(c, 7), dp(c, 7));
                grid.setBackground(WorkbenchUi.sliderWell(c, 12));
                int cols = c.getResources().getConfiguration().screenWidthDp >= 560 ? 3 : 2;
                for (int r = 0; r < PICKABLE_ACTIONS.length; r += cols) {
                    LinearLayout row = new LinearLayout(c);
                    row.setBaselineAligned(false);
                    for (int col = 0; col < cols; col++) {
                        int k = r + col;
                        if (k >= PICKABLE_ACTIONS.length) {
                            row.addView(new View(c), weightCell(c, col > 0 ? 5 : 0));
                            continue;
                        }
                        Action option = PICKABLE_ACTIONS[k];
                        boolean isCurrent = option == selAction;
                        boolean usedElsewhere = !isCurrent && cfg.contains(option);
                        LinearLayout btn = new LinearLayout(c);
                        btn.setGravity(Gravity.CENTER_VERTICAL);
                        btn.setMinimumHeight(dp(c, 33));
                        btn.setPadding(dp(c, 8), dp(c, 4), dp(c, 8), dp(c, 4));
                        btn.setEnabled(!usedElsewhere);
                        btn.setAlpha(usedElsewhere ? .35f : 1f);
                        btn.setFocusable(!usedElsewhere);
                        HostPointerIcons.setHand(btn, !usedElsewhere);
                        btn.setBackground(WorkbenchUi.option(c, isCurrent, 9));
                        int fg = isCurrent ? WorkbenchTokens.ON_ACCENT : WorkbenchTokens.SECONDARY;
                        btn.addView(WorkbenchUi.icon(c, WorkbenchFloatingHub.iconFor(option), fg),
                                new LinearLayout.LayoutParams(dp(c, 14), dp(c, 14)));
                        TextView tv = WorkbenchUi.text(c, option.label, 12, fg);
                        tv.setTypeface(MEDIUM);
                        tv.setSingleLine();
                        tv.setEllipsize(TextUtils.TruncateAt.END);
                        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1);
                        tlp.setMarginStart(dp(c, 5));
                        btn.addView(tv, tlp);
                        if (!usedElsewhere) {
                            btn.setOnClickListener(v -> {
                                FloatingHubConfig next = selAction == null
                                        ? cfg.toggleAction(option)
                                        : cfg.replaceAction(selAction, option);
                                onChange.accept(next);
                                apply.run();
                            });
                        }
                        row.addView(btn, weightCell(c, col > 0 ? 5 : 0));
                    }
                    grid.addView(row, r == 0 ? new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT) : topGap(c, 5));
                }
                root.addView(grid, topGap(c, 5));

                // Switch-mode sub-config when SWITCH_MODE slot is selected
                if (selAction == Action.SWITCH_MODE) {
                    LinearLayout swBox = WorkbenchUi.column(c);
                    swBox.setPadding(dp(c, 9), dp(c, 8), dp(c, 9), dp(c, 8));
                    swBox.setBackground(WorkbenchUi.sliderWell(c, 12));
                    boolean quick = cfg.switchModeBehavior == SwitchModeBehavior.QUICK_SWITCH;
                    swBox.addView(sectionHeader(c, "「切换模式」点击方式",
                            quick ? WorkspaceModeSpec.formatQuickSwitchChain(cfg.quickSwitchModes) : "弹出菜单"));
                    swBox.addView(new WorkbenchUi.Choices(c, new String[]{"一键切换", "弹出菜单"}, quick ? 0 : 1, i -> {
                        onChange.accept(current.get().withSwitchModeBehavior(i == 0
                                ? SwitchModeBehavior.QUICK_SWITCH : SwitchModeBehavior.PICKER_MENU));
                        apply.run();
                    }), topGap(c, 6));
                    if (quick) {
                        List<WorkspaceModeSpec> specs = WorkspaceModeSpec.availableSpecs();
                        int mCols = 4;
                        for (int r = 0; r < specs.size(); r += mCols) {
                            LinearLayout mRow = new LinearLayout(c);
                            mRow.setBaselineAligned(false);
                            for (int col = 0; col < mCols; col++) {
                                int k = r + col;
                                if (k >= specs.size()) {
                                    mRow.addView(new View(c), weightCell(c, col > 0 ? 4 : 0));
                                    continue;
                                }
                                WorkspaceModeSpec spec = specs.get(k);
                                boolean inCycle = cfg.quickSwitchIndex(spec.mode) >= 0;
                                TextView chip = WorkbenchUi.text(c, spec.shortLabel, 12,
                                        inCycle ? WorkbenchTokens.ON_ACCENT : WorkbenchTokens.SECONDARY);
                                chip.setTypeface(MEDIUM);
                                chip.setGravity(Gravity.CENTER);
                                chip.setSingleLine();
                                chip.setEllipsize(TextUtils.TruncateAt.END);
                                chip.setMinimumHeight(dp(c, 30));
                                chip.setPadding(dp(c, 4), 0, dp(c, 4), 0);
                                chip.setBackground(WorkbenchUi.option(c, inCycle, 8));
                                chip.setFocusable(true);
                                HostPointerIcons.setHand(chip);
                                chip.setOnClickListener(v -> {
                                    FloatingHubConfig next = current.get().toggleQuickSwitchMode(spec.mode);
                                    if (next != current.get()) {
                                        onChange.accept(next);
                                        apply.run();
                                    }
                                });
                                mRow.addView(chip, weightCell(c, col > 0 ? 4 : 0));
                            }
                            swBox.addView(mRow, topGap(c, 5));
                        }
                    }
                    root.addView(swBox, topGap(c, 6));
                }
            }

            // 4. Placement: 自动空档 / 固定角落 / 自由贴边
            boolean isCorner = cfg.placement.isCorner();
            String locText = liveLocation != null && liveLocation.get() != null
                    ? liveLocation.get() : cfg.placement.label;
            root.addView(sectionHeader(c, "停靠位置", locText), topGap(c, 10));
            int placeIdx = choosingCorner[0] || isCorner ? 1 : (cfg.placement == Placement.FREE_EDGE ? 2 : 0);
            WorkbenchUi.Choices placeChoices = new WorkbenchUi.Choices(c,
                    new String[]{"自动空档", "固定角落 ▾", "自由贴边"}, placeIdx, i -> {
                FloatingHubConfig latest = current.get();
                if (i == 0) {
                    choosingCorner[0] = false;
                    onChange.accept(latest.withPlacement(Placement.AUTO));
                } else if (i == 1) {
                    choosingCorner[0] = true;
                    if (!latest.placement.isCorner()) {
                        onChange.accept(latest.withPlacement(Placement.TOP_LEFT));
                    }
                } else {
                    choosingCorner[0] = false;
                    onChange.accept(latest.placement.isCorner()
                            ? latest.withPlacementAndPosition(Placement.FREE_EDGE,
                                    latest.effectiveDockedRight(), latest.effectiveVerticalFraction())
                            : latest.withPlacement(Placement.FREE_EDGE));
                }
                apply.run();
            });
            root.addView(placeChoices, topGap(c, 5));

            if (choosingCorner[0] || isCorner) {
                Placement[][] cornerRows = {
                        {Placement.TOP_LEFT, Placement.TOP_RIGHT},
                        {Placement.BOTTOM_LEFT, Placement.BOTTOM_RIGHT}
                };
                for (Placement[] pair : cornerRows) {
                    LinearLayout row = new LinearLayout(c);
                    row.setBaselineAligned(false);
                    for (int j = 0; j < pair.length; j++) {
                        Placement p = pair[j];
                        boolean active = cfg.placement == p;
                        LinearLayout cell = new LinearLayout(c);
                        cell.setGravity(Gravity.CENTER);
                        cell.setMinimumHeight(dp(c, 38));
                        cell.setBackground(active
                                ? WorkbenchUi.touchBorder(c, WorkbenchTokens.ACTIVE_TILE, WorkbenchTokens.ACCENT, 11)
                                : WorkbenchUi.touchBorder(c, WorkbenchTokens.GROUP, WorkbenchTokens.HAIRLINE, 11));
                        cell.setFocusable(true);
                        HostPointerIcons.setHand(cell);
                        FrameLayout mini = new FrameLayout(c);
                        GradientDrawable outline = WorkbenchUi.shape(c, 0, 3);
                        outline.setStroke(dp(c, 1), WorkbenchTokens.SECONDARY);
                        mini.setBackground(outline);
                        mini.setPadding(dp(c, 2), dp(c, 2), dp(c, 2), dp(c, 2));
                        View dot = new View(c);
                        dot.setBackground(WorkbenchUi.shape(c, WorkbenchTokens.INK, 2));
                        int grav = (p.isRight() ? Gravity.RIGHT : Gravity.LEFT)
                                | (p.isBottom() ? Gravity.BOTTOM : Gravity.TOP);
                        mini.addView(dot, new FrameLayout.LayoutParams(dp(c, 6), dp(c, 3.5f), grav));
                        cell.addView(mini, new LinearLayout.LayoutParams(dp(c, 20), dp(c, 15)));
                        TextView tv = WorkbenchUi.text(c, p.label, 12.5f, WorkbenchTokens.INK);
                        tv.setTypeface(MEDIUM);
                        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
                        tlp.setMarginStart(dp(c, 7));
                        cell.addView(tv, tlp);
                        cell.setOnClickListener(v -> {
                            choosingCorner[0] = false;
                            onChange.accept(current.get().withPlacement(p));
                            apply.run();
                        });
                        row.addView(cell, weightCell(c, j > 0 ? 6 : 0));
                    }
                    root.addView(row, topGap(c, 6));
                }
            }

            if (cfg.placement == Placement.FREE_EDGE) {
                LinearLayout edgeBox = WorkbenchUi.column(c);
                edgeBox.setPadding(dp(c, 10), dp(c, 8), dp(c, 10), dp(c, 6));
                edgeBox.setBackground(WorkbenchUi.sliderWell(c, 12));
                LinearLayout head = new LinearLayout(c);
                head.setGravity(Gravity.CENTER_VERTICAL);
                head.addView(WorkbenchUi.text(c, "侧边与高度", 12, WorkbenchTokens.TERTIARY),
                        new LinearLayout.LayoutParams(0, -2, 1));
                WorkbenchUi.Choices sideChoices = new WorkbenchUi.Choices(c, new String[]{"左侧", "右侧"},
                        cfg.dockedRight ? 1 : 0, i -> {
                    FloatingHubConfig latest = current.get();
                    onChange.accept(latest.withPosition(i == 1, latest.verticalFraction));
                    apply.run();
                });
                head.addView(sideChoices, new LinearLayout.LayoutParams(dp(c, 124), -2));
                edgeBox.addView(head, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

                SeekBar slider = new SeekBar(c);
                slider.setMax(66); // 12%..78%
                slider.setProgress(Math.max(0, Math.min(66, Math.round(cfg.verticalFraction * 100f) - 12)));
                slider.setProgressTintList(ColorStateList.valueOf(WorkbenchTokens.ACCENT));
                slider.setThumbTintList(ColorStateList.valueOf(0xffffffff));
                slider.setProgressBackgroundTintList(ColorStateList.valueOf(0x28ffffff));
                slider.setContentDescription("胶囊垂直高度");
                HostPointerIcons.setHand(slider);
                slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                        if (!fromUser) return;
                        FloatingHubConfig latest = current.get();
                        onChange.accept(latest.withPosition(latest.dockedRight, (12 + progress) / 100f));
                    }
                    @Override public void onStartTrackingTouch(SeekBar s) {}
                    @Override public void onStopTrackingTouch(SeekBar s) {
                        if (onSummaryChanged != null) onSummaryChanged.run();
                    }
                });
                edgeBox.addView(slider, new LinearLayout.LayoutParams(MATCH_PARENT, dp(c, 34)));
                root.addView(edgeBox, topGap(c, 6));
            }

            // 5. Compact 2-column Idle Style + Expand Direction
            LinearLayout styleRow = new LinearLayout(c);
            styleRow.setBaselineAligned(false);
            LinearLayout leftCol = WorkbenchUi.column(c);
            leftCol.addView(sectionHeader(c, "平时形态", null));
            leftCol.addView(new WorkbenchUi.Choices(c, new String[]{"贴边细条", "半透明胶囊"},
                    cfg.idleStyle == IdleStyle.EDGE_BAR ? 0 : 1, i -> {
                onChange.accept(current.get().withIdleStyle(
                        i == 0 ? IdleStyle.EDGE_BAR : IdleStyle.TRANSLUCENT_CAPSULE));
                apply.run();
            }), topGap(c, 5));
            styleRow.addView(leftCol, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.35f));

            LinearLayout rightCol = WorkbenchUi.column(c);
            rightCol.addView(sectionHeader(c, "展开方向", null));
            rightCol.addView(new WorkbenchUi.Choices(c, new String[]{"纵向", "横向"},
                    Boolean.TRUE.equals(horizontal.get()) ? 1 : 0, i -> {
                setHorizontal.accept(i == 1);
                apply.run();
            }), topGap(c, 5));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
            rlp.setMarginStart(dp(c, 8));
            styleRow.addView(rightCol, rlp);
            root.addView(styleRow, topGap(c, 10));
        };

        renderRef[0].run();
        return root;
    }

    private static LinearLayout sectionHeader(Context c, String label, String value) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(WorkbenchUi.text(c, label, 12, WorkbenchTokens.TERTIARY),
                new LinearLayout.LayoutParams(0, -2, 1));
        if (value != null && !value.isEmpty()) {
            TextView v = WorkbenchUi.text(c, value, 12, WorkbenchTokens.INK);
            v.setTypeface(MEDIUM);
            v.setSingleLine();
            v.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(v, new LinearLayout.LayoutParams(-2, -2));
        }
        return row;
    }

    private static LinearLayout.LayoutParams topGap(Context c, int marginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.topMargin = dp(c, marginDp);
        return lp;
    }

    private static LinearLayout.LayoutParams weightCell(Context c, int startDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        if (startDp > 0) lp.setMarginStart(dp(c, startDp));
        return lp;
    }
}
