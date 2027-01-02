package cn.paperfly.workbench.model;

/**
 * Windows-style snap layout templates for the PC desktop mode.
 *
 * Coordinates are normalized to the work area (0..1). Internal edges reserve half
 * the snap gap on each side, so two adjacent slots are separated by exactly one
 * gap while outer edges stay flush with the work-area margin. Pure Java: no
 * Android types, no device pixels, no persisted identity.
 */
public final class SnapTemplate {
    private SnapTemplate() {}

    /** One addressable slot within a template. */
    public static final class Slot {
        public final String id;
        public final float x0, y0, x1, y1;

        Slot(String id, float x0, float y0, float x1, float y1) {
            this.id = id;
            this.x0 = x0;
            this.y0 = y0;
            this.x1 = x1;
            this.y1 = y1;
        }

        public float width() { return x1 - x0; }
        public float height() { return y1 - y0; }
    }

    /** A layout template: its slots and Snap Assist adjacency groups. */
    public static final class Template {
        public final String id;
        public final Slot[] slots;
        /** Slots sharing a group index form one candidate strip when vacant. */
        public final int[] assistGroups;

        Template(String id, Slot[] slots, int[] assistGroups) {
            if (slots.length != assistGroups.length) {
                throw new IllegalArgumentException("Slot/group count mismatch: " + id);
            }
            this.id = id;
            this.slots = slots;
            this.assistGroups = assistGroups;
        }
    }

    public static final Slot FULL = new Slot("full", 0, 0, 1, 1);

    public static final Slot LEFT = new Slot("left", 0, 0, .5f, 1);
    public static final Slot RIGHT = new Slot("right", .5f, 0, 1, 1);

    public static final Slot QUAD_TL = new Slot("quad-tl", 0, 0, .5f, .5f);
    public static final Slot QUAD_TR = new Slot("quad-tr", .5f, 0, 1, .5f);
    public static final Slot QUAD_BL = new Slot("quad-bl", 0, .5f, .5f, 1);
    public static final Slot QUAD_BR = new Slot("quad-br", .5f, .5f, 1, 1);

    public static final Slot THIRD_LEFT = new Slot("third-left", 0, 0, 1f / 3, 1);
    public static final Slot THIRD_MID = new Slot("third-mid", 1f / 3, 0, 2f / 3, 1);
    public static final Slot THIRD_RIGHT = new Slot("third-right", 2f / 3, 0, 1, 1);

    public static final Slot QUARTER_LEFT = new Slot("quarter-left", 0, 0, .25f, 1);
    public static final Slot HALF_MID = new Slot("half-mid", .25f, 0, .75f, 1);
    public static final Slot QUARTER_RIGHT = new Slot("quarter-right", .75f, 0, 1, 1);

    public static final Slot LEFT_TOP_QUARTER = new Slot("left-top-quarter", 0, 0, .5f, .5f);
    public static final Slot LEFT_BOTTOM_QUARTER = new Slot("left-bottom-quarter", 0, .5f, .5f, 1);
    public static final Slot RIGHT_TOP_QUARTER = new Slot("right-top-quarter", .5f, 0, 1, .5f);
    public static final Slot RIGHT_BOTTOM_QUARTER = new Slot("right-bottom-quarter", .5f, .5f, 1, 1);

    public static final Slot TOP_HALF = new Slot("top-half", 0, 0, 1, .5f);
    public static final Slot BOTTOM_HALF = new Slot("bottom-half", 0, .5f, 1, 1);
    public static final Slot TOP_LEFT_QUARTER = new Slot("top-left-quarter", 0, 0, .5f, .5f);
    public static final Slot TOP_RIGHT_QUARTER = new Slot("top-right-quarter", .5f, 0, 1, .5f);
    public static final Slot BOTTOM_LEFT_QUARTER = new Slot("bottom-left-quarter", 0, .5f, .5f, 1);
    public static final Slot BOTTOM_RIGHT_QUARTER = new Slot("bottom-right-quarter", .5f, .5f, 1, 1);

    /** The Windows 11 Snap Layouts 3x3 template set, in display order. */
    public static final Template[] TEMPLATES = {
            new Template("halves",
                    new Slot[]{LEFT, RIGHT}, new int[]{0, 0}),
            new Template("left-half-right-quarters",
                    new Slot[]{LEFT, RIGHT_TOP_QUARTER, RIGHT_BOTTOM_QUARTER}, new int[]{0, 1, 1}),
            new Template("left-quarters-right-half",
                    new Slot[]{LEFT_TOP_QUARTER, LEFT_BOTTOM_QUARTER, RIGHT}, new int[]{0, 0, 1}),
            new Template("thirds",
                    new Slot[]{THIRD_LEFT, THIRD_MID, THIRD_RIGHT}, new int[]{0, 1, 2}),
            new Template("quarter-half-quarter",
                    new Slot[]{QUARTER_LEFT, HALF_MID, QUARTER_RIGHT}, new int[]{0, 1, 2}),
            new Template("quadrants",
                    new Slot[]{QUAD_TL, QUAD_TR, QUAD_BL, QUAD_BR}, new int[]{0, 0, 0, 0}),
            new Template("top-half-bottom-quarters",
                    new Slot[]{TOP_HALF, BOTTOM_LEFT_QUARTER, BOTTOM_RIGHT_QUARTER}, new int[]{0, 1, 1}),
            new Template("top-quarters-bottom-half",
                    new Slot[]{TOP_LEFT_QUARTER, TOP_RIGHT_QUARTER, BOTTOM_HALF}, new int[]{0, 0, 1}),
            new Template("rows",
                    new Slot[]{TOP_HALF, BOTTOM_HALF}, new int[]{0, 0}),
    };

    /** Look up a template by its stable id (used to carry the picked template through snap-assist). */
    public static Template byId(String id) {
        if (id == null) return null;
        for (Template template : TEMPLATES) {
            if (id.equals(template.id)) return template;
        }
        return null;
    }

    /**
     * Presentation order for the picker. The template set is fixed (Windows
     * parity); portrait screens only reorder it so vertically-stacked layouts
     * (rows, top-heavy halves, quadrants) lead, where left/right splits are
     * too narrow to be useful.
     */
    private static final int[] PORTRAIT_ORDER = {8, 6, 7, 5, 0, 1, 2, 3, 4};

    public static Template[] ordered(boolean portrait) {
        return ordered(portrait, 0);
    }

    /** Base order (portrait reordering), then — when {@code liveWindows} > 0 — templates whose
     *  slot count best matches the number of live windows bubble to the front (stable sort, so
     *  equal-distance templates keep their base order). E.g. opening a 4th app surfaces
     *  quadrant layouts before half-screen ones. */
    public static Template[] ordered(boolean portrait, int liveWindows) {
        Template[] out;
        if (!portrait) {
            out = TEMPLATES.clone();
        } else {
            out = new Template[TEMPLATES.length];
            for (int i = 0; i < PORTRAIT_ORDER.length && i < out.length; i++) {
                out[i] = TEMPLATES[PORTRAIT_ORDER[i]];
            }
        }
        if (liveWindows <= 0) return out;
        java.util.Arrays.sort(out, (a, b) -> Integer.compare(
                Math.abs(a.slots.length - liveWindows), Math.abs(b.slots.length - liveWindows)));
        return out;
    }

    /** Compact template subset for the horizontal Snap bar. Windows 11 shows 4
     *  layouts on standard displays and 6 on ultrawide; portrait shows 4. The
     *  3x3 maximize flyout still offers all 9 templates. */
    public static Template[] strip(boolean portrait, int liveWindows, int availDp) {
        Template[] ordered = ordered(portrait, liveWindows);
        int limit = (!portrait && availDp >= 1000) ? 6 : 4;
        return java.util.Arrays.copyOf(ordered, Math.min(limit, ordered.length));
    }

    /** Pixel width/height of a slot after reserving half the gap on internal edges. */    public static float slotWidth(Slot slot, float areaW, float gap) {
        return slot.width() * areaW - (slot.x0 > 0 ? gap / 2 : 0) - (slot.x1 < 1 ? gap / 2 : 0);
    }

    public static float slotHeight(Slot slot, float areaH, float gap) {
        return slot.height() * areaH - (slot.y0 > 0 ? gap / 2 : 0) - (slot.y1 < 1 ? gap / 2 : 0);
    }
}
