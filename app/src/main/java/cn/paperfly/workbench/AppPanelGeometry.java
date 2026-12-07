package cn.paperfly.workbench;

final class AppPanelGeometry {
    static final float PHONE_MAX_WIDTH_DP = 600f;
    static final float COMPACT_PANEL_WIDTH_DP = 440f;
    /** Phone portrait sheets keep a visible gutter instead of hugging the screen edge. */
    static final float PHONE_PANEL_WIDTH_FRACTION = .88f;
    static final float PHONE_PANEL_MIN_SIDE_MARGIN_DP = 16f;
    static final float PANEL_CORNER_RADIUS_DP = 24f;
    static final float PHONE_PANEL_CORNER_RADIUS_DP = 20f;

    private AppPanelGeometry() {}

    static boolean isPhonePortrait(int safeWidth, int safeHeight, float density) {
        return density > 0f && safeHeight > safeWidth && safeWidth / density < PHONE_MAX_WIDTH_DP;
    }

    static boolean isCompactWidth(int panelWidth, float density) {
        return density > 0f && panelWidth / density < COMPACT_PANEL_WIDTH_DP;
    }

    static int width(int safeWidth, int safeHeight, int maxWidth) {
        float fraction = safeWidth >= safeHeight ? .74f : .90f;
        return Math.max(1, Math.min(maxWidth, Math.round(safeWidth * fraction)));
    }

    static int width(int safeWidth, int safeHeight, int maxWidth, float density) {
        if (isPhonePortrait(safeWidth, safeHeight, density)) {
            int fractional = Math.round(safeWidth * PHONE_PANEL_WIDTH_FRACTION);
            int gutter = Math.round(PHONE_PANEL_MIN_SIDE_MARGIN_DP * density);
            int bounded = Math.max(1, safeWidth - 2 * gutter);
            return Math.max(1, Math.min(maxWidth, Math.min(fractional, bounded)));
        }
        return width(safeWidth, safeHeight, maxWidth);
    }

    static float cornerRadiusDp(boolean phonePortrait) {
        return phonePortrait ? PHONE_PANEL_CORNER_RADIUS_DP : PANEL_CORNER_RADIUS_DP;
    }

    static int height(int safeHeight, int availableHeight, int verticalMargin) {
        return Math.max(1, Math.min(Math.round(safeHeight * .75f), availableHeight - verticalMargin));
    }

    static int height(int safeHeight, int availableHeight, int verticalMargin, boolean phonePortrait) {
        float fraction = phonePortrait ? .78f : .75f;
        return Math.max(1, Math.min(Math.round(safeHeight * fraction), availableHeight - verticalMargin));
    }

    static int columns(int contentWidth, float density, boolean portrait) {
        if (density <= 0f) return 4;
        float contentDp = contentWidth / density;
        if (contentDp < COMPACT_PANEL_WIDTH_DP) {
            int cols = Math.round((float) Math.floor(contentDp / 72f));
            return Math.max(3, Math.min(4, cols));
        }
        int pitchDp = portrait ? 88 : 90;
        int maxCols = portrait ? 6 : 8;
        return Math.max(2, Math.min(maxCols, (int) (contentDp / pitchDp)));
    }
}
