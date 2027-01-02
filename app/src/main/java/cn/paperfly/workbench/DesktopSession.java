package cn.paperfly.workbench;

import cn.paperfly.workbench.model.DesktopSnapPolicy;
import cn.paperfly.workbench.model.SnapTemplate;
import cn.paperfly.workbench.model.WindowPreferences;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/** Session-only PC desktop. The stacking order is independent of card and taskbar order. */
final class DesktopSession {
    static final int MIN_WIDTH_DP = 238;
    private static final int MIN_CONTENT_HEIGHT_DP = 128;
    static final int TITLE_DP = 36;
    static final int CORNER_DP = 12;
    static final int EDGE_NONE = 0;
    static final int EDGE_LEFT = 1;
    static final int EDGE_RIGHT = 1 << 1;
    static final int EDGE_BOTTOM = 1 << 2;
    static final int EDGE_TOP = 1 << 3;
    /** Type-safe index into {@link SnapTemplate}. Every slot's geometry lives in the template table. */
    enum Snap {
        NONE(null),
        LEFT(SnapTemplate.LEFT),
        RIGHT(SnapTemplate.RIGHT),
        FULL(SnapTemplate.FULL),
        QUAD_TL(SnapTemplate.QUAD_TL),
        QUAD_TR(SnapTemplate.QUAD_TR),
        QUAD_BL(SnapTemplate.QUAD_BL),
        QUAD_BR(SnapTemplate.QUAD_BR),
        THIRD_LEFT(SnapTemplate.THIRD_LEFT),
        THIRD_MID(SnapTemplate.THIRD_MID),
        THIRD_RIGHT(SnapTemplate.THIRD_RIGHT),
        QUARTER_LEFT(SnapTemplate.QUARTER_LEFT),
        HALF_MID(SnapTemplate.HALF_MID),
        QUARTER_RIGHT(SnapTemplate.QUARTER_RIGHT),
        LEFT_TOP_QUARTER(SnapTemplate.LEFT_TOP_QUARTER),
        LEFT_BOTTOM_QUARTER(SnapTemplate.LEFT_BOTTOM_QUARTER),
        RIGHT_TOP_QUARTER(SnapTemplate.RIGHT_TOP_QUARTER),
        RIGHT_BOTTOM_QUARTER(SnapTemplate.RIGHT_BOTTOM_QUARTER),
        TOP_HALF(SnapTemplate.TOP_HALF),
        BOTTOM_HALF(SnapTemplate.BOTTOM_HALF),
        TOP_LEFT_QUARTER(SnapTemplate.TOP_LEFT_QUARTER),
        TOP_RIGHT_QUARTER(SnapTemplate.TOP_RIGHT_QUARTER),
        BOTTOM_LEFT_QUARTER(SnapTemplate.BOTTOM_LEFT_QUARTER),
        BOTTOM_RIGHT_QUARTER(SnapTemplate.BOTTOM_RIGHT_QUARTER);

        final SnapTemplate.Slot slot;
        Snap(SnapTemplate.Slot slot) { this.slot = slot; }
    }

    /** Offset the round-rect outline top above y=0 so app top corners stay flush against the title bar. */
    static int bottomOnlyOutlineTop(float radius) {
        return radius > 0f ? -(int) Math.ceil(radius) : 0;
    }

    static final class Window {
        String id;
        // Content bounds in scene pixels, shared by the app, its frame and input.
        float left, top, width, height;
        float insetX, insetY;

        // A fixed native canvas, a constrained axis or a pending resize can differ from the frame.
        // Compute this in place on drag. The frame consumes touches in any resulting margins.
        void fitCanvas(int canvasWidth, int canvasHeight) {
            insetX = insetY = 0;
            if (canvasWidth <= 0 || canvasHeight <= 0) return;
            float scale = StageLayout.fitScale(width, height, canvasWidth, canvasHeight);
            float dx = width - canvasWidth * scale, dy = height - canvasHeight * scale;
            if (dx > 1f) insetX = dx * .5f;
            if (dy > 1f) insetY = dy * .5f;
        }

        boolean inMargin(float x, float y) {
            return x < left + insetX || x >= left + width - insetX
                    || y < top + insetY || y >= top + height - insetY;
        }

        StageLayout.Bounds fittedContent(int canvasWidth, int canvasHeight) {
            fitCanvas(canvasWidth, canvasHeight);
            return new StageLayout.Bounds(left + insetX, top + insetY,
                    left + width - insetX, top + height - insetY);
        }
        int z;
        boolean minimized;
        private boolean locked;
        // Content aspect and area fraction only. Snapping/maximizing temporarily overrides free geometry.
        private float aspect;
        private float areaFraction;
        private boolean pendingAreaFit;
        private WindowPreferences.Ratio suspendedFree;
        private float minWidthDp, minHeightDp;
        // Landscape slot remembered across a portrait migration so rotating back
        // restores the user's original layout instead of leaving it rearranged.
        private Snap prePortraitSnap;
        private Placement previous;
        boolean locked() { return locked; }
        boolean hasRatio() { return aspect > 0; }
        boolean hasPreference() { return aspect > 0 || snap != Snap.NONE || suspendedFree != null; }
        WindowPreferences.Ratio ratio() {
            WindowPreferences.Form form = formFor(snap);
            if (aspect > 0) return new WindowPreferences.Ratio(aspect, locked, areaFraction, form);
            if (suspendedFree != null) {
                return new WindowPreferences.Ratio(suspendedFree.aspect(), suspendedFree.locked(),
                        suspendedFree.areaFraction(), form);
            }
            return form != WindowPreferences.Form.FREE
                    ? new WindowPreferences.Ratio(0f, false, 0f, form)
                    : null;
        }
        boolean canRestoreSize() { return previous != null; }
        private float x, y, w, h; // normal outer bounds as fractions of the work area
        private Snap snap = Snap.NONE, beforeMax = Snap.NONE;

        Window(String id) { this.id = id; }
        boolean maximized() { return snap == Snap.FULL; }
        StageLayout.Bounds content() {
            return new StageLayout.Bounds(left, top, left + width, top + height);
        }

        // The service requires at least 320px on both axes. Plan the buffer at a
        // uniform scale so a single clamped axis cannot stretch the visible app.
        StageLayout.Bounds canvasBounds() {
            float shortSide = Math.min(width, height);
            if (shortSide >= 320) return content();
            float scale = 320f / Math.max(1, shortSide);
            return new StageLayout.Bounds(0, 0, Math.round(width * scale), Math.round(height * scale));
        }
    }

    private static final class Placement {
        final float x, y, w, h, aspect, areaFraction, minWidthDp, minHeightDp;
        Placement(Window window) {
            x = window.x;
            y = window.y;
            w = window.w;
            h = window.h;
            aspect = window.aspect;
            areaFraction = window.areaFraction;
            minWidthDp = window.minWidthDp;
            minHeightDp = window.minHeightDp;
        }
    }

    private static WindowPreferences.Form formFor(Snap snap) {
        switch (snap) {
            case LEFT: return WindowPreferences.Form.LEFT;
            case RIGHT: return WindowPreferences.Form.RIGHT;
            case FULL: return WindowPreferences.Form.FULL;
            default: return WindowPreferences.Form.FREE;
        }
    }

    private static Snap snapFor(WindowPreferences.Form form) {
        switch (form) {
            case LEFT: return Snap.LEFT;
            case RIGHT: return Snap.RIGHT;
            case FULL: return Snap.FULL;
            default: return Snap.NONE;
        }
    }

    private final Map<String, Window> windows = new LinkedHashMap<>();
    private final ArrayList<Window> stack = new ArrayList<>();
    private final ArrayList<String> desktopHidden = new ArrayList<>();
    private float dp = 1, margin, areaW = 1, areaH = 2, workH = 2, title = 1;
    private int sceneW, sceneH;
    private boolean externalFullscreen;
    private Window held, pinned;
    private float downX, downY, initialX, initialY, initialW, initialH;
    private boolean unsnapping;
    private int resizeEdges;
    private Snap preview = Snap.NONE;
    /** When off, thirds and quadrants are disabled; original top-maximize and side-half zones stay. */
    private boolean edgeSnapEnabled = true;
    /** When on, the top-centre band is reserved for the layout picker instead of full maximize. */
    private boolean pickerEnabled;

    Window get(String id) { return windows.get(id); }
    /** Stack order snapshot for pickers and Snap Assist; never called on the drag hot path. */
    ArrayList<Window> snapshot() { return new ArrayList<>(stack); }
    boolean fillsWorkArea(Window window) {
        return window != null && (window.snap == Snap.FULL
                || (window.snap != Snap.NONE && !slotFits(window.snap.slot)));
    }
    // Snapping temporarily overrides the locked content ratio. Drag the title to restore it.
    boolean canResize(Window window) {
        return window != null && !window.minimized && !fillsWorkArea(window)
                && (!window.locked || window.snap == Snap.NONE);
    }
    boolean visible(String id) {
        Window window = get(id);
        return window != null && !window.minimized;
    }
    /** Only pause an obscured window when one higher window covers its entire content. */
    boolean needsLiveFrame(String id) {
        Window window = get(id);
        if (window == null || window.minimized) return false;
        if (held != null) return true;
        for (int i = stack.size() - 1; i >= 0; i--) {
            Window other = stack.get(i);
            if (other.minimized || other.z <= window.z) continue;
            if (other.maximized() || (other.left <= window.left && other.top <= window.top
                    && other.left + other.width >= window.left + window.width
                    && other.top + other.height >= window.top + window.height)) return false;
        }
        return true;
    }

    boolean hasMinimizedWindows() {
        for (Window window : stack) if (window.minimized) return true;
        return false;
    }
    int size() { return stack.size(); }
    String recentId(int index) { return stack.get(stack.size() - 1 - index).id; }
    float titleHeight() { return title; }
    boolean moving() { return held != null; }
    boolean resizing(String id) { return held != null && held.id.equals(id) && (resizeEdges != EDGE_NONE || unsnapping); }
    boolean unsnapping(String id) { return held != null && held.id.equals(id) && unsnapping; }

    /**
     * A settled, fully onscreen PC window with no higher visible window overlapping its content
     * can safely use a SurfaceControl mirror behind the host buffer. Because any two unoccluded
     * windows have a strict Z ordering, the eligible set is guaranteed pairwise non-overlapping.
     */
    boolean isMirrorEligible(Window window) {
        if (window == null || window.minimized || held != null || sceneW <= 0 || sceneH <= 0) return false;
        float left = window.left + window.insetX;
        float top = window.top + window.insetY;
        float right = window.left + window.width - window.insetX;
        float bottom = window.top + window.height - window.insetY;
        if (right <= left || bottom <= top) return false;
        if (left < 0f || top < 0f || right > sceneW || bottom > sceneH) return false;
        float pad = (float) Math.ceil(2f * dp);
        for (int i = 0, n = stack.size(); i < n; i++) {
            Window other = stack.get(i);
            if (other == window || other.minimized || other.z <= window.z) continue;
            float oLeft = other.left - pad;
            float oTop = (other.maximized() ? other.top : other.top - title) - pad;
            float oRight = other.left + other.width + pad;
            float oBottom = other.top + other.height + pad;
            if (oLeft < right && oRight > left && oTop < bottom && oBottom > top) return false;
        }
        return true;
    }
    Snap preview() { return preview; }
    void edgeSnapEnabled(boolean enabled) { this.edgeSnapEnabled = enabled; }
    boolean edgeSnapEnabled() { return edgeSnapEnabled; }
    void pickerEnabled(boolean enabled) { this.pickerEnabled = enabled; }
    boolean pickerEnabled() { return pickerEnabled && snapEntryEnabled(); }

    /** Geometry gate: one source of truth for picker entry, edge snapping and the menu. */
    boolean snapEntryEnabled() {
        return DesktopSnapPolicy.snapEntryEnabled(areaW, areaH, gap(), minWidth(), minHeight());
    }
    // Keyboard focus follows activation order. Only the rendered Z order changes when pinned.
    boolean pinned(Window window) { return window != null && window == pinned; }
    void togglePin(Window window) {
        pinned = pinned == window ? null : window;
        reindex();
    }

    Window front() {
        for (int i = stack.size() - 1; i >= 0; i--) {
            Window window = stack.get(i);
            if (!window.minimized) return window;
        }
        return null;
    }

    Window topMaximized() {
        if (pinned != null && !pinned.minimized && pinned.maximized()) return pinned;
        Window active = front();
        return active != null && active.maximized() ? active : null;
    }

    boolean showsTaskbar() {
        if (externalFullscreen || autoHideTaskbar) return false;
        return topMaximized() == null;
    }

    boolean allowsAutoHideTaskbar() {
        return !externalFullscreen && !showsTaskbar();
    }

    boolean autoHideTaskbar() { return autoHideTaskbar; }

    void viewport(int width, int height, float density) {
        viewport(width, height, density, false);
    }

    private boolean compactTitle;
    private boolean autoHideTaskbar;
    private boolean portrait;
    private SnapTemplate.Template prePortraitTemplate;
    private WindowPreferences.TaskbarHeight taskbarHeight;
    boolean compactTitle() { return compactTitle; }

    void viewport(int width, int height, float density, boolean hideTaskbar) {
        viewport(width, height, density, hideTaskbar, false);
    }

    void viewport(int width, int height, float density, boolean hideTaskbar, boolean compact) {
        viewport(width, height, density, hideTaskbar, compact, WindowPreferences.DEFAULT.taskbarHeight);
    }

    void viewport(int width, int height, float density, boolean hideTaskbar, boolean compact,
                  WindowPreferences.TaskbarHeight taskbarHeight) {
        viewport(width, height, density, hideTaskbar, false, compact, taskbarHeight);
    }

    void viewport(int width, int height, float density, boolean externalFullscreen, boolean autoHideTaskbar,
                  boolean compact, WindowPreferences.TaskbarHeight taskbarHeight) {
        if (width <= 0 || height <= 0 || density <= 0) return;
        boolean hideBarSpace = externalFullscreen || autoHideTaskbar;
        boolean sameScreen = width == sceneW && height == sceneH && dp == density;
        if (sameScreen && this.externalFullscreen == externalFullscreen
                && this.autoHideTaskbar == autoHideTaskbar
                && compactTitle == compact
                && (hideBarSpace || this.taskbarHeight == taskbarHeight)) return;
        this.taskbarHeight = taskbarHeight;
        this.autoHideTaskbar = autoHideTaskbar;
        compactTitle = compact;
        float previousTitle = title;
        cancel();
        boolean rotated = WindowCanvasPolicy.axesFlipped(sceneW, sceneH, width, height);
        float previousWorkH = workH;
        this.externalFullscreen = externalFullscreen;
        sceneW = width;
        sceneH = height;
        dp = density;
        margin = Math.min(Math.round(6 * dp), Math.min(width, height) * .04f);
        workH = Math.max(2, height - (hideBarSpace ? 0 : Math.round(taskbarHeight.dp * dp)));
        areaW = Math.max(1, width - margin * 2);
        areaH = Math.max(2, workH - margin * 2);
        title = Math.min(Math.round((compact ? 28 : TITLE_DP) * dp), areaH * .4f);
        migrateOrientation(areaW < areaH);
        for (Window window : stack) {
            // A small overflow in portrait can project the whole close button offscreen
            // in landscape. Re-anchor the normal bounds, including later unsnap/restore.
            if (rotated) {
                window.x = limit(window.x, 0, 1 - window.w);
                window.y = limit(window.y, 0, 1 - window.h);
            }
            if (window.pendingAreaFit) {
                window.pendingAreaFit = false;
                fitSavedFreeWindow(window);
                if (window.snap != Snap.NONE) project(window);
            } else if (sameScreen && window.snap == Snap.NONE) {
                // A taskbar toggle should never resize a free window that still fits.
                boolean fitBefore = window.top + window.height <= previousWorkH;
                if (window.aspect > 0)
                    fitAspect(window, window.left, window.top - previousTitle, window.width, window.height);
                else position(window, window.left, window.top - previousTitle, window.width, window.height + title);
                if (!hideBarSpace && fitBefore)
                    window.top = Math.min(window.top, margin + areaH - window.height);
                remember(window);
            } else project(window);
        }
        pruneActiveTemplate();
    }

    /** Only thirds and quarter-half-quarter have full-height left/right columns
     *  narrower than the readable minimum on a portrait tablet. Instead of letting
     *  project() silently turn every such window into a stacked full-screen pane
     *  (which triggers the host's "应用方向调整失败" batch resize toast), move them
     *  deterministically to the portrait top-half + bottom-quarters layout and
     *  remember the landscape slot so rotating back restores the original layout. */
    /** Orientation migration is geometry-driven, never hardcoded by template ID
     *  or device class: when a rotation leaves a snapped slot unreadable, move it
     *  to a portrait-safe top-half + bottom-quarters slot and remember the old
     *  slot so rotating back restores the exact layout. Explicit re-snaps in
     *  portrait clear this memory (see clearPortraitMemory). */
    private void migrateOrientation(boolean nowPortrait) {
        if (nowPortrait == portrait) return;
        if (nowPortrait) {
            // Only the full-height 3/4-column families have a dedicated portrait
            // replacement (top-half + bottom quarters). On screens where even that
            // replacement does not fit, keep the upstream full-area fallback.
            SnapTemplate.Template safe = SnapTemplate.byId("top-half-bottom-quarters");
            boolean migratedAny = false;
            ArrayList<SnapTemplate.Slot> used = new ArrayList<>();
            for (Window w : stack) {
                if (!portraitMustMigrate(w.snap)) continue;
                Snap assigned = Snap.NONE;
                // Prefer the natural equivalent when free; otherwise take the next
                // free slot of the portrait-safe template (quadrant/phone/mixed case).
                Snap mapped = portraitEquivalent(w.snap);
                if (mapped != w.snap && slotFits(mapped.slot) && !used.contains(mapped.slot)) {
                    assigned = mapped;
                } else if (safe != null) {
                    for (SnapTemplate.Slot candidate : safe.slots) {
                        Snap option = DesktopSnapLayoutPicker.snapFor(candidate);
                        if (option != Snap.NONE && slotFits(candidate) && !used.contains(candidate)) {
                            assigned = option;
                            break;
                        }
                    }
                }
                if (assigned == Snap.NONE) continue;
                used.add(assigned.slot);
                w.prePortraitSnap = w.snap;
                w.snap = assigned;
                w.beforeMax = Snap.NONE;
                migratedAny = true;
            }
            prePortraitTemplate = migratedAny ? activeTemplate : null;
            if (migratedAny && activeTemplate != null && !templateAvailable(activeTemplate)
                    && templateAvailable(safe)) {
                activeTemplate = safe;
            }
        } else {
            for (Window w : stack) {
                if (w.prePortraitSnap != null) {
                    w.snap = w.prePortraitSnap;
                    w.prePortraitSnap = null;
                    w.beforeMax = Snap.NONE;
                }
            }
            if (prePortraitTemplate != null) {
                activeTemplate = prePortraitTemplate;
                prePortraitTemplate = null;
            }
        }
        portrait = nowPortrait;
    }

    boolean portrait() { return portrait; }

    /** Single source of truth for template availability on ANY screen size or
     *  orientation: a template is usable only when every slot stays readable.
     *  The picker's greyed cards and orientation migration both read this. */
    boolean templateAvailable(SnapTemplate.Template template) {
        return DesktopSnapPolicy.templateFits(
                template, areaW, areaH, gap(), minWidth(), minHeight());
    }

    /** Whole-template migration check for full-height 3/4-column families: when
     *  any slot of the family becomes unreadable after rotation, every window in
     *  that family moves together so a three-slot layout never splits across two
     *  templates. Other snaps keep the upstream narrow-screen full-area fallback. */
    private boolean portraitMustMigrate(Snap snap) {
        if (snap == null || snap == Snap.NONE || snap == Snap.FULL) return false;
        if (portraitEquivalent(snap) == snap) return false;
        SnapTemplate.Template family = templateForSlot(snap.slot);
        return family != null && !templateAvailable(family);
    }

    /** Middle/left/right full-height slots become big top + two ~3:4 bottom
     *  tiles in portrait; every target slot stays above the readable minimum. */
    private static Snap portraitEquivalent(Snap snap) {
        if (snap == Snap.THIRD_MID || snap == Snap.HALF_MID) return Snap.TOP_HALF;
        if (snap == Snap.THIRD_LEFT || snap == Snap.QUARTER_LEFT) return Snap.BOTTOM_LEFT_QUARTER;
        if (snap == Snap.THIRD_RIGHT || snap == Snap.QUARTER_RIGHT) return Snap.BOTTOM_RIGHT_QUARTER;
        return snap;
    }

    Window add(String id) { return add(id, null); }

    Window add(String id, WindowPreferences.Ratio initialRatio) {
        Window window = windows.get(id);
        if (window == null) {
            desktopHidden.clear();
            window = new Window(id);
            cascade(window, stack.size());
            if (initialRatio != null) applyInitialPreference(window, initialRatio);
            windows.put(id, window);
            stack.add(0, window);
            reindex();
        }
        return window;
    }

    private void applyInitialPreference(Window window, WindowPreferences.Ratio pref) {
        if (pref.hasAspect()) {
            window.aspect = pref.aspect();
            window.locked = pref.locked();
            window.areaFraction = pref.areaFraction();
            if (sceneW > 0 && sceneH > 0) fitSavedFreeWindow(window);
            else window.pendingAreaFit = true;
        }
        Snap snap = snapFor(pref.form());
        if (snap != Snap.NONE) {
            window.beforeMax = Snap.NONE;
            window.snap = snap;
            if (sceneW > 0 && sceneH > 0) project(window);
        }
    }

    private void fitSavedFreeWindow(Window window) {
        Snap savedSnap = window.snap;
        window.snap = Snap.NONE;
        project(window);
        if (window.aspect > 0) {
            window.minWidthDp = MIN_WIDTH_DP;
            window.minHeightDp = MIN_CONTENT_HEIGHT_DP;
            float targetArea = window.areaFraction > 0
                    ? window.areaFraction * usableContentArea()
                    : window.width * window.height;
            fitAspectArea(window, window.left + window.width * .5f,
                    window.top - title + window.height * .5f, targetArea);
            window.left = limit(window.left, margin, margin + areaW - window.width);
            window.top = Math.min(window.top, margin + areaH - window.height);
            remember(window);
        }
        window.snap = savedSnap;
    }

    void replaceWindow(String previous, String next) {
        if (windows.containsKey(next)) return;
        Window slot = windows.remove(previous);
        if (slot == null) return;
        slot.id = next;
        windows.put(next, slot);
        desktopHidden.remove(previous);
    }

    void remove(String id) {
        Window window = windows.remove(id);
        if (window == null) return;
        if (held == window) cancel();
        if (pinned == window) pinned = null;
        desktopHidden.remove(id);
        stack.remove(window);
        reindex();
        pruneActiveTemplate();
    }

    void reset() {
        cancel();
        desktopHidden.clear();
        pinned = null;
        stack.clear();
        windows.clear();
        activeTemplate = null;
        prePortraitTemplate = null;
    }

    void raise(Window window) {
        desktopHidden.clear();
        window.minimized = false;
        if (stack.get(stack.size() - 1) == window) return;
        stack.remove(window);
        stack.add(window);
        reindex();
    }

    private void reindex() {
        int z = 0;
        for (int i = 0; i < stack.size(); i++) {
            Window window = stack.get(i);
            window.z = window == pinned ? stack.size() - 1 : z++;
        }
    }

    void minimize(Window window) {
        if (held == window) cancel();
        desktopHidden.clear();
        if (pinned == window) togglePin(window);
        window.minimized = true;
        pruneActiveTemplate();
    }

    /** Windows-style Show Desktop: minimize all visible windows, or restore the last hidden set. */
    boolean toggleShowDesktop() {
        cancel();
        if (stack.isEmpty()) return false;
        if (front() != null) {
            desktopHidden.clear();
            for (Window window : stack) {
                if (!window.minimized) {
                    desktopHidden.add(window.id);
                    window.minimized = true;
                }
            }
            pruneActiveTemplate();
            return !desktopHidden.isEmpty();
        }
        boolean restored = false;
        if (!desktopHidden.isEmpty()) {
            for (String id : desktopHidden) {
                Window window = windows.get(id);
                if (window != null && window.minimized) {
                    window.minimized = false;
                    restored = true;
                }
            }
            desktopHidden.clear();
        }
        if (!restored) {
            for (Window window : stack) {
                if (window.minimized) {
                    window.minimized = false;
                    restored = true;
                }
            }
        }
        return restored;
    }

    void toggleMax(Window window) {
        cancel();
        raise(window);
        clearPortraitMemory(window);
        if (window.maximized()) window.snap = window.beforeMax;
        else {
            window.beforeMax = window.snap;
            window.snap = Snap.FULL;
        }
        project(window);
        pruneActiveTemplate();
    }

    /** Drop the remembered pre-portrait slot once the user deliberately changes
     *  this window's state, so rotating back cannot resurrect a stale layout. */
    private static void clearPortraitMemory(Window window) {
        if (window != null) window.prePortraitSnap = null;
    }

    /** Keyboard-friendly snap (e.g. Alt+Left/Right/Up) that stays within work area bounds. */
    boolean snap(Window window, Snap target) {
        if (window == null || target == null) return false;
        if (target != Snap.FULL && !slotFits(target.slot)) return false;
        cancel();
        raise(window);
        if (target == Snap.FULL) {
            if (!window.maximized()) {
                clearPortraitMemory(window);
                window.beforeMax = window.snap;
                window.snap = Snap.FULL;
                project(window);
                pruneActiveTemplate();
                return true;
            }
            return false;
        }
        clearPortraitMemory(window);
        if (window.snap == target) {
            window.snap = Snap.NONE;
        } else {
            window.snap = target;
            lockTemplateFor(target);
        }
        project(window);
        pruneActiveTemplate();
        return true;
    }

    /** Absolute snap used by the layout picker; never toggles an already occupied slot. */
    boolean snapTo(Window window, Snap target) {
        return snapTo(window, target, null);
    }

    /** Template locked for the current layout group. Set once when a window snaps:
     *  an explicit picker choice wins, otherwise the slot infers it once. Snap Assist
     *  only reads this — it never re-guesses the template between fill rounds. */
    private SnapTemplate.Template activeTemplate;

    SnapTemplate.Template lastSnapTemplate() { return activeTemplate; }

    /** Same as {@link #snapTo(Window, Snap)}, locking the template for this layout group. */
    boolean snapTo(Window window, Snap target, SnapTemplate.Template pickedTemplate) {
        if (window == null || target == null || target == Snap.NONE) return false;
        if (target != Snap.FULL && !slotFits(target.slot)) return false;
        cancel();
        raise(window);
        if (target != Snap.FULL) window.beforeMax = window.snap;
        window.snap = target;
        // An explicit re-snap in portrait supersedes the remembered landscape slot.
        clearPortraitMemory(window);
        if (pickedTemplate != null) {
            activeTemplate = pickedTemplate;
        } else {
            lockTemplateFor(target);
        }
        project(window);
        pruneActiveTemplate();
        return true;
    }

    /** True while at least one live window still occupies a slot of the locked
     *  template. An activeTemplate with no such anchor is a stale ghost: no
     *  picker/assist surface may offer its slots once the layout is gone. */
    boolean activeTemplateInUse() {
        if (activeTemplate == null) return false;
        for (Window w : stack) {
            for (SnapTemplate.Slot slot : activeTemplate.slots) {
                if (occupiesSlot(w, slot)) return true;
            }
        }
        return false;
    }

    private void pruneActiveTemplate() {
        if (activeTemplate != null && !activeTemplateInUse()) activeTemplate = null;
    }

    /** First live window occupying the exact slot, for picker replacement. */
    Window occupantOf(SnapTemplate.Slot slot) {
        if (slot == null) return null;
        for (Window w : stack) {
            if (occupiesSlot(w, slot)) return w;
        }
        return null;
    }

    /** Same lookup for a picker replacement, never returning the picked window itself. */
    Window occupantOf(SnapTemplate.Slot slot, Window target) {
        if (slot == null) return null;
        for (Window w : stack) {
            if (w != target && occupiesSlot(w, slot)) return w;
        }
        return null;
    }

    /** Give up a tiled slot without closing the window: it returns to its free
     *  geometry so another window can take the slot in a picker replacement. */
    void releaseForReplacement(Window window) {
        if (window == null || window.snap == Snap.NONE) return;
        clearPortraitMemory(window);
        window.snap = Snap.NONE;
        window.beforeMax = Snap.NONE;
        project(window);
        pruneActiveTemplate();
    }

    private void lockTemplateFor(Snap target) {
        if (target == null || target == Snap.NONE || target == Snap.FULL) return;
        if (!containsSlot(activeTemplate, target.slot)) {
            activeTemplate = templateForSlot(target.slot);
        }
    }

    private static boolean containsSlot(SnapTemplate.Template template, SnapTemplate.Slot slot) {
        if (template == null || slot == null) return false;
        for (SnapTemplate.Slot candidate : template.slots) {
            if (sameSlotCoords(candidate, slot)) return true;
        }
        return false;
    }

    /** Deterministic Windows 11 layout family for an edge/corner snap. Avoids
     *  scoring ambiguity when several templates share the same slot coordinates
     *  (e.g. a corner drag implies quadrants, not a 2+1 split). */
    private static SnapTemplate.Template templateForSlot(SnapTemplate.Slot slot) {
        SnapTemplate.Template[] canonical = {
                SnapTemplate.byId("halves"),
                SnapTemplate.byId("rows"),
                SnapTemplate.byId("quadrants"),
                SnapTemplate.byId("thirds"),
                SnapTemplate.byId("quarter-half-quarter")
        };
        for (SnapTemplate.Template template : canonical) {
            if (containsSlot(template, slot)) return template;
        }
        for (SnapTemplate.Template template : SnapTemplate.TEMPLATES) {
            if (containsSlot(template, slot)) return template;
        }
        return null;
    }

    Snap snapped(Window window) {
        return window == null ? Snap.NONE : window.snap;
    }

    /** True when two slots describe the same physical region. Templates often use distinct
     *  Slot objects for identical coordinates (e.g. QUAD_TL and TOP_LEFT_QUARTER), so object
     *  identity is not enough. Deliberately NOT a geometric overlap test: a maximized window
     *  (FULL = 0..1) would otherwise mark every slot of every template as occupied, and a
     *  half-screen window would falsely mark a whole row slot as filled. */
    boolean sameSlot(SnapTemplate.Slot a, SnapTemplate.Slot b) {
        return sameSlotCoords(a, b);
    }

    private static boolean sameSlotCoords(SnapTemplate.Slot a, SnapTemplate.Slot b) {
        if (a == null || b == null) return false;
        if (a == b) return true;
        final float eps = .001f;
        return Math.abs(a.x0 - b.x0) <= eps && Math.abs(a.y0 - b.y0) <= eps
                && Math.abs(a.x1 - b.x1) <= eps && Math.abs(a.y1 - b.y1) <= eps;
    }

    /** Single authoritative occupancy test for picker shading and Snap Assist.
     *  Maximized (FULL) and free (NONE) windows are not part of any tiled slot. */
    boolean occupiesSlot(Window w, SnapTemplate.Slot slot) {
        if (w == null || w.minimized || slot == null) return false;
        Snap snap = w.snap;
        if (snap == null || snap == Snap.NONE || snap == Snap.FULL) return false;
        if (!slotFits(snap.slot)) return false;
        return sameSlot(slot, snap.slot);
    }

    /** Pixel bounds {left, top, right, bottom} of a template slot, for non-modal snap UI only. */
    float[] slotBounds(SnapTemplate.Slot slot) {
        float halfGap = gap() / 2;
        return new float[]{
                margin + slot.x0 * areaW + (slot.x0 > 0 ? halfGap : 0),
                margin + slot.y0 * areaH + (slot.y0 > 0 ? halfGap : 0),
                margin + slot.x1 * areaW - (slot.x1 < 1 ? halfGap : 0),
                margin + slot.y1 * areaH - (slot.y1 < 1 ? halfGap : 0)
        };
    }

    private float minWidth() { return Math.min(areaW, MIN_WIDTH_DP * dp); }
    private float minHeight() { return Math.min(areaH, title + MIN_CONTENT_HEIGHT_DP * dp); }
    private float minWidth(Window window) { return Math.min(areaW, window.minWidthDp * dp); }
    private float minHeight(Window window) { return Math.min(areaH, title + window.minHeightDp * dp); }
    private float gap() { return Math.round(8 * dp); }
    boolean slotFits(SnapTemplate.Slot slot) {
        return DesktopSnapPolicy.slotFits(slot, areaW, areaH, gap(), minWidth(), minHeight());
    }
    private static float limit(float value, float min, float max) {
        return Math.max(min, Math.min(value, max));
    }

    private void cascade(Window window, int index) {
        float step = index % 4;
        window.x = .035f + step * .11f;
        // Leave the titles of rear windows exposed, even with the first app in front.
        window.y = .185f - step * .06f;
        window.minWidthDp = MIN_WIDTH_DP;
        window.minHeightDp = MIN_CONTENT_HEIGHT_DP;
        window.w = .60f;
        window.h = .69f;
        window.snap = Snap.NONE;
        project(window);
        pruneActiveTemplate();
    }

    private void project(Window window) {
        if (window.snap == Snap.NONE) {
            projectFree(window);
        } else if (window.snap == Snap.FULL) {
            projectFull(window);
        } else {
            SnapTemplate.Slot slot = window.snap.slot;
            if (!slotFits(slot)) {
                // A slot that cannot stay readable falls back to the full work area.
                projectFull(window);
                return;
            }
            float halfGap = gap() / 2;
            float left = margin + slot.x0 * areaW + (slot.x0 > 0 ? halfGap : 0);
            float right = margin + slot.x1 * areaW - (slot.x1 < 1 ? halfGap : 0);
            float top = margin + slot.y0 * areaH + (slot.y0 > 0 ? halfGap : 0);
            float bottom = margin + slot.y1 * areaH - (slot.y1 < 1 ? halfGap : 0);
            // Route through position()/setBounds so the caption pipeline stays identical
            // to the original LEFT/RIGHT halves path.
            position(window, left, top, right - left, bottom - top);
        }
    }

    private void projectFull(Window window) {
        // Maximized windows fill the full viewport; the title bar overlays on demand
        // without resizing the app canvas. Keep full height even behind a free window.
        window.left = 0;
        window.top = 0;
        window.width = Math.max(1, sceneW);
        window.height = Math.max(1, sceneH);
    }

    private void projectFree(Window window) {
        float left = margin + areaW * window.x, top = margin + areaH * window.y;
        float width = areaW * window.w, height = areaH * window.h;
        if (window.aspect > 0) {
            if (window.areaFraction > 0) {
                fitAspectArea(window, left + width * .5f, top + Math.max(1, height - title) * .5f,
                        window.areaFraction * usableContentArea());
            } else {
                fitAspect(window, left, top, width, Math.max(1, height - title));
            }
            if (window.x >= 0) window.left = Math.max(margin, window.left);
        } else position(window, left, top, width, height);
        // A smaller viewport can grow a normal window to its minimum size.
        // Only preserve overflow on axes where the user actually placed it outside.
        if (window.x + window.w <= 1.0001f)
            window.left = Math.min(window.left, margin + areaW - window.width);
        if (window.y + window.h <= 1.0001f)
            window.top = Math.min(window.top, margin + areaH - window.height);
    }

    void toggleLock(Window window) {
        window.suspendedFree = null;
        window.locked = !window.locked;
        if (window.locked && window.aspect == 0) {
            window.aspect = freeAspect(window);
            window.areaFraction = freeAreaFraction(window);
        }
    }

    private float usableContentArea() {
        return Math.max(1f, areaW * Math.max(1f, areaH - title));
    }

    private float contentAreaFraction(Window window) {
        return limit((window.width * window.height) / usableContentArea(), .001f, 1f);
    }

    private float freeAspect(Window window) {
        if (window.snap == Snap.NONE) return limit(window.width / Math.max(1f, window.height), .01f, 100f);
        float w = limit(Math.round(window.w * areaW), minWidth(window), areaW);
        float h = Math.max(1f, limit(Math.round(window.h * areaH), minHeight(window), areaH) - title);
        return limit(w / h, .01f, 100f);
    }

    private float freeAreaFraction(Window window) {
        if (window.snap == Snap.NONE) return contentAreaFraction(window);
        float w = limit(Math.round(window.w * areaW), minWidth(window), areaW);
        float h = Math.max(1f, limit(Math.round(window.h * areaH), minHeight(window), areaH) - title);
        return limit((w * h) / usableContentArea(), .001f, 1f);
    }

    void setAspect(Window window, float aspect) {
        if (!(aspect > 0) || !Float.isFinite(aspect)) return;
        if (window.snap == Snap.NONE && window.aspect == aspect) return;
        cancel();
        applyAspect(window, aspect);
    }

    private void applyAspect(Window window, float aspect) {
        window.previous = new Placement(window);
        window.suspendedFree = null;
        if (window.snap != Snap.NONE) {
            window.snap = Snap.NONE;
            project(window);
        }
        window.aspect = aspect;
        window.minWidthDp = MIN_WIDTH_DP;
        window.minHeightDp = MIN_CONTENT_HEIGHT_DP;
        fitAspect(window, window.left, window.top - title, window.width, window.height);
        window.left = limit(window.left, margin, margin + areaW - window.width);
        window.top = Math.min(window.top, margin + areaH - window.height);
        window.areaFraction = contentAreaFraction(window);
        remember(window);
    }

    void resetRatio(Window window) {
        cancel();
        window.previous = null;
        window.suspendedFree = null;
        window.locked = false;
        window.aspect = 0;
        window.areaFraction = 0;
        window.pendingAreaFit = false;
        window.minWidthDp = MIN_WIDTH_DP;
        window.minHeightDp = MIN_CONTENT_HEIGHT_DP;
        window.w = .60f;
        window.h = .69f;
        window.snap = Snap.NONE;
        window.beforeMax = Snap.NONE;
        project(window);
        pruneActiveTemplate();
        window.left = limit(window.left, margin, margin + areaW - window.width);
        window.top = Math.min(window.top, margin + areaH - window.height);
        remember(window);
    }

    void restoreSize(Window window) {
        Placement previous = window.previous;
        if (previous == null) return;
        cancel();
        window.previous = null;
        window.suspendedFree = null;
        window.x = previous.x;
        window.y = previous.y;
        window.w = previous.w;
        window.h = previous.h;
        window.aspect = previous.aspect;
        window.areaFraction = previous.areaFraction;
        window.pendingAreaFit = false;
        window.minWidthDp = previous.minWidthDp;
        window.minHeightDp = previous.minHeightDp;
        window.snap = Snap.NONE;
        project(window);
        if (window.locked && window.aspect == 0) {
            window.aspect = freeAspect(window);
            window.areaFraction = freeAreaFraction(window);
        }
    }

    // Keep the content center and area when possible. On a short landscape screen a
    // portrait preset can require less than the usual minimum width to fit at all.
    private void fitAspect(Window window, float left, float top, float width, float contentHeight) {
        fitAspectArea(window, left + width * .5f, top + contentHeight * .5f, width * contentHeight);
    }

    private void fitAspectArea(Window window, float centerX, float centerY, float targetArea) {
        float r = window.aspect;
        float max = Math.min(areaH - title, areaW / r);
        float min = Math.min(max, Math.max(minHeight(window) - title, minWidth(window) / r));
        float h = limit((float) Math.sqrt(Math.max(1f, targetArea) / r), min, max);
        float w = Math.max(1, Math.round(h * r));
        h = Math.max(1, Math.round(h));
        setBounds(window, centerX - w * .5f, centerY - h * .5f, w, h + title);
    }

    private void position(Window window, float left, float top, float width, float height) {
        width = limit(Math.round(width), minWidth(window), areaW);
        height = limit(Math.round(height), minHeight(window), areaH);
        setBounds(window, left, top, width, height);
    }

    private void setBounds(Window window, float left, float top, float width, float height) {
        // Leave a draggable title segment beyond the three 40dp caption buttons on the right.
        float leftLimit = margin + Math.min(width, 168 * dp) - width;
        float rightLimit = margin + areaW - Math.min(width, 56 * dp);
        window.left = limit(Math.round(left), leftLimit, rightLimit);
        window.top = limit(Math.round(top), margin, margin + areaH - title) + title;
        window.width = width;
        window.height = height - title;
    }

    private void remember(Window window) {
        // A preset may have fitted below the usual minimum. Keep that legal size
        // for projection, cancellation and locking until the user grows the window.
        window.minWidthDp = Math.min(MIN_WIDTH_DP, window.width / dp);
        window.minHeightDp = Math.min(MIN_CONTENT_HEIGHT_DP, window.height / dp);
        window.x = (window.left - margin) / areaW;
        window.y = (window.top - title - margin) / areaH;
        window.w = window.width / areaW;
        window.h = (window.height + title) / areaH;
        window.snap = Snap.NONE;
    }

    void place(Window window, float x, float y) {
        cancel();
        raise(window);
        window.snap = Snap.NONE;
        project(window);
        setBounds(window, x - window.width / 2, y - title / 2, window.width, window.height + title);
        remember(window);
    }

    /** Keep minimized tasks in the bar. Refuse an unreadable grid instead of losing controls. */
    boolean arrange(boolean tile) {
        cancel();
        int count = 0;
        for (Window window : stack) if (!window.minimized) count++;
        if (count == 0) return false;
        int cols = 1, rows = 1;
        if (tile) {
            int maxCols = (int) ((areaW + gap()) / (minWidth() + gap()));
            int maxRows = (int) ((areaH + gap()) / (minHeight() + gap()));
            int minCols = (count + maxRows - 1) / maxRows;
            if (minCols > maxCols) return false;
            int preferred = Math.round((float) Math.sqrt(count * areaW / areaH));
            cols = Math.min(count, Math.max(minCols, Math.min(preferred, maxCols)));
            rows = (count + cols - 1) / cols;
        }
        int i = 0;
        for (Window window : windows.values()) {
            if (window.minimized) continue;
            if (window.aspect > 0) {
                window.suspendedFree = new WindowPreferences.Ratio(
                        window.aspect, window.locked, window.areaFraction, WindowPreferences.Form.FREE);
            }
            window.aspect = 0;
            window.areaFraction = 0;
            window.pendingAreaFit = false;
            window.locked = false;
            window.previous = null;
            window.beforeMax = Snap.NONE;
            if (tile) {
                int row = i / cols;
                int inRow = Math.min(cols, count - row * cols);
                float cellW = (areaW + gap()) / inRow, cellH = (areaH + gap()) / rows;
                position(window, margin + (i % cols) * cellW, margin + row * cellH,
                        cellW - gap(), cellH - gap());
                remember(window);
            } else cascade(window, i);
            i++;
        }
        return true;
    }

    float previewLeft() {
        if (preview == Snap.FULL) return 0;
        SnapTemplate.Slot slot = preview.slot;
        return slot == null ? margin : margin + slot.x0 * areaW + (slot.x0 > 0 ? gap() / 2 : 0);
    }
    float previewRight() {
        if (preview == Snap.FULL) return sceneW;
        SnapTemplate.Slot slot = preview.slot;
        return slot == null ? margin + areaW
                : margin + slot.x1 * areaW - (slot.x1 < 1 ? gap() / 2 : 0);
    }
    float previewTop() {
        if (preview == Snap.FULL) return 0;
        SnapTemplate.Slot slot = preview.slot;
        return slot == null ? margin : margin + slot.y0 * areaH + (slot.y0 > 0 ? gap() / 2 : 0);
    }
    float previewBottom() {
        if (preview == Snap.FULL) return sceneH;
        SnapTemplate.Slot slot = preview.slot;
        return slot == null ? margin + areaH
                : margin + slot.y1 * areaH - (slot.y1 < 1 ? gap() / 2 : 0);
    }

    void begin(Window window, boolean resize, float x, float y) {
        begin(window, resize ? (EDGE_RIGHT | EDGE_BOTTOM) : EDGE_NONE, x, y);
    }

    void begin(Window window, int edges, float x, float y) {
        cancel();
        raise(window);
        held = window;
        resizeEdges = edges;
        unsnapping = edges == EDGE_NONE && window.snap != Snap.NONE;
        downX = x;
        downY = y;
        boolean overlayTitle = window.maximized();
        initialX = window.left;
        initialY = overlayTitle ? window.top : window.top - title;
        initialW = window.width;
        initialH = overlayTitle ? window.height : window.height + title;
        if (edges == EDGE_NONE && window.snap != Snap.NONE) {
            projectFree(window);
            initialX = x - (x - initialX) * window.width / initialW;
            initialW = window.width;
            initialH = window.height + title;
        }
    }

    // Preview never changes the committed placement. No snapshot or allocation per MOVE.
    void drag(float x, float y) {
        if (held == null) return;
        float dx = x - downX, dy = y - downY;
        if (resizeEdges != EDGE_NONE && held.locked) {
            dragLocked(dx, dy);
        } else if (resizeEdges != EDGE_NONE) {
            // A portrait preset can already be narrower than the usual minimum.
            float minW = Math.min(initialW, minWidth()), minH = Math.min(initialH, minHeight());
            float newLeft = initialX;
            float newTop = initialY;
            float newWidth = initialW;
            float newHeight = initialH;
            if ((resizeEdges & EDGE_LEFT) != 0) {
                float rightEdge = initialX + initialW;
                newLeft = limit(initialX + dx, Math.max(Math.min(margin, initialX), rightEdge - areaW), rightEdge - minW);
                newWidth = rightEdge - newLeft;
            } else if ((resizeEdges & EDGE_RIGHT) != 0) {
                newWidth = Math.min(initialW + dx, Math.max(initialW, margin + areaW - initialX));
            }
            if ((resizeEdges & EDGE_TOP) != 0) {
                float bottomEdge = initialY + initialH;
                newTop = limit(initialY + dy, Math.max(margin, bottomEdge - areaH), bottomEdge - minH);
                newHeight = bottomEdge - newTop;
            } else if ((resizeEdges & EDGE_BOTTOM) != 0) {
                newHeight = Math.min(initialH + dy, Math.max(initialH, margin + areaH - initialY));
            }
            setBounds(held, newLeft, newTop, limit(Math.round(newWidth), minW, areaW),
                    limit(Math.round(newHeight), minH, areaH));
        } else {
            setBounds(held, initialX + dx, initialY + dy, initialW, initialH);
            float edge = 24 * dp;
            float cornerH = workH * .15f;
            // Edge zones preserve existing top->FULL and side->HALF behavior in their main
            // bands, while reserving top outer sixths for thirds and side end bands for
            // quadrants. Every target rectangle comes from SnapTemplate; no allocation.
            // Geometry gate is per-slot via pick(): a slot that cannot host
            // a readable window returns Snap.NONE, while usable slots (e.g.
            // vertical "rows" on a narrow portrait phone) still work. Top-centre
            // opens the picker of fitting templates; elsewhere at the top still
            // maximizes (upstream baseline).
            if (y < edge) {
                // Use the window's own geometry, not the finger's grab offset on the title
                // bar. Otherwise the same mirrored window position activates on one side
                // only, depending on where the user happened to grab the title bar.
                if (pickerEnabled && DesktopSnapTrigger.reservesTopCenter(
                        held.left, held.width, held.top - title, sceneW, edge)) {
                    preview = Snap.NONE;
                } else if (edgeSnapEnabled && x < sceneW / 6f) preview = pick(Snap.THIRD_LEFT);
                else if (edgeSnapEnabled && x > sceneW * 5f / 6f) preview = pick(Snap.THIRD_RIGHT);
                // Outside the top-centre picker zone, dragging to the top always
                // maximizes, regardless of whether the picker is enabled.
                else preview = Snap.FULL;
            } else if (x < edge) {
                if (edgeSnapEnabled && y < cornerH) preview = pick(Snap.QUAD_TL);
                else if (edgeSnapEnabled && y > workH - cornerH) preview = pick(Snap.QUAD_BL);
                else preview = pick(Snap.LEFT);
            } else if (x > sceneW - edge) {
                if (edgeSnapEnabled && y < cornerH) preview = pick(Snap.QUAD_TR);
                else if (edgeSnapEnabled && y > workH - cornerH) preview = pick(Snap.QUAD_BR);
                else preview = pick(Snap.RIGHT);
            } else {
                preview = Snap.NONE;
            }
        }
    }

    private Snap pick(Snap candidate) {
        return slotFits(candidate.slot) ? candidate : Snap.NONE;
    }

    // Project the pointer delta onto the aspect diagonal. The opposite corner
    // stays fixed; a single edge grows around the midpoint on the other axis.
    private void dragLocked(float dx, float dy) {
        float r = held.aspect;
        boolean left = (resizeEdges & EDGE_LEFT) != 0, top = (resizeEdges & EDGE_TOP) != 0;
        boolean horizontal = (resizeEdges & (EDGE_LEFT | EDGE_RIGHT)) != 0;
        boolean vertical = (resizeEdges & (EDGE_TOP | EDGE_BOTTOM)) != 0;
        float dw = left ? -dx : dx, dh = top ? -dy : dy;
        float delta = !vertical ? dw / r : !horizontal ? dh : (dw * r + dh) / (1 + r * r);
        float maxW = areaW, maxH = areaH;
        if (horizontal) maxW = Math.min(areaW, initialW + Math.max(0,
                left ? initialX - margin : margin + areaW - initialX - initialW));
        if (vertical) maxH = Math.min(areaH, initialH + Math.max(0,
                top ? initialY - margin : margin + areaH - initialY - initialH));
        float max = Math.min(maxH - title, maxW / r);
        float min = Math.min(max, Math.max(minHeight(held) - title, minWidth(held) / r));
        float h = limit(initialH - title + delta, min, max);
        float w = Math.round(h * r);
        h = Math.round(h) + title;
        float x = initialX + (initialW - w) * (horizontal ? (left ? 1 : 0) : .5f);
        float y = initialY + (initialH - h) * (vertical ? (top ? 1 : 0) : .5f);
        if (!horizontal && initialX >= margin && initialX + initialW <= margin + areaW)
            x = limit(x, margin, margin + areaW - w);
        if (!vertical && initialY + initialH <= margin + areaH)
            y = limit(y, margin, margin + areaH - h);
        setBounds(held, x, y, w, h);
    }

    /** True when the committed gesture updated the remembered ratio, size or form. */
    boolean commit(float x, float y) {
        if (held == null) return false;
        Snap previousSnap = held.snap;
        drag(x, y);
        boolean sizeChanged = resizeEdges != EDGE_NONE
                && (held.width != initialW || held.height + title != initialH);
        if (resizeEdges != EDGE_NONE && !sizeChanged) {
            if (held.snap == Snap.NONE) setBounds(held, initialX, initialY, initialW, initialH);
            else project(held);
            held = null;
            resizeEdges = EDGE_NONE;
            unsnapping = false;
            preview = Snap.NONE;
            return false;
        }
        if (sizeChanged) {
            held.suspendedFree = null;
            if (!held.locked) held.aspect = limit(held.width / Math.max(1f, held.height), .01f, 100f);
            held.areaFraction = contentAreaFraction(held);
        }
        if (preview == Snap.NONE) remember(held);
        else {
            if (preview == Snap.FULL && !held.maximized()) held.beforeMax = held.snap;
            held.snap = preview;
            project(held);
        }
        if (sizeChanged || preview != Snap.NONE) clearPortraitMemory(held);
        boolean formChanged = held.snap != previousSnap;
        pruneActiveTemplate();
        held = null;
        resizeEdges = EDGE_NONE;
        unsnapping = false;
        preview = Snap.NONE;
        return sizeChanged || formChanged;
    }

    Window cancel() {
        Window restored = held;
        if (restored != null) project(restored);
        held = null;
        resizeEdges = EDGE_NONE;
        unsnapping = false;
        preview = Snap.NONE;
        return restored;
    }
}
