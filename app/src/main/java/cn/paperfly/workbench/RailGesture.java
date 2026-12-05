package cn.paperfly.workbench;

/** Distinguishes card taps, vertical browsing, direct inward merges and horizontal dismissal. */
final class RailGesture {
    static final int NONE = 0, HORIZONTAL = 1, VERTICAL = 2;
    private final float slop;
    private float startX, startY;
    float dx, dy;
    int axis;
    RailGesture(float slop) { this.slop = slop; }
    void begin(float x, float y) { startX=x; startY=y; dx=dy=0; axis=NONE; }
    void move(float x, float y) {
        dx=x-startX; dy=y-startY;
        if (axis != NONE) return;
        if (Math.max(Math.abs(dx), Math.abs(dy)) <= slop) return;
        if (Math.abs(dx) > Math.abs(dy) * 1.3f) axis=HORIZONTAL;
        else if (Math.abs(dy) > Math.abs(dx) * 1.1f) axis=VERTICAL;
    }
    boolean dismiss(float cardWidth, float minimumDistance, float windowLeft, float windowRight) {
        if (axis != HORIZONTAL) return false;
        float distance = Math.max(minimumDistance, cardWidth * .32f);
        float available = dx < 0 ? startX - windowLeft : windowRight - startX;
        // Narrow phone rails may start closer to the edge than the ordinary swipe threshold.
        float reachableDistance = Math.max(2 * slop, available * .8f);
        return Math.abs(dx) >= Math.min(distance, reachableDistance);
    }
    boolean dismissHorizontalRail(float cardHeight, float minimumDistance, float outerEdge, boolean bottom) {
        float outward = bottom ? dy : -dy;
        if (axis != VERTICAL || outward <= 0) return false;
        float distance = Math.max(minimumDistance, cardHeight * .32f);
        float available = bottom ? outerEdge - startY : startY - outerEdge;
        // Cap the threshold when the gesture starts close to the outer screen edge.
        float reachableDistance = Math.max(2 * slop, available * .8f);
        return outward >= Math.min(distance, reachableDistance);
    }
    boolean towardMain(boolean railRight) { return axis == HORIZONTAL && (railRight ? dx < 0 : dx > 0); }
    boolean towardMainHorizontalRail(boolean bottom) { return axis == VERTICAL && (bottom ? dy < 0 : dy > 0); }
    float mergeProgress(float railWidth, boolean railRight) {
        float inward = railRight ? -dx : dx;
        return Math.max(0, Math.min(1, inward / Math.max(1, railWidth)));
    }
    float mergeProgressHorizontalRail(float railHeight, boolean bottom) {
        return Math.max(0, Math.min(1, (bottom ? -dy : dy) / Math.max(1, railHeight)));
    }
    boolean tap() { return axis == NONE && Math.max(Math.abs(dx),Math.abs(dy)) <= slop; }
}
