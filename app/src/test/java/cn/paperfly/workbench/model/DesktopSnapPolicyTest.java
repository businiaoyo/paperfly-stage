package cn.paperfly.workbench.model;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

/** Pure geometry gates for snap availability across phone, tablet and foldable shapes. */
public final class DesktopSnapPolicyTest {
    private static final float GAP_PX = 18f;
    private static final float MIN_W_PX = 520.6f; // 238dp at density 2.1875
    private static final float MIN_H_PX = 359f;   // 36dp title + 128dp content

    private static boolean hasTemplate(List<SnapTemplate.Template> templates, String id) {
        for (SnapTemplate.Template t : templates) if (t.id.equals(id)) return true;
        return false;
    }

    @Test public void portraitPhoneKeepsRowsAndDropsSideBySideLayouts() {
        float areaW = 762f, areaH = 1487f; // 788x1618 @ 350dpi minus margins/taskbar
        assertTrue(DesktopSnapPolicy.snapEntryEnabled(areaW, areaH, GAP_PX, MIN_W_PX, MIN_H_PX));
        List<SnapTemplate.Template> fitting =
                DesktopSnapPolicy.fittingTemplates(areaW, areaH, GAP_PX, MIN_W_PX, MIN_H_PX);
        assertEquals(1, fitting.size());
        assertTrue(hasTemplate(fitting, "rows"));
        assertFalse(hasTemplate(fitting, "halves"));
        assertFalse(hasTemplate(fitting, "thirds"));
        assertFalse(hasTemplate(fitting, "quadrants"));
        // Every offered template must still be genuinely usable: no dead buttons.
        for (SnapTemplate.Template t : fitting) {
            assertTrue(DesktopSnapPolicy.templateFits(t, areaW, areaH, GAP_PX, MIN_W_PX, MIN_H_PX));
        }
    }

    /** Regression: iQOO Z6 portrait (1080x2400 @ 2.625, 40dp taskbar). Its two
     *  rows are 1121px tall and comfortably readable, even though two side-by-side
     *  columns (625px min each + 21px gap) cannot fit in 1048px. */
    @Test public void iqooZ6PortraitKeepsVerticalRowsOnly() {
        float areaW = 1048f, areaH = 2263f, gap = 21f, minW = 625f, minH = 431f;
        assertTrue(DesktopSnapPolicy.snapEntryEnabled(areaW, areaH, gap, minW, minH));
        List<SnapTemplate.Template> fitting =
                DesktopSnapPolicy.fittingTemplates(areaW, areaH, gap, minW, minH);
        assertEquals(1, fitting.size());
        assertTrue(hasTemplate(fitting, "rows"));
        assertFalse(hasTemplate(fitting, "halves"));
        assertFalse(hasTemplate(fitting, "quadrants"));
        assertTrue(DesktopSnapPolicy.templateFits(SnapTemplate.byId("rows"),
                areaW, areaH, gap, minW, minH));
    }

    @Test public void landscapePhoneEnablesHalvesAndFiltersTooNarrowColumns() {
        float areaW = 1576f, areaH = 578f;
        assertTrue(DesktopSnapPolicy.snapEntryEnabled(areaW, areaH, GAP_PX, MIN_W_PX, MIN_H_PX));
        List<SnapTemplate.Template> fitting =
                DesktopSnapPolicy.fittingTemplates(areaW, areaH, GAP_PX, MIN_W_PX, MIN_H_PX);
        assertTrue(hasTemplate(fitting, "halves"));
        assertFalse(hasTemplate(fitting, "thirds")); // 0.333*1576-9 = 516 < 520.6 -> filtered
        assertFalse(hasTemplate(fitting, "quarter-half-quarter"));
    }

    @Test public void smallTabletPortraitAllowsHalvesButFiltersThirds() {
        float areaW = 1176f, areaH = 1788f, gap = 16f, minW = 476f, minH = 292f; // 600dp wide
        assertTrue(DesktopSnapPolicy.snapEntryEnabled(areaW, areaH, gap, minW, minH));
        List<SnapTemplate.Template> fitting =
                DesktopSnapPolicy.fittingTemplates(areaW, areaH, gap, minW, minH);
        assertTrue(hasTemplate(fitting, "halves"));       // 580 >= 476
        assertFalse(hasTemplate(fitting, "thirds"));      // 384 < 476
        assertTrue(hasTemplate(fitting, "quadrants")); // 580x886 >= 476x292
    }

    @Test public void tabletAllowsFullTemplateSet() {
        float areaW = 1976f, areaH = 1078f, gap = 16f, minW = 476f, minH = 292f;
        assertTrue(DesktopSnapPolicy.snapEntryEnabled(areaW, areaH, gap, minW, minH));
        List<SnapTemplate.Template> fitting =
                DesktopSnapPolicy.fittingTemplates(areaW, areaH, gap, minW, minH);
        assertEquals(SnapTemplate.TEMPLATES.length, fitting.size());
    }

    @Test public void exactBoundaryIsInclusiveForColumnsWithoutKillingRows() {
        float areaW = 2f * MIN_W_PX + GAP_PX;
        assertTrue(hasTemplate(DesktopSnapPolicy.fittingTemplates(
                areaW, 1000f, GAP_PX, MIN_W_PX, MIN_H_PX), "halves"));
        assertFalse(hasTemplate(DesktopSnapPolicy.fittingTemplates(
                areaW - 1f, 1000f, GAP_PX, MIN_W_PX, MIN_H_PX), "halves"));
        assertTrue(DesktopSnapPolicy.snapEntryEnabled(areaW - 1f, 1000f, GAP_PX, MIN_W_PX, MIN_H_PX));
    }

    @Test public void fullSlotAlwaysFits() {
        assertTrue(DesktopSnapPolicy.slotFits(SnapTemplate.FULL, 1f, 1f, 999f, 999f, 999f));
        assertFalse(DesktopSnapPolicy.slotFits(null, 1000f, 1000f, 0f, 1f, 1f));
    }
}
