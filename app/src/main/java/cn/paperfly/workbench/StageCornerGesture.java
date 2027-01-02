package cn.paperfly.workbench;

import cn.paperfly.workbench.model.WorkspaceStyle;

/** Geometry comes from the presented card. All the distances below are in dp. */
final class StageCornerGesture {
    static final float TARGET = StageLayout.CORNER_HANDLE_TARGET_DP;
    private static final float ARM = 32, DISARM = 21;

    static boolean adjustsRail(boolean rightCorner, boolean horizontalRail, boolean railRight) {
        return horizontalRail || rightCorner == railRight;
    }

    static boolean enoughTravel(float sceneHeight, float centerY, float height, float scale, float density) {
        // Measure the final bottom edge. The current gap includes the unused space at smaller zooms.
        return sceneHeight - centerY - height / (2 * scale) >= ARM * density;
    }

    private final WorkspaceStyle start;
    private final boolean rightCorner, horizontal, portrait, physicalAllowed;
    private final int initialRail, maxRail, minRail, initialPercent;
    private final float halfWidth, halfHeight;
    final boolean rail;
    int size;
    boolean armed;
    private boolean decided, pullingDown;

    StageCornerGesture(WorkspaceStyle start, boolean rail, boolean physicalAllowed,
                       float widthDp, float heightDp, StageLayout layout, float density) {
        this(start, rail == start.railRight, rail, physicalAllowed, widthDp, heightDp, layout, density);
    }

    StageCornerGesture(WorkspaceStyle start, boolean rightCorner, boolean rail, boolean physicalAllowed,
                       float widthDp, float heightDp, StageLayout layout, float density) {
        this.start = start;
        this.rightCorner = rightCorner;
        this.rail = rail;
        this.physicalAllowed = physicalAllowed;
        horizontal = layout.horizontalRail();
        portrait = layout.viewportHeight() > layout.viewportWidth();
        initialPercent = Math.round(start.primaryScale * 100);
        halfWidth = widthDp / (2 * start.primaryScale);
        halfHeight = heightDp / (2 * start.primaryScale);
        minRail = StageLayout.customRailMinDp(horizontal);
        maxRail = StageLayout.customRailMaxDp(layout.viewportWidth(), layout.viewportHeight(), density, horizontal);
        initialRail = Math.round((horizontal ? layout.railHeight() : layout.railWidth()) / density);
        size = rail ? initialRail : initialPercent;
    }

    // Work from the original grip, never from the growing/shrinking preview.
    void move(float dx, float dy) {
        if (!decided) {
            decided = true;
            pullingDown = physicalAllowed && initialPercent == 100 && dy > Math.abs(dx) * 1.3f && !(rail && horizontal);
        }
        if (dy < 0) pullingDown = false;
        float over = dy;
        if (rail) {
            // Top and bottom strips share vertical resize on either bottom corner: pull up to grow taller.
            float change = horizontal ? -dy : (start.railRight ? -dx : dx) * 2 / (1 + start.primaryScale);
            size = pullingDown ? initialRail : Math.max(minRail, Math.min(maxRail, initialRail + Math.round(change)));
            if (horizontal) over -= initialRail - minRail;
        } else {
            // Outward horizontal drag expands the card: left corner moves left (-dx), right corner moves right (+dx).
            float signedDx = rightCorner ? dx : -dx;
            // Weight each axis continuously by travel. Both an axial drag and a drag
            // along the diagonal track the edge, without switching formulas mid-stroke.
            float distance = signedDx * signedDx + dy * dy;
            float delta = distance == 0 ? 0
                    : (signedDx * signedDx * (signedDx / halfWidth) + dy * dy * (dy / halfHeight)) / distance;
            size = pullingDown ? initialPercent : Math.max(60, Math.min(100, initialPercent + Math.round(delta * 100)));
            over -= halfHeight * (1 - start.primaryScale);
        }
        boolean atLimit = rail ? initialPercent == 100 && (horizontal ? size == minRail : pullingDown)
                : size == 100;
        armed = physicalAllowed && atLimit && over >= (armed ? DISARM : ARM)
                && (pullingDown || dy > Math.abs(dx) * .65f || initialPercent < 100);
    }

    boolean changed() { return size != (rail ? initialRail : initialPercent); }

    WorkspaceStyle result() {
        if (!changed()) return start;
        return rail ? start.withCustomRailDimension(horizontal, portrait, size)
                : start.withPrimaryScale(size / 100f);
    }
}
