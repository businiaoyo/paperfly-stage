package cn.paperfly.workbench;

import android.app.Activity;
import android.content.Context;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import cn.paperfly.workbench.model.DeepPressDragConfig;
import cn.paperfly.workbench.model.FloatingHubConfig;
import cn.paperfly.workbench.model.MenuPreferences.ScreenOnMode;
import cn.paperfly.workbench.model.ResizeHandlePlacement;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static cn.paperfly.workbench.WorkbenchUi.dp;

/**
 * Independent full-canvas "全部工作台设置" page:
 * - Tablet/wide (>= 640dp): left category sidebar + right scrollable content pane.
 * - Phone/narrow (< 640dp): unified 4-column fitted recessed segmented capsule (zero horizontal scroll/clipping).
 * - Inline Floating Capsule customizer in Tab 0 and linked Transfer Shelf control map in Tab 1.
 */
final class StageMorePanel {
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final int WIDE_MIN_DP = 640;

    enum Tab {
        CONTROLS("外露控件与菜单", "控件菜单", "胶囊 · Dock · 外观", WorkbenchIcon.Kind.RENAME),
        TRANSFER("暂存架与拖传", "暂存拖传", "长按拖动 · 分享联动", WorkbenchIcon.Kind.CLIPBOARD),
        DISPLAY("显示与外屏", "显示外屏", "方向 · 息屏 · 外屏", WorkbenchIcon.Kind.DISPLAY),
        INTERACTION("交互与系统", "交互系统", "手势 · 窗口 · 系统", WorkbenchIcon.Kind.KEYBOARD);

        final String title;
        final String shortTitle;
        final String sub;
        final WorkbenchIcon.Kind icon;

        Tab(String title, String shortTitle, String sub, WorkbenchIcon.Kind icon) {
            this.title = title;
            this.shortTitle = shortTitle;
            this.sub = sub;
            this.icon = icon;
        }
    }

    interface Actions {
        default void customizeMenu() {}
        void startup();
        void support();
        void desktop();
        void railExtra(WorkbenchDialog dialog, LinearLayout group, boolean add, boolean divider);
        void ime(WorkbenchDialog dialog, LinearLayout group, boolean divider);
        default void railActivity() {}
        default void setRailActivity(boolean active) { railActivity(); }
        default void fullscreen() {}
        default void setFullscreen(boolean enabled) { fullscreen(); }
        default void pinParallelMenus() {}
        default void setParallelMenusPinned(boolean pinned) { pinParallelMenus(); }
        default void split() {}
        default void freeform() {}
        default void appearance() {}
        default void externalDisplay() {}
        default AppOrientationPolicy.Direction direction() { return null; }
        void direction(AppOrientationPolicy.Direction value);
        void dock();
        default void floatingHub() {}
        default FloatingHubConfig floatingHubConfig() { return FloatingHubConfig.DEFAULT; }
        default void applyFloatingHubConfig(FloatingHubConfig next) {}
        default ResizeHandlePlacement resizeHandlePlacement() { return ResizeHandlePlacement.DEFAULT; }
        default void setResizeHandlePlacement(ResizeHandlePlacement placement) {}
        default String liveCapsuleLocation() { return null; }
        default boolean horizontalHub() { return false; }
        default void setHorizontalHub(boolean value) {}
        default boolean isTransferShelfEnabled() { return true; }
        default void setTransferShelfEnabled(boolean enabled) {}
        default int transferShelfCount() { return 0; }
        default void openTransferShelf() {}
        default DeepPressDragConfig deepPressConfig() { return DeepPressDragConfig.DEFAULT; }
        default void setDeepPressConfig(DeepPressDragConfig next) {}
        void keepScreenOn();
        void powerOverlay();
        default void setPowerOverlay(boolean enabled) { powerOverlay(); }
        default Boolean liveToggleState(StageMenuPresentation.Command command) { return null; }
        void shortcuts();
        void notificationRouting();
    }

    private StageMorePanel() {}

    static WorkbenchDialog create(Activity activity, View anchor, List<StageMenuPresentation.Row> rows, Actions actions) {
        return create(activity, anchor, rows, null, actions, null);
    }

    static WorkbenchDialog create(Activity activity, View anchor, List<StageMenuPresentation.Row> rows,
                                  StageSettingsSpec.Summary summary, Actions actions, Runnable onBack) {
        return create(activity, anchor, rows, summary, actions, onBack, Tab.CONTROLS);
    }

    static WorkbenchDialog create(Activity activity, View anchor, List<StageMenuPresentation.Row> rows,
                                  StageSettingsSpec.Summary summary, Actions actions, Runnable onBack, Tab initialTab) {
        return create(activity, anchor, rows, summary, actions, onBack, initialTab, 0, null);
    }

    static WorkbenchDialog create(Activity activity, View anchor, List<StageMenuPresentation.Row> rows,
                                  StageSettingsSpec.Summary summary, Actions actions, Runnable onBack,
                                  Tab initialTab, int initialScrollY,
                                  java.util.function.BiConsumer<Tab, Integer> onLeaveForSubpage) {
        WorkbenchDialog dialog = new WorkbenchDialog(activity, "全部工作台设置", null, 840)
                .fullCanvasPage();
        if (onBack != null) dialog.backAction("主菜单", onBack);

        StageSettingsSpec.Summary resolvedSummary = summary == null
                ? new StageSettingsSpec.Summary(null, null, false, ScreenOnMode.PRIMARY,
                        android.os.Build.VERSION.SDK_INT, false, true)
                : summary;
        List<StageSettingsSpec.Section> sections = StageSettingsSpec.buildMoreSections(rows, resolvedSummary);

        Context c = dialog.getContext();
        float density = Math.max(1f, activity.getResources().getDisplayMetrics().density);
        int initialUsableW = usableWidthPx(activity);
        boolean initialWide = Math.round(initialUsableW / density) >= WIDE_MIN_DP;

        LinearLayout page = WorkbenchUi.column(c);
        final Tab[] activeTab = {initialTab == null ? Tab.CONTROLS : initialTab};
        final int[] pendingInitialScrollY = {Math.max(0, initialScrollY)};
        final Map<StageMenuPresentation.Command, Boolean> toggleOverrides = new EnumMap<>(StageMenuPresentation.Command.class);
        final WorkbenchDialog[] activeSearch = new WorkbenchDialog[1];
        final boolean[] currentWide = {initialWide};
        final int[] currentPaneW = {-1};
        final List<Runnable> navRefreshers = new ArrayList<>();
        final Runnable[] renderContentRef = new Runnable[1];
        final ScrollView[] contentScrollRef = new ScrollView[1];
        final Runnable[] detachScrollPreDrawRef = new Runnable[1];
        Runnable recordLeave = () -> {
            if (onLeaveForSubpage == null) return;
            int scrollY = contentScrollRef[0] == null ? 0 : Math.max(0, contentScrollRef[0].getScrollY());
            onLeaveForSubpage.accept(activeTab[0], scrollY);
        };

        Runnable openSearch = () -> {
            if (activeSearch[0] != null && activeSearch[0].isShowing()) return;
            activeSearch[0] = showSearchDialog(activity, sections, () -> dialog.replaceWith(() -> {
                recordLeave.run();
                actions.externalDisplay();
            }), tab -> {
                pendingInitialScrollY[0] = 0;
                activeTab[0] = tab;
                for (Runnable r : navRefreshers) r.run();
                if (renderContentRef[0] != null) renderContentRef[0].run();
                if (contentScrollRef[0] != null) contentScrollRef[0].scrollTo(0, 0);
            });
            activeSearch[0].setOnDismissListener(d -> activeSearch[0] = null);
            activeSearch[0].show();
        };

        page.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                if (detachScrollPreDrawRef[0] != null) detachScrollPreDrawRef[0].run();
                if (activeSearch[0] != null && activeSearch[0].isShowing()) activeSearch[0].dismiss();
                activeSearch[0] = null;
            }
        });

        java.util.function.BiConsumer<Boolean, Integer> rebuildPage = (wide, usableW) -> {
            if (detachScrollPreDrawRef[0] != null) detachScrollPreDrawRef[0].run();
            currentWide[0] = wide;
            int widePaneW = wide ? Math.min(dp(c, 780), Math.max(dp(c, 420), usableW - dp(c, 234))) : -1;
            currentPaneW[0] = widePaneW;
            page.removeAllViews();
            navRefreshers.clear();

            // 1. Standalone Top Bar: [‹ 返回菜单] + "全部工作台设置" + [Search] + [✕]
            LinearLayout topBar = new LinearLayout(c);
            topBar.setGravity(Gravity.CENTER_VERTICAL);
            topBar.setPadding(dp(c, wide ? 20 : 14), dp(c, wide ? 14 : 12), dp(c, wide ? 18 : 12), dp(c, wide ? 12 : 8));
            if (onBack != null) {
                LinearLayout backPill = new LinearLayout(c);
                backPill.setGravity(Gravity.CENTER);
                backPill.setMinimumHeight(dp(c, 34));
                backPill.setPadding(dp(c, 10), dp(c, 4), dp(c, 12), dp(c, 4));
                backPill.setBackground(WorkbenchUi.touchBorder(c, WorkbenchTokens.GROUP, WorkbenchTokens.HAIRLINE, 999));
                backPill.setFocusable(true);
                backPill.setContentDescription("返回悬浮菜单");
                HostPointerIcons.setHand(backPill);
                backPill.addView(WorkbenchUi.icon(c, WorkbenchIcon.Kind.BACK, WorkbenchTokens.INK),
                        new LinearLayout.LayoutParams(dp(c, 14), dp(c, 14)));
                TextView backTxt = WorkbenchUi.text(c, "返回菜单", 12.5f, WorkbenchTokens.INK);
                backTxt.setTypeface(MEDIUM);
                LinearLayout.LayoutParams btlp = new LinearLayout.LayoutParams(-2, -2);
                btlp.setMarginStart(dp(c, 4));
                backPill.addView(backTxt, btlp);
                backPill.setOnClickListener(v -> dialog.onBackPressed());
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
                blp.setMarginEnd(dp(c, 10));
                topBar.addView(backPill, blp);
            }
            TextView heading = WorkbenchUi.text(c, "全部工作台设置", 17.5f, WorkbenchTokens.INK);
            heading.setTypeface(MEDIUM);
            heading.setSingleLine();
            heading.setEllipsize(TextUtils.TruncateAt.END);
            topBar.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));

            if (wide) {
                LinearLayout searchPill = new LinearLayout(c);
                searchPill.setGravity(Gravity.CENTER_VERTICAL);
                searchPill.setMinimumHeight(dp(c, 34));
                searchPill.setPadding(dp(c, 12), dp(c, 4), dp(c, 14), dp(c, 4));
                searchPill.setBackground(WorkbenchUi.touchBorder(c, WorkbenchTokens.GROUP, WorkbenchTokens.HAIRLINE, 999));
                searchPill.setFocusable(true);
                searchPill.setContentDescription("搜索设置项");
                HostPointerIcons.setHand(searchPill);
                searchPill.addView(WorkbenchUi.icon(c, WorkbenchIcon.Kind.SEARCH, WorkbenchTokens.TERTIARY),
                        new LinearLayout.LayoutParams(dp(c, 14), dp(c, 14)));
                TextView searchHint = WorkbenchUi.text(c, "搜索 胶囊 / 暂存架 / Dock…", 12.5f, WorkbenchTokens.TERTIARY);
                searchHint.setSingleLine();
                LinearLayout.LayoutParams shlp = new LinearLayout.LayoutParams(-2, -2);
                shlp.setMarginStart(dp(c, 6));
                searchPill.addView(searchHint, shlp);
                searchPill.setOnClickListener(v -> openSearch.run());
                LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(-2, -2);
                splp.setMarginEnd(dp(c, 10));
                topBar.addView(searchPill, splp);
            } else {
                ImageButton searchBtn = WorkbenchUi.iconButton(c, WorkbenchIcon.Kind.SEARCH, "搜索设置项");
                searchBtn.setImageDrawable(new WorkbenchIcon(WorkbenchIcon.Kind.SEARCH, WorkbenchTokens.SECONDARY));
                searchBtn.setPadding(dp(c, 10), dp(c, 10), dp(c, 10), dp(c, 10));
                searchBtn.setBackground(WorkbenchUi.touchBorder(c, WorkbenchTokens.GROUP, WorkbenchTokens.HAIRLINE, 999));
                searchBtn.setOnClickListener(v -> openSearch.run());
                LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(dp(c, 36), dp(c, 36));
                sblp.setMarginEnd(dp(c, 8));
                topBar.addView(searchBtn, sblp);
            }

            ImageButton closeBtn = WorkbenchUi.iconButton(c, WorkbenchIcon.Kind.CLOSE, "回到工作台");
            closeBtn.setImageDrawable(new WorkbenchIcon(WorkbenchIcon.Kind.CLOSE, WorkbenchTokens.SECONDARY));
            closeBtn.setPadding(dp(c, 11), dp(c, 11), dp(c, 11), dp(c, 11));
            closeBtn.setBackground(WorkbenchUi.touchBorder(c, WorkbenchTokens.GROUP, WorkbenchTokens.HAIRLINE, 999));
            closeBtn.setOnClickListener(v -> dialog.closeDirectly());
            topBar.addView(closeBtn, new LinearLayout.LayoutParams(dp(c, 36), dp(c, 36)));
            page.addView(topBar, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

            if (wide) {
                View topDiv = new View(c);
                topDiv.setBackgroundColor(WorkbenchTokens.HAIRLINE);
                page.addView(topDiv, new LinearLayout.LayoutParams(MATCH_PARENT, Math.max(1, dp(c, .75f))));
            }

            // 2. Responsive Layout Body (Tablet: Full-bleed Left Sidebar + Right Pane | Phone: 4-Col Fitted Capsule + Pane)
            LinearLayout bodyLayout = new LinearLayout(c);
            bodyLayout.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);

            LinearLayout navContainer = new LinearLayout(c);
            if (wide) {
                navContainer.setOrientation(LinearLayout.VERTICAL);
                navContainer.setBackgroundColor(WorkbenchTokens.PAGE_SIDEBAR);
                navContainer.setPadding(dp(c, 14), dp(c, 16), dp(c, 14), dp(c, 16));
                bodyLayout.addView(navContainer, new LinearLayout.LayoutParams(dp(c, 232), MATCH_PARENT));
                View vertDiv = new View(c);
                vertDiv.setBackgroundColor(WorkbenchTokens.HAIRLINE);
                bodyLayout.addView(vertDiv, new LinearLayout.LayoutParams(Math.max(1, dp(c, .75f)), MATCH_PARENT));
            } else {
                navContainer.setOrientation(LinearLayout.HORIZONTAL);
                navContainer.setBaselineAligned(false);
                int pad = dp(c, 3);
                navContainer.setPadding(pad, pad, pad, pad);
                navContainer.setBackground(WorkbenchUi.segmentedTrack(c, 15));
                LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
                nlp.setMargins(dp(c, 12), dp(c, 2), dp(c, 12), dp(c, 8));
                bodyLayout.addView(navContainer, nlp);
            }

            ScrollView contentScroll = new ScrollView(c);
            contentScroll.setVerticalScrollBarEnabled(true);
            contentScroll.setScrollbarFadingEnabled(true);
            contentScrollRef[0] = contentScroll;
            LinearLayout contentPane = WorkbenchUi.column(c);
            if (wide) {
                FrameLayout scrollHost = new FrameLayout(c);
                contentPane.setPadding(dp(c, 24), dp(c, 18), dp(c, 24), dp(c, 28));
                scrollHost.addView(contentPane, new FrameLayout.LayoutParams(widePaneW, WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
                contentScroll.addView(scrollHost, new ScrollView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            } else {
                contentPane.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 24));
                contentScroll.addView(contentPane, new ScrollView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            }
            LinearLayout.LayoutParams slp = wide
                    ? new LinearLayout.LayoutParams(0, MATCH_PARENT, 1f)
                    : new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f);
            bodyLayout.addView(contentScroll, slp);
            page.addView(bodyLayout, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f));

            for (Tab tab : Tab.values()) {
                LinearLayout item = new LinearLayout(c);
                item.setFocusable(true);
                HostPointerIcons.setHand(item);
                ImageView iv = WorkbenchUi.icon(c, tab.icon, WorkbenchTokens.SECONDARY);
                TextView titleView;
                TextView subView = null;
                if (wide) {
                    item.setOrientation(LinearLayout.HORIZONTAL);
                    item.setGravity(Gravity.CENTER_VERTICAL);
                    item.setPadding(dp(c, 11), dp(c, 10), dp(c, 11), dp(c, 10));
                    item.addView(iv, new LinearLayout.LayoutParams(dp(c, 16), dp(c, 16)));
                    LinearLayout words = WorkbenchUi.column(c);
                    titleView = WorkbenchUi.text(c, tab.title, 13, WorkbenchTokens.INK);
                    titleView.setTypeface(MEDIUM);
                    titleView.setSingleLine();
                    titleView.setEllipsize(TextUtils.TruncateAt.END);
                    words.addView(titleView);
                    subView = WorkbenchUi.text(c, tab.sub, 12, WorkbenchTokens.TERTIARY);
                    subView.setTextSize(11f);
                    subView.setSingleLine();
                    subView.setEllipsize(TextUtils.TruncateAt.END);
                    words.addView(subView);
                    LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, -2, 1);
                    wlp.setMarginStart(dp(c, 9));
                    item.addView(words, wlp);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
                    if (navContainer.getChildCount() > 0) ilp.topMargin = dp(c, 4);
                    navContainer.addView(item, ilp);
                } else {
                    item.setOrientation(LinearLayout.VERTICAL);
                    item.setGravity(Gravity.CENTER);
                    item.setPadding(dp(c, 3), dp(c, 7), dp(c, 3), dp(c, 7));
                    item.addView(iv, new LinearLayout.LayoutParams(dp(c, 15), dp(c, 15)));
                    titleView = WorkbenchUi.text(c, tab.shortTitle, 12, WorkbenchTokens.SECONDARY);
                    titleView.setTypeface(MEDIUM);
                    titleView.setSingleLine();
                    titleView.setGravity(Gravity.CENTER);
                    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
                    tlp.topMargin = dp(c, 3);
                    item.addView(titleView, tlp);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
                    if (navContainer.getChildCount() > 0) ilp.setMarginStart(dp(c, 2));
                    navContainer.addView(item, ilp);
                }

                final TextView finalSub = subView;
                navRefreshers.add(() -> {
                    boolean selected = activeTab[0] == tab;
                    item.setSelected(selected);
                    item.setBackground(selected
                            ? WorkbenchUi.touch(c, WorkbenchTokens.ACCENT, wide ? 13 : 11)
                            : WorkbenchUi.touch(c, 0, wide ? 13 : 11));
                    int fg = selected ? WorkbenchTokens.ON_ACCENT : WorkbenchTokens.SECONDARY;
                    iv.setImageDrawable(new WorkbenchIcon(tab.icon, fg));
                    titleView.setTextColor(selected ? WorkbenchTokens.ON_ACCENT : (wide ? WorkbenchTokens.INK : WorkbenchTokens.SECONDARY));
                    if (finalSub != null) {
                        finalSub.setTextColor(selected ? WorkbenchTokens.ON_ACCENT_SUB : WorkbenchTokens.TERTIARY);
                    }
                });
                item.setOnClickListener(v -> {
                    if (activeTab[0] == tab) return;
                    pendingInitialScrollY[0] = 0;
                    activeTab[0] = tab;
                    for (Runnable r : navRefreshers) r.run();
                    renderContentRef[0].run();
                    contentScroll.scrollTo(0, 0);
                });
            }

            renderContentRef[0] = () -> {
                contentPane.removeAllViews();
                switch (activeTab[0]) {
                    case CONTROLS -> renderControlsTab(dialog, contentPane, sections, actions, toggleOverrides, recordLeave);
                    case TRANSFER -> renderTransferTab(dialog, contentPane, actions);
                    case DISPLAY -> renderDisplayTab(dialog, contentPane, sections, actions, toggleOverrides, recordLeave);
                    case INTERACTION -> renderInteractionTab(dialog, contentPane, sections, actions, toggleOverrides, recordLeave);
                }
            };

            for (Runnable r : navRefreshers) r.run();
            renderContentRef[0].run();
            if (pendingInitialScrollY[0] > 0) {
                final int[] deferred = {0};
                final android.view.ViewTreeObserver[] registeredVto = {null};
                final android.view.ViewTreeObserver.OnPreDrawListener[] preDrawRef = new android.view.ViewTreeObserver.OnPreDrawListener[1];
                final View.OnAttachStateChangeListener[] attachRef = new View.OnAttachStateChangeListener[1];
                Runnable cleanup = () -> {
                    android.view.ViewTreeObserver vto = registeredVto[0];
                    if (vto != null && vto.isAlive() && preDrawRef[0] != null) {
                        vto.removeOnPreDrawListener(preDrawRef[0]);
                    }
                    if (contentScroll.getViewTreeObserver().isAlive() && preDrawRef[0] != null) {
                        contentScroll.getViewTreeObserver().removeOnPreDrawListener(preDrawRef[0]);
                    }
                    if (attachRef[0] != null) contentScroll.removeOnAttachStateChangeListener(attachRef[0]);
                    registeredVto[0] = null;
                    preDrawRef[0] = null;
                    attachRef[0] = null;
                    if (detachScrollPreDrawRef[0] != null) detachScrollPreDrawRef[0] = null;
                };
                detachScrollPreDrawRef[0] = cleanup;
                preDrawRef[0] = () -> {
                    if (pendingInitialScrollY[0] <= 0 || contentScroll != contentScrollRef[0]) {
                        cleanup.run();
                        return true;
                    }
                    int viewH = contentScroll.getHeight();
                    int childH = contentScroll.getChildCount() > 0
                            ? contentScroll.getChildAt(0).getHeight()
                            : contentPane.getHeight();
                    // Wait past HostModalSurface's initial 1x1 placeholder pass before committing scroll restoration.
                    if (viewH <= dp(c, 100) || childH <= 0) {
                        if (deferred[0]++ < 2) return false;
                        pendingInitialScrollY[0] = 0;
                        cleanup.run();
                        return true;
                    }
                    int maxScroll = Math.max(0, childH - viewH);
                    int target = Math.min(pendingInitialScrollY[0], maxScroll);
                    if (contentScroll.getScrollY() != target) {
                        contentScroll.scrollTo(0, target);
                    }
                    pendingInitialScrollY[0] = 0;
                    cleanup.run();
                    return true;
                };
                attachRef[0] = new View.OnAttachStateChangeListener() {
                    @Override public void onViewAttachedToWindow(View v) {}
                    @Override public void onViewDetachedFromWindow(View v) { cleanup.run(); }
                };
                registeredVto[0] = contentScroll.getViewTreeObserver();
                registeredVto[0].addOnPreDrawListener(preDrawRef[0]);
                contentScroll.addOnAttachStateChangeListener(attachRef[0]);
            }
        };

        rebuildPage.accept(initialWide, initialUsableW);

        dialog.setFullCanvasContent(page, (usableW, usableH, pad) -> {
            if (page.getPaddingLeft() != pad.left || page.getPaddingTop() != pad.top
                    || page.getPaddingRight() != pad.right || page.getPaddingBottom() != pad.bottom) {
                page.setPadding(pad.left, pad.top, pad.right, pad.bottom);
            }
            if (usableW <= 0) return;
            boolean nextWide = Math.round(usableW / density) >= WIDE_MIN_DP;
            int nextPaneW = nextWide ? Math.min(dp(c, 780), Math.max(dp(c, 420), usableW - dp(c, 234))) : -1;
            if (nextWide != currentWide[0] || (nextWide && Math.abs(nextPaneW - currentPaneW[0]) > dp(c, 8))) {
                rebuildPage.accept(nextWide, usableW);
            }
        });
        return dialog;
    }

    static final class SearchEntry {
        final Tab tab;
        final String title;
        final String summary;
        final String keywords;
        final boolean opensExternal;

        SearchEntry(Tab tab, StageSettingsSpec.Item item) {
            this(tab, item.title, item.statusPill == null ? tab.title : item.statusPill,
                    tab.title + " " + tab.sub, item.enabled && item.command == StageMenuPresentation.Command.EXTERNAL_DISPLAY);
        }

        boolean matches(String query) {
            return (title + " " + summary + " " + keywords).toLowerCase(Locale.ROOT).contains(query);
        }

        SearchEntry(Tab tab, String title, String summary, String keywords) {
            this(tab, title, summary, keywords, false);
        }

        private SearchEntry(Tab tab, String title, String summary, String keywords, boolean opensExternal) {
            this.tab = tab;
            this.title = title;
            this.opensExternal = opensExternal;
            this.summary = opensExternal ? "鼠标速度 · 触控板 · 分辨率与刷新率" : summary;
            this.keywords = opensExternal ? keywords + " 指针速度 鼠标灵敏度 鼠标控制方式 系统直连 工作台转发" : keywords;
        }

        static List<SearchEntry> buildIndex(List<StageSettingsSpec.Section> sections) {
            List<SearchEntry> list = new ArrayList<>();
            list.add(new SearchEntry(Tab.CONTROLS, "悬浮控制胶囊", "按键 · 位置 · 平时形态 · 展开方向",
                    "胶囊 细条 贴边 角落 按钮 快捷 切换模式 展开"));
            list.add(new SearchEntry(Tab.CONTROLS, "主窗缩放拉杆", "台前调度主窗底角圆弧 · 左侧 / 右侧 / 双侧 / 关闭",
                    "缩放拉杆 圆弧 误触 拉杆 缩放 底角 左下角 右下角 台前调度"));
            list.add(new SearchEntry(Tab.CONTROLS, "Dock、快捷卡与外观", "底部 Dock · 顶部快捷卡 · 壁纸与主题",
                    "dock 底栏 应用栏 大卡 快捷卡 壁纸 外观 背景 侧栏"));
            list.add(new SearchEntry(Tab.TRANSFER, "暂存架与跨窗传输", "总开关 · 长按抓取图文 · 工作台分享联动",
                    "暂存架 长按 拖动 分享 跨窗 传输 双指 触发时长"));
            list.add(new SearchEntry(Tab.DISPLAY, "显示、外屏与功耗", "工作台方向 · 息屏策略 · 功耗悬浮 · 外接显示器",
                    "方向 横屏 竖屏 息屏 亮屏 功耗 温度 外屏 dpi"));
            list.add(new SearchEntry(Tab.INTERACTION, "交互、输入法与系统", "多指手势 · 输入法兼容 · 通知跳转 · 启动与连接",
                    "手势 快捷键 输入法 键盘 通知 分屏 窗口 启动 连接 诊断"));
            if (sections == null) return list;
            for (StageSettingsSpec.Section section : sections) {
                Tab tab = switch (section.kind) {
                    case WINDOWS -> Tab.CONTROLS;
                    case DISPLAY_POWER -> Tab.DISPLAY;
                    case INTERACTION, SYSTEM -> Tab.INTERACTION;
                };
                for (StageSettingsSpec.Item item : section.items) {
                    if (item.command == StageMenuPresentation.Command.FLOATING_HUB_SETTINGS) continue;
                    Tab itemTab = (item.command == StageMenuPresentation.Command.SPLIT_CARD
                            || item.command == StageMenuPresentation.Command.LAYOUT) ? Tab.INTERACTION : tab;
                    boolean exists = false;
                    for (SearchEntry e : list) {
                        if (e.title.equals(item.title)) { exists = true; break; }
                    }
                    if (!exists) {
                        list.add(new SearchEntry(itemTab, item));
                    }
                }
            }
            return list;
        }
    }

    /** Lightweight IME-capable settings search overlay (keeps full-screen Settings on HostModalSurface). */
    private static WorkbenchDialog showSearchDialog(Activity activity, List<StageSettingsSpec.Section> sections,
                                                    Runnable openExternal, Consumer<Tab> onSelectTab) {
        WorkbenchDialog search = new WorkbenchDialog(activity, "搜索工作台设置", null, 520).panelSurface();
        Context c = search.getContext();

        List<SearchEntry> index = SearchEntry.buildIndex(sections);

        EditText queryInput = WorkbenchUi.input(c, "搜索 胶囊 / 暂存架 / Dock / 外屏…");
        queryInput.setTextSize(14f);
        queryInput.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        queryInput.setBackground(WorkbenchUi.field(c, 12));
        search.body.addView(queryInput, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        // 1-tap quick filter chips for rapid lookup even without soft keyboard
        String[] quickTags = {"胶囊", "暂存架", "Dock", "外屏", "手势"};
        LinearLayout chipRow = new LinearLayout(c);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams crlp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        crlp.topMargin = dp(c, 8);
        for (int i = 0; i < quickTags.length; i++) {
            String tag = quickTags[i];
            TextView chip = WorkbenchUi.text(c, tag, 12, WorkbenchTokens.SECONDARY);
            chip.setTypeface(MEDIUM);
            chip.setSingleLine();
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(c, 4), dp(c, 6), dp(c, 4), dp(c, 6));
            chip.setBackground(WorkbenchUi.touchBorder(c, WorkbenchTokens.GROUP, WorkbenchTokens.HAIRLINE, 999));
            chip.setFocusable(true);
            HostPointerIcons.setHand(chip);
            chip.setOnClickListener(v -> {
                queryInput.setText(tag);
                queryInput.setSelection(tag.length());
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
            if (i > 0) clp.setMarginStart(dp(c, 5));
            chipRow.addView(chip, clp);
        }
        search.body.addView(chipRow, crlp);

        LinearLayout resultsCard = WorkbenchUi.column(c);
        resultsCard.setBackground(WorkbenchUi.groupCard(c, WorkbenchTokens.GROUP_RADIUS));
        resultsCard.setClipToOutline(true);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        rlp.topMargin = dp(c, 10);
        search.body.addView(resultsCard, rlp);

        Runnable renderResults = () -> {
            resultsCard.removeAllViews();
            String q = queryInput.getText() == null ? "" : queryInput.getText().toString().trim().toLowerCase(Locale.ROOT);
            List<SearchEntry> matched = new ArrayList<>();
            for (SearchEntry entry : index) {
                if (q.isEmpty() || entry.matches(q)) {
                    matched.add(entry);
                }
            }
            if (matched.isEmpty()) {
                TextView empty = WorkbenchUi.text(c, "未找到匹配设置项，试试搜索「胶囊」「暂存架」「Dock」或「外屏」。",
                        12.5f, WorkbenchTokens.TERTIARY);
                empty.setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 14));
                resultsCard.addView(empty);
                return;
            }
            for (int i = 0; i < matched.size(); i++) {
                SearchEntry entry = matched.get(i);
                search.settingsRow(resultsCard, entry.tab.icon, entry.title, entry.summary,
                        entry.tab.shortTitle, false, true, i + 1 < matched.size(), false, () -> {
                            search.dismiss();
                            if (entry.opensExternal) openExternal.run();
                            else onSelectTab.accept(entry.tab);
                        });
            }
        };

        queryInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { renderResults.run(); }
        });
        renderResults.run();

        queryInput.post(() -> {
            queryInput.requestFocus();
            InputMethodManager imm = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(queryInput, InputMethodManager.SHOW_IMPLICIT);
        });
        return search;
    }

    private static int usableWidthPx(Activity activity) {
        Rect bounds = WindowCompat.currentWindowBounds(activity);
        WindowInsets insets = WindowCompat.currentWindowInsets(activity, activity.getWindow().getDecorView());
        Insets safe = WindowCompat.systemBarsAndCutoutInsets(insets);
        return Math.max(0, bounds.width() - safe.left - safe.right);
    }

    /** Tab 0: Inline Floating Control Capsule Studio + Dock / Hero Shortcuts / Wallpaper / Rail Extras. */
    private static void renderControlsTab(WorkbenchDialog dialog, LinearLayout pane,
                                          List<StageSettingsSpec.Section> sections, Actions actions,
                                          Map<StageMenuPresentation.Command, Boolean> toggleOverrides,
                                          Runnable onLeaveForSubpage) {
        Context c = pane.getContext();
        TextView hubSummary = sectionHeading(pane, "悬浮控制胶囊",
                StageSettingsSpec.floatingHubSummary(actions.floatingHubConfig()), true);
        LinearLayout studioCard = card(pane);
        studioCard.addView(FloatingHubEditor.buildStudio(c,
                actions::floatingHubConfig,
                actions::liveCapsuleLocation,
                actions::applyFloatingHubConfig,
                actions::horizontalHub,
                actions::setHorizontalHub,
                () -> {
                    if (hubSummary != null) {
                        hubSummary.setText(StageSettingsSpec.floatingHubSummary(actions.floatingHubConfig()));
                    }
                }), new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        List<StageSettingsSpec.Item> rest = new ArrayList<>();
        for (StageSettingsSpec.Section s : sections) {
            if (s.kind != StageSettingsSpec.SectionKind.WINDOWS) continue;
            for (StageSettingsSpec.Item item : s.items) {
                if (item.command == StageMenuPresentation.Command.FLOATING_HUB_SETTINGS
                        || item.command == StageMenuPresentation.Command.SPLIT_CARD
                        || item.command == StageMenuPresentation.Command.LAYOUT) continue;
                rest.add(item);
            }
        }
        ResizeHandlePlacement resizePlacement = actions.resizeHandlePlacement();
        if (resizePlacement != null || !rest.isEmpty()) {
            sectionHeading(pane, "Dock、快捷卡与外观", null, false);
            LinearLayout group = card(pane);
            if (resizePlacement != null) {
                ResizeHandlePlacement[] values = ResizeHandlePlacement.values();
                String[] labels = new String[values.length];
                for (int i = 0; i < values.length; i++) labels[i] = values[i].label;
                choices(dialog, group, "主窗缩放拉杆",
                        "台前调度主窗底角圆弧，容易单手误触时可移至右侧或关闭",
                        labels, resizePlacement.ordinal(),
                        idx -> actions.setResizeHandlePlacement(values[idx]),
                        !rest.isEmpty());
            }
            if (!rest.isEmpty()) {
                populateItems(dialog, group, rest, actions, toggleOverrides, onLeaveForSubpage);
            }
        }
    }

    /** Tab 1: Linked Transfer Shelf control map (concise, zero-fluff, unmistakably clear 3-way causality). */
    private static void renderTransferTab(WorkbenchDialog dialog, LinearLayout pane, Actions actions) {
        Context c = pane.getContext();
        final boolean[] pendingDisable = {false};
        final Runnable[] rerenderRef = new Runnable[1];
        rerenderRef[0] = () -> {
            pane.removeAllViews();
            boolean on = actions.isTransferShelfEnabled();
            if (!on) pendingDisable[0] = false;
            int count = actions.transferShelfCount();
            DeepPressDragConfig grabCfg = actions.deepPressConfig() == null
                    ? DeepPressDragConfig.DEFAULT : actions.deepPressConfig();

            sectionHeading(pane, "暂存架与跨窗传输", on ? "联动开启" : "三项已停", true);
            LinearLayout masterCard = card(pane);

            // Master row: single 16-char causal explanation
            LinearLayout masterRow = new LinearLayout(c);
            masterRow.setGravity(Gravity.CENTER_VERTICAL);
            masterRow.setPadding(dp(c, 13), dp(c, 11), dp(c, 13), dp(c, 11));
            LinearLayout words = WorkbenchUi.column(c);
            TextView title = WorkbenchUi.text(c, "启用暂存架", 14, WorkbenchTokens.INK);
            title.setTypeface(MEDIUM);
            words.addView(title);
            TextView sub = WorkbenchUi.text(c, "关闭后将同时停用工作台长按拖动和分享", 12,
                    on ? WorkbenchTokens.TERTIARY : WorkbenchTokens.WARN);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
            subLp.topMargin = dp(c, 2);
            words.addView(sub, subLp);
            masterRow.addView(words, new LinearLayout.LayoutParams(0, -2, 1));

            Switch masterSw = new Switch(c);
            masterSw.setShowText(false);
            masterSw.setContentDescription("启用暂存架");
            masterSw.setChecked(on && !pendingDisable[0]);
            WorkbenchUi.styleSwitch(masterSw);
            masterSw.setOnCheckedChangeListener((buttonView, checked) -> {
                if (!checked && actions.isTransferShelfEnabled()) {
                    pendingDisable[0] = true;
                    rerenderRef[0].run();
                } else {
                    pendingDisable[0] = false;
                    actions.setTransferShelfEnabled(true);
                    rerenderRef[0].run();
                }
            });
            LinearLayout.LayoutParams mswLp = new LinearLayout.LayoutParams(-2, -2);
            mswLp.setMarginStart(dp(c, 10));
            masterRow.addView(masterSw, mswLp);
            masterCard.addView(masterRow, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

            // Inline confirmation strip when toggling OFF
            if (pendingDisable[0]) {
                LinearLayout confirm = WorkbenchUi.column(c);
                confirm.setPadding(dp(c, 11), dp(c, 9), dp(c, 11), dp(c, 10));
                confirm.setBackground(WorkbenchUi.touchBorder(c, 0xc812151c, WorkbenchTokens.WARN_RIM, 12));
                TextView ct = WorkbenchUi.text(c, "关闭后将同时停用：暂存架 · 长按拖动 · 工作台分享", 12, WorkbenchTokens.WARN);
                ct.setTypeface(MEDIUM);
                confirm.addView(ct);
                TextView cn = WorkbenchUi.text(c, "应用恢复原生长按，已有 " + count + " 项保留至退出工作台。", 12, WorkbenchTokens.SECONDARY);
                LinearLayout.LayoutParams cnlp = new LinearLayout.LayoutParams(-1, -2);
                cnlp.topMargin = dp(c, 3);
                confirm.addView(cn, cnlp);
                LinearLayout btns = new LinearLayout(c);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
                blp.topMargin = dp(c, 8);
                Button cancel = WorkbenchUi.button(c, "取消", false);
                cancel.setMinHeight(dp(c, 34));
                cancel.setMinimumHeight(dp(c, 34));
                cancel.setTextSize(12.5f);
                cancel.setOnClickListener(v -> { pendingDisable[0] = false; rerenderRef[0].run(); });
                Button ok = WorkbenchUi.button(c, "确认停用", true);
                ok.setMinHeight(dp(c, 34));
                ok.setMinimumHeight(dp(c, 34));
                ok.setTextSize(12.5f);
                ok.setTextColor(0xff17140d);
                ok.setBackground(WorkbenchUi.touch(c, WorkbenchTokens.WARN, 11));
                ok.setOnClickListener(v -> {
                    pendingDisable[0] = false;
                    actions.setTransferShelfEnabled(false);
                    rerenderRef[0].run();
                });
                btns.addView(cancel, new LinearLayout.LayoutParams(0, -2, 1));
                LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, -2, 1.25f);
                olp.setMarginStart(dp(c, 8));
                btns.addView(ok, olp);
                confirm.addView(btns, blp);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
                clp.setMargins(dp(c, 12), 0, dp(c, 12), dp(c, 10));
                masterCard.addView(confirm, clp);
            }

            // Compact 3-chip linked status strip
            LinearLayout strip = new LinearLayout(c);
            strip.setBaselineAligned(false);
            strip.setPadding(dp(c, 12), 0, dp(c, 12), dp(c, 12));
            strip.addView(linkedNode(c, "暂存架", on ? (count > 0 ? count + " 项素材" : "已启用") : "已停用", on),
                    new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
            LinearLayout.LayoutParams n2 = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
            n2.setMarginStart(dp(c, 6));
            strip.addView(linkedNode(c, "长按拖动", on ? (grabCfg.enabled ? "已启用" : "单独关闭") : "随总开关停用",
                    on && grabCfg.enabled), n2);
            LinearLayout.LayoutParams n3 = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
            n3.setMarginStart(dp(c, 6));
            strip.addView(linkedNode(c, "工作台分享", on ? "已启用" : "随总开关停用", on), n3);
            masterCard.addView(strip, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

            // Visually indented child controls locked when master switch is OFF
            LinearLayout depWrap = new LinearLayout(c);
            depWrap.setOrientation(LinearLayout.HORIZONTAL);
            depWrap.setAlpha(on ? 1f : .48f);
            View rail = new View(c);
            rail.setBackgroundColor(on ? 0x26ffffff : WorkbenchTokens.WARN_RIM);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(c, 2), MATCH_PARENT);
            rlp.setMargins(dp(c, 14), 0, dp(c, 10), dp(c, 12));
            depWrap.addView(rail, rlp);

            LinearLayout childCard = WorkbenchUi.column(c);
            childCard.setBackground(WorkbenchUi.sliderWell(c, 14));
            childCard.setClipToOutline(true);
            dialog.switchRowLive(childCard, null, "长按抓取图文", null,
                    on && grabCfg.enabled, on, true,
                    on ? null : ignored -> "随暂存架停用", null,
                    checked -> {
                        actions.setDeepPressConfig(actions.deepPressConfig().withEnabled(checked));
                        rerenderRef[0].run();
                    });

            int curMs = grabCfg.holdDurationMs;
            int activeDur = curMs <= DeepPressDragConfig.HOLD_FAST_MS ? 0
                    : curMs >= DeepPressDragConfig.HOLD_STEADY_MS ? 2 : 1;
            LinearLayout durBox = WorkbenchUi.column(c);
            durBox.setPadding(dp(c, 13), dp(c, 10), dp(c, 13), dp(c, 10));
            TextView durHead = WorkbenchUi.text(c, "长按触发时长", 13, WorkbenchTokens.INK);
            durHead.setTypeface(MEDIUM);
            durBox.addView(durHead);
            WorkbenchUi.space(durBox, 6);
            int[] durations = {DeepPressDragConfig.HOLD_FAST_MS, DeepPressDragConfig.HOLD_STANDARD_MS,
                    DeepPressDragConfig.HOLD_STEADY_MS};
            WorkbenchUi.Choices durChoices = new WorkbenchUi.Choices(c,
                    new String[]{"灵敏 700ms", "标准 900ms", "沉稳 1200ms"}, activeDur, idx -> {
                if (!actions.isTransferShelfEnabled()) return;
                actions.setDeepPressConfig(actions.deepPressConfig().withHoldDurationMs(durations[idx]));
            });
            if (!on) {
                for (int i = 0; i < durChoices.getChildCount(); i++) durChoices.getChildAt(i).setEnabled(false);
            }
            durBox.addView(durChoices, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            childCard.addView(durBox, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            dialog.groupDividerFull(childCard);

            dialog.switchRowLive(childCard, null, "双指协同拖动", "长按后落第二指拖放",
                    on && grabCfg.twoFingerDrag, on, false, null, null,
                    checked -> actions.setDeepPressConfig(actions.deepPressConfig().withTwoFingerDrag(checked)));

            LinearLayout.LayoutParams cclp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
            cclp.setMargins(0, 0, dp(c, 12), dp(c, 12));
            depWrap.addView(childCard, cclp);
            masterCard.addView(depWrap, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

            // Direct entry to open Transfer Shelf panel
            LinearLayout openCard = card(pane);
            LinearLayout.LayoutParams oclp = (LinearLayout.LayoutParams) openCard.getLayoutParams();
            oclp.topMargin = dp(c, 10);
            openCard.setLayoutParams(oclp);
            LinearLayout openRow = new LinearLayout(c);
            openRow.setGravity(Gravity.CENTER_VERTICAL);
            openRow.setPadding(dp(c, 13), dp(c, 10), dp(c, 13), dp(c, 10));
            TextView stashTitle = WorkbenchUi.text(c, "暂存素材（" + count + " 项）", 14, WorkbenchTokens.INK);
            stashTitle.setTypeface(MEDIUM);
            openRow.addView(stashTitle, new LinearLayout.LayoutParams(0, -2, 1));
            Button openBtn = WorkbenchUi.button(c, "打开暂存架", true);
            openBtn.setMinHeight(dp(c, 36));
            openBtn.setMinimumHeight(dp(c, 36));
            openBtn.setTextSize(12.5f);
            openBtn.setOnClickListener(v -> dialog.replaceWith(actions::openTransferShelf));
            openRow.addView(openBtn, new LinearLayout.LayoutParams(-2, -2));
            openCard.addView(openRow, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        };
        rerenderRef[0].run();
    }

    private static LinearLayout linkedNode(Context c, String title, String stateLabel, boolean active) {
        LinearLayout node = WorkbenchUi.column(c);
        node.setPadding(dp(c, 9), dp(c, 8), dp(c, 9), dp(c, 8));
        node.setBackground(WorkbenchUi.touchBorder(c,
                active ? 0x165ce0a0 : WorkbenchTokens.WARN_BG,
                active ? 0x445ce0a0 : WorkbenchTokens.WARN_RIM, 11));
        TextView t = WorkbenchUi.text(c, title, 12, WorkbenchTokens.INK);
        t.setTypeface(MEDIUM);
        t.setSingleLine();
        node.addView(t);
        TextView s = WorkbenchUi.text(c, stateLabel, 12, active ? WorkbenchTokens.SUCCESS : WorkbenchTokens.WARN);
        s.setTextSize(11f);
        s.setTypeface(MEDIUM);
        s.setSingleLine();
        s.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = dp(c, 2);
        node.addView(s, slp);
        return node;
    }

    /** Tab 2: Display, Orientation, External Display & Power. */
    private static void renderDisplayTab(WorkbenchDialog dialog, LinearLayout pane,
                                         List<StageSettingsSpec.Section> sections, Actions actions,
                                         Map<StageMenuPresentation.Command, Boolean> toggleOverrides,
                                         Runnable onLeaveForSubpage) {
        sectionHeading(pane, "显示、外屏与功耗", null, true);
        LinearLayout group = card(pane);
        AppOrientationPolicy.Direction direction = actions.direction();
        List<StageSettingsSpec.Item> items = new ArrayList<>();
        for (StageSettingsSpec.Section s : sections) {
            if (s.kind == StageSettingsSpec.SectionKind.DISPLAY_POWER) items.addAll(s.items);
        }
        if (direction != null) {
            choices(dialog, group, "工作台方向", new String[]{"自动", "竖屏", "横屏"}, direction.ordinal(),
                    i -> actions.direction(AppOrientationPolicy.Direction.values()[i]), !items.isEmpty());
        }
        populateItems(dialog, group, items, actions, toggleOverrides, onLeaveForSubpage);
    }

    /** Tab 3: Gestures, IME, Notifications, Window Split/Layout & System. */
    private static void renderInteractionTab(WorkbenchDialog dialog, LinearLayout pane,
                                             List<StageSettingsSpec.Section> sections, Actions actions,
                                             Map<StageMenuPresentation.Command, Boolean> toggleOverrides,
                                             Runnable onLeaveForSubpage) {
        List<StageSettingsSpec.Item> interaction = new ArrayList<>();
        List<StageSettingsSpec.Item> windowOps = new ArrayList<>();
        List<StageSettingsSpec.Item> system = new ArrayList<>();
        for (StageSettingsSpec.Section s : sections) {
            if (s.kind == StageSettingsSpec.SectionKind.INTERACTION) interaction.addAll(s.items);
            else if (s.kind == StageSettingsSpec.SectionKind.SYSTEM) system.addAll(s.items);
            else if (s.kind == StageSettingsSpec.SectionKind.WINDOWS) {
                for (StageSettingsSpec.Item item : s.items) {
                    if (item.command == StageMenuPresentation.Command.SPLIT_CARD
                            || item.command == StageMenuPresentation.Command.LAYOUT) {
                        windowOps.add(item);
                    }
                }
            }
        }
        if (!interaction.isEmpty()) {
            sectionHeading(pane, "手势、输入与通知", null, true);
            populateItems(dialog, card(pane), interaction, actions, toggleOverrides, onLeaveForSubpage);
        }
        if (!windowOps.isEmpty()) {
            sectionHeading(pane, "当前窗口布局", null, false);
            populateItems(dialog, card(pane), windowOps, actions, toggleOverrides, onLeaveForSubpage);
        }
        if (!system.isEmpty()) {
            sectionHeading(pane, "系统与反馈", null, false);
            populateItems(dialog, card(pane), system, actions, toggleOverrides, onLeaveForSubpage);
        }
    }

    private static void populateItems(WorkbenchDialog dialog, LinearLayout group,
                                      List<StageSettingsSpec.Item> items, Actions actions,
                                      Map<StageMenuPresentation.Command, Boolean> toggleOverrides,
                                      Runnable onLeaveForSubpage) {
        for (int i = 0; i < items.size(); i++) {
            StageSettingsSpec.Item item = items.get(i);
            boolean dividerBelow = i + 1 < items.size();
            var command = item.command;
            if (command == StageMenuPresentation.Command.RAIL_ADD || command == StageMenuPresentation.Command.RAIL_BADGES) {
                actions.railExtra(dialog, group, command == StageMenuPresentation.Command.RAIL_ADD, dividerBelow);
            } else if (command == StageMenuPresentation.Command.INPUT_METHOD) {
                actions.ime(dialog, group, dividerBelow);
            } else if (item.toggle) {
                Consumer<Boolean> baseToggle = switch (command) {
                    case POWER_OVERLAY -> actions::setPowerOverlay;
                    case RAIL_ACTIVITY -> actions::setRailActivity;
                    case WORKSPACE_FULLSCREEN -> actions::setFullscreen;
                    case PIN_PARALLEL_MENUS -> actions::setParallelMenusPinned;
                    default -> throw new AssertionError(command);
                };
                Boolean live = actions.liveToggleState(command);
                boolean currentChecked = live != null
                        ? live
                        : toggleOverrides.getOrDefault(command, item.checked);
                String shortHint = command == StageMenuPresentation.Command.POWER_OVERLAY ? "角落显示功耗与温度" : null;
                dialog.switchRowLive(group, iconFor(command), item.title, shortHint, currentChecked,
                        item.enabled, dividerBelow, item.statusPill == null ? null : ignored -> item.statusPill,
                        null, checked -> {
                            toggleOverrides.put(command, checked);
                            baseToggle.accept(checked);
                        });
            } else {
                Runnable targetAction = item.enabled ? actionFor(command, actions) : null;
                Runnable wrappedAction = targetAction == null ? null : () -> {
                    if (onLeaveForSubpage != null) onLeaveForSubpage.run();
                    targetAction.run();
                };
                var title = dialog.settingsRow(group, iconFor(command), item.title, null,
                        item.statusPill, item.statusActive, item.enabled, dividerBelow, true, wrappedAction);
                if (!item.enabled) title.setAlpha(.45f);
            }
        }
    }

    private static TextView sectionHeading(LinearLayout pane, String title, String badgeText, boolean first) {
        Context c = pane.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 4), first ? dp(c, 2) : dp(c, 14), dp(c, 4), dp(c, 6));
        TextView tv = WorkbenchUi.text(c, title, 12.5f, WorkbenchTokens.TERTIARY);
        tv.setTypeface(MEDIUM);
        row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1));
        TextView badge = null;
        if (badgeText != null && !badgeText.isEmpty()) {
            badge = WorkbenchUi.text(c, badgeText, 12, WorkbenchTokens.INFO);
            badge.setTypeface(MEDIUM);
            badge.setPadding(dp(c, 8), dp(c, 2), dp(c, 8), dp(c, 2));
            badge.setBackground(WorkbenchUi.shape(c, WorkbenchTokens.INFO_BG, 999));
            row.addView(badge, new LinearLayout.LayoutParams(-2, -2));
        }
        pane.addView(row, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        return badge;
    }

    private static LinearLayout card(LinearLayout pane) {
        Context c = pane.getContext();
        LinearLayout card = WorkbenchUi.column(c);
        card.setBackground(WorkbenchUi.groupCard(c, WorkbenchTokens.GROUP_RADIUS));
        card.setClipToOutline(true);
        pane.addView(card, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        return card;
    }

    static void choices(WorkbenchDialog dialog, LinearLayout group, String title, String[] labels, int index,
                        java.util.function.IntConsumer select, boolean divider) {
        choices(dialog, group, title, null, labels, index, select, divider);
    }

    static void choices(WorkbenchDialog dialog, LinearLayout group, String title, String detail,
                        String[] labels, int index, java.util.function.IntConsumer select, boolean divider) {
        var c = group.getContext();
        LinearLayout box = WorkbenchUi.column(c);
        box.setPadding(dp(c, 13), dp(c, 11), dp(c, 13), dp(c, 12));
        var heading = WorkbenchUi.text(c, title, 13.5f, WorkbenchTokens.INK);
        heading.setTypeface(MEDIUM);
        box.addView(heading);
        if (detail != null && !detail.isEmpty()) {
            var sub = WorkbenchUi.text(c, detail, 12f, WorkbenchTokens.TERTIARY);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            slp.topMargin = dp(c, 3);
            box.addView(sub, slp);
        }
        WorkbenchUi.space(box, 8);
        box.addView(new WorkbenchUi.Choices(c, labels, index, select), -1, -2);
        group.addView(box);
        if (divider) dialog.groupDividerFull(group);
    }

    static WorkbenchDialog screenOnPicker(Activity activity, ScreenOnMode current, Consumer<ScreenOnMode> select) {
        return screenOnPicker(activity, null, current, select, null);
    }

    static WorkbenchDialog screenOnPicker(Activity activity, View anchor, ScreenOnMode current,
                                          Consumer<ScreenOnMode> select, Runnable onBack) {
        return screenOnPicker(activity, anchor, current, select, onBack, "全部设置");
    }

    static WorkbenchDialog screenOnPicker(Activity activity, View anchor, ScreenOnMode current,
                                          Consumer<ScreenOnMode> select, Runnable onBack, String backLabel) {
        int sdk = android.os.Build.VERSION.SDK_INT;
        boolean automatic = sdk >= 33;
        String parentTitle = (backLabel == null || backLabel.isEmpty()) ? "全部设置" : backLabel;
        WorkbenchDialog dialog = new WorkbenchDialog(activity, "息屏策略", null, 440).panelSurface();
        if (anchor != null) dialog.anchoredTo(anchor);
        if (onBack != null) dialog.backAction(parentTitle, onBack);

        LinearLayout group = dialog.settingsGroup("亮屏模式", null);
        ScreenOnMode[] values = ScreenOnMode.values();
        int visibleCount = 0;
        for (ScreenOnMode mode : values) {
            if (automatic || mode != ScreenOnMode.VISIBLE) visibleCount++;
        }
        int seen = 0;
        for (ScreenOnMode mode : values) {
            if (!automatic && mode == ScreenOnMode.VISIBLE) continue;
            seen++;
            String detail;
            switch (mode) {
                case PRIMARY:
                    detail = automatic ? "仅跟随主应用" : "按系统超时息屏";
                    break;
                case VISIBLE:
                    detail = "包含分屏与活跃预览";
                    break;
                case ALWAYS:
                    detail = "工作台前台常亮";
                    break;
                default:
                    throw new AssertionError(mode);
            }
            boolean chosen = current == mode || (!automatic && current == ScreenOnMode.VISIBLE && mode == ScreenOnMode.PRIMARY);
            dialog.settingsRow(group,
                    chosen ? WorkbenchIcon.Kind.CHECK : WorkbenchIcon.Kind.SCREEN_ON,
                    StageMenuPresentation.screenOnLabel(mode, sdk),
                    detail,
                    chosen ? "当前" : null,
                    chosen,
                    false,
                    seen < visibleCount,
                    true,
                    () -> {
                        select.accept(mode);
                        if (onBack != null) onBack.run();
                    });
        }
        return dialog;
    }

    private static WorkbenchIcon.Kind iconFor(StageMenuPresentation.Command command) {
        switch (command) {
            case STARTUP: return WorkbenchIcon.Kind.REFRESH;
            case SUPPORT: return WorkbenchIcon.Kind.MEMORY;
            case DESKTOP_SETTINGS: return WorkbenchIcon.Kind.PC_DESKTOP;
            case CUSTOMIZE_MENU: return WorkbenchIcon.Kind.RENAME;
            case RAIL_ACTIVITY: return WorkbenchIcon.Kind.LIVE;
            case WORKSPACE_FULLSCREEN: return WorkbenchIcon.Kind.FULLSCREEN;
            case PIN_PARALLEL_MENUS: return WorkbenchIcon.Kind.MORE;
            case SPLIT_CARD: return WorkbenchIcon.Kind.SPLIT;
            case LAYOUT: return WorkbenchIcon.Kind.APPS;
            case APPEARANCE: return WorkbenchIcon.Kind.APPEARANCE;
            case EXTERNAL_DISPLAY: return WorkbenchIcon.Kind.DISPLAY;
            case DOCK_SETTINGS: return WorkbenchIcon.Kind.DOCK;
            case FLOATING_HUB_SETTINGS: return WorkbenchIcon.Kind.RENAME;
            case KEEP_SCREEN_ON: return WorkbenchIcon.Kind.SCREEN_ON;
            case POWER_OVERLAY: return WorkbenchIcon.Kind.LIVE;
            case NOTIFICATION_ROUTING: return WorkbenchIcon.Kind.SHORTCUT;
            case SHORTCUTS: return WorkbenchIcon.Kind.KEYBOARD;
            default: return WorkbenchIcon.Kind.APPS;
        }
    }

    private static Runnable actionFor(StageMenuPresentation.Command command, Actions actions) {
        switch (command) {
            case STARTUP: return actions::startup;
            case SUPPORT: return actions::support;
            case DESKTOP_SETTINGS: return actions::desktop;
            case CUSTOMIZE_MENU: return actions::customizeMenu;
            case RAIL_ACTIVITY: return actions::railActivity;
            case WORKSPACE_FULLSCREEN: return actions::fullscreen;
            case PIN_PARALLEL_MENUS: return actions::pinParallelMenus;
            case SPLIT_CARD: return actions::split;
            case LAYOUT: return actions::freeform;
            case APPEARANCE: return actions::appearance;
            case EXTERNAL_DISPLAY: return actions::externalDisplay;
            case DOCK_SETTINGS: return actions::dock;
            case FLOATING_HUB_SETTINGS: return actions::floatingHub;
            case KEEP_SCREEN_ON: return actions::keepScreenOn;
            case POWER_OVERLAY: return actions::powerOverlay;
            case NOTIFICATION_ROUTING: return actions::notificationRouting;
            case SHORTCUTS: return actions::shortcuts;
            default: return null;
        }
    }
}
