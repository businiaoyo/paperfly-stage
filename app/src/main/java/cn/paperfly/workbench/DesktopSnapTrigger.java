package cn.paperfly.workbench;

/** Pure geometry for the top-centred layout-picker trigger and Snap bar placement. */
final class DesktopSnapTrigger {
    /**
     * Central half-width tolerance as a fraction of screen width (central 32% band).
     * Widened sideways from 12% to 16% for easier top-centre entry, while staying
     * strictly inside the outer sixths used by the thirds and quadrant edge snaps.
     * The vertical top band is deliberately unchanged.
     */
    static final float CENTER_HALF_FRACTION = 0.16f;
    private DesktopSnapTrigger() {}

    /**
     * The app window must be dragged to the top-centre of the actual screen to
     * summon the layout picker. Horizontal tolerance scales with screen width;
     * vertical tolerance is a top band, never the screen centre. Edge snaps
     * (thirds, quadrants, halves, maximize) are evaluated first and win.
     */
    static boolean inTopCenterZone(float windowCenterX, float windowTop, float sceneWidth, float topBand) {
        if (sceneWidth <= 0f || topBand <= 0f) return false;
        return windowTop <= topBand
                && Math.abs(windowCenterX - sceneWidth / 2f) <= sceneWidth * CENTER_HALF_FRACTION;
    }

    /** Single geometry source shared by the picker trigger and top-edge preview reservation. */
    static boolean reservesTopCenter(float windowLeft, float windowWidth, float windowTop,
                                     float sceneWidth, float topBand) {
        if (windowWidth <= 0f || sceneWidth <= 0f) return false;
        return inTopCenterZone(windowLeft + windowWidth / 2f, windowTop, sceneWidth, topBand);
    }

    /**
     * Snap bar placement: horizontally centred on the actual screen width,
     * anchored to the top of the work area. Both trigger and bar are top-centred;
     * the middle of the screen is neither.
     */
    static int[] topBarOrigin(int sceneWidth, int panelWidth, int workTop, int topGap, int minMargin) {
        int x = Math.max(minMargin, (sceneWidth - panelWidth) / 2);
        int y = Math.max(minMargin, workTop + topGap);
        return new int[]{x, y};
    }
}
