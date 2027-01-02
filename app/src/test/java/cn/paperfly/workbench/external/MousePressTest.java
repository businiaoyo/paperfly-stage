package cn.paperfly.workbench.external;

import static android.view.MotionEvent.*;
import static org.junit.Assert.*;
import org.junit.Test;

public final class MousePressTest {
    private int cancels;
    private final MousePress press = new MousePress(() -> cancels++);

    @Test public void missingUpCancelsOnceBeforeNextHover() {
        press.down(16);
        press.generic(16, ACTION_HOVER_MOVE, 0);
        assertFalse(press.active());
        press.generic(16, ACTION_HOVER_ENTER, 0);
        assertEquals(1, cancels);
    }

    @Test public void heldButtonsAndScrollPreserveLongDrag() {
        press.down(16);
        press.generic(16, ACTION_HOVER_MOVE, BUTTON_PRIMARY);
        press.generic(16, ACTION_HOVER_ENTER, BUTTON_SECONDARY);
        press.generic(16, ACTION_SCROLL, 0);
        press.generic(16, ACTION_HOVER_EXIT, 0);
        assertTrue(press.owns(16));
        assertEquals(0, cancels);
    }

    @Test public void newDeviceHoverAndRemovalOrFocusLossInterruptOnlyOwner() {
        press.down(16);
        press.removed(17);
        assertTrue(press.active());
        press.generic(17, ACTION_HOVER_ENTER, BUTTON_PRIMARY);
        assertFalse(press.active());
        press.down(17);
        press.removed(17);
        press.interrupt();
        assertEquals(2, cancels);
        press.down(18);
        press.interrupt();
        assertEquals(3, cancels);
    }

    @Test public void onlyDirectPhysicalInBoundsActivityHidesCursor() {
        assertTrue(hides(true, 17, ACTION_HOVER_MOVE, 2));
        assertFalse(hides(false, 17, ACTION_HOVER_MOVE, 2));
        assertFalse(hides(false, 17, ACTION_DOWN, 2));
        assertFalse(hides(true, 0, ACTION_SCROLL, 2));
        assertFalse(hides(true, 17, ACTION_HOVER_ENTER, 2));
        assertFalse(hides(true, 17, ACTION_HOVER_EXIT, 2));
        assertFalse(hides(true, 17, ACTION_HOVER_MOVE, Float.NaN));
        assertFalse(hides(true, 17, ACTION_HOVER_MOVE, 100));
    }

    private boolean hides(boolean direct, int device, int action, float x) {
        return ExternalPointerTarget.nativeCursor(direct, device, TOOL_TYPE_MOUSE, action, x, 2, 100, 100);
    }
}
