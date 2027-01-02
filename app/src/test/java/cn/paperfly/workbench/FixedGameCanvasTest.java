package cn.paperfly.workbench;

import cn.paperfly.workbench.model.AppDisplayProfile;
import cn.paperfly.workbench.model.AppDisplayProfile.Mode;
import cn.paperfly.workbench.model.WorkspaceMode;
import org.junit.Test;

import static cn.paperfly.workbench.FixedGameCanvas.*;
import static org.junit.Assert.*;

public class FixedGameCanvasTest {
    private static AppCapabilitySignals app(boolean game, boolean portrait, boolean landscape) {
        return new AppCapabilitySignals("example.app", "example.app/.Entry",
                portrait, landscape, true, false, game, 34, 0f);
    }

    @Test public void portraitLauncherDoesNotForceReportedGameThroughAnInitialPortraitDisplay() {
        AppCapabilitySignals splash = new AppCapabilitySignals("com.netease.onmyoji",
                "com.netease.onmyoji/.Entry", true, false, true, false, false, 34, 0f);
        assertEquals(LANDSCAPE, select(splash, false, WorkspaceMode.STAGE, false, Mode.AUTO));
        assertEquals(LANDSCAPE, select(AppCapabilitySignals.unknown(splash.packageName(), ""),
                false, WorkspaceMode.STAGE, false, Mode.AUTO));
        assertFalse(landscapeEntry(splash.packageName() + ".other"));
        assertEquals(PORTRAIT, select(app(true, true, false), false, WorkspaceMode.STAGE, false, Mode.AUTO));
        assertEquals(LANDSCAPE, select(app(true, true, false), true, WorkspaceMode.STAGE, false, Mode.AUTO));
        assertEquals(LANDSCAPE, select(app(true, false, true), false, WorkspaceMode.PC_DESKTOP, false, Mode.AUTO));
    }

    @Test public void transientOrUnconfirmedLandscapeRequestsDoNotPinAnAdaptiveGame() {
        assertTrue(landscapeActivity(6, 6));
        assertTrue(landscapeActivity(0, 8));
        assertFalse(landscapeActivity(-1, 6));
        assertFalse(landscapeActivity(6, -1));
        assertFalse(landscapeActivity(6, 1));
    }

    @Test public void ordinaryAppsManualProfilesAndOtherCanvasPoliciesStillReflow() {
        AppCapabilitySignals game = app(true, false, true);
        assertEquals(NONE, select(app(false, false, true), true, WorkspaceMode.STAGE, false, Mode.AUTO));
        assertEquals(NONE, select(app(false, true, false), false, WorkspaceMode.PC_DESKTOP, false, Mode.AUTO));
        assertEquals(NONE, select(app(true, false, false), false, WorkspaceMode.STAGE, false, Mode.AUTO));
        assertEquals(NONE, select(game, false, WorkspaceMode.STAGE, true, Mode.AUTO));
        for (WorkspaceMode mode : WorkspaceMode.values()) {
            if (mode != WorkspaceMode.STAGE && mode != WorkspaceMode.PC_DESKTOP)
                assertEquals(NONE, select(game, false, mode, false, Mode.AUTO));
        }
        for (Mode profile : Mode.values()) if (profile != Mode.AUTO)
            assertEquals(NONE, select(game, false, WorkspaceMode.STAGE, false, profile));
    }

    @Test public void rotateAndFitTheViewWithoutReplanningTheDisplayOrChangingTouchCoordinates() {
        CanvasSize first = LANDSCAPE.orient(CanvasSize.nativeDisplay(1680, 2708, 519));
        assertTrue(first.matches(2708, 1680, 519, false));
        for (int[] pane : new int[][]{{2520, 1692}, {1680, 2708}}) {
            assertTrue(LANDSCAPE.keep(LANDSCAPE, true, false, first.width, first.height));
            StageLayout.Bounds target = StageLayout.fitCanvas(
                    new StageLayout.Bounds(0, 0, pane[0], pane[1]), first.width, first.height);
            assertEquals(pane[0], target.left + target.right, .01f);
            assertEquals(pane[1], target.top + target.bottom, .01f);
            assertTrue(target.left >= -.01f && target.top >= -.01f);
            float scale = target.width() / first.width;
            assertEquals(first.height * scale, target.height(), .01f);
            assertEquals(.88f * first.width, target.width() * .88f / scale, .01f);
            assertEquals(.2f * first.height, target.height() * .2f / scale, .01f);
        }
        assertFalse(LANDSCAPE.keep(PORTRAIT, true, false, first.width, first.height));
        assertFalse(LANDSCAPE.keep(LANDSCAPE, false, false, first.width, first.height));
        assertFalse(LANDSCAPE.keep(LANDSCAPE, true, true, first.width, first.height));
        assertFalse(LANDSCAPE.keep(LANDSCAPE, true, false, first.height, first.width));
        assertTrue(PORTRAIT.keep(PORTRAIT, true, false, first.height, first.width));
    }

    @Test public void compactPhonePassUsesTheSameOrientedPlanAsTheDisplay() {
        ViewportPlanner.Plan plan = LANDSCAPE.orient(ViewportPlanner.plan(
                1038, 1698, 1038, 1698, 1080, 2400, 420, true, false,
                "generic", "phone", 36, app(true, true, false),
                AppDisplayProfile.DEFAULT, null));
        assertTrue(plan.canvas().matches(1698, 1038, 420, false));
        assertSame(plan.canvas(), ViewportPlanner.compactPhonePane(plan, null, false, true,
                1038, 1698, 1080, 2400, 420, 420, true));
    }

    @Test public void orientationCannotPromoteABudgetFallbackOrOutgrowTheStableBuffer() {
        CanvasBudget budget = new CanvasBudget();
        assertTrue(budget.reserve(1, 38_000_000, 0));
        CanvasSize legacy = CanvasSize.paneWithin(1680, 2708, 520, 1680, 2708);
        assertFalse(budget.reserve(2, 1680L * 2708, (long)legacy.width * legacy.height));
        for (CanvasSize source : new CanvasSize[]{legacy,
                CanvasSize.nativePaneWithin(2000, 3400, 520, 2000, 3400, 2560),
                CanvasSize.nativeDisplay(1024, 1024, 300)}) {
            CanvasSize wide = LANDSCAPE.orient(source);
            assertTrue(wide.width > wide.height);
            assertEquals(Math.max(source.width, source.height), wide.width);
            assertTrue((long)wide.width * wide.height <= (long)source.width * source.height);
            assertEquals(source.density, wide.density);
            assertTrue(CanvasSize.validLiveBounds(wide.width, wide.height));
            assertSame(wide, LANDSCAPE.orient(wide));
            assertTrue(PORTRAIT.orient(wide).matches(wide.height, wide.width, wide.density, false));
        }
        assertTrue(LANDSCAPE.orient(legacy).width <= 1920);
    }
}
