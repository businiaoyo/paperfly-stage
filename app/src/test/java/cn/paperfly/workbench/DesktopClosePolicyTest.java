package cn.paperfly.workbench;

import org.junit.Test;
import static org.junit.Assert.*;

public class DesktopClosePolicyTest {
    @Test public void missingOrUnknownStoredValueDefaultsToForceStop() {
        assertEquals(DesktopClosePolicy.FORCE_STOP, DesktopClosePolicy.fromStored(null));
        assertEquals(DesktopClosePolicy.FORCE_STOP, DesktopClosePolicy.fromStored(""));
        assertEquals(DesktopClosePolicy.FORCE_STOP, DesktopClosePolicy.fromStored("UNKNOWN"));
        assertEquals(DesktopClosePolicy.FORCE_STOP, DesktopClosePolicy.fromStored("force_stop"));
    }

    @Test public void storedReturnToSystemIsRestoredExactly() {
        assertEquals(DesktopClosePolicy.RETURN_TO_SYSTEM,
                DesktopClosePolicy.fromStored(DesktopClosePolicy.RETURN_TO_SYSTEM.name()));
        assertEquals(DesktopClosePolicy.FORCE_STOP,
                DesktopClosePolicy.fromStored(DesktopClosePolicy.FORCE_STOP.name()));
    }

    @Test public void labelsDescribeTheTwoSemantics() {
        assertTrue(DesktopClosePolicy.FORCE_STOP.label().contains("强停"));
        assertTrue(DesktopClosePolicy.RETURN_TO_SYSTEM.label().contains("交还"));
        assertNotEquals(DesktopClosePolicy.FORCE_STOP.label(), DesktopClosePolicy.RETURN_TO_SYSTEM.label());
    }
}
