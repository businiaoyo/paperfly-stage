package cn.paperfly.workbench.model;

import java.util.ArrayList;

/**
 * Pure geometry gate for the snap layout feature.
 *
 * No Android types, no device/orientation labels, no persisted state. One policy
 * feeds three consumers so they can never drift apart:
 *   1. DesktopSession.pickerEnabled() / edge snap entry (can the workspace host
 *      side-by-side readable windows at all?)
 *   2. DesktopSession.slotFits() / templateAvailable() (which slots and cards
 *      are actually usable on this work area?)
 *   3. StageActivity settings menu (disable the snap switches with a reason when
 *      the work area is too narrow).
 */
public final class DesktopSnapPolicy {
    private DesktopSnapPolicy() {}

    /** A slot fits when both its width and its height meet the readable minimum. */
    public static boolean slotFits(SnapTemplate.Slot slot, float areaW, float areaH,
                                   float gap, float minW, float minH) {
        if (slot == null || areaW <= 0f || areaH <= 0f) return false;
        if (slot == SnapTemplate.FULL) return true;
        return SnapTemplate.slotWidth(slot, areaW, gap) >= minW
                && SnapTemplate.slotHeight(slot, areaH, gap) >= minH;
    }

    /** A template is usable only when every one of its slots fits. */
    public static boolean templateFits(SnapTemplate.Template template, float areaW, float areaH,
                                       float gap, float minW, float minH) {
        if (template == null || template.slots == null || template.slots.length == 0) return false;
        for (SnapTemplate.Slot slot : template.slots) {
            if (!slotFits(slot, areaW, areaH, gap, minW, minH)) return false;
        }
        return true;
    }

    /** All templates that fit the current work area, in display order. */
    public static ArrayList<SnapTemplate.Template> fittingTemplates(
            float areaW, float areaH, float gap, float minW, float minH) {
        ArrayList<SnapTemplate.Template> out = new ArrayList<>();
        for (SnapTemplate.Template t : SnapTemplate.TEMPLATES) {
            if (templateFits(t, areaW, areaH, gap, minW, minH)) out.add(t);
        }
        return out;
    }

    /**
     * Whole-feature gate: the workspace can host at least one complete template.
     * Note the two-column check deliberately lives in fittingTemplates(), NOT
     * here: a narrow portrait phone cannot host side-by-side columns, yet it can
     * still host vertical "rows". Templates with impossible slots are filtered
     * individually, so the picker dynamically shrinks to the usable subset
     * instead of disabling the whole feature.
     */
    public static boolean snapEntryEnabled(float areaW, float areaH, float gap,
                                           float minW, float minH) {
        return !fittingTemplates(areaW, areaH, gap, minW, minH).isEmpty();
    }
}
