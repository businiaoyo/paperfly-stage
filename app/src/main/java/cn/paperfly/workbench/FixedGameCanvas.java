package cn.paperfly.workbench;

import cn.paperfly.workbench.model.AppDisplayProfile;
import cn.paperfly.workbench.model.WorkspaceMode;

/** A game's display axis belongs to its window, independently of the host's rotation. */
enum FixedGameCanvas {
    NONE, LANDSCAPE, PORTRAIT;

    // #98: the launcher can be portrait or unspecified before the sensorLandscape game.
    // Waiting for its first layout report would already require a display resize.
    static boolean landscapeEntry(String packageName) {
        return "com.netease.onmyoji".equals(packageName);
    }

    static boolean landscapeActivity(int declared, int requested) {
        return AppOrientationPolicy.isLandscapeRequest(AppOrientationPolicy.classify(declared))
                && AppOrientationPolicy.isLandscapeRequest(AppOrientationPolicy.classify(requested));
    }

    static FixedGameCanvas select(AppCapabilitySignals signals, boolean landscapeActivity,
            WorkspaceMode mode, boolean external, AppDisplayProfile.Mode profile) {
        if (signals == null || external || profile != AppDisplayProfile.Mode.AUTO
                || (mode != WorkspaceMode.STAGE && mode != WorkspaceMode.PC_DESKTOP)) return NONE;
        if (landscapeEntry(signals.packageName())) return LANDSCAPE;
        if (!signals.isGame()) return NONE;
        if (signals.fixedLandscape() || landscapeActivity) return LANDSCAPE;
        return signals.fixedPortrait() ? PORTRAIT : NONE;
    }

    boolean keep(FixedGameCanvas previous, boolean live, boolean settingsChanged,
            int width, int height) {
        return this != NONE && this == previous && live && !settingsChanged
                && (this == LANDSCAPE ? width > height : height > width);
    }

    // Transpose the budgeted buffer before IME / DPI overrides. Never expand either
    // the pixel reservation or the long edge, even for a square or very narrow pane.
    ViewportPlanner.Plan orient(ViewportPlanner.Plan plan) {
        CanvasSize canvas = orient(plan.canvas());
        return canvas == plan.canvas() ? plan
                : new ViewportPlanner.Plan(canvas, plan.shape(), plan.tier(), plan.ignoreSizeRestrictions());
    }

    CanvasSize orient(CanvasSize planned) {
        if (this == NONE) return planned;
        int longer = Math.max(planned.width, planned.height);
        int shorter = Math.min(planned.width, planned.height);
        if (longer == shorter) shorter = Math.max(320, longer * 3 / 4 & ~1);
        int width = this == LANDSCAPE ? longer : shorter;
        int height = this == LANDSCAPE ? shorter : longer;
        if (planned.matches(width, height, planned.density, false)) return planned;
        return CanvasSize.nativeDisplay(width, height, planned.density);
    }
}
