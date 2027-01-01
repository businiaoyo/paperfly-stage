package cn.paperfly.workbench;

import cn.paperfly.workbench.model.MenuPreferences.ScreenOnMode;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import cn.paperfly.workbench.model.MenuSlots;
import cn.paperfly.workbench.model.WorkspaceMode;
import cn.paperfly.workbench.model.WorkspaceStyle;
import java.util.ArrayList;
import java.util.List;

/**
 * Monochrome Silver frosted Control Center menu:
 * - Sticky top header (app identity + explicit Back/Close + lightweight inline telemetry)
 *   and sticky bottom footer so short screens never lose navigation or exit actions.
 * - Unified direct-controls card with integrated Rail/Primary segmented tab bar and individual
 *   option buttons. Short landscape viewports keep both columns expanded.
 * - In-place toggles sync their state. A floating Dock action takes effect after the menu closes.
 */
final class StageMenu {
    interface Actions extends StageModeControls.Source {
        void switchMode();
        boolean hasExternalDisplay();
        void externalDisplay();
        void scenes();
        void railActivity();
        boolean parallelMenusPinned();
        void setParallelMenusPinned(boolean pinned);
        default Drawable appIcon() { return null; }
        default boolean isRailActive() { return false; }
        default boolean isFullscreen() { return false; }
        default boolean isStageEnlarged() { return false; }
        default boolean isDockVisible() { return true; }
        default boolean isPersistentDockActive() { return isDockVisible(); }
        default void toggleDockVisible() {}
        default boolean isPowerOverlay() { return false; }
        default MenuSlots menuSlots() { return MenuSlots.DEFAULT; }
        default void editHeroSlot(int slotIndex) {}
        default void setFullscreen(boolean fullscreen) { fullscreen(); }
        default void applyRailPosition(StageMenuPresentation.RailPosition position) {}
        default void applyCardMode(int cardMode) {}
        default void applyFlatRail(boolean flatRail) {}
        default void previewCustomRailDimension(boolean horizontal, boolean portrait, int dp) {}
        default void commitCustomRailDimension(boolean horizontal, boolean portrait, int dp) {}
        default void applyAspectRatio(float aspectRatio) {}
        default void previewPrimaryScale(float scale) {}
        default void commitPrimaryScale(float scale) {}
        default void cancelStylePreview() {}
        default WorkspaceStyle currentStyle() { return WorkspaceStyle.DEFAULT; }
        default boolean isPhonePortrait() { return false; }
        default boolean isPortraitScene() { return isPhonePortrait(); }
        default int customRailMaxDp(boolean horizontal) {
            return horizontal ? WorkspaceStyle.MAX_CUSTOM_HORIZONTAL_RAIL_DP : WorkspaceStyle.MAX_CUSTOM_SIDE_RAIL_DP;
        }
        void desktopSettings();
        void setFloatingDockVisible(boolean visible);
        StageMenuPresentation.LayoutInfo layoutInfo();
        default void openCanvasOverview() {}
        default void moreSettings() {}
        void dock();
        void transferShelf();
        default boolean isTransferShelfEnabled() { return true; }
        default int transferShelfCount() { return 0; }
        default void setTransferShelfEnabled(boolean enabled) {}
        void keepScreenOn();
        void powerOverlay();
        void shortcuts();
        void back();
        void fullscreen();
        void combinations();
        void appearance();
        void memory();
        void exit();
    }

    private static final Object MEMORY_VALUE_TAG = new Object();
    private static final Object POWER_SEP_TAG = new Object();
    private static final Object POWER_VALUE_TAG = new Object();
    private static final Object TELEMETRY_BAR_TAG = new Object();
    private static final Object TWO_COLUMN_STATE_TAG = new Object();

    static final class SliderDragController {
        enum ProgressAction { IGNORE, UPDATE_LABEL_ONLY, PREVIEW, COMMIT }

        private boolean dragging;
        private boolean cancelled;

        boolean isDragging() { return dragging; }

        void onTouchDown() { cancelled = false; }

        void onTouchCancel() { cancelled = true; }

        void onStartTracking() {
            cancelled = false;
            dragging = true;
        }

        boolean cancelActiveDrag() {
            if (!dragging) return false;
            dragging = false;
            cancelled = true;
            return true;
        }

        ProgressAction onProgressChanged(boolean syncing, boolean fromUser) {
            if (syncing) return ProgressAction.IGNORE;
            if (fromUser && cancelled) return ProgressAction.IGNORE;
            if (!fromUser) return ProgressAction.UPDATE_LABEL_ONLY;
            return dragging ? ProgressAction.PREVIEW : ProgressAction.COMMIT;
        }

        boolean onStopTracking() {
            boolean shouldCommit = dragging && !cancelled;
            dragging = false;
            cancelled = false;
            return shouldCommit;
        }
    }

    private static final class DirectStyleBinding {
        final View railPane;
        final View primaryPane;
        final List<SegmentButton<StageMenuPresentation.RailPosition>> posButtons = new ArrayList<>();
        final View railSubContainer;
        final List<SegmentButton<StageMenuPresentation.CardStyleOption>> cardButtons = new ArrayList<>();
        final LinearLayout customDrawer;
        final TextView customTitle;
        final TextView customValue;
        final TextView customReset;
        final SeekBar customSlider;
        final View tiltRow;
        final List<SegmentButton<StageMenuPresentation.RailTiltOption>> tiltButtons = new ArrayList<>();
        final List<SegmentButton<StageMenuPresentation.AspectOption>> aspectButtons = new ArrayList<>();
        final LinearLayout scaleDrawer;
        final TextView scaleHint;
        final TextView scaleValue;
        final TextView scaleReset;
        final SeekBar scaleSlider;
        final WorkbenchDialog dialog;
        final Actions actions;
        final Runnable onFullscreenSync;

        StageMenuPresentation.DirectTab openDrawer;
        boolean horizontalRail;
        boolean portraitScene;
        int customMin = WorkspaceStyle.MIN_CUSTOM_SIDE_RAIL_DP;
        int customMax = WorkspaceStyle.MAX_CUSTOM_SIDE_RAIL_DP;
        boolean dragHorizontal;
        boolean dragPortrait;
        int dragCustomMin = WorkspaceStyle.MIN_CUSTOM_SIDE_RAIL_DP;
        int dragCustomMax = WorkspaceStyle.MAX_CUSTOM_SIDE_RAIL_DP;
        final SliderDragController customDrag = new SliderDragController();
        final SliderDragController scaleDrag = new SliderDragController();
        boolean syncingSliders;

        DirectStyleBinding(WorkbenchDialog dialog, Actions actions,
                           View railPane, View primaryPane, View railSubContainer,
                           LinearLayout customDrawer, TextView customTitle, TextView customValue,
                           TextView customReset, SeekBar customSlider, View tiltRow,
                           LinearLayout scaleDrawer, TextView scaleHint, TextView scaleValue,
                           TextView scaleReset, SeekBar scaleSlider, Runnable onFullscreenSync) {
            this.dialog = dialog;
            this.actions = actions;
            openDrawer = StageMenuPresentation.DirectTab.RAIL;
            this.railPane = railPane;
            this.primaryPane = primaryPane;
            this.railSubContainer = railSubContainer;
            this.customDrawer = customDrawer;
            this.customTitle = customTitle;
            this.customValue = customValue;
            this.customReset = customReset;
            this.customSlider = customSlider;
            this.tiltRow = tiltRow;
            this.scaleDrawer = scaleDrawer;
            this.scaleHint = scaleHint;
            this.scaleValue = scaleValue;
            this.scaleReset = scaleReset;
            this.scaleSlider = scaleSlider;
            this.onFullscreenSync = onFullscreenSync;
        }

        void cancelActiveSliderPreview(Context c) {
            boolean cancelledCustom = customDrag.cancelActiveDrag();
            boolean cancelledScale = scaleDrag.cancelActiveDrag();
            if (!cancelledCustom && !cancelledScale) return;
            if (cancelledCustom) customDrawer.setBackground(WorkbenchUi.sliderWell(c, 13));
            if (cancelledScale) scaleDrawer.setBackground(WorkbenchUi.sliderWell(c, 13));
            dialog.setPreviewPeek(false, null);
            actions.cancelStylePreview();
        }

        private static String railLabel(int dp) { return dp + " dp"; }
        private static String scaleLabel(int percent) { return percent + "%"; }

        static int effectiveDefaultCustomDp(boolean horiz, boolean portrait, int min, int max) {
            return Math.max(min, Math.min(max, WorkspaceStyle.defaultCustomRailDpFor(horiz, portrait)));
        }

        void sync(Context c, WorkspaceStyle style, boolean phonePortrait, boolean portrait, boolean fullscreen) {
            StageMenuPresentation.RailPosition pos = StageMenuPresentation.RailPosition.resolve(style, phonePortrait);
            StageMenuPresentation.CardStyleOption card = StageMenuPresentation.CardStyleOption.resolve(style.cardMode);
            StageMenuPresentation.RailTiltOption tilt = StageMenuPresentation.RailTiltOption.resolve(style.flatRail);
            StageMenuPresentation.AspectOption aspect = StageMenuPresentation.AspectOption.resolve(style.aspectRatio);
            boolean hidden = pos == StageMenuPresentation.RailPosition.HIDDEN;
            boolean enlarged = actions.isStageEnlarged();
            boolean fillOverride = fullscreen || enlarged;
            boolean horiz = pos == StageMenuPresentation.RailPosition.TOP || pos == StageMenuPresentation.RailPosition.BOTTOM;
            boolean tiltVisible = !hidden && card != StageMenuPresentation.CardStyleOption.ICONS;
            boolean customVisible = !hidden && card == StageMenuPresentation.CardStyleOption.CUSTOM;

            if (customDrag.isDragging() && (enlarged || horiz != dragHorizontal || portrait != dragPortrait || !customVisible)) {
                cancelActiveSliderPreview(c);
                style = actions.currentStyle();
            } else if (scaleDrag.isDragging() && fillOverride) {
                cancelActiveSliderPreview(c);
                style = actions.currentStyle();
            }

            horizontalRail = horiz;
            portraitScene = portrait;
            customMin = StageLayout.customRailMinDp(horiz);
            customMax = Math.max(customMin, actions.customRailMaxDp(horiz));
            int customDp = Math.max(customMin, Math.min(customMax, style.customRailDpFor(horiz, portrait)));
            int scalePct = Math.max(60, Math.min(100, Math.round(style.primaryScale * 100f)));

            // Measure the taller pane while open so changing tabs cannot move the footer under a finger.
            int inactive = View.INVISIBLE;
            int nextRailVis = openDrawer == StageMenuPresentation.DirectTab.RAIL ? View.VISIBLE : inactive;
            int nextPrimaryVis = openDrawer == StageMenuPresentation.DirectTab.PRIMARY ? View.VISIBLE : inactive;
            boolean layoutHeightChanged = (railPane.getVisibility() == View.GONE) != (nextRailVis == View.GONE);
            railPane.setVisibility(nextRailVis);
            primaryPane.setVisibility(nextPrimaryVis);

            for (SegmentButton<StageMenuPresentation.RailPosition> btn : posButtons) {
                btn.apply(c, btn.value == pos, true);
            }

            // Collapse invalid rail sub-options cleanly when rail is hidden.
            int nextSubVis = hidden ? View.GONE : View.VISIBLE;
            if (railSubContainer.getVisibility() != nextSubVis) {
                railSubContainer.setVisibility(nextSubVis);
                layoutHeightChanged = true;
            }
            String railText = customVisible ? railLabel(customDp) : null;
            for (SegmentButton<StageMenuPresentation.CardStyleOption> btn : cardButtons) {
                btn.apply(c, btn.value == card, !hidden);
            }

            int nextCustomVis = customVisible ? View.VISIBLE : View.GONE;
            if (customDrawer.getVisibility() != nextCustomVis) {
                customDrawer.setVisibility(nextCustomVis);
                layoutHeightChanged = true;
            }
            if (customVisible && !customDrag.isDragging()) {
                boolean adjustable = !enlarged && customMax > customMin;
                customTitle.setText(horiz ? "主窗 / 顶底栏分隔" : "主窗 / 应用栏分隔");
                customValue.setText(railText);
                customDrawer.setAlpha(enlarged ? .48f : 1f);
                int defaultDp = effectiveDefaultCustomDp(horiz, portrait, customMin, customMax);
                customReset.setVisibility(adjustable && customDp != defaultDp ? View.VISIBLE : View.GONE);
                customReset.setEnabled(adjustable);
                customSlider.setEnabled(adjustable);
                syncingSliders = true;
                try {
                    customSlider.setMax(Math.max(0, customMax - customMin));
                    customSlider.setProgress(Math.max(0, customDp - customMin));
                } finally {
                    syncingSliders = false;
                }
                customSlider.setContentDescription(horiz ? "主窗与顶底栏分隔高度" : "主窗与应用栏分隔宽度");
            }

            int nextTiltVis = tiltVisible ? View.VISIBLE : View.GONE;
            if (tiltRow.getVisibility() != nextTiltVis) {
                tiltRow.setVisibility(nextTiltVis);
                layoutHeightChanged = true;
            }
            if (tiltVisible) {
                for (SegmentButton<StageMenuPresentation.RailTiltOption> btn : tiltButtons) {
                    btn.apply(c, btn.value == tilt, true);
                }
            }

            for (SegmentButton<StageMenuPresentation.AspectOption> btn : aspectButtons) {
                btn.apply(c, !fillOverride && btn.value == aspect, true);
            }

            String scaleText = scaleLabel(scalePct);
            scaleDrawer.setAlpha(fillOverride ? .44f : 1f);
            scaleHint.setText(fullscreen ? "退出全屏后可缩放" : enlarged ? "还原布局后可缩放" : "显示缩放");
            scaleSlider.setEnabled(!fillOverride);
            scaleReset.setEnabled(!fillOverride);
            if (!scaleDrag.isDragging()) {
                scaleValue.setText(scaleText);
                scaleReset.setVisibility(!fillOverride && scalePct != 100 ? View.VISIBLE : View.GONE);
                syncingSliders = true;
                try {
                    scaleSlider.setProgress(scalePct - 60);
                } finally {
                    syncingSliders = false;
                }
            }
            if (layoutHeightChanged && dialog.isShowing()) {
                dialog.fit();
            }
            if (onFullscreenSync != null) onFullscreenSync.run();
        }
    }

    private static final class SegmentButton<T> {
        final T value;
        final LinearLayout container;
        final ImageView icon;
        final TextView label;
        final WorkbenchIcon.Kind iconKind;
        Boolean appliedSelected;
        Boolean appliedEnabled;

        SegmentButton(T value, LinearLayout container, ImageView icon, TextView label, WorkbenchIcon.Kind iconKind) {
            this.value = value;
            this.container = container;
            this.icon = icon;
            this.label = label;
            this.iconKind = iconKind;
        }

        void apply(Context c, boolean selected, boolean enabled) {
            if (appliedSelected != null && appliedSelected == selected
                    && appliedEnabled != null && appliedEnabled == enabled) {
                return;
            }
            appliedSelected = selected;
            appliedEnabled = enabled;
            container.setEnabled(enabled);
            container.setSelected(selected);
            container.setAlpha(enabled ? 1f : .40f);
            int iconColor = selected ? WorkbenchTokens.INK : WorkbenchTokens.SECONDARY;
            container.setBackground(WorkbenchUi.segment(c, selected, 10));
            label.setTextColor(selected ? WorkbenchTokens.INK : WorkbenchTokens.SECONDARY);
            if (icon != null && iconKind != null) {
                icon.setImageDrawable(new WorkbenchIcon(iconKind, iconColor));
            }
        }
    }

    static WorkbenchDialog create(Activity activity, View anchor, String app, String memory,
                                  String powerSummary, int powerColor, boolean fullscreen,
                                  boolean multiMember, boolean railActive,
                                  boolean cardCommands, WorkspaceMode mode, boolean showPairAxis,
                                  ScreenOnMode screenOnMode, boolean powerOverlay, WorkspaceStyle style,
                                  boolean supportsTopRail, Actions actions) {
        Rect bounds = WindowCompat.currentWindowBounds(activity);
        WindowInsets insets = WindowCompat.currentWindowInsets(activity, activity.getWindow().getDecorView());
        Insets safe = WindowCompat.systemBarsAndCutoutInsets(insets);
        float density = Math.max(1f, activity.getResources().getDisplayMetrics().density);
        int usableWidthDp = Math.round(Math.max(0, bounds.width() - safe.left - safe.right) / density);
        int usableHeightDp = Math.round(Math.max(0, bounds.height() - safe.top - safe.bottom) / density);
        return create(activity, anchor, app, memory, powerSummary, powerColor, fullscreen,
                multiMember, railActive, cardCommands, mode, showPairAxis, screenOnMode, powerOverlay,
                style, supportsTopRail, usableWidthDp, usableHeightDp, actions);
    }

    static WorkbenchDialog create(Activity activity, View anchor, String app, String memory,
                                  String powerSummary, int powerColor, boolean fullscreen,
                                  boolean multiMember, boolean railActive,
                                  boolean cardCommands, WorkspaceMode mode, boolean showPairAxis,
                                  ScreenOnMode screenOnMode, boolean powerOverlay, WorkspaceStyle style,
                                  boolean supportsTopRail, int usableWidthDp, int usableHeightDp, Actions actions) {
        WorkspaceMode resolved = mode == null ? WorkspaceMode.DEFAULT : mode;
        WorkspaceModeSpec modeSpec = WorkspaceModeSpec.of(resolved);
        boolean hasApp = app != null;
        boolean nonStage = resolved != WorkspaceMode.STAGE;
        StageMenuPresentation.LayoutInfo layout = actions.layoutInfo();
        StageMenuPresentation presentation = new StageMenuPresentation(
                hasApp, multiMember, fullscreen, railActive, android.os.Build.VERSION.SDK_INT, cardCommands,
                resolved, showPairAxis, screenOnMode, powerOverlay, actions.parallelMenusPinned(), style, supportsTopRail,
                actions.menuSlots(), actions.isDockVisible(), actions.isStageEnlarged(), layout,
                actions.isPersistentDockActive());

        boolean twoColumn = StageMenuPresentation.useTwoColumnLayout(usableWidthDp, usableHeightDp);
        boolean compactSpacing = StageMenuPresentation.useCompactSpacing(usableHeightDp, twoColumn,
                presentation.showsStageDirectControls());
        String surfaceTitle = nonStage ? modeSpec.shortLabel : "工作台";
        int preferredWidthDp = twoColumn ? 620 : 384;
        WorkbenchDialog d = new WorkbenchDialog(activity, surfaceTitle, null, preferredWidthDp).anchoredTo(anchor)
                .stageMenuSurface(compactSpacing, twoColumn);
        View layoutMarker = new View(d.getContext());
        layoutMarker.setTag(TWO_COLUMN_STATE_TAG);
        layoutMarker.setSelected(twoColumn);
        layoutMarker.setActivated(layout.landscape());
        layoutMarker.setVisibility(View.GONE);
        d.body.addView(layoutMarker, new LinearLayout.LayoutParams(0, 0));

        // Sticky top header stays visible regardless of body scrolling.
        d.setStickyHeader(buildStickyHeader(d, hasApp ? app : surfaceTitle, actions.appIcon(), hasApp,
                memory, powerSummary, twoColumn, actions::back, actions::memory,
                actions.hasExternalDisplay() ? actions::externalDisplay : null));

        LinearLayout primaryCol;
        LinearLayout secondaryCol;
        if (twoColumn) {
            LinearLayout columns = new LinearLayout(d.getContext());
            columns.setBaselineAligned(false);
            primaryCol = WorkbenchUi.column(d.getContext());
            secondaryCol = WorkbenchUi.column(d.getContext());
            columns.addView(primaryCol, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, -2, 1f);
            rightLp.leftMargin = WorkbenchUi.dp(d.getContext(), 10);
            columns.addView(secondaryCol, rightLp);
            d.body.addView(columns, new LinearLayout.LayoutParams(-1, -2));
        } else {
            primaryCol = d.body;
            secondaryCol = d.body;
        }

        modeStrip(d, primaryCol, presentation.modeRow(), resolved, compactSpacing, actions::switchMode);
        LinearLayout heroes = StageModeControls.row(primaryCol, twoColumn ? 5 : compactSpacing ? 7 : 9);
        List<Runnable> bindings = new ArrayList<>();
        Runnable refresh = () -> { for (Runnable binding : bindings) binding.run(); };
        for (StageMenuPresentation.Row row : presentation.heroRows()) {
            bindHeroTile(d, heroes, row, compactSpacing, actions, bindings, refresh);
        }
        if (presentation.showsStageDirectControls()) {
            stageDirectControls(d, secondaryCol, style == null ? WorkspaceStyle.DEFAULT : style,
                    supportsTopRail, fullscreen, compactSpacing, twoColumn, actions, refresh);
        } else {
            StageModeControls.populate(d, secondaryCol, resolved, actions);
        }
        boolean showFullscreenRow = presentation.showsStageDirectControls()
                && presentation.heroRows().stream().noneMatch(r -> r.command == StageMenuPresentation.Command.WORKSPACE_FULLSCREEN);
        buildGroupedSwitchCard(d, twoColumn ? primaryCol : secondaryCol, showFullscreenRow, hasApp,
                compactSpacing, twoColumn, actions, bindings, refresh);
        d.body.setTag(R.id.stage_floating_dock, refresh);
        refresh.run();

        LinearLayout tools = StageModeControls.row(secondaryCol, twoColumn ? 5 : compactSpacing ? 7 : 9);
        for (StageMenuPresentation.Row row : presentation.quickActionRows()) {
            StageModeControls.tool(tools, row.label, iconForCommand(row.command), twoColumn,
                    () -> d.replaceWith(handlerFor(row.command, actions)));
        }

        // Sticky footer: neutral "回到主页" only; single-window close belongs to window three-dots / Dock.
        Button exit = d.action("回到主页", false, () -> d.runAfterDismiss(actions::exit));
        styleFooterButton(exit, WorkbenchTokens.ELEVATED, WorkbenchTokens.INK, compactSpacing);
        return d;
    }

    static boolean needsLayoutRefresh(WorkbenchDialog dialog, boolean twoColumn, boolean ribbon, boolean landscape) {
        View marker = dialog.findPanelViewWithTag(TWO_COLUMN_STATE_TAG);
        return marker != null && (marker.isSelected() != twoColumn || (ribbon && marker.isActivated() != landscape));
    }

    static void updateFloatingDock(WorkbenchDialog dialog, boolean visible) {
        if (dialog.body.getTag(R.id.stage_floating_dock) instanceof Runnable sync) sync.run();
    }

    static void updateMemorySummary(WorkbenchDialog dialog, String memory) {
        if (dialog == null) return;
        TextView value = dialog.findPanelViewWithTag(MEMORY_VALUE_TAG);
        if (value == null) return;
        value.setText(memory);
        View telemetry = dialog.findPanelViewWithTag(TELEMETRY_BAR_TAG);
        if (telemetry != null) {
            telemetry.setContentDescription("系统可用内存 " + memory + "，点击查看内存与功耗详情");
        }
    }

    static void updatePowerSummary(WorkbenchDialog dialog, String powerSummary, int powerColor) {
        if (dialog == null) return;
        View sep = dialog.findPanelViewWithTag(POWER_SEP_TAG);
        TextView value = dialog.findPanelViewWithTag(POWER_VALUE_TAG);
        if (value == null) return;
        if (powerSummary == null || powerSummary.isEmpty()) {
            value.setVisibility(View.GONE);
            if (sep != null) sep.setVisibility(View.GONE);
            return;
        }
        value.setVisibility(View.VISIBLE);
        if (sep != null) sep.setVisibility(View.VISIBLE);
        if (!powerSummary.contentEquals(value.getText())) value.setText(powerSummary);
        value.setTextColor(0xdcf4f6fa);
    }

    static void updateDirectStyle(WorkbenchDialog dialog, WorkspaceStyle style, boolean phonePortrait, boolean fullscreen) {
        updateDirectStyle(dialog, style, phonePortrait, phonePortrait, fullscreen);
    }

    static void updateDirectStyle(WorkbenchDialog dialog, WorkspaceStyle style, boolean phonePortrait, boolean portrait, boolean fullscreen) {
        if (dialog == null || dialog.body == null) return;
        Object binding = dialog.body.getTag(R.id.stage_direct_style);
        if (binding instanceof DirectStyleBinding) {
            ((DirectStyleBinding) binding).sync(dialog.getContext(), style == null ? WorkspaceStyle.DEFAULT : style, phonePortrait, portrait, fullscreen);
        }
    }

    static void cancelActiveSliderPreview(WorkbenchDialog dialog) {
        if (dialog == null || dialog.body == null) return;
        Object binding = dialog.body.getTag(R.id.stage_direct_style);
        if (binding instanceof DirectStyleBinding) {
            ((DirectStyleBinding) binding).cancelActiveSliderPreview(dialog.getContext());
        }
    }

    private static View buildStickyHeader(WorkbenchDialog d, String title, Drawable appIcon, boolean hasApp,
                                          String memory, String powerSummary, boolean compactSingleLine,
                                          Runnable backAction, Runnable memoryAction, Runnable externalDisplay) {
        Context c = d.getContext();
        LinearLayout container = WorkbenchUi.column(c);

        LinearLayout topRow = new LinearLayout(c);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setPadding(WorkbenchUi.dp(c, 2), WorkbenchUi.dp(c, 2), WorkbenchUi.dp(c, 2), 0);
        if (hasApp && appIcon != null) {
            ImageView icon = new ImageView(c);
            AppPanel.applyIconClip(icon);
            StageDock.bindIcon(icon, appIcon);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            int iconSize = WorkbenchUi.dp(c, compactSingleLine ? 22 : 26);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(iconSize, iconSize);
            iconLp.rightMargin = WorkbenchUi.dp(c, 10);
            topRow.addView(icon, iconLp);
        } else if (hasApp) {
            View dot = new View(c);
            dot.setBackground(WorkbenchUi.shape(c, WorkbenchTokens.SECONDARY, 4));
            LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(WorkbenchUi.dp(c, 8), WorkbenchUi.dp(c, 8));
            dotParams.rightMargin = WorkbenchUi.dp(c, 8);
            topRow.addView(dot, dotParams);
        }

        TextView name = WorkbenchUi.text(c, title, compactSingleLine ? 14.5f : 15.5f, WorkbenchTokens.INK);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        if (compactSingleLine) name.setMaxWidth(WorkbenchUi.dp(c, 145));
        topRow.addView(name, compactSingleLine
                ? new LinearLayout.LayoutParams(-2, -2)
                : new LinearLayout.LayoutParams(0, -2, 1));

        if (compactSingleLine) {
            LinearLayout inlineTele = buildTelemetryBar(d, memory, powerSummary, true, memoryAction);
            LinearLayout.LayoutParams teleLp = new LinearLayout.LayoutParams(0, -2, 1);
            teleLp.leftMargin = WorkbenchUi.dp(c, 10);
            teleLp.rightMargin = WorkbenchUi.dp(c, 8);
            topRow.addView(inlineTele, teleLp);
        }

        if (hasApp) {
            LinearLayout backBtn = new LinearLayout(c);
            backBtn.setGravity(Gravity.CENTER);
            backBtn.setMinimumHeight(WorkbenchUi.dp(c, 30));
            backBtn.setPadding(WorkbenchUi.dp(c, 9), WorkbenchUi.dp(c, 4), WorkbenchUi.dp(c, 11), WorkbenchUi.dp(c, 4));
            backBtn.setBackground(WorkbenchUi.touch(c, WorkbenchTokens.ELEVATED, 999));
            backBtn.setFocusable(true);
            backBtn.setContentDescription("向当前应用发送一次返回");
            backBtn.setTooltipText("向当前应用发送一次返回");
            HostPointerIcons.setHand(backBtn);
            backBtn.addView(WorkbenchUi.icon(c, WorkbenchIcon.Kind.BACK, WorkbenchTokens.SECONDARY),
                    new LinearLayout.LayoutParams(WorkbenchUi.dp(c, 13), WorkbenchUi.dp(c, 13)));
            TextView backLabel = WorkbenchUi.text(c, "返回", 12.5f, WorkbenchTokens.SECONDARY);
            backLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(-2, -2);
            backLp.leftMargin = WorkbenchUi.dp(c, 3);
            backBtn.addView(backLabel, backLp);
            backBtn.setOnClickListener(v -> d.runAfterDismiss(backAction));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = WorkbenchUi.dp(c, 8);
            topRow.addView(backBtn, lp);
        }

        FrameLayout closeBtn = new FrameLayout(c);
        int closeSize = WorkbenchUi.dp(c, 30);
        closeBtn.setBackground(WorkbenchUi.touch(c, WorkbenchTokens.ELEVATED, 999));
        closeBtn.setFocusable(true);
        closeBtn.setContentDescription("收起主菜单");
        closeBtn.setTooltipText("收起主菜单");
        HostPointerIcons.setHand(closeBtn);
        closeBtn.addView(WorkbenchUi.icon(c, WorkbenchIcon.Kind.CLOSE, WorkbenchTokens.SECONDARY),
                new FrameLayout.LayoutParams(WorkbenchUi.dp(c, 14), WorkbenchUi.dp(c, 14), Gravity.CENTER));
        closeBtn.setOnClickListener(v -> d.dismiss());
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(closeSize, closeSize);
        closeLp.leftMargin = WorkbenchUi.dp(c, 6);
        topRow.addView(closeBtn, closeLp);

        container.addView(topRow, new LinearLayout.LayoutParams(-1, -2));

        if (!compactSingleLine) {
            LinearLayout telemetryBar = buildTelemetryBar(d, memory, powerSummary, false, memoryAction);
            LinearLayout.LayoutParams teleLp = new LinearLayout.LayoutParams(-1, -2);
            teleLp.topMargin = WorkbenchUi.dp(c, 6);
            container.addView(telemetryBar, teleLp);
        }

        if (externalDisplay != null) {
            LinearLayout extRow = new LinearLayout(c);
            extRow.setGravity(Gravity.CENTER_VERTICAL);
            extRow.setMinimumHeight(WorkbenchUi.dp(c, 36));
            extRow.setPadding(WorkbenchUi.dp(c, 10), WorkbenchUi.dp(c, 4), WorkbenchUi.dp(c, 10), WorkbenchUi.dp(c, 4));
            extRow.setBackground(WorkbenchUi.touch(c, WorkbenchTokens.GROUP, 12));
            extRow.setFocusable(true);
            HostPointerIcons.setHand(extRow);
            extRow.addView(WorkbenchUi.icon(c, WorkbenchIcon.Kind.DISPLAY, WorkbenchTokens.SECONDARY),
                    new LinearLayout.LayoutParams(WorkbenchUi.dp(c, 15), WorkbenchUi.dp(c, 15)));
            TextView extLabel = WorkbenchUi.text(c, "外接显示器", 13, WorkbenchTokens.INK);
            extLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            LinearLayout.LayoutParams extLabelLp = new LinearLayout.LayoutParams(0, -2, 1);
            extLabelLp.leftMargin = WorkbenchUi.dp(c, 8);
            extRow.addView(extLabel, extLabelLp);
            extRow.addView(WorkbenchUi.icon(c, WorkbenchIcon.Kind.NEXT, WorkbenchTokens.TERTIARY),
                    new LinearLayout.LayoutParams(WorkbenchUi.dp(c, 13), WorkbenchUi.dp(c, 13)));
            extRow.setOnClickListener(v -> d.replaceWith(externalDisplay));
            LinearLayout.LayoutParams extLp = new LinearLayout.LayoutParams(-1, -2);
            extLp.topMargin = WorkbenchUi.dp(c, 6);
            container.addView(extRow, extLp);
        }

        WorkbenchUi.space(container, compactSingleLine ? 3 : 8);
        return container;
    }

    private static LinearLayout buildTelemetryBar(WorkbenchDialog d, String memory, String powerSummary,
                                                  boolean inline, Runnable memoryAction) {
        Context c = d.getContext();
        LinearLayout bar = new LinearLayout(c);
        bar.setTag(TELEMETRY_BAR_TAG);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(WorkbenchUi.dp(c, inline ? 8 : 4), WorkbenchUi.dp(c, inline ? 4 : 4),
                WorkbenchUi.dp(c, inline ? 7 : 4), WorkbenchUi.dp(c, inline ? 4 : 4));
        bar.setBackground(inline ? WorkbenchUi.touch(c, WorkbenchTokens.GROUP, 10) : WorkbenchUi.touch(c, 0, 10));
        bar.setFocusable(true);
        HostPointerIcons.setHand(bar);
        bar.setContentDescription("系统可用内存 " + memory + "，点击查看内存与功耗详情");
        bar.setTooltipText("查看内存与功耗详情");

        TextView memPrefix = WorkbenchUi.text(c, inline ? "内存" : "可用内存", 12, WorkbenchTokens.SECONDARY);
        memPrefix.setMaxLines(1);
        bar.addView(memPrefix);

        TextView memValue = WorkbenchUi.text(c, memory, 12, 0xdcf4f6fa);
        memValue.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        memValue.setFontFeatureSettings("tnum");
        memValue.setMaxLines(1);
        memValue.setTag(MEMORY_VALUE_TAG);
        LinearLayout.LayoutParams memLp = new LinearLayout.LayoutParams(-2, -2);
        memLp.leftMargin = WorkbenchUi.dp(c, 5);
        bar.addView(memValue, memLp);

        boolean hasPower = powerSummary != null && !powerSummary.isEmpty();
        TextView sep = WorkbenchUi.text(c, "·", 12, WorkbenchTokens.TERTIARY);
        sep.setTag(POWER_SEP_TAG);
        sep.setVisibility(hasPower ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(-2, -2);
        sepLp.leftMargin = WorkbenchUi.dp(c, 6);
        sepLp.rightMargin = WorkbenchUi.dp(c, 6);
        bar.addView(sep, sepLp);

        TextView powerVal = WorkbenchUi.text(c, hasPower ? powerSummary : "", 12, 0xdcf4f6fa);
        powerVal.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        powerVal.setFontFeatureSettings("tnum");
        powerVal.setMaxLines(1);
        powerVal.setEllipsize(TextUtils.TruncateAt.END);
        powerVal.setTag(POWER_VALUE_TAG);
        powerVal.setVisibility(hasPower ? View.VISIBLE : View.GONE);
        bar.addView(powerVal, new LinearLayout.LayoutParams(-2, -2));

        bar.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1));

        TextView detailText = WorkbenchUi.text(c, "详情", 12, WorkbenchTokens.TERTIARY);
        detailText.setMaxLines(1);
        LinearLayout.LayoutParams detailLp = new LinearLayout.LayoutParams(-2, -2);
        detailLp.leftMargin = WorkbenchUi.dp(c, 6);
        bar.addView(detailText, detailLp);

        ImageView arrow = WorkbenchUi.icon(c, WorkbenchIcon.Kind.NEXT, WorkbenchTokens.TERTIARY);
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(WorkbenchUi.dp(c, 12), WorkbenchUi.dp(c, 12));
        arrowLp.leftMargin = WorkbenchUi.dp(c, 2);
        bar.addView(arrow, arrowLp);

        bar.setOnClickListener(v -> d.replaceWith(memoryAction));
        return bar;
    }

    private static void modeStrip(WorkbenchDialog d, LinearLayout parent, StageMenuPresentation.Row row,
                                  WorkspaceMode mode, boolean compact, Runnable switchMode) {
        Context c = d.getContext();
        LinearLayout strip = new LinearLayout(c);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        int vPad = WorkbenchUi.dp(c, compact ? 8 : 10);
        strip.setPadding(WorkbenchUi.dp(c, 12), vPad, WorkbenchUi.dp(c, 10), vPad);
        strip.setBackground(WorkbenchUi.touch(c, WorkbenchTokens.GROUP, WorkbenchTokens.CARD_RADIUS));
        strip.setFocusable(true);
        HostPointerIcons.setHand(strip);
        strip.setContentDescription("当前模式：" + row.label + "，点击切换工作台模式");

        FrameLayout iconBox = new FrameLayout(c);
        iconBox.setBackground(WorkbenchUi.shape(c, WorkbenchTokens.ELEVATED, 10));
        iconBox.addView(WorkbenchUi.icon(c, StageModePanel.iconFor(mode), WorkbenchTokens.INK),
                new FrameLayout.LayoutParams(WorkbenchUi.dp(c, 16), WorkbenchUi.dp(c, 16), Gravity.CENTER));
        int boxSize = WorkbenchUi.dp(c, 30);
        strip.addView(iconBox, new LinearLayout.LayoutParams(boxSize, boxSize));

        TextView title = WorkbenchUi.text(c, row.label, 14, WorkbenchTokens.INK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setMaxLines(1);
        LinearLayout.LayoutParams wordsLp = new LinearLayout.LayoutParams(0, -2, 1);
        wordsLp.leftMargin = WorkbenchUi.dp(c, 10);
        wordsLp.rightMargin = WorkbenchUi.dp(c, 8);
        strip.addView(title, wordsLp);

        LinearLayout pill = new LinearLayout(c);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(WorkbenchUi.dp(c, 10), WorkbenchUi.dp(c, 4), WorkbenchUi.dp(c, 7), WorkbenchUi.dp(c, 4));
        pill.setBackground(WorkbenchUi.shape(c, WorkbenchTokens.ELEVATED, 999));
        TextView pillText = WorkbenchUi.text(c, "切换", 12, WorkbenchTokens.SECONDARY);
        pillText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        pill.addView(pillText);
        ImageView arrow = WorkbenchUi.icon(c, WorkbenchIcon.Kind.NEXT, WorkbenchTokens.SECONDARY);
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(WorkbenchUi.dp(c, 12), WorkbenchUi.dp(c, 12));
        arrowLp.leftMargin = WorkbenchUi.dp(c, 2);
        pill.addView(arrow, arrowLp);
        strip.addView(pill);

        strip.setOnClickListener(v -> d.replaceWith(switchMode));
        parent.addView(strip, new LinearLayout.LayoutParams(-1, -2));
    }

    private static void bindHeroTile(WorkbenchDialog dialog, LinearLayout parent, StageMenuPresentation.Row row,
                                     boolean compact, Actions actions, List<Runnable> bindings, Runnable refresh) {
        Context c = parent.getContext();
        LinearLayout tile = WorkbenchUi.column(c);
        int vPad = WorkbenchUi.dp(c, compact ? 10 : 12);
        tile.setPadding(WorkbenchUi.dp(c, 13), vPad, WorkbenchUi.dp(c, 13), vPad);
        tile.setFocusable(true);
        HostPointerIcons.setHand(tile, row.enabled || row.slotIndex >= 0);

        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout iconWrap = new FrameLayout(c);
        WorkbenchIcon.Kind kind = iconForCommand(row.command);
        ImageView iconView = WorkbenchUi.icon(c, kind, WorkbenchTokens.SECONDARY);
        iconWrap.addView(iconView, new FrameLayout.LayoutParams(WorkbenchUi.dp(c, 15), WorkbenchUi.dp(c, 15), Gravity.CENTER));
        top.addView(iconWrap, new LinearLayout.LayoutParams(WorkbenchUi.dp(c, 28), WorkbenchUi.dp(c, 28)));
        top.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1));

        Switch sw = null;
        if (row.toggle) {
            sw = new Switch(c);
            sw.setShowText(false);
            sw.setClickable(false);
            sw.setFocusable(false);
            sw.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            WorkbenchUi.styleCompactSwitch(sw);
            top.addView(sw, new LinearLayout.LayoutParams(-2, -2));
        } else {
            top.addView(WorkbenchUi.icon(c, WorkbenchIcon.Kind.NEXT, WorkbenchTokens.TERTIARY),
                    new LinearLayout.LayoutParams(WorkbenchUi.dp(c, 13), WorkbenchUi.dp(c, 13)));
        }
        tile.addView(top, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout meta = new LinearLayout(c);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(-1, -2);
        metaLp.topMargin = WorkbenchUi.dp(c, compact ? 9 : 12);
        TextView titleView = WorkbenchUi.text(c, row.label, 13.5f, WorkbenchTokens.INK);
        titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleView.setSingleLine();
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));

        TextView stateView = null;
        if (row.toggle) {
            stateView = WorkbenchUi.text(c, "", 12, WorkbenchTokens.TERTIARY);
            stateView.setSingleLine();
            LinearLayout.LayoutParams stateLp = new LinearLayout.LayoutParams(-2, -2);
            stateLp.leftMargin = WorkbenchUi.dp(c, 6);
            meta.addView(stateView, stateLp);
        }
        tile.addView(meta, metaLp);

        tile.setOnClickListener(v -> {
            if (!row.enabled) return;
            switch (row.command) {
                case WORKSPACE_FULLSCREEN -> {
                    actions.setFullscreen(!actions.isFullscreen());
                    updateDirectStyle(dialog, actions.currentStyle(), actions.isPhonePortrait(),
                            actions.isPortraitScene(), actions.isFullscreen());
                }
                case DOCK_VISIBLE -> {
                    if (actions.isPersistentDockActive()) actions.toggleDockVisible();
                    else {
                        boolean target = !actions.isDockVisible();
                        dialog.runAfterDismiss(() -> actions.setFloatingDockVisible(target));
                        return;
                    }
                }
                case RAIL_ACTIVITY -> actions.railActivity();
                case POWER_OVERLAY -> actions.powerOverlay();
                default -> { dialog.replaceWith(handlerFor(row.command, actions)); return; }
            }
            refresh.run();
        });
        if (row.slotIndex >= 0) {
            tile.setOnLongClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                dialog.replaceWith(() -> actions.editHeroSlot(row.slotIndex));
                return true;
            });
        }

        final Switch finalSw = sw;
        final TextView finalState = stateView;
        bindings.add(() -> {
            boolean checked = switch (row.command) {
                case WORKSPACE_FULLSCREEN -> actions.isFullscreen();
                case RAIL_ACTIVITY -> actions.isRailActive();
                case DOCK_VISIBLE -> actions.isDockVisible();
                case POWER_OVERLAY -> actions.isPowerOverlay();
                default -> false;
            };
            boolean active = row.toggle && checked && row.enabled;
            tile.setEnabled(row.enabled || row.slotIndex >= 0);
            tile.setSelected(active);
            tile.setAlpha(row.enabled ? 1f : .44f);
            HostPointerIcons.setHand(tile, row.enabled || row.slotIndex >= 0);
            tile.setBackground(WorkbenchUi.touch(c,
                    active ? WorkbenchTokens.ACTIVE_TILE : WorkbenchTokens.GROUP, WorkbenchTokens.CARD_RADIUS));
            iconWrap.setBackground(WorkbenchUi.shape(c, active ? 0x24ffffff : 0x12ffffff, 9));
            iconView.setImageDrawable(new WorkbenchIcon(kind, active ? WorkbenchTokens.INK : WorkbenchTokens.SECONDARY));
            if (finalSw != null) finalSw.setChecked(checked);
            if (finalState != null) {
                String stateLabel = switch (row.command) {
                    case RAIL_ACTIVITY -> !row.enabled ? "常开" : (checked ? "实时" : "省电");
                    default -> checked ? "已开" : "已关";
                };
                finalState.setText(stateLabel);
                finalState.setTextColor(active ? WorkbenchTokens.INK : WorkbenchTokens.TERTIARY);
            }
            tile.setContentDescription(row.label + (row.toggle ? checked ? "，已开" : "，已关" : "")
                    + (row.slotIndex >= 0 ? "，长按更换" : ""));
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (parent.getChildCount() > 0) lp.setMarginStart(WorkbenchUi.dp(c, 8));
        parent.addView(tile, lp);
    }

    private static void buildGroupedSwitchCard(WorkbenchDialog d, LinearLayout parent,
                                               boolean showFullscreenRow, boolean hasApp, boolean compact,
                                               boolean twoColumn, Actions actions, List<Runnable> bindings, Runnable refresh) {
        Context c = parent.getContext();
        LinearLayout group = WorkbenchUi.column(c);
        group.setBackground(WorkbenchUi.groupCard(c, WorkbenchTokens.GROUP_RADIUS));
        group.setClipToOutline(true);
        int rowMinH = WorkbenchUi.dp(c, compact ? 44 : 46);

        if (showFullscreenRow) {
            LinearLayout fsRow = new LinearLayout(c);
            fsRow.setGravity(Gravity.CENTER_VERTICAL);
            fsRow.setMinimumHeight(rowMinH);
            fsRow.setPadding(WorkbenchUi.dp(c, 13), 0, WorkbenchUi.dp(c, 13), 0);
            fsRow.setBackground(WorkbenchUi.touch(c, 0, 0));
            fsRow.setFocusable(true);

            ImageView fsIcon = WorkbenchUi.icon(c, WorkbenchIcon.Kind.FULLSCREEN, WorkbenchTokens.SECONDARY);
            LinearLayout.LayoutParams icoLp = new LinearLayout.LayoutParams(WorkbenchUi.dp(c, 17), WorkbenchUi.dp(c, 17));
            icoLp.setMarginEnd(WorkbenchUi.dp(c, 11));
            fsRow.addView(fsIcon, icoLp);

            TextView fsLabel = WorkbenchUi.text(c, "工作台全屏", 13.5f, WorkbenchTokens.INK);
            fsLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            fsRow.addView(fsLabel, new LinearLayout.LayoutParams(0, -2, 1));

            Switch fsSwitch = new Switch(c);
            fsSwitch.setShowText(false);
            fsSwitch.setClickable(false);
            fsSwitch.setFocusable(false);
            fsSwitch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            WorkbenchUi.styleSwitch(fsSwitch);
            fsRow.addView(fsSwitch, new LinearLayout.LayoutParams(-2, -2));

            fsRow.setOnClickListener(v -> {
                if (!hasApp && !actions.isFullscreen()) return;
                actions.setFullscreen(!actions.isFullscreen());
                updateDirectStyle(d, actions.currentStyle(), actions.isPhonePortrait(),
                        actions.isPortraitScene(), actions.isFullscreen());
                refresh.run();
            });
            bindings.add(() -> {
                boolean on = actions.isFullscreen();
                boolean enabled = hasApp || on;
                fsRow.setEnabled(enabled);
                fsRow.setAlpha(enabled ? 1f : .44f);
                HostPointerIcons.setHand(fsRow, enabled);
                fsSwitch.setChecked(on);
                fsIcon.setImageDrawable(new WorkbenchIcon(WorkbenchIcon.Kind.FULLSCREEN,
                        on ? WorkbenchTokens.INK : WorkbenchTokens.SECONDARY));
                fsRow.setContentDescription("工作台全屏" + (on ? "，已开" : "，已关"));
            });
            group.addView(fsRow, new LinearLayout.LayoutParams(-1, -2));

            View div = new View(c);
            div.setBackgroundColor(WorkbenchTokens.HAIRLINE);
            LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(-1, Math.max(1, WorkbenchUi.dp(c, .75f)));
            divLp.setMarginStart(WorkbenchUi.dp(c, 42));
            group.addView(div, divLp);
        }

        // Transfer Shelf split row: left opens shelf panel, right switch toggles enabled in-place.
        LinearLayout shelfRow = new LinearLayout(c);
        shelfRow.setGravity(Gravity.CENTER_VERTICAL);
        shelfRow.setMinimumHeight(rowMinH);
        shelfRow.setPadding(0, 0, WorkbenchUi.dp(c, 13), 0);

        LinearLayout shelfMain = new LinearLayout(c);
        shelfMain.setGravity(Gravity.CENTER_VERTICAL);
        shelfMain.setMinimumHeight(rowMinH);
        shelfMain.setPadding(WorkbenchUi.dp(c, 13), 0, WorkbenchUi.dp(c, 6), 0);
        shelfMain.setBackground(WorkbenchUi.touch(c, 0, 12));
        shelfMain.setFocusable(true);
        HostPointerIcons.setHand(shelfMain);

        ImageView shelfIcon = WorkbenchUi.icon(c, WorkbenchIcon.Kind.CLIPBOARD, WorkbenchTokens.SECONDARY);
        LinearLayout.LayoutParams sIcoLp = new LinearLayout.LayoutParams(WorkbenchUi.dp(c, 17), WorkbenchUi.dp(c, 17));
        sIcoLp.setMarginEnd(WorkbenchUi.dp(c, 11));
        shelfMain.addView(shelfIcon, sIcoLp);

        TextView shelfLabel = WorkbenchUi.text(c, "暂存架", 13.5f, WorkbenchTokens.INK);
        shelfLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        shelfMain.addView(shelfLabel, new LinearLayout.LayoutParams(0, -2, 1));

        TextView shelfCount = WorkbenchUi.text(c, "", 12, WorkbenchTokens.TERTIARY);
        shelfCount.setSingleLine();
        shelfMain.addView(shelfCount, new LinearLayout.LayoutParams(-2, -2));

        ImageView shelfArrow = WorkbenchUi.icon(c, WorkbenchIcon.Kind.NEXT, WorkbenchTokens.TERTIARY);
        LinearLayout.LayoutParams sArrowLp = new LinearLayout.LayoutParams(WorkbenchUi.dp(c, 12), WorkbenchUi.dp(c, 12));
        sArrowLp.setMarginStart(WorkbenchUi.dp(c, 3));
        shelfMain.addView(shelfArrow, sArrowLp);

        shelfMain.setOnClickListener(v -> d.replaceWith(actions::transferShelf));
        shelfRow.addView(shelfMain, new LinearLayout.LayoutParams(0, -2, 1));

        Switch shelfSwitch = new Switch(c);
        shelfSwitch.setShowText(false);
        shelfSwitch.setContentDescription("启用暂存架");
        WorkbenchUi.styleSwitch(shelfSwitch);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-2, -2);
        swLp.setMarginStart(WorkbenchUi.dp(c, 6));
        shelfRow.addView(shelfSwitch, swLp);

        final boolean[] syncingShelf = {false};
        Runnable syncShelf = () -> {
            boolean enabled = actions.isTransferShelfEnabled();
            int count = actions.transferShelfCount();
            StageMenuPresentation.Row state = StageMenuPresentation.transferShelfRow(enabled, count);
            syncingShelf[0] = true;
            try {
                shelfSwitch.setChecked(enabled);
            } finally {
                syncingShelf[0] = false;
            }
            shelfIcon.setImageDrawable(new WorkbenchIcon(WorkbenchIcon.Kind.CLIPBOARD,
                    enabled ? WorkbenchTokens.INK : WorkbenchTokens.SECONDARY));
            shelfCount.setText(state.badge);
            shelfMain.setContentDescription("打开暂存架，" + state.badge);
        };
        shelfSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (syncingShelf[0]) return;
            actions.setTransferShelfEnabled(isChecked);
            syncShelf.run();
        });
        bindings.add(syncShelf);
        group.addView(shelfRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout.LayoutParams groupLp = new LinearLayout.LayoutParams(-1, -2);
        groupLp.topMargin = WorkbenchUi.dp(c, twoColumn ? 5 : compact ? 7 : 9);
        parent.addView(group, groupLp);
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private static DirectStyleBinding stageDirectControls(WorkbenchDialog d, LinearLayout parent,
                                                          WorkspaceStyle initialStyle,
                                                          boolean supportsTopRail, boolean fullscreen,
                                                          boolean compact, boolean twoColumn, Actions actions, Runnable onFullscreenSync) {
        Context c = d.getContext();

        LinearLayout box = WorkbenchUi.column(c);
        int cardPadH = WorkbenchUi.dp(c, twoColumn ? 7 : compact ? 9 : 11);
        int cardPadV = WorkbenchUi.dp(c, twoColumn ? 6 : compact ? 9 : 11);
        box.setPadding(cardPadH, cardPadV, cardPadH, cardPadV);
        box.setBackground(WorkbenchUi.groupCard(c, WorkbenchTokens.GROUP_RADIUS));

        LinearLayout railPane = WorkbenchUi.column(c);
        railPane.setPadding(0, WorkbenchUi.dp(c, twoColumn ? 5 : compact ? 8 : 10), 0, 0);

        LinearLayout posGroup = new LinearLayout(c);
        posGroup.setBaselineAligned(false);
        int trackPad = WorkbenchUi.dp(c, twoColumn ? 2 : 3);
        posGroup.setPadding(trackPad, trackPad, trackPad, trackPad);
        posGroup.setBackground(WorkbenchUi.segmentedTrack(c, 13));
        railPane.addView(posGroup, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout railSubContainer = WorkbenchUi.column(c);
        LinearLayout.LayoutParams subContainerLp = new LinearLayout.LayoutParams(-1, -2);
        subContainerLp.topMargin = WorkbenchUi.dp(c, twoColumn ? 4 : 8);

        LinearLayout cardGroup = new LinearLayout(c);
        cardGroup.setPadding(trackPad, trackPad, trackPad, trackPad);
        cardGroup.setBackground(WorkbenchUi.segmentedTrack(c, 13));
        cardGroup.setBaselineAligned(false);
        LinearLayout.LayoutParams cardGroupLp = new LinearLayout.LayoutParams(-1, -2);

        railSubContainer.addView(cardGroup, cardGroupLp);

        LinearLayout customDrawer = buildSliderDrawer(c);
        LinearLayout.LayoutParams customDrawerLp = new LinearLayout.LayoutParams(-1, -2);
        customDrawerLp.topMargin = WorkbenchUi.dp(c, 7);
        TextView customTitle = WorkbenchUi.text(c, "主窗 / 应用栏分隔", 12, WorkbenchUi.MUTED_READABLE);
        customTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        TextView customValue = buildSliderValueView(c);
        TextView customReset = buildResetPill(c, "重置");
        customDrawer.addView(buildSliderHeader(c, customTitle, customValue, customReset));
        SeekBar customSlider = buildCompactSeekBar(c, "主窗与应用栏分隔");
        customDrawer.addView(customSlider, new LinearLayout.LayoutParams(-1, WorkbenchUi.dp(c, 34)));
        railSubContainer.addView(customDrawer, customDrawerLp);

        LinearLayout tiltRow = WorkbenchUi.column(c);
        LinearLayout.LayoutParams tiltRowLp = new LinearLayout.LayoutParams(-1, -2);
        tiltRowLp.topMargin = WorkbenchUi.dp(c, twoColumn ? 4 : 8);
        LinearLayout tiltGroup = new LinearLayout(c);
        tiltGroup.setBaselineAligned(false);
        tiltGroup.setPadding(trackPad, trackPad, trackPad, trackPad);
        tiltGroup.setBackground(WorkbenchUi.segmentedTrack(c, 13));
        LinearLayout.LayoutParams tiltGroupLp = new LinearLayout.LayoutParams(-1, -2);

        tiltRow.addView(tiltGroup, tiltGroupLp);
        railSubContainer.addView(tiltRow, tiltRowLp);
        railPane.addView(railSubContainer, subContainerLp);
        FrameLayout panes = new FrameLayout(c);
        panes.addView(railPane, new FrameLayout.LayoutParams(-1, -2));
        box.addView(panes, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout primaryPane = WorkbenchUi.column(c);
        primaryPane.setPadding(0, WorkbenchUi.dp(c, twoColumn ? 5 : compact ? 8 : 10), 0, 0);
        LinearLayout aspectGroup = new LinearLayout(c);
        aspectGroup.setBaselineAligned(false);
        aspectGroup.setPadding(trackPad, trackPad, trackPad, trackPad);
        aspectGroup.setBackground(WorkbenchUi.segmentedTrack(c, 13));
        primaryPane.addView(aspectGroup, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout scaleDrawer = buildSliderDrawer(c);
        LinearLayout.LayoutParams scaleDrawerLp = new LinearLayout.LayoutParams(-1, -2);
        scaleDrawerLp.topMargin = WorkbenchUi.dp(c, 8);
        TextView scaleHint = WorkbenchUi.text(c, "显示缩放", 12, WorkbenchTokens.SECONDARY);
        TextView scaleValue = buildSliderValueView(c);
        TextView scaleReset = buildResetPill(c, "100%");
        scaleDrawer.addView(buildSliderHeader(c, scaleHint, scaleValue, scaleReset));
        SeekBar scaleSlider = buildCompactSeekBar(c, "主窗显示缩放");
        scaleSlider.setMax(40);
        scaleDrawer.addView(scaleSlider, new LinearLayout.LayoutParams(-1, WorkbenchUi.dp(c, 34)));
        primaryPane.addView(scaleDrawer, scaleDrawerLp);
        panes.addView(primaryPane, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        DirectStyleBinding binding = new DirectStyleBinding(d, actions, railPane, primaryPane,
                railSubContainer, customDrawer, customTitle, customValue, customReset, customSlider,
                tiltRow, scaleDrawer, scaleHint, scaleValue, scaleReset, scaleSlider, onFullscreenSync);
        d.body.setTag(R.id.stage_direct_style, binding);
        CapsuleSwitcher tabs = new CapsuleSwitcher(c, new String[]{"应用栏", "主窗"},
                new WorkbenchIcon.Kind[]{WorkbenchIcon.Kind.SIDEBAR, WorkbenchIcon.Kind.DISPLAY}, 0, index -> {
                    binding.openDrawer = StageMenuPresentation.DirectTab.values()[index];
                    binding.sync(c, actions.currentStyle(), actions.isPhonePortrait(),
                            actions.isPortraitScene(), actions.isFullscreen());
                });
        box.addView(tabs, 0, new LinearLayout.LayoutParams(-1, -2));

        int segH = WorkbenchUi.dp(c, 35);
        for (StageMenuPresentation.RailPosition pos : StageMenuPresentation.RailPosition.options()) {
            WorkbenchIcon.Kind iconKind = iconForRailPosition(pos);
            SegmentButton<StageMenuPresentation.RailPosition> btn = buildInlineIconSegment(c, pos, iconKind, pos.shortLabel.substring(0, 1));
            btn.container.setMinimumHeight(segH);
            btn.container.setContentDescription("应用栏位置：" + pos.summaryLabel);
            btn.container.setOnClickListener(v -> {
                actions.applyRailPosition(pos);
                binding.sync(c, actions.currentStyle(), actions.isPhonePortrait(), actions.isPortraitScene(), actions.isFullscreen());
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (posGroup.getChildCount() > 0) lp.leftMargin = WorkbenchUi.dp(c, 2);
            posGroup.addView(btn.container, lp);
            binding.posButtons.add(btn);
        }

        for (StageMenuPresentation.CardStyleOption opt : StageMenuPresentation.CardStyleOption.values()) {
            SegmentButton<StageMenuPresentation.CardStyleOption> btn = buildTextSegment(c, opt, opt.label);
            btn.container.setMinimumHeight(segH);
            btn.container.setContentDescription("应用栏样式：" + opt.label);
            btn.container.setOnClickListener(v -> {
                actions.applyCardMode(opt.mode);
                binding.sync(c, actions.currentStyle(), actions.isPhonePortrait(), actions.isPortraitScene(), actions.isFullscreen());
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (cardGroup.getChildCount() > 0) lp.leftMargin = WorkbenchUi.dp(c, 2);
            cardGroup.addView(btn.container, lp);
            binding.cardButtons.add(btn);
        }

        customReset.setOnClickListener(v -> {
            int defaultDp = DirectStyleBinding.effectiveDefaultCustomDp(
                    binding.horizontalRail, binding.portraitScene, binding.customMin, binding.customMax);
            actions.commitCustomRailDimension(binding.horizontalRail, binding.portraitScene, defaultDp);
            binding.sync(c, actions.currentStyle(), actions.isPhonePortrait(), actions.isPortraitScene(), actions.isFullscreen());
        });
        customSlider.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) binding.customDrag.onTouchDown();
            else if (action == MotionEvent.ACTION_CANCEL) binding.customDrag.onTouchCancel();
            return false;
        });
        customSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                binding.customDrag.onStartTracking();
                binding.dragHorizontal = binding.horizontalRail;
                binding.dragPortrait = binding.portraitScene;
                binding.dragCustomMin = binding.customMin;
                binding.dragCustomMax = binding.customMax;
                customDrawer.setBackground(WorkbenchUi.menuPanel(c, 12));
                d.setPreviewPeek(true, customDrawer);
            }

            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                SliderDragController.ProgressAction effect =
                        binding.customDrag.onProgressChanged(binding.syncingSliders, fromUser);
                if (effect == SliderDragController.ProgressAction.IGNORE) return;
                boolean horiz = binding.customDrag.isDragging() ? binding.dragHorizontal : binding.horizontalRail;
                boolean portrait = binding.customDrag.isDragging() ? binding.dragPortrait : binding.portraitScene;
                int min = binding.customDrag.isDragging() ? binding.dragCustomMin : binding.customMin;
                int max = binding.customDrag.isDragging() ? binding.dragCustomMax : binding.customMax;
                int dp = min + progress;
                customValue.setText(DirectStyleBinding.railLabel(dp));
                int defaultDp = DirectStyleBinding.effectiveDefaultCustomDp(horiz, portrait, min, max);
                customReset.setVisibility(max > min && dp != defaultDp ? View.VISIBLE : View.GONE);
                if (effect == SliderDragController.ProgressAction.PREVIEW) {
                    actions.previewCustomRailDimension(horiz, portrait, dp);
                } else if (effect == SliderDragController.ProgressAction.COMMIT) {
                    actions.commitCustomRailDimension(horiz, portrait, dp);
                    binding.sync(c, actions.currentStyle(), actions.isPhonePortrait(), actions.isPortraitScene(), actions.isFullscreen());
                }
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                boolean shouldCommit = binding.customDrag.onStopTracking();
                customDrawer.setBackground(WorkbenchUi.sliderWell(c, 13));
                d.setPreviewPeek(false, customDrawer);
                if (!shouldCommit) {
                    actions.cancelStylePreview();
                } else {
                    int dp = binding.dragCustomMin + seekBar.getProgress();
                    actions.commitCustomRailDimension(binding.dragHorizontal, binding.dragPortrait, dp);
                }
                binding.sync(c, actions.currentStyle(), actions.isPhonePortrait(), actions.isPortraitScene(), actions.isFullscreen());
            }
        });

        for (StageMenuPresentation.RailTiltOption opt : StageMenuPresentation.RailTiltOption.values()) {
            WorkbenchIcon.Kind iconKind = opt.flat ? WorkbenchIcon.Kind.RAIL_FLAT : WorkbenchIcon.Kind.RAIL_TILTED;
            SegmentButton<StageMenuPresentation.RailTiltOption> btn = buildInlineIconSegment(c, opt, iconKind, opt.label);
            btn.container.setMinimumHeight(segH);
            btn.container.setContentDescription("应用栏卡片视角：" + opt.label);
            btn.container.setOnClickListener(v -> {
                actions.applyFlatRail(opt.flat);
                binding.sync(c, actions.currentStyle(), actions.isPhonePortrait(), actions.isPortraitScene(), actions.isFullscreen());
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (tiltGroup.getChildCount() > 0) lp.leftMargin = WorkbenchUi.dp(c, 2);
            tiltGroup.addView(btn.container, lp);
            binding.tiltButtons.add(btn);
        }

        for (StageMenuPresentation.AspectOption opt : StageMenuPresentation.AspectOption.values()) {
            SegmentButton<StageMenuPresentation.AspectOption> btn = buildTextSegment(c, opt, opt.label);
            btn.container.setMinimumHeight(segH);
            btn.container.setPadding(0, btn.container.getPaddingTop(), 0, btn.container.getPaddingBottom());
            btn.container.setContentDescription("画面比例：" + opt.summary);
            btn.container.setOnClickListener(v -> {
                actions.applyAspectRatio(opt.ratio);
                binding.sync(c, actions.currentStyle(), actions.isPhonePortrait(), actions.isPortraitScene(), actions.isFullscreen());
            });
            float weight = opt == StageMenuPresentation.AspectOption.RATIO_16_10 ? 1.18f : 1f;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, weight);
            if (aspectGroup.getChildCount() > 0) lp.leftMargin = WorkbenchUi.dp(c, 2);
            aspectGroup.addView(btn.container, lp);
            binding.aspectButtons.add(btn);
        }

        scaleReset.setOnClickListener(v -> {
            actions.commitPrimaryScale(1f);
            binding.sync(c, actions.currentStyle(), actions.isPhonePortrait(), actions.isPortraitScene(), actions.isFullscreen());
        });
        scaleSlider.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) binding.scaleDrag.onTouchDown();
            else if (action == MotionEvent.ACTION_CANCEL) binding.scaleDrag.onTouchCancel();
            return false;
        });
        scaleSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                binding.scaleDrag.onStartTracking();
                scaleDrawer.setBackground(WorkbenchUi.menuPanel(c, 12));
                d.setPreviewPeek(true, scaleDrawer);
            }

            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                SliderDragController.ProgressAction effect =
                        binding.scaleDrag.onProgressChanged(binding.syncingSliders, fromUser);
                if (effect == SliderDragController.ProgressAction.IGNORE) return;
                int pct = 60 + progress;
                scaleValue.setText(DirectStyleBinding.scaleLabel(pct));
                scaleReset.setVisibility(pct != 100 ? View.VISIBLE : View.GONE);
                if (effect == SliderDragController.ProgressAction.PREVIEW) {
                    actions.previewPrimaryScale(pct / 100f);
                } else if (effect == SliderDragController.ProgressAction.COMMIT) {
                    actions.commitPrimaryScale(pct / 100f);
                    binding.sync(c, actions.currentStyle(), actions.isPhonePortrait(), actions.isPortraitScene(), actions.isFullscreen());
                }
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                boolean shouldCommit = binding.scaleDrag.onStopTracking();
                scaleDrawer.setBackground(WorkbenchUi.sliderWell(c, 13));
                d.setPreviewPeek(false, scaleDrawer);
                if (!shouldCommit) {
                    actions.cancelStylePreview();
                } else {
                    int pct = 60 + seekBar.getProgress();
                    actions.commitPrimaryScale(pct / 100f);
                }
                binding.sync(c, actions.currentStyle(), actions.isPhonePortrait(), actions.isPortraitScene(), actions.isFullscreen());
            }
        });

        binding.sync(c, initialStyle, supportsTopRail, actions.isPortraitScene(), fullscreen);

        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(-1, -2);
        if (!twoColumn) boxLp.topMargin = WorkbenchUi.dp(c, compact ? 7 : 9);
        parent.addView(box, boxLp);
        return binding;
    }

    private static LinearLayout buildSliderDrawer(Context c) {
        LinearLayout drawer = WorkbenchUi.column(c);
        drawer.setPadding(WorkbenchUi.dp(c, 11), WorkbenchUi.dp(c, 9), WorkbenchUi.dp(c, 11), WorkbenchUi.dp(c, 6));
        drawer.setBackground(WorkbenchUi.sliderWell(c, 13));
        return drawer;
    }

    private static TextView buildSliderValueView(Context c) {
        TextView value = WorkbenchUi.text(c, "", 12, WorkbenchTokens.INK);
        value.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        value.setFontFeatureSettings("tnum");
        value.setMaxLines(1);
        return value;
    }

    private static TextView buildResetPill(Context c, String label) {
        TextView reset = WorkbenchUi.text(c, label, 12, WorkbenchTokens.SECONDARY);
        reset.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        reset.setPadding(WorkbenchUi.dp(c, 8), WorkbenchUi.dp(c, 2), WorkbenchUi.dp(c, 8), WorkbenchUi.dp(c, 2));
        reset.setBackground(WorkbenchUi.touch(c, WorkbenchTokens.ELEVATED, 999));
        reset.setFocusable(true);
        HostPointerIcons.setHand(reset);
        reset.setContentDescription("恢复默认" + label);
        return reset;
    }

    private static LinearLayout buildSliderHeader(Context c, TextView title, TextView value, TextView reset) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams resetLp = new LinearLayout.LayoutParams(-2, -2);
        resetLp.leftMargin = WorkbenchUi.dp(c, 6);
        row.addView(reset, resetLp);
        LinearLayout.LayoutParams valLp = new LinearLayout.LayoutParams(-2, -2);
        valLp.leftMargin = WorkbenchUi.dp(c, 8);
        row.addView(value, valLp);
        return row;
    }

    private static SeekBar buildCompactSeekBar(Context c, String description) {
        SeekBar bar = new SeekBar(c);
        bar.setProgressTintList(ColorStateList.valueOf(WorkbenchTokens.ACCENT));
        bar.setThumbTintList(ColorStateList.valueOf(0xffffffff));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0x26ffffff));
        bar.setContentDescription(description);
        HostPointerIcons.setHand(bar);
        return bar;
    }

    private static <T> SegmentButton<T> buildInlineIconSegment(Context c, T value, WorkbenchIcon.Kind iconKind, String text) {
        LinearLayout box = new LinearLayout(c);
        box.setGravity(Gravity.CENTER);
        box.setMinimumHeight(WorkbenchUi.dp(c, 35));
        box.setPadding(WorkbenchUi.dp(c, 6), WorkbenchUi.dp(c, 4), WorkbenchUi.dp(c, 6), WorkbenchUi.dp(c, 4));
        box.setFocusable(true);
        HostPointerIcons.setHand(box);
        ImageView icon = WorkbenchUi.icon(c, iconKind, WorkbenchTokens.SECONDARY);
        box.addView(icon, new LinearLayout.LayoutParams(WorkbenchUi.dp(c, 15), WorkbenchUi.dp(c, 15)));
        TextView label = WorkbenchUi.text(c, text, 12.5f, WorkbenchTokens.SECONDARY);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setMaxLines(1);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = WorkbenchUi.dp(c, 5);
        box.addView(label, lp);
        return new SegmentButton<>(value, box, icon, label, iconKind);
    }

    private static <T> SegmentButton<T> buildTextSegment(Context c, T value, String text) {
        LinearLayout box = WorkbenchUi.column(c);
        box.setGravity(Gravity.CENTER);
        box.setMinimumHeight(WorkbenchUi.dp(c, 35));
        box.setPadding(WorkbenchUi.dp(c, 3), WorkbenchUi.dp(c, 4), WorkbenchUi.dp(c, 3), WorkbenchUi.dp(c, 4));
        box.setFocusable(true);
        HostPointerIcons.setHand(box);
        TextView label = WorkbenchUi.text(c, text, 12.5f, WorkbenchTokens.SECONDARY);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(1);
        box.addView(label, new LinearLayout.LayoutParams(-1, -2));
        return new SegmentButton<>(value, box, null, label, null);
    }

    private static WorkbenchIcon.Kind iconForRailPosition(StageMenuPresentation.RailPosition pos) {
        switch (pos) {
            case TOP: return WorkbenchIcon.Kind.RAIL_TOP;
            case BOTTOM: return WorkbenchIcon.Kind.RAIL_BOTTOM;
            case LEFT: return WorkbenchIcon.Kind.RAIL_LEFT;
            case RIGHT: return WorkbenchIcon.Kind.RAIL_RIGHT;
            case HIDDEN:
            default: return WorkbenchIcon.Kind.RAIL_HIDE;
        }
    }

    private static WorkbenchIcon.Kind iconForCommand(StageMenuPresentation.Command cmd) {
        switch (cmd) {
            case DESKTOP_TILE: return WorkbenchIcon.Kind.LAYOUT_GRID;
            case DESKTOP_CASCADE: return WorkbenchIcon.Kind.FREEFORM_WINDOWS;
            case SCENE_PRESETS: return WorkbenchIcon.Kind.LAYOUT_GRID;
            case TRANSFER_SHELF: return WorkbenchIcon.Kind.CLIPBOARD;
            case WORKSPACE_FULLSCREEN: return WorkbenchIcon.Kind.FULLSCREEN;
            case RAIL_ACTIVITY: return WorkbenchIcon.Kind.LIVE;
            case PIN_PARALLEL_MENUS: return WorkbenchIcon.Kind.MORE;
            case DOCK_VISIBLE: return WorkbenchIcon.Kind.DOCK_APPS;
            case APP_COMBINATIONS: return WorkbenchIcon.Kind.COLLECTION;
            case APPEARANCE: return WorkbenchIcon.Kind.APPEARANCE;
            case MORE_SETTINGS: return WorkbenchIcon.Kind.SLIDERS;
            case DOCK_SETTINGS: return WorkbenchIcon.Kind.DOCK;
            case KEEP_SCREEN_ON: return WorkbenchIcon.Kind.SCREEN_ON;
            case POWER_OVERLAY: return WorkbenchIcon.Kind.LIVE;
            case SHORTCUTS: return WorkbenchIcon.Kind.KEYBOARD;
            default: return WorkbenchIcon.Kind.APPS;
        }
    }

    private static Runnable handlerFor(StageMenuPresentation.Command cmd, Actions actions) {
        switch (cmd) {
            case DESKTOP_TILE: return () -> actions.arrangeDesktop(true);
            case DESKTOP_CASCADE: return () -> actions.arrangeDesktop(false);
            case APP_COMBINATIONS: return actions::combinations;
            case SCENE_PRESETS: return actions::scenes;
            case TRANSFER_SHELF: return actions::transferShelf;
            case APPEARANCE: return actions::appearance;
            case MORE_SETTINGS: return actions::moreSettings;
            case DOCK_SETTINGS: return actions::dock;
            case KEEP_SCREEN_ON: return actions::keepScreenOn;
            case POWER_OVERLAY: return actions::powerOverlay;
            case SHORTCUTS: return actions::shortcuts;
            default: throw new AssertionError(cmd);
        }
    }

    private static void styleFooterButton(Button button, int fill, int textColor, boolean compact) {
        Context c = button.getContext();
        int heightPx = WorkbenchUi.dp(c, compact ? 38 : 42);
        button.setTextColor(textColor);
        button.setTextSize(compact ? 13f : 13.5f);
        button.setMinHeight(heightPx);
        button.setMinimumHeight(heightPx);
        button.setBackground(WorkbenchUi.touch(c, fill, 14));
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) button.getLayoutParams();
        // The footer is outside the scroller. Let enlarged labels grow beyond the normal minimum.
        button.setSingleLine(false);
        int vertical = WorkbenchUi.dp(c, 6);
        button.setPadding(button.getPaddingLeft(), vertical, button.getPaddingRight(), vertical);
        lp.height = LinearLayout.LayoutParams.WRAP_CONTENT;
        button.setLayoutParams(lp);
    }
}
